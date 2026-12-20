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
 * Pareamento de um agente MCP com a conta (ADR-0040).
 *
 * <p>O código de usuário é conferido pelo humano na tela web; o segredo de
 * dispositivo fica só com o MCP e é o único que resgata a sessão. Os dois
 * existem apenas como hash.
 */
@Entity
@Table(name = "agent_pairing")
public class AgentPairing {

    @Id
    private UUID id;

    @Column(name = "user_code_hash", nullable = false, unique = true, length = 64)
    private String userCodeHash;

    @Column(name = "device_secret_hash", nullable = false, unique = true, length = 64)
    private String deviceSecretHash;

    @Column(nullable = false, length = 80)
    private String label;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "approved_at")
    private Instant approvedAt;

    @Column(name = "approved_by")
    private UUID approvedBy;

    @Column(name = "denied_at")
    private Instant deniedAt;

    @Column(name = "consumed_at")
    private Instant consumedAt;

    @Column(name = "last_polled_at")
    private Instant lastPolledAt;

    protected AgentPairing() {
    }

    private AgentPairing(String userCodeHash, String deviceSecretHash, String label, Instant now, Duration lifetime) {
        this.id = UUID.randomUUID();
        this.userCodeHash = Objects.requireNonNull(userCodeHash);
        this.deviceSecretHash = Objects.requireNonNull(deviceSecretHash);
        this.label = Objects.requireNonNull(label);
        this.createdAt = Objects.requireNonNull(now);
        this.expiresAt = now.plus(lifetime);
    }

    public static AgentPairing start(
            String userCodeHash, String deviceSecretHash, String label, Instant now, Duration lifetime) {
        return new AgentPairing(userCodeHash, deviceSecretHash, label, now, lifetime);
    }

    public boolean isExpiredAt(Instant now) {
        return !now.isBefore(expiresAt);
    }

    /** Aguardando decisão do titular: nem aprovado, nem negado, nem expirado. */
    public boolean isPendingAt(Instant now) {
        return approvedAt == null && deniedAt == null && !isExpiredAt(now);
    }

    public void approve(UUID userId, Instant now) {
        if (!isPendingAt(now)) {
            throw new IllegalStateException("Pareamento indisponível");
        }
        approvedAt = now;
        approvedBy = Objects.requireNonNull(userId);
    }

    public void deny(Instant now) {
        if (!isPendingAt(now)) {
            throw new IllegalStateException("Pareamento indisponível");
        }
        deniedAt = now;
    }

    public boolean isApproved() {
        return approvedAt != null;
    }

    public boolean isDenied() {
        return deniedAt != null;
    }

    public boolean isConsumed() {
        return consumedAt != null;
    }

    public void consume(Instant now) {
        if (!isApproved() || isConsumed() || isExpiredAt(now)) {
            throw new IllegalStateException("Pareamento indisponível");
        }
        consumedAt = now;
    }

    /** Registra o polling; false se veio antes do intervalo mínimo desde o anterior. */
    public boolean registerPoll(Instant now, Duration interval) {
        if (lastPolledAt != null && now.isBefore(lastPolledAt.plus(interval))) {
            return false;
        }
        lastPolledAt = now;
        return true;
    }

    public String label() {
        return label;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant expiresAt() {
        return expiresAt;
    }

    public UUID approvedBy() {
        return approvedBy;
    }
}
