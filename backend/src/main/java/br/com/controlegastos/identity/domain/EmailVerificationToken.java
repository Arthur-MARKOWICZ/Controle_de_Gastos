package br.com.controlegastos.identity.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "email_verification_token")
public class EmailVerificationToken {
    @Id private UUID id;
    @Column(name = "user_id", nullable = false) private UUID userId;
    @Column(name = "token_hash", nullable = false, unique = true, length = 64) private String tokenHash;
    @Column(name = "created_at", nullable = false) private Instant createdAt;
    @Column(name = "expires_at", nullable = false) private Instant expiresAt;
    @Column(name = "consumed_at") private Instant consumedAt;
    @Column(name = "invalidated_at") private Instant invalidatedAt;

    protected EmailVerificationToken() { }

    private EmailVerificationToken(UUID userId, String tokenHash, Instant now, Duration lifetime) {
        this.id = UUID.randomUUID();
        this.userId = Objects.requireNonNull(userId);
        this.tokenHash = Objects.requireNonNull(tokenHash);
        this.createdAt = Objects.requireNonNull(now);
        this.expiresAt = now.plus(Objects.requireNonNull(lifetime));
    }

    public static EmailVerificationToken issue(UUID userId, String tokenHash, Instant now, Duration lifetime) {
        return new EmailVerificationToken(userId, tokenHash, now, lifetime);
    }

    public boolean canBeConsumedAt(Instant now) {
        return consumedAt == null && invalidatedAt == null && now.isBefore(expiresAt);
    }

    public void consume(Instant now) {
        if (!canBeConsumedAt(now)) throw new IllegalStateException("Token de verificação indisponível");
        consumedAt = now;
    }

    public UUID userId() { return userId; }
    public String tokenHash() { return tokenHash; }
}
