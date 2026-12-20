package br.com.controlegastos.identity.application;

import br.com.controlegastos.identity.application.AgentPairingException.Reason;
import br.com.controlegastos.identity.domain.AgentPairing;
import br.com.controlegastos.identity.infrastructure.AgentPairingRepository;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Pareamento estilo device flow entre um agente MCP e a conta do titular (ADR-0040). */
@Service
public class AgentPairingService {

    // Sem 0/O, 1/I/L: o humano confere o código a olho.
    private static final String CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    private static final int CODE_LENGTH = 8;

    private final AgentPairingRepository pairings;
    private final SessionService sessions;
    private final AuthAttemptService attempts;
    private final Clock clock;
    private final Duration lifetime;
    private final Duration pollInterval;
    private final SecureRandom random = new SecureRandom();

    public AgentPairingService(
            AgentPairingRepository pairings,
            SessionService sessions,
            AuthAttemptService attempts,
            Clock clock,
            @Value("${app.auth.agent-pairing.lifetime}") Duration lifetime,
            @Value("${app.auth.agent-pairing.poll-interval}") Duration pollInterval
    ) {
        this.pairings = pairings;
        this.sessions = sessions;
        this.attempts = attempts;
        this.clock = clock;
        this.lifetime = lifetime;
        this.pollInterval = pollInterval;
    }

    @Transactional
    public StartedPairing start(String label, String remoteAddress) {
        if (!attempts.consumeAgentPairingCreation(remoteAddress)) {
            throw new TooManyAttemptsException();
        }
        StringBuilder code = new StringBuilder();
        for (int i = 0; i < CODE_LENGTH; i++) {
            code.append(CODE_ALPHABET.charAt(random.nextInt(CODE_ALPHABET.length())));
        }
        byte[] secretBytes = new byte[32];
        random.nextBytes(secretBytes);
        String deviceSecret = Base64.getUrlEncoder().withoutPadding().encodeToString(secretBytes);
        pairings.save(AgentPairing.start(
                Sha256.hex(code.toString()), Sha256.hex(deviceSecret), label.strip(), clock.instant(), lifetime));
        String userCode = code.substring(0, 4) + "-" + code.substring(4);
        return new StartedPairing(userCode, deviceSecret, lifetime.toSeconds(), pollInterval.toSeconds());
    }

    @Transactional(noRollbackFor = AgentPairingException.class)
    public void approve(UUID userId, String userCode, String remoteAddress) {
        AgentPairing pairing = findPending(userId, userCode, remoteAddress, Reason.INVALID);
        pairing.approve(userId, clock.instant());
    }

    @Transactional(noRollbackFor = AgentPairingException.class)
    public void deny(UUID userId, String userCode, String remoteAddress) {
        AgentPairing pairing = findPending(userId, userCode, remoteAddress, Reason.NOT_FOUND);
        pairing.deny(clock.instant());
    }

    @Transactional(noRollbackFor = AgentPairingException.class)
    public PairingRequest inspect(UUID userId, String userCode, String remoteAddress) {
        AgentPairing pairing = findPending(userId, userCode, remoteAddress, Reason.NOT_FOUND);
        return new PairingRequest(pairing.label(), pairing.createdAt(), pairing.expiresAt());
    }

    @Transactional(noRollbackFor = AgentPairingException.class)
    public SessionService.AuthenticatedSession redeem(String deviceSecret) {
        Instant now = clock.instant();
        AgentPairing pairing = pairings.findLockedByDeviceSecretHash(Sha256.hex(deviceSecret))
                .filter(candidate -> !candidate.isConsumed())
                .orElseThrow(() -> new AgentPairingException(Reason.INVALID));
        if (pairing.isExpiredAt(now)) {
            throw new AgentPairingException(Reason.EXPIRED);
        }
        if (pairing.isDenied()) {
            throw new AgentPairingException(Reason.DENIED);
        }
        if (!pairing.registerPoll(now, pollInterval)) {
            throw new AgentPairingException(Reason.SLOW_DOWN);
        }
        if (!pairing.isApproved()) {
            throw new AgentPairingException(Reason.PENDING);
        }
        pairing.consume(now);
        return sessions.startMcp(pairing.approvedBy(), pairing.label());
    }

    private AgentPairing findPending(UUID userId, String userCode, String remoteAddress, Reason failure) {
        String subject = userId.toString();
        attempts.assertAgentPairingAllowed(subject, remoteAddress);
        Supplier<AgentPairingException> invalid = () -> {
            attempts.recordAgentPairingFailure(subject, remoteAddress);
            return new AgentPairingException(failure);
        };
        String normalized = userCode.replace("-", "").replace(" ", "").toUpperCase(Locale.ROOT);
        AgentPairing pairing = pairings.findLockedByUserCodeHash(Sha256.hex(normalized))
                .filter(candidate -> candidate.isPendingAt(clock.instant()))
                .orElseThrow(invalid);
        attempts.clearAgentPairingFailures(subject, remoteAddress);
        return pairing;
    }

    public record StartedPairing(String userCode, String deviceSecret, long expiresIn, long interval) {
    }

    public record PairingRequest(String label, Instant requestedAt, Instant expiresAt) {
    }
}
