package br.com.controlegastos.investments.domain;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.controlegastos.investments.domain.PortfolioReturns.Flow;
import br.com.controlegastos.investments.domain.PortfolioReturns.Kind;
import br.com.controlegastos.investments.domain.PortfolioReturns.MonthReturn;
import br.com.controlegastos.investments.domain.PortfolioReturns.Reason;
import br.com.controlegastos.shared.money.Money;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** investments/portfolio-returns: Dietz modificado mensal e encadeamento anual. */
class PortfolioReturnsTest {

    private static final YearMonth MARCH = YearMonth.of(2026, 3);
    private static final YearMonth APRIL = YearMonth.of(2026, 4);

    @Test
    @DisplayName("mês com compra e provento; classes somadas e renda fixa fora")
    void purchaseAndIncome() {
        PortfolioSnapshot previous = snapshot(MARCH, true, "1000.00", "0.00", "0.00");
        PortfolioSnapshot current = snapshot(APRIL, true, "900.00", "500.00", "200.00");

        MonthReturn result = PortfolioReturns.monthly(APRIL, previous, current, List.of(
                flow(Kind.PURCHASE, "500.00", "2026-04-15"), flow(Kind.INCOME, "20.00", "2026-04-30"),
                flow(Kind.PURCHASE, "999.00", "2026-03-15")));

        assertThat(result.returnPct().toPlainString()).isEqualTo("9.60");
        assertThat(result.reason()).isNull();
    }

    @Test
    @DisplayName("venda soma no ganho e reduz a base pelo peso do dia")
    void sale() {
        MonthReturn result = PortfolioReturns.monthly(APRIL, snapshot(MARCH, "1000.00"), snapshot(APRIL, "850.00"),
                List.of(flow(Kind.SALE, "200.00", "2026-04-10")));

        assertThat(result.returnPct().toPlainString()).isEqualTo("5.77");
    }

    @Test
    @DisplayName("venda total no mês ainda tem rendimento")
    void totalSale() {
        MonthReturn result = PortfolioReturns.monthly(APRIL, snapshot(MARCH, "1000.00"), snapshot(APRIL, "0.00"),
                List.of(flow(Kind.SALE, "1100.00", "2026-04-15")));

        assertThat(result.returnPct().toPlainString()).isEqualTo("22.22");
    }

    @Test
    @DisplayName("sem um dos snapshots não há retorno")
    void missingSnapshot() {
        assertOmitted(PortfolioReturns.monthly(APRIL, null, snapshot(APRIL, "1.00"), List.of()),
                Reason.MISSING_SNAPSHOT);
        assertOmitted(PortfolioReturns.monthly(APRIL, snapshot(MARCH, "1.00"), null, List.of()),
                Reason.MISSING_SNAPSHOT);
    }

    @Test
    @DisplayName("snapshot incompleto não gera retorno")
    void incompleteSnapshot() {
        PortfolioSnapshot incomplete = snapshot(MARCH, false, "1000.00", "0.00", "0.00");

        assertOmitted(PortfolioReturns.monthly(APRIL, incomplete, snapshot(APRIL, "1000.00"), List.of()),
                Reason.INCOMPLETE_SNAPSHOT);
    }

    @Test
    @DisplayName("denominador não positivo não gera retorno")
    void nonPositiveBase() {
        assertOmitted(PortfolioReturns.monthly(APRIL, snapshot(MARCH, "0.00"), snapshot(APRIL, "0.00"), List.of()),
                Reason.NON_POSITIVE_BASE);
    }

    @Test
    @DisplayName("compra ou venda registrada depois do mês com data até o fim dele omite o retorno")
    void retroactiveEntry() {
        for (Kind kind : new Kind[] {Kind.PURCHASE, Kind.SALE}) {
            Flow late = new Flow(kind, Money.brl("10.00"), LocalDate.parse("2026-03-10"),
                    Instant.parse("2026-05-02T12:00:00Z"));

            assertOmitted(PortfolioReturns.monthly(APRIL, snapshot(MARCH, "1000.00"), snapshot(APRIL, "1000.00"),
                    List.of(late)), Reason.RETROACTIVE_ENTRY);
        }
    }

    @Test
    @DisplayName("compra do mês gravada depois da última foto dele omite o retorno")
    void recordedAfterTheClosingPhoto() {
        Flow late = new Flow(Kind.PURCHASE, Money.brl("500.00"), LocalDate.parse("2026-04-30"),
                Instant.parse("2026-04-30T23:00:00Z"));

        assertOmitted(PortfolioReturns.monthly(APRIL, photo(MARCH, "2026-03-31T22:00:00Z"),
                photo(APRIL, "2026-04-30T22:00:00Z"), List.of(late)), Reason.RETROACTIVE_ENTRY);
    }

    @Test
    @DisplayName("lançamento do mês anterior gravado depois da foto dele distorce V0 e omite o retorno")
    void recordedAfterTheOpeningPhoto() {
        Flow late = new Flow(Kind.SALE, Money.brl("10.00"), LocalDate.parse("2026-03-31"),
                Instant.parse("2026-03-31T23:00:00Z"));

        assertOmitted(PortfolioReturns.monthly(APRIL, photo(MARCH, "2026-03-31T22:00:00Z"),
                photo(APRIL, "2026-04-30T22:00:00Z"), List.of(late)), Reason.RETROACTIVE_ENTRY);
    }

    @Test
    @DisplayName("o que foi gravado antes das fotos não omite o retorno")
    void recordedBeforeThePhotos() {
        MonthReturn result = PortfolioReturns.monthly(APRIL, photo(MARCH, "2026-03-31T22:00:00Z"),
                photo(APRIL, "2026-04-30T22:00:00Z"), List.of(flow(Kind.PURCHASE, "500.00", "2026-04-15")));

        assertThat(result.reason()).isNull();
    }

    @Test
    @DisplayName("foto anterior sem hora usa o fim do mês dela")
    void openingPhotoWithoutTime() {
        YearMonth may = YearMonth.of(2026, 5);
        List<Flow> late = List.of(new Flow(Kind.PURCHASE, Money.brl("500.00"), LocalDate.parse("2026-04-20"),
                Instant.parse("2026-05-10T12:00:00Z")));

        assertOmitted(PortfolioReturns.monthly(may, snapshot(APRIL, "1000.00"), photo(may, "2026-05-31T22:00:00Z"),
                late), Reason.RETROACTIVE_ENTRY);
        assertOmitted(PortfolioReturns.monthly(may, snapshot(APRIL, "1000.00"), snapshot(may, "1500.00"), late),
                Reason.RETROACTIVE_ENTRY);
        // gravada ainda em abril, em São Paulo: está no mês da foto
        assertThat(PortfolioReturns.monthly(may, snapshot(APRIL, "1000.00"), snapshot(may, "1000.00"),
                List.of(new Flow(Kind.PURCHASE, Money.brl("500.00"), LocalDate.parse("2026-04-30"),
                        Instant.parse("2026-05-01T02:00:00Z")))).reason()).isNull();
    }

    private static PortfolioSnapshot photo(YearMonth month, String recordedAt) {
        var bucket = bucket("1000.00");
        return new PortfolioSnapshot(month, true, bucket, bucket, bucket, bucket, bucket, bucket,
                Instant.parse(recordedAt));
    }

    @Test
    @DisplayName("o ano encadeia os meses disponíveis, ignorando os anteriores ao primeiro")
    void yearChains() {
        assertThat(PortfolioReturns.yearToDate(months(null, "10.00", "10.00")).toPlainString()).isEqualTo("21.00");
    }

    @Test
    @DisplayName("lacuna depois do primeiro retorno anula o ano")
    void gapInTheYear() {
        assertThat(PortfolioReturns.yearToDate(months("10.00", null, "10.00"))).isNull();
    }

    private static List<MonthReturn> months(String... percents) {
        return Arrays.stream(new int[] {0, 1, 2}).mapToObj(i -> new MonthReturn(YearMonth.of(2026, i + 1),
                percents[i] == null ? null : new BigDecimal(percents[i]),
                percents[i] == null ? Reason.MISSING_SNAPSHOT : null)).toList();
    }

    private static void assertOmitted(MonthReturn result, Reason reason) {
        assertThat(result.returnPct()).isNull();
        assertThat(result.reason()).isEqualTo(reason);
    }

    /** Registrado no próprio dia do lançamento. */
    private static Flow flow(Kind kind, String amount, String date) {
        return new Flow(kind, Money.brl(amount), LocalDate.parse(date), Instant.parse(date + "T12:00:00Z"));
    }

    private static PortfolioSnapshot snapshot(YearMonth month, String stocks) {
        return snapshot(month, true, stocks, "0.00", "0.00");
    }

    private static PortfolioSnapshot snapshot(YearMonth month, boolean complete, String stocks, String fiis,
                                              String fiagros) {
        var fixed = bucket("7777.00");
        return new PortfolioSnapshot(month, complete, fixed, fixed, fixed, bucket(stocks), bucket(fiis),
                bucket(fiagros));
    }

    private static PortfolioSnapshot.Bucket bucket(String current) {
        return new PortfolioSnapshot.Bucket(Money.zero(), Money.brl(current));
    }
}
