package br.com.controlegastos.identity.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Prova curta de reautenticação OAuth para exclusão de conta.
 *
 * <p>Só o hash é persistido. O consumo exige o mesmo titular e a mesma sessão.
 */
@Entity
@Table(name = "oauth_reauth_proof")
public class OAuthReauthProof {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "session_id", nullable = false)
    private UUID sessionId;

    @Column(name = "token_hash", nullable = false, unique = true, length = 64)
    private String tokenHash;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "consumed_at")
    private Instant consumedAt;

    protected OAuthReauthProof() {
    }

    private OAuthReauthProof(UUID userId, UUID sessionId, String tokenHash, Instant now, Duration lifetime) {
        this.id = UUID.randomUUID();
        this.userId = Objects.requireNonNull(userId);
        this.sessionId = Objects.requireNonNull(sessionId);
        this.tokenHash = Objects.requireNonNull(tokenHash);
        this.createdAt = Objects.requireNonNull(now);
        this.expiresAt = now.plus(Objects.requireNonNull(lifetime));
    }

    public static OAuthReauthProof issue(UUID userId, UUID sessionId, String tokenHash, Instant now, Duration lifetime) {
        return new OAuthReauthProof(userId, sessionId, tokenHash, now, lifetime);
    }

    public boolean canBeConsumedAt(Instant now) {
        return consumedAt == null && now.isBefore(expiresAt);
    }

    public boolean belongsTo(UUID userId, UUID sessionId) {
        return this.userId.equals(userId) && this.sessionId.equals(sessionId);
    }

    public void consume(Instant now) {
        if (!canBeConsumedAt(now)) {
            throw new IllegalStateException("Prova de reautenticação indisponível");
        }
        consumedAt = now;
    }

    public UUID userId() {
        return userId;
    }

    public UUID sessionId() {
        return sessionId;
    }
}
