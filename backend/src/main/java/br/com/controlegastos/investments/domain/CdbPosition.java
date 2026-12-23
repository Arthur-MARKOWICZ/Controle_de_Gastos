package br.com.controlegastos.investments.domain;

import br.com.controlegastos.shared.money.Money;
import br.com.controlegastos.shared.money.MoneyJpaConverter;
import ch.obermuhlner.math.big.BigDecimalMath;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

/** Posição de CDB (prefixado ou % do CDI) do titular; o estimado é recalculado na leitura (ADR-0034, ADR-0039). */
@Entity
@Table(name = "cdb_position")
public class CdbPosition {

    private static final BigDecimal DAYS_IN_YEAR = BigDecimal.valueOf(365);

    @Id
    private UUID id;

    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 3)
    private FixedIncomeProduct product = FixedIncomeProduct.CDB;

    @Convert(converter = MoneyJpaConverter.class)
    @Column(nullable = false, precision = Money.PRECISION, scale = Money.SCALE)
    private Money principal;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 8)
    private Indexer indexer;

    @Column(name = "annual_rate", precision = 7, scale = 4)
    private BigDecimal annualRate;

    @Column(name = "cdi_percent", precision = 5, scale = 2)
    private BigDecimal cdiPercent;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "maturity_date", nullable = false)
    private LocalDate maturityDate;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected CdbPosition() {
    }

    /**
     * @param today data atual em America/Sao_Paulo; o início não pode ser posterior a ela
     */
    public static CdbPosition register(UUID ownerId, Money principal, AnnualRate annualRate,
                                       LocalDate startDate, LocalDate maturityDate,
                                       LocalDate today, Instant now) {
        Objects.requireNonNull(annualRate, "A taxa anual é obrigatória");
        CdbPosition position = create(ownerId, principal, startDate, maturityDate, today, now);
        position.indexer = Indexer.PREFIXED;
        position.annualRate = annualRate.value();
        return position;
    }

    /** CDB pós-fixado: o início não pode ser anterior ao primeiro período do CDI conhecido. */
    public static CdbPosition registerCdi(UUID ownerId, Money principal, CdiPercent cdiPercent,
                                          LocalDate startDate, LocalDate maturityDate, CdiRates rates,
                                          LocalDate today, Instant now) {
        Objects.requireNonNull(cdiPercent, "O percentual do CDI é obrigatório");
        if (startDate != null && startDate.isBefore(rates.firstStart())) {
            throw new CdiStartBeforeSeriesException(rates.firstStart());
        }
        CdbPosition position = create(ownerId, principal, startDate, maturityDate, today, now);
        position.indexer = Indexer.CDI;
        position.cdiPercent = cdiPercent.value();
        return position;
    }

    private static CdbPosition create(UUID ownerId, Money principal, LocalDate startDate,
                                      LocalDate maturityDate, LocalDate today, Instant now) {
        Objects.requireNonNull(ownerId, "O titular é obrigatório");
        if (principal == null || principal.compareTo(Money.zero()) <= 0) {
            throw new IllegalArgumentException("O principal deve ser maior que zero");
        }
        if (startDate == null || startDate.isAfter(today)) {
            throw new IllegalArgumentException("A data de início não pode ser futura");
        }
        if (maturityDate == null || !maturityDate.isAfter(startDate)) {
            throw new IllegalArgumentException("A data de vencimento deve ser posterior ao início");
        }
        CdbPosition position = new CdbPosition();
        position.id = UUID.randomUUID();
        position.ownerId = ownerId;
        position.principal = principal;
        position.startDate = startDate;
        position.maturityDate = maturityDate;
        position.createdAt = Objects.requireNonNull(now);
        return position;
    }

    /** Marca a posição como LCI ou LCA; o cálculo bruto não muda. */
    public CdbPosition as(FixedIncomeProduct chosen) {
        this.product = Objects.requireNonNull(chosen, "O produto é obrigatório");
        return this;
    }

    public FixedIncomeProduct product() {
        return product;
    }

    /** Estimado na data de referência, pela regra do indexador da posição. */
    public Money estimatedValue(LocalDate today, CdiRates rates) {
        return indexer == Indexer.CDI ? estimatedCdi(today, rates) : estimatedValue(today);
    }

    /**
     * CDI: principal × Π (1 + %CDI/100 × CDI do dia/100) por dia útil de início até
     * {@code min(today, maturityDate)} exclusive. Arredonda só o resultado (HALF_EVEN).
     */
    private Money estimatedCdi(LocalDate today, CdiRates rates) {
        LocalDate accrualEnd = today.isBefore(maturityDate) ? today : maturityDate;
        BigDecimal factor = rates.growthFactor(startDate, accrualEnd, cdiPercent);
        BigDecimal estimated = principal.amount().multiply(factor, MathContext.DECIMAL128)
                .setScale(Money.SCALE, RoundingMode.HALF_EVEN);
        return Money.brl(estimated);
    }

    /**
     * Estimativa bruta (sem IR/IOF): principal × (1 + taxa) ^ (dias / 365),
     * com dias até {@code min(today, maturityDate)}. Arredonda só o resultado (HALF_EVEN).
     */
    public Money estimatedValue(LocalDate today) {
        Objects.requireNonNull(today, "A data de referência é obrigatória");
        if (indexer != Indexer.PREFIXED) {
            throw new IllegalStateException("O estimado de um CDB CDI exige a série do CDI");
        }
        LocalDate accrualEnd = today.isBefore(maturityDate) ? today : maturityDate;
        long days = ChronoUnit.DAYS.between(startDate, accrualEnd);
        if (days <= 0) {
            return principal;
        }
        BigDecimal exponent = BigDecimal.valueOf(days).divide(DAYS_IN_YEAR, MathContext.DECIMAL128);
        BigDecimal factor = BigDecimalMath.pow(
                BigDecimal.ONE.add(annualRate), exponent, MathContext.DECIMAL128);
        BigDecimal estimated = principal.amount().multiply(factor, MathContext.DECIMAL128)
                .setScale(Money.SCALE, RoundingMode.HALF_EVEN);
        return Money.brl(estimated);
    }

    public UUID id() {
        return id;
    }

    public UUID ownerId() {
        return ownerId;
    }

    public Money principal() {
        return principal;
    }

    public Indexer indexer() {
        return indexer;
    }

    /** Decimal com quatro casas; nulo no CDI. */
    public BigDecimal annualRate() {
        return annualRate;
    }

    /** Percentual com duas casas; nulo no prefixado. */
    public BigDecimal cdiPercent() {
        return cdiPercent;
    }

    public LocalDate startDate() {
        return startDate;
    }

    public LocalDate maturityDate() {
        return maturityDate;
    }

    public Instant createdAt() {
        return createdAt;
    }
}
