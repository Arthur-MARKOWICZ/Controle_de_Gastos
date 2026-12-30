package br.com.controlegastos.reporting;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.controlegastos.support.AbstractTravelApiTest;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.poi.ss.usermodel.Cell;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Specs reporting/period-summary e envelopes/travel-envelope ("Relatório de gastos por tipo"). */
class TravelReportsApiIntegrationTest extends AbstractTravelApiTest {

    private static final String JANUARY_SUMMARY =
            "/api/v1/reports/period-summary?from=2027-01-01&to=2027-01-31&format=";
    private static final String BY_PURPOSE =
            "/api/v1/reports/expenses-by-purpose?from=2027-01-01&to=2027-01-31&format=xlsx";
    private static final String[] FOREIGN = {"mes", "viagem", "moeda", "gastos"};

    private List<Map<String, Cell>> rows(byte[] xlsx, String... columns) throws Exception {
        try (var workbook = workbook(xlsx)) {
            return table(workbook, columns);
        }
    }

    private String allCells(byte[] xlsx) throws Exception {
        try (var workbook = workbook(xlsx)) {
            return allText(workbook);
        }
    }

    @Test
    @DisplayName("viagem em EUR sai em tabela própria e não entra nas tabelas em reais")
    void tabelaPropria() throws Exception {
        String owner = token("rel-eur@example.com");
        UUID common = insertEnvelope(userId("rel-eur@example.com"), "Mercado", false);
        spent(owner, common.toString(), "1200.50", "BRL", JANUARY, "Compras");
        spent(owner, createTravel(owner, "Europa", "EUR", null), "300.00", "EUR", JANUARY, "Hotel");

        byte[] xlsx = download(owner, JANUARY_SUMMARY + "xlsx");

        assertThat(rows(xlsx, "mes", "renda_mensal_brl")).singleElement()
                .satisfies(row -> assertThat(number(row, "gastos_brl")).isEqualTo(1200.50));
        assertThat(rows(xlsx, "mes", "verba", "gastos_brl")).singleElement()
                .satisfies(row -> assertThat(text(row, "verba")).isEqualTo("Mercado"));
        assertThat(rows(xlsx, FOREIGN)).singleElement().satisfies(row -> {
            assertThat(text(row, "mes")).isEqualTo("2027-01");
            assertThat(text(row, "viagem")).isEqualTo("Europa");
            assertThat(text(row, "moeda")).isEqualTo("EUR");
            assertThat(number(row, "gastos")).isEqualTo(300.00);
        });
    }

    @Test
    @DisplayName("o PDF também traz a viagem com a moeda")
    void pdf() throws Exception {
        String owner = token("rel-pdf@example.com");
        spent(owner, createTravel(owner, "Europa", "EUR", null), "300.00", "EUR", JANUARY, "Hotel");

        String text = String.join(" ", pdfPages(download(owner, JANUARY_SUMMARY + "pdf")));

        assertThat(text).contains("Europa", "EUR", "300,00");
    }

    @Test
    @DisplayName("cada moeda tem a própria linha, sem linha que some moedas")
    void semTotalEntreMoedas() throws Exception {
        String owner = token("rel-duas@example.com");
        spent(owner, createTravel(owner, "Europa", "EUR", null), "300.00", "EUR", JANUARY, "Hotel");
        spent(owner, createTravel(owner, "Miami", "USD", null), "90.00", "USD", JANUARY, "Uber");

        byte[] xlsx = download(owner, JANUARY_SUMMARY + "xlsx");

        assertThat(rows(xlsx, FOREIGN)).extracting(row -> text(row, "moeda") + " " + number(row, "gastos"))
                .containsExactlyInAnyOrder("EUR 300.0", "USD 90.0");
        assertThat(allCells(xlsx)).doesNotContain("390.00");
    }

    @Test
    @DisplayName("sem gasto em outra moeda no intervalo a tabela não existe; viagem em BRL entra nos gastos")
    void semTabela() throws Exception {
        String owner = token("rel-sem@example.com");
        spent(owner, createTravel(owner, "Bahia", "BRL", null), "800.00", "BRL", JANUARY, "Hotel");
        spent(owner, createTravel(owner, "Europa", "EUR", null), "300.00", "EUR", FEBRUARY, "Hotel");

        byte[] xlsx = download(owner, JANUARY_SUMMARY + "xlsx");

        assertThat(rows(xlsx, "mes", "renda_mensal_brl")).singleElement()
                .satisfies(row -> assertThat(number(row, "gastos_brl")).isEqualTo(800.00));
        assertThat(allCells(xlsx).lines()).doesNotContain("viagem", "moeda", "Europa", "EUR");
    }

    @Test
    @DisplayName("MEMBER vê a viagem no relatório; dependente e terceiro não veem nome nem valores")
    void visibilidade() throws Exception {
        String owner = token("rel-dono@example.com");
        String member = token("rel-membro@example.com");
        String dependent = token("rel-dep@example.com");
        String stranger = token("rel-ter@example.com");
        String trip = createTravel(owner, "Europa", "EUR", null);
        share(trip, "rel-dono@example.com", "rel-membro@example.com", "MEMBER");
        share(trip, "rel-dono@example.com", "rel-dep@example.com", "DEPENDENT");
        spent(owner, trip, "300.00", "EUR", JANUARY, "Hotel");
        spent(dependent, trip, "17.00", "EUR", JANUARY, "Sorvete");

        assertThat(rows(download(member, JANUARY_SUMMARY + "xlsx"), FOREIGN)).singleElement()
                .satisfies(row -> assertThat(number(row, "gastos")).isEqualTo(317.00));
        for (String token : List.of(dependent, stranger)) {
            assertThat(allCells(download(token, JANUARY_SUMMARY + "xlsx")))
                    .doesNotContain("Europa", "EUR", "300.00", "317.00", "17.00");
        }
    }

    @Test
    @DisplayName("gastos por tipo traz a viagem em BRL e deixa a viagem em EUR fora das colunas em reais")
    void gastosPorTipo() throws Exception {
        String owner = token("rel-tipo@example.com");
        spent(owner, createTravel(owner, "Bahia", "BRL", null), "800.00", "BRL", JANUARY, "Hotel");
        spent(owner, createTravel(owner, "Europa", "EUR", null), "300.00", "EUR", JANUARY, "Hotel");

        List<Map<String, Cell>> rows = rows(download(owner, BY_PURPOSE), "tipo", "verba", "gastos_brl");

        assertThat(rows).singleElement().satisfies(row -> {
            assertThat(text(row, "tipo")).isEqualTo("TRAVEL");
            assertThat(text(row, "verba")).isEqualTo("Bahia");
        });
        assertThat(allCells(download(owner, BY_PURPOSE))).doesNotContain("300.00", "300,00", "1100.00", "1100,00", "1.100,00");
    }
}
