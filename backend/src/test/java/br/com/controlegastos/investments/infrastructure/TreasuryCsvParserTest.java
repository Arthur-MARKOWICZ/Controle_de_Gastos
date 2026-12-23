package br.com.controlegastos.investments.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import br.com.controlegastos.investments.domain.TreasuryPrice;
import br.com.controlegastos.investments.domain.TreasuryType;
import br.com.controlegastos.shared.money.Money;
import java.io.StringReader;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Leitura em fluxo do precotaxatesourodireto.csv: última linha de cada (tipo, vencimento). */
class TreasuryCsvParserTest {

    private static final String HEADER = "Tipo Titulo;Data Vencimento;Data Base;Taxa Compra Manha;"
            + "Taxa Venda Manha;PU Compra Manha;PU Venda Manha;PU Base Manha\n";

    private static String row(String type, String maturity, String base, String sellPrice) {
        // PU de compra diferente de propósito: o valor usado é o PU Venda
        return type + ";" + maturity + ";" + base + ";0,10;0,11;99999,99;" + sellPrice + ";" + sellPrice + "\n";
    }

    private static List<TreasuryPrice> parse(String rows) {
        return List.copyOf(TreasuryCsvParser.latestPrices(new StringReader(HEADER + rows)));
    }

    @Test
    void keepsOnlyTheLatestDateOfEachTitleWhateverTheOrder() {
        List<TreasuryPrice> prices = parse(
                row("Tesouro Selic", "01/03/2031", "25/11/2026", "10500,00")
                        + row("Tesouro Selic", "01/03/2031", "24/11/2026", "10400,00")
                        + row("Tesouro Prefixado", "01/01/2029", "25/11/2026", "780,55")
                        + row("Tesouro IPCA+", "15/05/2035", "25/11/2026", "2100,10"));

        assertThat(prices)
                .extracting(TreasuryPrice::type, TreasuryPrice::maturityDate, TreasuryPrice::priceDate,
                        TreasuryPrice::sellPrice)
                .containsExactlyInAnyOrder(
                        tuple(TreasuryType.SELIC, LocalDate.parse("2031-03-01"), LocalDate.parse("2026-11-25"),
                                Money.brl("10500.00")),
                        tuple(TreasuryType.PREFIXED, LocalDate.parse("2029-01-01"), LocalDate.parse("2026-11-25"),
                                Money.brl("780.55")),
                        tuple(TreasuryType.IPCA, LocalDate.parse("2035-05-15"), LocalDate.parse("2026-11-25"),
                                Money.brl("2100.10")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"\uFEFF", "\u00EF\u00BB\u00BF"})
    void byteOrderMarkDoesNotHideTheFirstColumn(String bom) {
        String csv = bom + HEADER + row("Tesouro Selic", "01/03/2031", "25/11/2026", "10500,00");

        assertThat(TreasuryCsvParser.latestPrices(new StringReader(csv))).hasSize(1);
    }

    @Test
    void couponAndOtherTitlesAreNotOffered() {
        assertThat(parse(
                row("Tesouro Prefixado com Juros Semestrais", "01/01/2035", "25/11/2026", "900,00")
                        + row("Tesouro IPCA+ com Juros Semestrais", "15/08/2040", "25/11/2026", "4000,00")
                        + row("Tesouro IGPM+ com Juros Semestrais", "01/01/2031", "25/11/2026", "4000,00")
                        + row("Tesouro Renda+ Aposentadoria Extra", "15/12/2049", "25/11/2026", "600,00")
                        + row("Tesouro Educa+", "15/12/2040", "25/11/2026", "800,00")))
                .isEmpty();
    }
}
