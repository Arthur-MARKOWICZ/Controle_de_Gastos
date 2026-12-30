package br.com.controlegastos.envelopes.domain;

import br.com.controlegastos.shared.money.Money;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.YearMonth;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "envelope")
public class Envelope {

    public static final String UNCATEGORIZED_NAME = "Sem categoria";

    @Id
    private UUID id;

    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;

    @Column(nullable = false, length = 80)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private EnvelopePurpose purpose;

    @Convert(converter = br.com.controlegastos.shared.money.MoneyJpaConverter.class)
    @Column(name = "base_amount", nullable = false, precision = Money.PRECISION, scale = Money.SCALE)
    private Money baseAmount;

    @Convert(converter = br.com.controlegastos.shared.money.MoneyJpaConverter.class)
    @Column(name = "target_amount", precision = Money.PRECISION, scale = Money.SCALE)
    private Money targetAmount;

    @Column(name = "target_month")
    private LocalDate targetMonth;

    @Column(name = "target_reached_at")
    private Instant targetReachedAt;

    @Convert(converter = br.com.controlegastos.shared.money.MoneyJpaConverter.class)
    @Column(name = "annual_amount", precision = Money.PRECISION, scale = Money.SCALE)
    private Money annualAmount;

    @Column(name = "annual_due_month")
    private Integer annualDueMonth;

    @Column(name = "annual_due_day")
    private Integer annualDueDay;

    @Enumerated(EnumType.STRING)
    @Column(name = "annual_funding_mode", length = 12)
    private AnnualExpenseFundingMode annualFundingMode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 3)
    private EnvelopeCurrency currency = EnvelopeCurrency.BRL;

    @Convert(converter = br.com.controlegastos.shared.money.MoneyJpaConverter.class)
    @Column(name = "planned_amount", precision = Money.PRECISION, scale = Money.SCALE)
    private Money plannedAmount;

    @Column(name = "start_date")
    private LocalDate startDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "archived_at")
    private Instant archivedAt;

    @Column(name = "goal_reset_month")
    private LocalDate goalResetMonth;

    @Column(name = "wealth_allocation", nullable = false)
    private boolean wealthAllocation;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private EnvelopeContext context = EnvelopeContext.PERSONAL;

    @Enumerated(EnumType.STRING)
    @Column(name = "system_kind", length = 20)
    private SystemKind systemKind;

    @Enumerated(EnumType.STRING)
    @Column(name = "split_mode", nullable = false, length = 24)
    private SplitMode splitMode = SplitMode.EQUAL;

    @Convert(converter = br.com.controlegastos.shared.money.MoneyJpaConverter.class)
    @Column(name = "approval_threshold", precision = Money.PRECISION, scale = Money.SCALE)
    private Money approvalThreshold;

    @Column(name = "owner_income_use_consent_at")
    private Instant ownerIncomeUseConsentAt;

    @Column(name = "owner_income_display_consent_at")
    private Instant ownerIncomeDisplayConsentAt;

    @Version
    @Column(nullable = false)
    private long version;

    protected Envelope() {
    }

    private Envelope(UUID id, UUID ownerId, String name, EnvelopePurpose purpose, Money baseAmount, Money targetAmount, Instant createdAt) {
        this.id = Objects.requireNonNull(id);
        this.ownerId = Objects.requireNonNull(ownerId);
        this.name = requireValidName(name);
        applyFinancialConfiguration(purpose, baseAmount, targetAmount);
        this.wealthAllocation = false;
        this.createdAt = Objects.requireNonNull(createdAt);
    }

    public static Envelope create(UUID ownerId, String name, EnvelopePurpose purpose, Money baseAmount, Instant now) {
        return create(ownerId, name, purpose, baseAmount, null, now);
    }

    public static Envelope create(UUID ownerId, String name, EnvelopePurpose purpose, Money baseAmount, Money targetAmount, Instant now) {
        return new Envelope(UUID.randomUUID(), ownerId, name, purpose, baseAmount, targetAmount, now);
    }

    public static Envelope createAnnualExpense(UUID ownerId, String name, Money annualAmount, MonthDay dueDate,
                                               AnnualExpenseFundingMode fundingMode, Instant now) {
        Envelope envelope = new Envelope(UUID.randomUUID(), ownerId, name, EnvelopePurpose.LIMIT, Money.zero(), null, now);
        envelope.purpose = EnvelopePurpose.ANNUAL_EXPENSE;
        envelope.changeAnnualExpense(annualAmount, dueDate, fundingMode);
        return envelope;
    }

    /** Só o nome e a moeda são obrigatórios; a base fica zero porque a viagem não reserva renda (ADR-0056). */
    public static Envelope createTravel(UUID ownerId, String name, EnvelopeCurrency currency, Money plannedAmount,
                                        LocalDate startDate, LocalDate endDate, Instant now) {
        Envelope envelope = new Envelope(UUID.randomUUID(), ownerId, name, EnvelopePurpose.LIMIT, Money.zero(), null, now);
        envelope.purpose = EnvelopePurpose.TRAVEL;
        envelope.changeTravel(currency, plannedAmount, startDate, endDate);
        return envelope;
    }

    public static Envelope createUncategorized(UUID ownerId, Instant now) {
        Envelope envelope = new Envelope(UUID.randomUUID(), ownerId, UNCATEGORIZED_NAME, EnvelopePurpose.LIMIT, Money.zero(), null, now);
        envelope.systemKind = SystemKind.UNCATEGORIZED;
        return envelope;
    }

    public EnvelopeContext context() {
        return context;
    }

    /** "Sem categoria" é sempre pessoal. */
    public void changeContext(EnvelopeContext newContext) {
        requireNotSystem();
        this.context = Objects.requireNonNull(newContext);
    }

    public boolean isSystem() {
        return systemKind != null;
    }

    private void requireNotSystem() {
        if (isSystem()) throw new SystemEnvelopeException("A verba \"Sem categoria\" não pode ser alterada");
    }

    public UUID id() {
        return id;
    }

    public UUID ownerId() {
        return ownerId;
    }

    public String name() {
        return name;
    }

    public EnvelopePurpose purpose() {
        return purpose;
    }

    public Money baseAmount() {
        return baseAmount;
    }

    public Money targetAmount() {
        return targetAmount;
    }

    /** Prazo da meta de acumulação; nulo sem prazo. */
    public YearMonth targetMonth() {
        return targetMonth == null ? null : YearMonth.from(targetMonth);
    }

    /** Define ({@code month}) ou remove (nulo) o prazo; prazo novo ou alterado não pode estar no passado. */
    public void changeTargetMonth(YearMonth month, YearMonth currentMonth) {
        if (!isSavingsTarget()) throw new IllegalArgumentException("Somente meta de acumulação pode ter prazo");
        if (month != null && !month.equals(targetMonth()) && month.isBefore(currentMonth)) {
            throw new IllegalArgumentException("O prazo deve ser o mês corrente ou posterior");
        }
        this.targetMonth = month == null ? null : month.atDay(1);
    }

    public Instant targetReachedAt() {
        return targetReachedAt;
    }

    public Money annualAmount() { return annualAmount; }

    public MonthDay annualDueDate() {
        return annualDueMonth == null || annualDueDay == null ? null : MonthDay.of(annualDueMonth, annualDueDay);
    }

    public AnnualExpenseFundingMode annualFundingMode() { return annualFundingMode; }

    public EnvelopeCurrency currency() {
        return currency;
    }

    /** Planejado da viagem; nulo sem planejado. */
    public Money plannedAmount() {
        return plannedAmount;
    }

    public LocalDate startDate() {
        return startDate;
    }

    public LocalDate endDate() {
        return endDate;
    }

    public boolean isTravel() {
        return purpose == EnvelopePurpose.TRAVEL;
    }

    /** Único critério para uma verba entrar em soma que atravessa verbas (ADR-0056). */
    public boolean countsInBrlTotals() {
        return currency == EnvelopeCurrency.BRL;
    }

    public void changeTravel(EnvelopeCurrency newCurrency, Money newPlannedAmount, LocalDate newStartDate,
                             LocalDate newEndDate) {
        if (!isTravel()) throw new IllegalArgumentException("Somente viagem pode ter moeda, planejado e datas");
        if (newPlannedAmount != null && newPlannedAmount.compareTo(Money.zero()) <= 0) {
            throw new IllegalArgumentException("O valor planejado deve ser positivo");
        }
        if (newStartDate != null && newEndDate != null && newEndDate.isBefore(newStartDate)) {
            throw new IllegalArgumentException("O fim da viagem não pode ser anterior ao início");
        }
        this.currency = Objects.requireNonNull(newCurrency, "A moeda é obrigatória");
        this.plannedAmount = newPlannedAmount;
        this.startDate = newStartDate;
        this.endDate = newEndDate;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant archivedAt() {
        return archivedAt;
    }

    /** Mês (GOAL) a partir do qual a contagem acumulada recomeça; nulo se nunca reiniciada. */
    public YearMonth goalResetMonth() {
        return goalResetMonth == null ? null : YearMonth.from(goalResetMonth);
    }

    public boolean wealthAllocation() {
        return wealthAllocation;
    }

    public long version() {
        return version;
    }

    public SplitMode splitMode() {
        return splitMode;
    }

    /** Limite de aprovação de gasto de participante; nulo = sem aprovação. */
    public Money approvalThreshold() {
        return approvalThreshold;
    }

    public Instant ownerIncomeUseConsentAt() {
        return ownerIncomeUseConsentAt;
    }

    public Instant ownerIncomeDisplayConsentAt() {
        return ownerIncomeDisplayConsentAt;
    }

    public void changeSharingRules(SplitMode mode, Money threshold) {
        Objects.requireNonNull(mode, "O modo de divisão é obrigatório");
        if (isTravel() && mode != SplitMode.EQUAL) {
            throw new IllegalArgumentException("Viagem só aceita divisão em partes iguais");
        }
        if (threshold != null && (threshold.isNegative() || threshold.equals(Money.zero()))) {
            throw new IllegalArgumentException("O limite de aprovação deve ser positivo");
        }
        this.splitMode = mode;
        this.approvalThreshold = threshold;
    }

    /** Consentimento de renda do proprietário (que não tem linha de participante); exibir exige usar. */
    public void changeOwnerIncomeConsent(boolean useInSplit, boolean showAmount, Instant now) {
        if (showAmount && !useInSplit) {
            throw new IllegalArgumentException("Exibir a renda exige consentir o uso na divisão");
        }
        this.ownerIncomeUseConsentAt = useInSplit ? Objects.requireNonNullElse(ownerIncomeUseConsentAt, now) : null;
        this.ownerIncomeDisplayConsentAt = showAmount ? Objects.requireNonNullElse(ownerIncomeDisplayConsentAt, now) : null;
    }

    public boolean isArchived() {
        return archivedAt != null;
    }

    public void markWealthAllocation(boolean wealthAllocation) {
        requireNotSystem();
        if (isTravel() && wealthAllocation) {
            throw new IllegalArgumentException("Viagem não pode ser alocação de patrimônio");
        }
        this.wealthAllocation = wealthAllocation;
    }

    public void rename(String newName) {
        requireNotSystem();
        this.name = requireValidName(newName);
    }

    public void changePurpose(EnvelopePurpose newPurpose) {
        requireNotSystem();
        applyFinancialConfiguration(newPurpose, baseAmount, targetAmount);
    }

    public void changeBaseAmount(Money newAmount) {
        requireNotSystem();
        applyFinancialConfiguration(purpose, newAmount, targetAmount);
    }

    public void changeTargetAmount(Money newAmount) {
        requireNotSystem();
        applyFinancialConfiguration(purpose, baseAmount, newAmount);
    }

    public void changeFinancialConfiguration(EnvelopePurpose newPurpose, Money newBaseAmount, Money newTargetAmount) {
        requireNotSystem();
        applyFinancialConfiguration(newPurpose, newBaseAmount, newTargetAmount);
    }

    public boolean isSavingsTarget() {
        return purpose == EnvelopePurpose.SAVINGS_TARGET;
    }

    public boolean isAnnualExpense() { return purpose == EnvelopePurpose.ANNUAL_EXPENSE; }

    /** Limite e compromisso reiniciam no valor-base a cada mês (ADR-0022). */
    public boolean resetsBalanceEachMonth() {
        return purpose == EnvelopePurpose.LIMIT || purpose == EnvelopePurpose.FIXED;
    }

    public AnnualExpensePlan annualExpensePlan() {
        if (!isAnnualExpense()) return null;
        return new AnnualExpensePlan(annualAmount, annualDueDate(), annualFundingMode);
    }

    public void changeAnnualExpense(Money newAnnualAmount, MonthDay newDueDate, AnnualExpenseFundingMode newFundingMode) {
        if (!isAnnualExpense()) throw new IllegalStateException("Somente gasto anual possui configuração anual");
        AnnualExpensePlan plan = new AnnualExpensePlan(newAnnualAmount, newDueDate, newFundingMode);
        this.annualAmount = plan.annualAmount();
        this.annualDueMonth = plan.dueDate().getMonthValue();
        this.annualDueDay = plan.dueDate().getDayOfMonth();
        this.annualFundingMode = plan.fundingMode();
    }

    public boolean recordTargetReached(Instant now) {
        if (!isSavingsTarget() || targetReachedAt != null) return false;
        targetReachedAt = Objects.requireNonNull(now, "O instante é obrigatório");
        return true;
    }

    /** Reinicia a contagem da meta em {@code month}; só descarta pendente positivo (saldo negativo não). */
    public void resetGoal(YearMonth month, Money pending, Money available) {
        requireNotSystem();
        if (purpose != EnvelopePurpose.GOAL) throw new IllegalArgumentException("Somente meta de aporte pode ser reiniciada");
        if (isArchived()) throw new IllegalStateException("A verba está arquivada");
        if (pending.compareTo(Money.zero()) <= 0 || available.compareTo(Money.zero()) <= 0
                || month.equals(goalResetMonth())) {
            throw new GoalResetNotAllowedException("Nada pendente a reiniciar");
        }
        this.goalResetMonth = month.atDay(1);
    }

    public void archive(Instant now) {
        requireNotSystem();
        if (isArchived()) return;
        this.archivedAt = Objects.requireNonNull(now, "O instante é obrigatório");
    }

    public boolean canBeSeenBy(UUID userId) {
        if (userId == null) return false;
        return ownerId.equals(userId);
        // participant check is done at service layer via repository
    }

    public boolean isOwnedBy(UUID userId) {
        return ownerId.equals(userId);
    }

    private static String requireValidName(String name) {
        if (name == null) throw new IllegalArgumentException("O nome da verba é obrigatório");
        String trimmed = name.trim();
        if (trimmed.isEmpty() || trimmed.length() > 80) {
            throw new IllegalArgumentException("O nome da verba deve ter entre 1 e 80 caracteres");
        }
        return trimmed;
    }

    private static Money requireNonNegative(Money amount) {
        Objects.requireNonNull(amount, "O valor-base é obrigatório");
        if (amount.isNegative()) throw new IllegalArgumentException("A verba-base não pode ser negativa");
        return amount;
    }

    private void applyFinancialConfiguration(EnvelopePurpose newPurpose, Money newBaseAmount, Money newTargetAmount) {
        EnvelopePurpose requiredPurpose = Objects.requireNonNull(newPurpose, "O propósito é obrigatório");
        Money requiredBaseAmount = requireNonNegative(newBaseAmount);
        if (isTravel() != (requiredPurpose == EnvelopePurpose.TRAVEL)) {
            throw new IllegalArgumentException("Viagem não muda de propósito, nem outra verba vira viagem");
        }
        if (isTravel() && !requiredBaseAmount.equals(Money.zero())) {
            throw new IllegalArgumentException("Viagem não tem valor-base mensal");
        }
        if (requiredPurpose == EnvelopePurpose.SAVINGS_TARGET) {
            if (!requiredBaseAmount.equals(Money.zero())) {
                throw new IllegalArgumentException("Meta de acumulação não pode ter valor-base mensal");
            }
            this.targetAmount = requirePositiveTarget(newTargetAmount);
        } else if (requiredPurpose == EnvelopePurpose.ANNUAL_EXPENSE) {
            throw new IllegalArgumentException("Crie o gasto anual com valor, vencimento e modo de provisão");
        } else {
            if (newTargetAmount != null) {
                throw new IllegalArgumentException("Somente meta de acumulação pode ter valor-alvo");
            }
            this.targetAmount = null;
            this.targetReachedAt = null;
            this.targetMonth = null;
        }
        if (requiredPurpose != EnvelopePurpose.GOAL) this.goalResetMonth = null;
        this.annualAmount = null;
        this.annualDueMonth = null;
        this.annualDueDay = null;
        this.annualFundingMode = null;
        this.purpose = requiredPurpose;
        this.baseAmount = requiredBaseAmount;
    }

    private static Money requirePositiveTarget(Money amount) {
        if (amount == null) throw new IllegalArgumentException("O valor-alvo é obrigatório");
        if (amount.isNegative() || amount.equals(Money.zero())) {
            throw new IllegalArgumentException("O valor-alvo deve ser positivo");
        }
        return amount;
    }
}
