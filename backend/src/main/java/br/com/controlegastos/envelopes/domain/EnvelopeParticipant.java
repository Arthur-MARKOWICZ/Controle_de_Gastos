package br.com.controlegastos.envelopes.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Convert;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import br.com.controlegastos.shared.money.Money;
import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "envelope_participant")
@IdClass(EnvelopeParticipant.EnvelopeParticipantId.class)
public class EnvelopeParticipant {

    @Id
    @Column(name = "envelope_id", nullable = false)
    private UUID envelopeId;

    @Id
    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "added_at", nullable = false)
    private Instant addedAt;

    @Column(name = "added_by", nullable = false)
    private UUID addedBy;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private ParticipantProfile profile = ParticipantProfile.MEMBER;

    @Convert(converter = br.com.controlegastos.shared.money.MoneyJpaConverter.class)
    @Column(name = "approval_limit", precision = Money.PRECISION, scale = Money.SCALE)
    private Money approvalLimit;

    @Convert(converter = br.com.controlegastos.shared.money.MoneyJpaConverter.class)
    @Column(name = "monthly_allowance", precision = Money.PRECISION, scale = Money.SCALE)
    private Money monthlyAllowance;

    @Column(name = "income_use_consent_at")
    private Instant incomeUseConsentAt;

    @Column(name = "income_display_consent_at")
    private Instant incomeDisplayConsentAt;

    protected EnvelopeParticipant() {
    }

    public EnvelopeParticipant(UUID envelopeId, UUID userId, Instant addedAt, UUID addedBy) {
        this.envelopeId = Objects.requireNonNull(envelopeId);
        this.userId = Objects.requireNonNull(userId);
        this.addedAt = Objects.requireNonNull(addedAt);
        this.addedBy = Objects.requireNonNull(addedBy);
    }

    public UUID envelopeId() {
        return envelopeId;
    }

    public UUID userId() {
        return userId;
    }

    public Instant addedAt() {
        return addedAt;
    }

    public UUID addedBy() {
        return addedBy;
    }

    public ParticipantProfile profile() {
        return profile;
    }

    public Money approvalLimit() {
        return approvalLimit;
    }

    public Money monthlyAllowance() {
        return monthlyAllowance;
    }

    public Instant incomeUseConsentAt() {
        return incomeUseConsentAt;
    }

    public Instant incomeDisplayConsentAt() {
        return incomeDisplayConsentAt;
    }

    public boolean isDependent() {
        return profile == ParticipantProfile.DEPENDENT;
    }

    public void changeProfile(ParticipantProfile newProfile, Money limit, Money allowance) {
        this.profile = Objects.requireNonNull(newProfile, "O perfil é obrigatório");
        this.approvalLimit = requirePositiveOrNull(limit);
        this.monthlyAllowance = requirePositiveOrNull(allowance);
    }

    /** Exibir a renda exige consentir o uso; revogar vale na hora (campo volta a nulo). */
    public void changeIncomeConsent(boolean useInSplit, boolean showAmount, Instant now) {
        if (showAmount && !useInSplit) {
            throw new IllegalArgumentException("Exibir a renda exige consentir o uso na divisão");
        }
        this.incomeUseConsentAt = useInSplit ? Objects.requireNonNullElse(incomeUseConsentAt, now) : null;
        this.incomeDisplayConsentAt = showAmount ? Objects.requireNonNullElse(incomeDisplayConsentAt, now) : null;
    }

    private static Money requirePositiveOrNull(Money value) {
        if (value != null && (value.isNegative() || value.equals(Money.zero()))) {
            throw new IllegalArgumentException("O valor deve ser positivo");
        }
        return value;
    }

    public static class EnvelopeParticipantId implements Serializable {
        private UUID envelopeId;
        private UUID userId;

        public EnvelopeParticipantId() {
        }

        public EnvelopeParticipantId(UUID envelopeId, UUID userId) {
            this.envelopeId = envelopeId;
            this.userId = userId;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof EnvelopeParticipantId that)) return false;
            return Objects.equals(envelopeId, that.envelopeId) && Objects.equals(userId, that.userId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(envelopeId, userId);
        }
    }
}
