package br.com.controlegastos.identity.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Módulos opcionais visíveis no menu web; só o dono lê e grava. */
@Entity
@Table(name = "optional_module_preference")
public class OptionalModulePreference {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "carteira", nullable = false)
    private boolean carteira;

    @Column(name = "business", nullable = false)
    private boolean business;

    @Column(name = "agents", nullable = false)
    private boolean agents;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected OptionalModulePreference() {
    }

    private OptionalModulePreference(UUID userId) {
        this.userId = Objects.requireNonNull(userId);
    }

    public static OptionalModulePreference defaults(UUID userId, Instant now) {
        OptionalModulePreference preference = new OptionalModulePreference(userId);
        preference.replace(false, false, false, now);
        return preference;
    }

    public void replace(boolean carteira, boolean business, boolean agents, Instant now) {
        Instant stamped = Objects.requireNonNull(now);
        this.carteira = carteira;
        this.business = business;
        this.agents = agents;
        this.updatedAt = stamped;
    }

    public boolean carteira() {
        return carteira;
    }

    public boolean business() {
        return business;
    }

    public boolean agents() {
        return agents;
    }

    public Instant updatedAt() {
        return updatedAt;
    }
}
