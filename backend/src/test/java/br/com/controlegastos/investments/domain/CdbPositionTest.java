package br.com.controlegastos.investments.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.controlegastos.shared.money.Money;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CdbPositionTest {

    private static final UUID OWNER = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.parse("2026-11-26");
    private static final Instant NOW = Instant.parse("2026-11-26T15:00:00Z");

    @Test
    void estimatedValueAfterFullYearOfAccrual() {
        CdbPosition position = register("10000.00", "0.1250", "2025-11-26", "2027-11-26");

        assertThat(position.estimatedValue(TODAY)).isEqualTo(Money.brl("11250.00"));
        assertThat(position.principal()).isEqualTo(Money.brl("10000.00"));
        assertThat(position.annualRate()).isEqualByComparingTo(new java.math.BigDecimal("0.1250"));
        assertThat(position.startDate()).isEqualTo(LocalDate.parse("2025-11-26"));
        assertThat(position.maturityDate()).isEqualTo(LocalDate.parse("2027-11-26"));
        assertThat(position.ownerId()).isEqualTo(OWNER);
        assertThat(position.id()).isNotNull();
        assertThat(position.createdAt()).isEqualTo(NOW);
    }

    @Test
    void estimateOnStartDateEqualsPrincipal() {
        CdbPosition position = register("10000.00", "0.1250", "2026-11-26", "2027-11-26");

        assertThat(position.estimatedValue(TODAY)).isEqualTo(Money.brl("10000.00"));
    }

    @Test
    void estimateFreezesAtMaturityAndIgnoresLaterToday() {
        CdbPosition position = register("10000.00", "0.1000", "2025-01-15", "2027-01-15");
        Money atMaturity = position.estimatedValue(LocalDate.parse("2027-01-15"));

        assertThat(position.estimatedValue(LocalDate.parse("2028-01-15"))).isEqualTo(atMaturity);
        assertThat(atMaturity).isEqualTo(Money.brl("12100.00"));
    }

    @Test
    void rejectsNonPositivePrincipal() {
        assertThatThrownBy(() -> register("0.00", "0.1250", "2025-11-26", "2027-11-26"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> register("-1.00", "0.1250", "2025-11-26", "2027-11-26"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsFutureStartDateButAcceptsToday() {
        assertThatThrownBy(() -> register("10000.00", "0.1250", "2026-11-27", "2027-11-26"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(register("10000.00", "0.1250", "2026-11-26", "2027-11-26").startDate()).isEqualTo(TODAY);
    }

    @Test
    void rejectsMaturityOnOrBeforeStart() {
        assertThatThrownBy(() -> register("10000.00", "0.1250", "2025-01-01", "2025-01-01"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> register("10000.00", "0.1250", "2025-01-01", "2024-12-31"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // --- CDB indexado ao CDI (ADR-0039) ---

    private static final CdiRates CDI = RealCdiRates.all();

    @Test
    void registersPrefixedWithoutCdiPercent() {
        CdbPosition position = register("10000.00", "0.1250", "2025-11-26", "2027-11-26");

        assertThat(position.indexer()).isEqualTo(Indexer.PREFIXED);
        assertThat(position.cdiPercent()).isNull();
    }

    @Test
    void registersCdiWithoutAnnualRate() {
        CdbPosition position = registerCdi("110.00", "2026-09-17", "2027-09-17");

        assertThat(position.indexer()).isEqualTo(Indexer.CDI);
        assertThat(position.annualRate()).isNull();
        assertThat(position.cdiPercent()).isEqualByComparingTo("110.00");
    }

    @Test
    void cdiSinglePeriodAt100Percent() {
        // 47 dias úteis de 2026-09-17 a 2026-11-25
        assertThat(registerCdi("100.00", "2026-09-17", "2027-09-17").estimatedValue(TODAY, CDI))
                .isEqualTo(Money.brl("10241.51"));
    }

    @Test
    void cdiPercentScalesTheDailyRate() {
        assertThat(registerCdi("110.00", "2026-09-17", "2027-09-17").estimatedValue(TODAY, CDI))
                .isEqualTo(Money.brl("10265.98"));
    }

    @Test
    void cdiEstimateCrossesCdiChanges() {
        // 123 dias úteis, mudanças em 2026-06-18, 2026-08-06 e 2026-09-17
        assertThat(registerCdi("100.00", "2026-06-01", "2027-06-01").estimatedValue(TODAY, CDI))
                .isEqualTo(Money.brl("10656.97"));
    }

    @Test
    void cdiChangeDayUsesTheNewRate() {
        // 2026-06-17 a 0,053400 e 2026-06-18 a 0,052531; o dia 19 não rende
        CdbPosition position = CdbPosition.registerCdi(OWNER, Money.brl("10000.00"), CdiPercent.of("100.00"),
                LocalDate.parse("2026-06-17"), LocalDate.parse("2027-06-17"), CDI,
                LocalDate.parse("2026-06-19"), NOW);

        assertThat(position.estimatedValue(LocalDate.parse("2026-06-19"), CDI)).isEqualTo(Money.brl("10010.60"));
    }

    @Test
    void cdiEstimateFreezesAtMaturity() {
        assertThat(registerCdi("100.00", "2026-06-01", "2026-09-17").estimatedValue(TODAY, CDI))
                .isEqualTo(Money.brl("10405.66"));
    }

    @Test
    void cdiEstimateOnStartDateEqualsPrincipal() {
        assertThat(registerCdi("100.00", "2026-11-26", "2027-11-26").estimatedValue(TODAY, CDI))
                .isEqualTo(Money.brl("10000.00"));
    }

    @Test
    void cdiCarriesTheLastPeriodForward() {
        CdiRates stale = RealCdiRates.of("2026-09-17", "0.050788");

        assertThat(registerCdi("100.00", "2026-09-17", "2027-09-17").estimatedValue(TODAY, stale))
                .isEqualTo(Money.brl("10241.51"));
    }

    @Test
    void prefixedIgnoresTheCdiSeries() {
        assertThat(register("10000.00", "0.1250", "2025-11-26", "2027-11-26").estimatedValue(TODAY, CDI))
                .isEqualTo(Money.brl("11250.00"));
    }

    @Test
    void cdiRejectsStartBeforeTheSeriesCitingTheMinimumDate() {
        assertThatThrownBy(() -> registerCdi("100.00", "2022-12-30", "2027-09-17"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("2023-01-01");
        assertThat(registerCdi("100.00", "2023-01-01", "2027-09-17").startDate())
                .isEqualTo(LocalDate.parse("2023-01-01"));
    }

    @Test
    void cdiKeepsTheCommonValidations() {
        assertThatThrownBy(() -> registerCdi("100.00", "2026-11-27", "2027-11-26"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> registerCdi("100.00", "2026-09-17", "2026-09-17"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static CdbPosition registerCdi(String percent, String start, String maturity) {
        return CdbPosition.registerCdi(OWNER, Money.brl("10000.00"), CdiPercent.of(percent),
                LocalDate.parse(start), LocalDate.parse(maturity), CDI, TODAY, NOW);
    }

    private static CdbPosition register(String principal, String rate, String start, String maturity) {
        return CdbPosition.register(OWNER, Money.brl(principal), AnnualRate.of(rate),
                LocalDate.parse(start), LocalDate.parse(maturity), TODAY, NOW);
    }
}
