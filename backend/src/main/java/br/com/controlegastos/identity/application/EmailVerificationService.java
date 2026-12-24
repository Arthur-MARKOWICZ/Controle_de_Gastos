package br.com.controlegastos.identity.application;

import br.com.controlegastos.identity.domain.EmailVerificationToken;
import br.com.controlegastos.identity.domain.UserAccount;
import br.com.controlegastos.identity.domain.UserStatus;
import br.com.controlegastos.identity.infrastructure.EmailVerificationTokenRepository;
import br.com.controlegastos.identity.infrastructure.UserAccountRepository;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Posse do e-mail (ADR-0053): link de uso único, confirmado com a sessão da própria conta. */
@Service
public class EmailVerificationService {
    private static final Logger LOG = LoggerFactory.getLogger(EmailVerificationService.class);
    private static final Duration TOKEN_LIFETIME = Duration.ofHours(24);
    private static final Duration TOKEN_RETENTION = Duration.ofHours(24);

    private final UserAccountRepository users;
    private final EmailVerificationTokenRepository tokens;
    private final AuthAttemptService attempts;
    private final AuthenticationService authentication;
    private final PasswordResetMailSender mailSender;
    private final TaskExecutor executor;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();
    private final String publicUrl;

    public EmailVerificationService(UserAccountRepository users, EmailVerificationTokenRepository tokens,
                                    AuthAttemptService attempts, AuthenticationService authentication,
                                    PasswordResetMailSender mailSender, Clock clock,
                                    @Qualifier("applicationTaskExecutor") TaskExecutor executor,
                                    @Value("${app.auth.password-reset.public-url:}") String publicUrl) {
        this.users = users;
        this.tokens = tokens;
        this.attempts = attempts;
        this.authentication = authentication;
        this.mailSender = mailSender;
        this.executor = executor;
        this.clock = clock;
        this.publicUrl = publicUrl;
    }

    @Transactional
    public void register(String rawEmail, String password, String remoteAddress) {
        authentication.register(rawEmail, password, remoteAddress).ifPresent(this::sendLink);
    }

    @Transactional
    public void resend(UUID userId, String remoteAddress) {
        if (!attempts.consumeEmailVerificationAttempt(userId, remoteAddress)) return;
        users.findById(userId)
                .filter(user -> user.status() == UserStatus.ACTIVE && user.emailVerifiedAt() == null)
                .ifPresent(this::sendLink);
    }

    @Transactional
    public void confirm(UUID userId, String rawToken) {
        Instant now = clock.instant();
        EmailVerificationToken token = tokens.findLockedByTokenHash(Sha256.hex(rawToken))
                .filter(candidate -> candidate.userId().equals(userId) && candidate.canBeConsumedAt(now))
                .orElseThrow(InvalidEmailVerificationTokenException::new);
        UserAccount user = users.findById(userId).filter(candidate -> candidate.status() == UserStatus.ACTIVE)
                .orElseThrow(InvalidEmailVerificationTokenException::new);
        user.verifyEmail(now);
        token.consume(now);
    }

    private void sendLink(UserAccount user) {
        Instant now = clock.instant();
        tokens.invalidateActiveForUserId(user.id(), now);
        tokens.deleteEndedBefore(now.minus(TOKEN_RETENTION));
        byte[] value = new byte[32];
        random.nextBytes(value);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(value);
        tokens.save(EmailVerificationToken.issue(user.id(), Sha256.hex(rawToken), now, TOKEN_LIFETIME));
        String recipient = user.emailNormalized();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            // Fora da thread da requisição: o tempo do SMTP revelaria no cadastro se o e-mail já existia.
            @Override public void afterCommit() { executor.execute(() -> safelySend(recipient, rawToken)); }
        });
    }

    private void safelySend(String recipient, String rawToken) {
        try {
            if (!publicUrl.startsWith("https://")) {
                throw new IllegalStateException("AUTH_PUBLIC_APP_URL deve iniciar com https://");
            }
            mailSender.sendEmailVerification(recipient,
                    publicUrl.replaceAll("/+$", "") + "/verificar-email#token=" + rawToken);
        } catch (RuntimeException exception) {
            LOG.error("Falha ao enviar e-mail de confirmação");
        }
    }
}
