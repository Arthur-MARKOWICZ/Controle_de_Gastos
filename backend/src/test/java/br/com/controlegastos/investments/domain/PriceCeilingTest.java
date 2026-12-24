package br.com.controlegastos.investments.domain;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.controlegastos.shared.money.Money;
import java.math.BigDecimal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** investments/price-ceiling: cálculo do teto e margem. */
class PriceCeilingTest {

    @Test
    @DisplayName("Manual usa o preço digitado")
    void manual() {
        assertPrice(PriceCeiling.manual(Money.brl("40.00")), "40.00");
        assertMissing(PriceCeiling.manual(null), PriceCeiling.Reason.MISSING_DATA);
    }

    @ParameterizedTest
    @CsvSource({"2.40, 6.00, 40.00", "2.00, 3.00, 66.67"})
    @DisplayName("Bazin é o provento anual dividido pelo yield, arredondado só no resultado")
    void bazin(String income, String yield, String expected) {
        assertPrice(PriceCeiling.bazin(decimal(income), decimal(yield)), expected);
    }

    @Test
    @DisplayName("Bazin sem provento não tem teto")
    void bazinMissing() {
        assertMissing(PriceCeiling.bazin(null, decimal("6.00")), PriceCeiling.Reason.MISSING_DATA);
    }

    @Test
    @DisplayName("Graham é a raiz de 22,5 x LPA x VPA")
    void graham() {
        assertPrice(PriceCeiling.graham(AssetType.STOCK, decimal("8"), decimal("20")), "60.00");
    }

    @Test
    @DisplayName("Graham não se aplica a LPA ou VPA não positivo nem a fundos")
    void grahamNotApplicable() {
        var reason = PriceCeiling.Reason.NOT_APPLICABLE;
        assertMissing(PriceCeiling.graham(AssetType.STOCK, decimal("0"), decimal("20")), reason);
        assertMissing(PriceCeiling.graham(AssetType.STOCK, decimal("-1"), decimal("20")), reason);
        assertMissing(PriceCeiling.graham(AssetType.STOCK, decimal("8"), decimal("-2")), reason);
        assertMissing(PriceCeiling.graham(AssetType.FII, decimal("8"), decimal("20")), reason);
        assertMissing(PriceCeiling.graham(AssetType.FIAGRO, decimal("8"), decimal("20")), reason);
    }

    @Test
    @DisplayName("Graham sem LPA ou VPA é dado ausente")
    void grahamMissing() {
        assertMissing(PriceCeiling.graham(AssetType.STOCK, null, decimal("20")), PriceCeiling.Reason.MISSING_DATA);
        assertMissing(PriceCeiling.graham(AssetType.STOCK, decimal("8"), null), PriceCeiling.Reason.MISSING_DATA);
    }

    @ParameterizedTest
    @CsvSource({"32.00, 25.00, BELOW_CEILING", "40.00, 0.00, AT_CEILING", "50.00, -20.00, ABOVE_CEILING"})
    @DisplayName("margem até a cotação e situação da cotação")
    void margin(String quote, String percent, PriceCeiling.Status status) {
        PriceCeiling.Margin margin = PriceCeiling.margin(Money.brl("40.00"), Money.brl(quote));

        assertThat(margin.percent().toPlainString()).isEqualTo(percent);
        assertThat(margin.status()).isEqualTo(status);
    }

    private static void assertPrice(PriceCeiling.Result result, String expected) {
        assertThat(result.price().toPlainString()).isEqualTo(expected);
        assertThat(result.reason()).isNull();
    }

    private static void assertMissing(PriceCeiling.Result result, PriceCeiling.Reason reason) {
        assertThat(result.price()).isNull();
        assertThat(result.reason()).isEqualTo(reason);
    }

    private static BigDecimal decimal(String value) {
        return new BigDecimal(value);
    }
}
