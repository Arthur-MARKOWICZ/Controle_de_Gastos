package br.com.controlegastos.reporting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.support.AbstractReportFilesApiTest;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.poi.ss.usermodel.Cell;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** reporting/tax-support. */
class TaxSupportApiIntegrationTest extends AbstractReportFilesApiTest {

    private static final String NOTICE = "Este relatório é um apoio à declaração e não substitui os informes de "
            + "rendimentos do banco, da corretora ou da fonte pagadora. Ele contém apenas o que você registrou no app. "
            + "Não inclui vendas, proventos, imposto retido, CNPJ das fontes nem itens excluídos. Ações aparecem pelo "
            + "custo de compra e o rendimento de CDB é uma estimativa.";

    private static String url(int year, String format) {
        return "/api/v1/reports/tax-support?year=" + year + "&format=" + format;
    }

    /** Token emitido já no relógio do teste. */
    private String userOn(String day, String email) throws Exception {
        clock.setDay(day);
        return token(email);
    }

    private String textOf(byte[] xlsx) throws Exception {
        try (var workbook = workbook(xlsx)) {
            return allText(workbook);
        }
    }

    private List<Map<String, Cell>> rows(byte[] xlsx, String... columns) throws Exception {
        try (var workbook = workbook(xlsx)) {
            return table(workbook, columns);
        }
    }

    @Test
    @DisplayName("aviso na primeira página do PDF, antes dos valores")
    void noticeInPdf() throws Exception {
        String token = userOn("2027-01-10", "ir-aviso-pdf@example.com");
        insertMonthlyIncome(userId("ir-aviso-pdf@example.com"), "2026-01-01", "4321.00");

        String first = pdfPages(download(token, url(2026, "pdf"))).getFirst();

        assertThat(first).contains(NOTICE);
        assertThat(first.indexOf("4.321,00") < 0 ? first.indexOf("4321") : first.indexOf("4.321,00"))
                .isGreaterThan(first.indexOf(NOTICE));
    }

    @Test
    @DisplayName("aviso no topo da primeira aba do XLSX")
    void noticeInXlsx() throws Exception {
        String token = userOn("2027-01-10", "ir-aviso-xlsx@example.com");

        try (var workbook = workbook(download(token, url(2026, "xlsx")))) {
            var sheet = workbook.getSheetAt(0);
            // linha 0 pode ser o título; o aviso vem logo em seguida, antes de qualquer tabela
            assertThat(List.of(0, 1, 2).stream()
                    .map(sheet::getRow)
                    .filter(row -> row != null && row.getCell(0) != null)
                    .map(row -> row.getCell(0).toString()))
                    .contains(NOTICE);
        }
    }

    @Test
    @DisplayName("ano sem registros gera o arquivo com aviso e indicação de seção vazia")
    void emptyYear() throws Exception {
        String token = userOn("2027-01-10", "ir-vazio@example.com");

        assertThat(textOf(download(token, url(2026, "xlsx")))).contains(NOTICE).containsIgnoringCase("não há registros");
        assertThat(String.join(" ", pdfPages(download(token, url(2026, "pdf")))))
                .contains(NOTICE).containsIgnoringCase("não há registros");
    }

    @Test
    @DisplayName("ano encerrado: 12 rendas de 5000.00 e uma extra de 800.00 somam 60800.00")
    void closedYearIncome() throws Exception {
        String token = userOn("2027-01-10", "ir-renda@example.com");
        UUID owner = userId("ir-renda@example.com");
        insertMonthlyIncome(owner, "2025-06-01", "5000.00");
        insertExtraIncome(owner, "800.00", "Bônus sintético", "2026-07-15", false);
        insertExtraIncome(owner, "999.00", "Extra removida", "2026-08-15", true);

        String text = textOf(download(token, url(2026, "xlsx")));

        assertThat(text).contains("60800.00", "Bônus sintético").doesNotContain("Extra removida", "999.00", "61799.00");
    }

    @Test
    @DisplayName("ano corrente não conta meses futuros e mostra a data de hoje como referência")
    void currentYearStopsAtToday() throws Exception {
        String token = userOn("2026-03-15", "ir-corrente@example.com");
        insertMonthlyIncome(userId("ir-corrente@example.com"), "2026-01-01", "5000.00");

        String text = textOf(download(token, url(2026, "xlsx")));

        assertThat(text).contains("15000.00").doesNotContain("60000.00", "2026-04");
        assertThat(text).containsAnyOf("15/03/2026", "2026-03-15");
    }

    @Test
    @DisplayName("ações pelo custo na data de referência e 0.00 em 31/12 do ano anterior")
    void stocksAtCost() throws Exception {
        String token = userOn("2027-01-10", "ir-acoes@example.com");
        insertStockLot(userId("ir-acoes@example.com"), "PETR4", 10, "30.00", "2026-05-10");

        byte[] xlsx = download(token, url(2026, "xlsx"));

        assertThat(rows(xlsx, "ticker", "custo_referencia_brl")).singleElement().satisfies(row -> {
            assertThat(text(row, "ticker")).isEqualTo("PETR4");
            assertThat(number(row, "custo_referencia_brl")).isEqualTo(300.00);
            assertThat(number(row, "custo_ano_anterior_brl")).isZero();
        });
        assertThat(textOf(xlsx)).containsAnyOf("31/12/2026", "2026-12-31");
    }

    @Test
    @DisplayName("CDB vencido no ano não soma na posição de referência, mas soma na do ano anterior")
    void maturedCdb() throws Exception {
        String token = userOn("2027-01-10", "ir-vencido@example.com");
        insertCdb(userId("ir-vencido@example.com"), "1000.00", "2025-01-01", "2026-06-30");

        assertThat(rows(download(token, url(2026, "xlsx")), "principal_referencia_brl", "rendimento_estimado_brl"))
                .singleElement().satisfies(row -> {
                    assertThat(number(row, "principal_referencia_brl")).isZero();
                    assertThat(number(row, "principal_ano_anterior_brl")).isEqualTo(1000.00);
                });
    }

    @Test
    @DisplayName("CDB iniciado no ano: rendimento estimado é o valor na referência menos o principal")
    void cdbStartedInYear() throws Exception {
        String token = userOn("2027-01-10", "ir-cdb-novo@example.com");
        insertCdb(userId("ir-cdb-novo@example.com"), "1000.00", "2026-01-01", "2028-01-01");

        assertThat(rows(download(token, url(2026, "xlsx")), "principal_referencia_brl", "rendimento_estimado_brl"))
                .singleElement().satisfies(row -> {
                    // 1000 × 1,1^(364/365)
                    assertThat(number(row, "rendimento_estimado_brl")).isEqualTo(99.71);
                    assertThat(number(row, "principal_referencia_brl")).isEqualTo(1000.00);
                    assertThat(number(row, "principal_ano_anterior_brl")).isZero();
                });
    }

    @Test
    @DisplayName("CDB anterior ao ano: rendimento é o estimado no fim menos o estimado no início")
    void cdbFromPreviousYear() throws Exception {
        String token = userOn("2027-01-10", "ir-cdb-antigo@example.com");
        insertCdb(userId("ir-cdb-antigo@example.com"), "1000.00", "2025-01-01", "2028-01-01");

        assertThat(rows(download(token, url(2026, "xlsx")), "principal_referencia_brl", "rendimento_estimado_brl"))
                .singleElement()
                // 1209,68 (31/12/2026) − 1099,71 (31/12/2025)
                .satisfies(row -> assertThat(number(row, "rendimento_estimado_brl")).isEqualTo(109.97));
    }

    @Test
    @DisplayName("só dados do titular: participante e terceiro não veem posições, rendas nem verbas alheias")
    void onlyOwnData() throws Exception {
        String ownerToken = userOn("2027-01-10", "ir-dono@example.com");
        UUID owner = userId("ir-dono@example.com");
        String participantToken = token("ir-participante@example.com");
        UUID participant = userId("ir-participante@example.com");
        UUID envelope = insertEnvelope(owner, "Verba do dono", false);
        addParticipant(envelope, participant, owner, "MEMBER");
        insertEntry(envelope, owner, "EXPENSE", "55.55", "2026-03-10");
        insertMonthlyIncome(owner, "2026-01-01", "7000.00");
        insertStockLot(owner, "VALE3", 1, "61.00", "2026-02-01");
        insertStockLot(participant, "ITUB4", 2, "20.00", "2026-02-01");

        assertThat(textOf(download(participantToken, url(2026, "xlsx"))))
                .contains("ITUB4").doesNotContain("VALE3", "7000.00", "84000.00", "Verba do dono", "55.55");
        assertThat(textOf(download(ownerToken, url(2026, "xlsx"))))
                .contains("VALE3").doesNotContain("ITUB4", "Verba do dono", "55.55");
    }

    @Test
    @DisplayName("ano futuro ou anterior a 2000 responde 400; respostas válidas são no-store")
    void yearValidation() throws Exception {
        String token = userOn("2026-12-22", "ir-ano@example.com");

        for (int year : new int[] {2027, 1999}) {
            getAs(token, url(year, "pdf"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
                    .andExpect(header().doesNotExist("Content-Disposition"));
        }
        getAs(token, url(2000, "xlsx")).andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"));
    }
}
