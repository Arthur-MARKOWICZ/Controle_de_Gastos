package br.com.controlegastos.reporting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.support.AbstractReportFilesApiTest;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** reporting/period-summary e reporting/report-files. */
@ExtendWith(OutputCaptureExtension.class)
class PeriodSummaryApiIntegrationTest extends AbstractReportFilesApiTest {

    private static final String YEAR = "/api/v1/reports/period-summary?from=2026-01-01&to=2026-12-31&format=";
    private static final String MARCH = "/api/v1/reports/period-summary?from=2026-03-01&to=2026-03-31&format=";

    private List<Map<String, Cell>> months(byte[] xlsx) throws Exception {
        try (var workbook = workbook(xlsx)) {
            return table(workbook, "mes", "renda_mensal_brl");
        }
    }

    private List<Map<String, Cell>> envelopes(byte[] xlsx) throws Exception {
        try (var workbook = workbook(xlsx)) {
            return table(workbook, "mes", "verba");
        }
    }

    @Test
    @DisplayName("relatório anual: 12 linhas, março com renda 5000.00 e gastos 1200.50")
    void annualReport() throws Exception {
        String token = token("periodo-anual@example.com");
        UUID owner = userId("periodo-anual@example.com");
        insertMonthlyIncome(owner, "2026-01-01", "5000.00");
        insertExtraIncome(owner, "800.00", "Extra sintética", "2026-03-10", false);
        insertEntry(insertEnvelope(owner, "Mercado", false), owner, "EXPENSE", "1200.50", "2026-03-05");

        List<Map<String, Cell>> rows = months(download(token, YEAR + "xlsx"));

        assertThat(rows).hasSize(12);
        Map<String, Cell> march = rows.get(2);
        assertThat(text(march, "mes")).isEqualTo("2026-03");
        assertThat(number(march, "renda_mensal_brl")).isEqualTo(5000.00);
        assertThat(number(march, "renda_extra_brl")).isEqualTo(800.00);
        assertThat(number(march, "gastos_brl")).isEqualTo(1200.50);
    }

    @Test
    @DisplayName("intervalo com mês incompleto, invertido ou acima de 12 meses responde 400")
    void invalidRange() throws Exception {
        String token = token("periodo-invalido@example.com");

        for (String range : List.of("from=2026-01-02&to=2026-01-31", "from=2026-01-01&to=2026-01-30",
                "from=2025-12-01&to=2026-12-31", "from=2026-02-01&to=2026-01-31")) {
            getAs(token, "/api/v1/reports/period-summary?format=xlsx&" + range)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
                    .andExpect(header().doesNotExist("Content-Disposition"));
        }
    }

    @Test
    @DisplayName("verba de patrimônio aparece como aplicado e não soma nos gastos")
    void wealthAllocation() throws Exception {
        String token = token("periodo-patrimonio@example.com");
        UUID owner = userId("periodo-patrimonio@example.com");
        insertEntry(insertEnvelope(owner, "Tesouro", true), owner, "EXPENSE", "300.00", "2026-03-05");

        Map<String, Cell> march = months(download(token, MARCH + "xlsx")).getFirst();

        assertThat(number(march, "aplicado_patrimonio_brl")).isEqualTo(300.00);
        assertThat(number(march, "gastos_brl")).isZero();
    }

    @Test
    @DisplayName("um mês só: diferença contra o mês anterior ao intervalo, no total e por verba")
    void comparisonWithPreviousMonth() throws Exception {
        String token = token("periodo-comparativo@example.com");
        UUID owner = userId("periodo-comparativo@example.com");
        UUID envelope = insertEnvelope(owner, "Mercado", false);
        insertEntry(envelope, owner, "EXPENSE", "1000.00", "2026-02-10");
        insertEntry(envelope, owner, "EXPENSE", "1200.50", "2026-03-10");

        byte[] xlsx = download(token, MARCH + "xlsx");

        assertThat(months(xlsx)).singleElement()
                .satisfies(row -> assertThat(number(row, "diferenca_gastos_brl")).isEqualTo(200.50));
        assertThat(envelopes(xlsx)).singleElement()
                .satisfies(row -> assertThat(number(row, "diferenca_gastos_brl")).isEqualTo(200.50));
    }

    @Test
    @DisplayName("mês anterior sem gastos: a diferença é o total do mês")
    void previousMonthWithoutExpenses() throws Exception {
        String token = token("periodo-sem-anterior@example.com");
        UUID owner = userId("periodo-sem-anterior@example.com");
        insertEntry(insertEnvelope(owner, "Mercado", false), owner, "EXPENSE", "1200.50", "2026-03-10");

        Map<String, Cell> march = months(download(token, MARCH + "xlsx")).getFirst();

        assertThat(number(march, "diferenca_gastos_brl")).isEqualTo(1200.50);
    }

    @Test
    @DisplayName("proprietário e participante veem os totais sem autor; terceiro e dependente não veem a verba")
    void detailLimitedByAccess() throws Exception {
        String ownerToken = token("periodo-dono@example.com");
        UUID owner = userId("periodo-dono@example.com");
        String memberToken = token("periodo-membro@example.com");
        String thirdToken = token("periodo-terceiro@example.com");
        String dependentToken = token("periodo-dependente@example.com");
        UUID shared = insertEnvelope(owner, "Casa compartilhada", false);
        addParticipant(shared, userId("periodo-membro@example.com"), owner, "MEMBER");
        addParticipant(shared, userId("periodo-dependente@example.com"), owner, "DEPENDENT");
        insertEntry(shared, owner, "EXPENSE", "77.70", "2026-03-10");

        for (String token : List.of(ownerToken, memberToken)) {
            byte[] xlsx = download(token, MARCH + "xlsx");
            assertThat(envelopes(xlsx)).singleElement().satisfies(row -> {
                assertThat(text(row, "verba")).isEqualTo("Casa compartilhada");
                assertThat(number(row, "gastos_brl")).isEqualTo(77.70);
            });
            try (var workbook = workbook(xlsx)) {
                assertThat(allText(workbook)).containsIgnoringCase("participantes").doesNotContain("@example.com");
            }
        }
        for (String token : List.of(thirdToken, dependentToken)) {
            try (var workbook = workbook(download(token, MARCH + "xlsx"))) {
                assertThat(allText(workbook)).doesNotContain("Casa compartilhada", "77.70");
            }
        }
    }

    @Test
    @DisplayName("relatório novo em CSV e relatório antigo em PDF respondem 400")
    void formatNotOffered() throws Exception {
        String token = token("formato@example.com");

        for (String url : List.of(MARCH + "csv",
                "/api/v1/reports/tax-support?year=2026&format=csv",
                "/api/v1/reports/expenses-by-purpose?from=2026-03-01&to=2026-03-31&format=pdf",
                "/api/v1/reports/limit-exceeded-months?from=2026-03-01&to=2026-03-31&format=pdf",
                "/api/v1/reports/goals-below-target?from=2026-03-01&to=2026-03-31&format=pdf")) {
            getAs(token, url).andExpect(status().isBadRequest());
        }
    }

    @Test
    @DisplayName("XLSX: dinheiro e contagem numéricos com duas casas; nome começando com = é texto")
    void numericCells() throws Exception {
        String token = token("numerico@example.com");
        UUID owner = userId("numerico@example.com");
        insertEntry(insertEnvelope(owner, "=1+1", false), owner, "EXPENSE", "1234.56", "2026-03-10");

        byte[] old = download(token, "/api/v1/reports/expenses-by-purpose?from=2026-03-01&to=2026-03-31&format=xlsx");
        for (byte[] xlsx : List.of(old, download(token, MARCH + "xlsx"))) {
            try (var workbook = workbook(xlsx)) {
                Map<String, Cell> row = table(workbook, "verba", "gastos_brl").getFirst();
                assertThat(number(row, "gastos_brl")).isEqualTo(1234.56);
                assertThat(row.get("gastos_brl").getCellStyle().getDataFormatString()).isEqualTo("#,##0.00");
                assertThat(row.get("verba").getCellType()).isEqualTo(CellType.STRING);
                assertThat(text(row, "verba")).endsWith("=1+1");
            }
        }
        try (var workbook = workbook(old)) {
            Map<String, Cell> row = table(workbook, "verba", "gastos_brl").getFirst();
            assertThat(number(row, "quantidade_de_gastos")).isEqualTo(1);
        }
    }

    @Test
    @DisplayName("PDF: acentos preservados e várias páginas")
    void pdf() throws Exception {
        String token = token("periodo-pdf@example.com");
        UUID owner = userId("periodo-pdf@example.com");
        for (int i = 0; i < 12; i++) {
            UUID envelope = insertEnvelope(owner, "Alimentação e saúde " + i, false);
            for (int month = 1; month <= 12; month++) {
                insertEntry(envelope, owner, "EXPENSE", "10.00", "2026-%02d-05".formatted(month));
            }
        }

        getAs(token, YEAR + "pdf")
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf"))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString(".pdf")));
        List<String> pages = pdfPages(download(token, YEAR + "pdf"));

        assertThat(pages).hasSizeGreaterThan(1);
        assertThat(String.join(" ", pages)).contains("Alimentação e saúde");
    }

    @Test
    @DisplayName("sem sessão os endpoints novos respondem 401")
    void requiresAuthentication() throws Exception {
        for (String url : List.of(MARCH + "pdf", "/api/v1/reports/tax-support?year=2026&format=pdf")) {
            mockMvc.perform(get(url)).andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("AUTHENTICATION_FAILED"));
        }
    }

    @Test
    @DisplayName("conteúdo do relatório não vai para o log")
    void contentIsNotLogged(CapturedOutput output) throws Exception {
        String token = token("periodo-log@example.com");
        UUID owner = userId("periodo-log@example.com");
        insertEntry(insertEnvelope(owner, "Verba sigilosa XYZ", false), owner, "EXPENSE", "9876.54", "2026-03-10");

        download(token, MARCH + "pdf");
        download(token, MARCH + "xlsx");

        assertThat(output.getAll()).doesNotContain("Verba sigilosa XYZ", "9876.54", "9876,54");
    }
}
