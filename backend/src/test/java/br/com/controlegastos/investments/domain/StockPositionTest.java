package br.com.controlegastos.investments.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.controlegastos.shared.money.Money;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** investments/stock-sales: preço médio, resultado realizado e posição líquida (design D1). */
class StockPositionTest {

    private static final LocalDate TODAY = LocalDate.parse("2026-09-15");
    private static final Instant NOW = Instant.parse("2026-09-15T15:00:00Z");
    private static final UUID OWNER = UUID.randomUUID();

    @Test
    @DisplayName("venda parcial não altera o preço médio e realiza o resultado")
    void partialSale() {
        StockSale sale = sale(40, "35.00", "2026-02-10");

        StockPosition.Result result = StockPosition.replay(List.of(buy(100, "30.00", "2026-01-10")), List.of(sale));

        assertThat(result.quantity()).isEqualTo(60);
        assertThat(result.acquisitionCost().toPlainString()).isEqualTo("1800.00");
        assertThat(result.averagePrice().toPlainString()).isEqualTo("30.00");
        assertThat(result.sales().get(sale.id()).averagePrice().toPlainString()).isEqualTo("30.00");
        assertThat(result.sales().get(sale.id()).realizedResult().toPlainString()).isEqualTo("200.00");
    }

    @Test
    @DisplayName("vender tudo zera o custo e a recompra começa novo preço médio")
    void sellAllAndBuyAgain() {
        StockSale sale = sale(10, "12.00", "2026-02-10");

        StockPosition.Result result = StockPosition.replay(
                List.of(buy(5, "20.00", "2026-03-10"), buy(10, "10.00", "2026-01-10")), List.of(sale));

        assertThat(result.quantity()).isEqualTo(5);
        assertThat(result.averagePrice().toPlainString()).isEqualTo("20.00");
        assertThat(result.acquisitionCost().toPlainString()).isEqualTo("100.00");
        assertThat(result.sales().get(sale.id()).realizedResult().toPlainString()).isEqualTo("20.00");
    }

    @Test
    @DisplayName("venda abaixo do preço médio dá resultado negativo")
    void loss() {
        StockSale sale = sale(10, "25.00", "2026-02-10");

        StockPosition.Result result = StockPosition.replay(List.of(buy(10, "30.00", "2026-01-10")), List.of(sale));

        assertThat(result.quantity()).isZero();
        assertThat(result.acquisitionCost().toPlainString()).isEqualTo("0.00");
        assertThat(result.sales().get(sale.id()).realizedResult().toPlainString()).isEqualTo("-50.00");
    }

    @Test
    @DisplayName("compra do mesmo dia conta antes da venda")
    void sameDayPurchaseComesFirst() {
        StockPosition.Result result = StockPosition.replay(
                List.of(buy(10, "10.00", "2026-01-10")), List.of(sale(10, "11.00", "2026-01-10")));

        assertThat(result.quantity()).isZero();
    }

    @Test
    @DisplayName("venda antes da compra ou acima da posição é recusada")
    void excess() {
        List<StockLot> lots = List.of(buy(10, "10.00", "2026-03-10"));

        assertThatThrownBy(() -> StockPosition.replay(lots, List.of(sale(1, "10.00", "2026-03-09"))))
                .isInstanceOf(InsufficientPositionException.class);
        assertThatThrownBy(() -> StockPosition.replay(lots,
                List.of(sale(6, "10.00", "2026-04-01"), sale(5, "10.00", "2026-05-01"))))
                .isInstanceOf(InsufficientPositionException.class);
    }

    @Test
    @DisplayName("o preço médio não é arredondado antes do resultado")
    void averageKeepsPrecision() {
        StockSale sale = sale(3, "10.01", "2026-02-10");

        StockPosition.Result result = StockPosition.replay(
                List.of(buy(1, "10.00", "2026-01-10"), buy(2, "10.01", "2026-01-11")), List.of(sale));

        assertThat(result.sales().get(sale.id()).realizedResult().toPlainString()).isEqualTo("0.01");
    }

    @Test
    @DisplayName("o resultado é arredondado com HALF_EVEN")
    void halfEven() {
        List<StockLot> lots = List.of(buy(1, "10.00", "2026-01-10"), buy(1, "10.01", "2026-01-11"));
        StockSale down = sale(1, "10.01", "2026-02-10");
        StockSale up = sale(1, "10.02", "2026-02-10");

        assertThat(StockPosition.replay(lots, List.of(down)).sales().get(down.id()).realizedResult().toPlainString())
                .isEqualTo("0.00");
        assertThat(StockPosition.replay(lots, List.of(up)).sales().get(up.id()).realizedResult().toPlainString())
                .isEqualTo("0.02");
    }

    private static StockLot buy(long quantity, String price, String date) {
        return StockLot.register(OWNER, B3Ticker.of("PETR4"), quantity, Money.brl(price), LocalDate.parse(date),
                TODAY, NOW);
    }

    private static StockSale sale(long quantity, String price, String date) {
        return StockSale.register(OWNER, B3Ticker.of("PETR4"), quantity, Money.brl(price), LocalDate.parse(date),
                TODAY, NOW);
    }
}
