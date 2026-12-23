package br.com.controlegastos.identity.application;

import br.com.controlegastos.identity.domain.AuthSession;
import br.com.controlegastos.identity.domain.SessionClientKind;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SessionService {

    private final SessionRepository sessions;
    private final RefreshTokenCodec refreshTokens;
    private final JwtEncoder jwtEncoder;
    private final String issuer;
    private final String audience;
    private final Duration accessTokenLifetime;
    private final Duration refreshIdleLifetime;
    private final Duration sessionAbsoluteLifetime;
    private final Duration mcpAccessTokenLifetime;
    private final Duration mcpRefreshIdleLifetime;
    private final Clock clock;

    public SessionService(
            SessionRepository sessions,
            RefreshTokenCodec refreshTokens,
            JwtEncoder jwtEncoder,
            Clock clock,
            @Value("${app.auth.issuer}") String issuer,
            @Value("${app.auth.audience}") String audience,
            @Value("${app.auth.access-token-lifetime}") Duration accessTokenLifetime,
            @Value("${app.auth.refresh-idle-lifetime}") Duration refreshIdleLifetime,
            @Value("${app.auth.session-absolute-lifetime}") Duration sessionAbsoluteLifetime,
            @Value("${app.auth.mcp.access-token-lifetime}") Duration mcpAccessTokenLifetime,
            @Value("${app.auth.mcp.refresh-idle-lifetime}") Duration mcpRefreshIdleLifetime
    ) {
        this.sessions = sessions;
        this.refreshTokens = refreshTokens;
        this.jwtEncoder = jwtEncoder;
        this.clock = clock;
        this.issuer = issuer;
        this.audience = audience;
        this.accessTokenLifetime = accessTokenLifetime;
        this.refreshIdleLifetime = refreshIdleLifetime;
        this.sessionAbsoluteLifetime = sessionAbsoluteLifetime;
        this.mcpAccessTokenLifetime = mcpAccessTokenLifetime;
        this.mcpRefreshIdleLifetime = mcpRefreshIdleLifetime;
    }

    @Transactional
    public AuthenticatedSession start(UUID userId) {
        return start(userId, SessionClientKind.WEB, null);
    }

    @Transactional
    public AuthenticatedSession startMcp(UUID userId, String label) {
        return start(userId, SessionClientKind.MCP, label);
    }

    private AuthenticatedSession start(UUID userId, SessionClientKind kind, String label) {
        Instant now = clock.instant();
        Duration idle = refreshIdleLifetime(kind);
        AuthSession session = AuthSession.start(
                userId,
                "pending",
                now,
                idle,
                sessionAbsoluteLifetime,
                kind,
                label
        );
        RefreshTokenCodec.IssuedRefreshToken refresh = refreshTokens.issue(session.id());
        session.rotate(refresh.hash(), now, idle);
        sessions.save(session);
        return authenticated(session, refresh.rawValue(), now);
    }

    @Transactional(noRollbackFor = InvalidRefreshTokenException.class)
    public AuthenticatedSession refresh(String rawRefreshToken) {
        RefreshTokenCodec.ParsedRefreshToken parsed = refreshTokens.parse(rawRefreshToken);
        AuthSession session = sessions.findLockedById(parsed.sessionId())
                .orElseThrow(InvalidRefreshTokenException::new);
        Instant now = clock.instant();
        if (!session.isActiveAt(now)) {
            session.revoke(now, "EXPIRED");
            throw new InvalidRefreshTokenException();
        }
        if (!session.matchesRefreshHash(parsed.hash())) {
            session.revoke(now, "REFRESH_REUSE");
            throw new InvalidRefreshTokenException();
        }
        RefreshTokenCodec.IssuedRefreshToken nextRefresh = refreshTokens.issue(session.id());
        session.rotate(nextRefresh.hash(), now, refreshIdleLifetime(session.clientKind()));
        return authenticated(session, nextRefresh.rawValue(), now);
    }

    @Transactional(readOnly = true)
    public List<AgentSession> listAgentSessions(UUID userId) {
        return sessions.findActiveByUserIdAndClientKind(userId, SessionClientKind.MCP, clock.instant()).stream()
                .map(session -> new AgentSession(
                        session.id(), session.clientLabel(), session.createdAt(), session.lastUsedAt(),
                        session.unconfirmedWrites()))
                .toList();
    }

    /** Revoga a sessão MCP ativa do titular; devolve false para inexistente, de terceiro ou de outro tipo. */
    @Transactional
    public boolean revokeAgentSession(UUID userId, UUID sessionId) {
        return activeAgentSession(userId, sessionId)
                .map(session -> {
                    session.revoke(clock.instant(), "AGENT_REVOKED");
                    return true;
                })
                .orElse(false);
    }

    /** Liga ou desliga a escrita sem confirmação; mesmas condições de {@link #revokeAgentSession}. */
    @Transactional
    public boolean setUnconfirmedWrites(UUID userId, UUID sessionId, boolean allowed) {
        return activeAgentSession(userId, sessionId)
                .map(session -> {
                    session.allowUnconfirmedWrites(allowed);
                    return true;
                })
                .orElse(false);
    }

    /** Só sessões MCP recebem a permissão, então as demais respondem sempre false. */
    @Transactional(readOnly = true)
    public boolean unconfirmedWrites(UUID sessionId) {
        return sessions.findById(sessionId).map(AuthSession::unconfirmedWrites).orElse(false);
    }

    private Optional<AuthSession> activeAgentSession(UUID userId, UUID sessionId) {
        Instant now = clock.instant();
        return sessions.findLockedById(sessionId)
                .filter(session -> session.userId().equals(userId)
                        && session.clientKind() == SessionClientKind.MCP
                        && session.isActiveAt(now));
    }

    @Transactional
    public void logout(UUID sessionId) {
        sessions.findLockedById(sessionId)
                .ifPresent(session -> session.revoke(clock.instant(), "LOGOUT"));
    }

    @Transactional
    public void revokeAllForPasswordReset(UUID userId) {
        sessions.revokeActiveByUserId(userId, clock.instant(), "PASSWORD_RESET");
    }

    @Transactional
    public void revokeAllForMfaChange(UUID userId) {
        sessions.revokeActiveByUserId(userId, clock.instant(), "MFA_CHANGE");
    }

    @Transactional
    public void revokeAllForAccountClosure(UUID userId) {
        sessions.revokeActiveByUserId(userId, clock.instant(), "ACCOUNT_CLOSED");
    }

    @Transactional(readOnly = true)
    public boolean isAgentSession(UUID sessionId) {
        return sessions.findById(sessionId).filter(session -> session.clientKind() == SessionClientKind.MCP).isPresent();
    }

    @Transactional(readOnly = true)
    public boolean isActive(UUID sessionId, UUID userId) {
        return sessions.findById(sessionId)
                .filter(session -> session.userId().equals(userId))
                .map(session -> session.isActiveAt(clock.instant()))
                .orElse(false);
    }

    private AuthenticatedSession authenticated(AuthSession session, String refreshToken, Instant now) {
        Duration accessLifetime = session.clientKind() == SessionClientKind.MCP
                ? mcpAccessTokenLifetime : accessTokenLifetime;
        return new AuthenticatedSession(
                issueAccessToken(session.userId(), session.id(), now, accessLifetime),
                accessLifetime.toSeconds(),
                refreshToken
        );
    }

    private Duration refreshIdleLifetime(SessionClientKind kind) {
        return kind == SessionClientKind.MCP ? mcpRefreshIdleLifetime : refreshIdleLifetime;
    }

    private String issueAccessToken(UUID userId, UUID sessionId, Instant issuedAt, Duration lifetime) {
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .audience(List.of(audience))
                .subject(userId.toString())
                .id(UUID.randomUUID().toString())
                .issuedAt(issuedAt)
                .notBefore(issuedAt)
                .expiresAt(issuedAt.plus(lifetime))
                .claim("sid", sessionId.toString())
                .build();
        return jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    public record AgentSession(
            UUID id, String label, Instant createdAt, Instant lastUsedAt, boolean unconfirmedWrites) {
    }

    public record AuthenticatedSession(String accessToken, long expiresIn, String refreshToken) {
    }
}
