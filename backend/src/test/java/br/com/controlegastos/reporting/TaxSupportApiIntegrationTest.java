package br.com.controlegastos.reporting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.support.AbstractReportFilesApiTest;
import java.math.BigDecimal;
import java.sql.Date;
import java.util.ArrayList;
import java.util.HashMap;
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
            + "As vendas só reduzem as posições, sem apurar ganho nem imposto. Não inclui imposto retido, CNPJ das "
            + "fontes nem itens excluídos. Ações, FIIs, Fiagros e Tesouro aparecem pelo custo de compra, proventos pelo valor bruto, e os rendimentos de CDB, LCI, LCA e poupança são "
            + "estimativas.";

    private static final String EMPTY = "Não há registros.";
    private static final String STOCKS = "Ações (custo de compra)";
    private static final String FIIS = "FIIs (custo de compra)";
    private static final String FIAGROS = "Fiagros (custo de compra)";
    private static final String CDB = "CDB";
    private static final String LCI_LCA = "LCI e LCA";
    private static final String TREASURY = "Tesouro (custo de compra)";
    private static final String SAVINGS = "Poupança (estimada)";
    private static final String PROCEEDS = "Proventos do ano (valor bruto)";
    private static final String PROCEEDS_BY_TYPE = "Proventos por tipo";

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

    /** Linhas de uma seção (aba que não seja a primeira: cabeçalho na linha 0), sem a indicação de vazio. */
    private List<Map<String, Cell>> section(byte[] xlsx, String name) throws Exception {
        try (var workbook = workbook(xlsx)) {
            var sheet = workbook.getSheet(name);
            assertThat(sheet).as("seção %s", name).isNotNull();
            List<Map<String, Cell>> rows = new ArrayList<>();
            for (int index = 1; index <= sheet.getLastRowNum(); index++) {
                Map<String, Cell> row = new HashMap<>();
                for (Cell cell : sheet.getRow(index)) {
                    row.put(sheet.getRow(0).getCell(cell.getColumnIndex()).getStringCellValue(), cell);
                }
                if (!row.values().iterator().next().toString().equals(EMPTY)) rows.add(row);
            }
            return rows;
        }
    }

    private void insertFii(UUID owner, String ticker, long quantity, String unitPrice, String date) {
        insertStockLot(owner, ticker, quantity, unitPrice, date);
        jdbc.update("UPDATE stock_lot SET asset_type = 'FII' WHERE owner_id = ? AND ticker = ?", owner, ticker);
    }

    /** LCI ou LCA prefixada a 10% ao ano. */
    private void insertLciLca(UUID owner, String product, String principal, String start, String maturity) {
        insertCdb(owner, principal, start, maturity);
        jdbc.update("UPDATE cdb_position SET product = ? WHERE owner_id = ? AND start_date = ?",
                product, owner, Date.valueOf(start));
    }

    private void insertTreasury(UUID owner, String type, String maturity, String quantity, String unitPrice,
                                String purchase) {
        jdbc.update("INSERT INTO treasury_position(id, owner_id, type, maturity_date, quantity, unit_price,"
                        + " purchase_date, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, now())",
                UUID.randomUUID(), owner, type, Date.valueOf(maturity), new BigDecimal(quantity),
                new BigDecimal(unitPrice), Date.valueOf(purchase));
    }

    private void insertSavings(UUID owner, String amount, String date) {
        jdbc.update("INSERT INTO savings_deposit(id, owner_id, amount, deposit_date, created_at)"
                        + " VALUES (?, ?, ?, ?, now())",
                UUID.randomUUID(), owner, new BigDecimal(amount), Date.valueOf(date));
    }

    /** A série é compartilhada entre os testes: fica só 0,5% ao mês nas datas informadas. */
    private void savingsRates(String... starts) {
        jdbc.update("DELETE FROM savings_rate");
        for (String start : starts) {
            jdbc.update("INSERT INTO savings_rate (start_date, monthly_percent) VALUES (?, 0.5000)", Date.valueOf(start));
        }
    }

    private void insertProceed(UUID owner, String ticker, String type, String date, String gross) {
        jdbc.update("INSERT INTO investment_income(id, owner_id, ticker, type, payment_date, gross_amount, created_at)"
                        + " VALUES (?, ?, ?, ?, ?, ?, now())",
                UUID.randomUUID(), owner, ticker, type, Date.valueOf(date), new BigDecimal(gross));
    }

    @Test
    @DisplayName("venda reduz a posição só a partir da data dela")
    void partialSale() throws Exception {
        String token = userOn("2027-01-10", "ir-venda@example.com");
        UUID owner = userId("ir-venda@example.com");
        insertStockLot(owner, "PETR4", 10, "30.00", "2025-05-10");
        jdbc.update("INSERT INTO stock_sale(id, owner_id, ticker, quantity, unit_price, sale_date, created_at)"
                        + " VALUES (?, ?, 'PETR4', 4, 35.00, ?, now())",
                UUID.randomUUID(), owner, Date.valueOf("2026-03-10"));

        assertThat(section(download(token, url(2026, "xlsx")), STOCKS)).singleElement().satisfies(row -> {
            assertThat(number(row, "custo_referencia_brl")).isEqualTo(180.00);
            assertThat(number(row, "custo_ano_anterior_brl")).isEqualTo(300.00);
        });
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

        byte[] xlsx = download(token, url(2026, "xlsx"));
        for (String name : List.of(STOCKS, FIIS, FIAGROS, CDB, LCI_LCA, TREASURY, SAVINGS, PROCEEDS, PROCEEDS_BY_TYPE)) {
            assertThat(section(xlsx, name)).as(name).isEmpty();
        }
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

        assertThat(section(xlsx, STOCKS)).singleElement().satisfies(row -> {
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

        assertThat(section(download(token, url(2026, "xlsx")), CDB))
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

        assertThat(section(download(token, url(2026, "xlsx")), CDB))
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

        assertThat(section(download(token, url(2026, "xlsx")), CDB))
                .singleElement()
                // 1209,68 (31/12/2026) − 1099,71 (31/12/2025)
                .satisfies(row -> assertThat(number(row, "rendimento_estimado_brl")).isEqualTo(109.97));
    }

    @Test
    @DisplayName("FII aparece só na seção de FIIs, pelo custo")
    void fiiOutOfStocks() throws Exception {
        String token = userOn("2027-01-10", "ir-fii@example.com");
        UUID owner = userId("ir-fii@example.com");
        insertStockLot(owner, "PETR4", 10, "30.00", "2026-05-10");
        insertFii(owner, "MXRF11", 5, "10.00", "2025-05-10");

        byte[] xlsx = download(token, url(2026, "xlsx"));

        assertThat(section(xlsx, STOCKS)).singleElement()
                .satisfies(row -> assertThat(text(row, "ticker")).isEqualTo("PETR4"));
        assertThat(section(xlsx, FIIS)).singleElement().satisfies(row -> {
            assertThat(text(row, "ticker")).isEqualTo("MXRF11");
            assertThat(number(row, "custo_referencia_brl")).isEqualTo(50.00);
            assertThat(number(row, "custo_ano_anterior_brl")).isEqualTo(50.00);
        });
    }

    @Test
    @DisplayName("Fiagro aparece só na seção de Fiagros, pelo custo")
    void fiagroInItsOwnSection() throws Exception {
        String token = userOn("2027-01-10", "ir-fiagro@example.com");
        UUID owner = userId("ir-fiagro@example.com");
        insertStockLot(owner, "SNAG11", 5, "10.00", "2025-05-10");
        jdbc.update("UPDATE stock_lot SET asset_type = 'FIAGRO' WHERE owner_id = ?", owner);

        byte[] xlsx = download(token, url(2026, "xlsx"));

        assertThat(section(xlsx, STOCKS)).isEmpty();
        assertThat(section(xlsx, FIIS)).isEmpty();
        assertThat(section(xlsx, FIAGROS)).singleElement().satisfies(row -> {
            assertThat(text(row, "ticker")).isEqualTo("SNAG11");
            assertThat(number(row, "custo_referencia_brl")).isEqualTo(50.00);
            assertThat(number(row, "custo_ano_anterior_brl")).isEqualTo(50.00);
        });
    }

    @Test
    @DisplayName("LCI de 2026 aparece como isenta na seção de LCI e LCA, fora do CDB")
    void exemptLci() throws Exception {
        String token = userOn("2027-01-10", "ir-lci@example.com");
        insertLciLca(userId("ir-lci@example.com"), "LCI", "1000.00", "2026-01-01", "2028-01-01");

        byte[] xlsx = download(token, url(2026, "xlsx"));

        assertThat(section(xlsx, CDB)).isEmpty();
        assertThat(section(xlsx, LCI_LCA)).singleElement().satisfies(row -> {
            assertThat(text(row, "produto")).isEqualTo("LCI");
            assertThat(text(row, "inicio")).isEqualTo("01/01/2026");
            assertThat(text(row, "vencimento")).isEqualTo("01/01/2028");
            assertThat(number(row, "principal_referencia_brl")).isEqualTo(1000.00);
            assertThat(number(row, "principal_ano_anterior_brl")).isZero();
            assertThat(number(row, "rendimento_estimado_brl")).isEqualTo(99.71);
            assertThat(text(row, "tratamento")).isEqualTo("Isento");
        });
    }

    @Test
    @DisplayName("isenção vale para emissão até 31/12/2026; a partir de 01/01/2027 é tributada")
    void lciLcaExemptionCutoff() throws Exception {
        String token = userOn("2027-03-10", "ir-lca-corte@example.com");
        UUID owner = userId("ir-lca-corte@example.com");
        insertLciLca(owner, "LCI", "1000.00", "2026-12-31", "2029-01-01");
        insertLciLca(owner, "LCA", "2000.00", "2027-01-01", "2029-01-01");

        assertThat(section(download(token, url(2027, "xlsx")), LCI_LCA))
                .extracting(row -> text(row, "produto") + " " + text(row, "tratamento"))
                .containsExactlyInAnyOrder("LCI Isento", "LCA Tributado");
    }

    @Test
    @DisplayName("Tesouro comprado no ano: custo na referência e 0.00 em 31/12 do ano anterior")
    void treasuryBoughtInYear() throws Exception {
        String token = userOn("2027-01-10", "ir-tesouro@example.com");
        insertTreasury(userId("ir-tesouro@example.com"), "SELIC", "2029-03-01", "1.50", "1000.00", "2026-04-10");

        assertThat(section(download(token, url(2026, "xlsx")), TREASURY)).singleElement().satisfies(row -> {
            assertThat(text(row, "titulo")).isEqualTo("Tesouro Selic");
            assertThat(text(row, "vencimento")).isEqualTo("01/03/2029");
            assertThat(text(row, "data_compra")).isEqualTo("10/04/2026");
            assertThat(number(row, "quantidade")).isEqualTo(1.50);
            assertThat(number(row, "custo_referencia_brl")).isEqualTo(1500.00);
            assertThat(number(row, "custo_ano_anterior_brl")).isZero();
        });
    }

    @Test
    @DisplayName("Tesouro vencido até a data vale 0.00 nela; vencido antes do ano ou comprado depois não aparece")
    void maturedTreasury() throws Exception {
        String token = userOn("2027-01-10", "ir-tesouro-vencido@example.com");
        UUID owner = userId("ir-tesouro-vencido@example.com");
        insertTreasury(owner, "PREFIXED", "2026-12-31", "2.00", "700.00", "2024-02-01");
        insertTreasury(owner, "IPCA", "2025-12-31", "1.00", "800.00", "2024-02-01");
        insertTreasury(owner, "SELIC", "2029-03-01", "1.00", "900.00", "2027-01-05");

        assertThat(section(download(token, url(2026, "xlsx")), TREASURY)).singleElement().satisfies(row -> {
            assertThat(text(row, "titulo")).isEqualTo("Tesouro Prefixado");
            assertThat(number(row, "custo_referencia_brl")).isZero();
            assertThat(number(row, "custo_ano_anterior_brl")).isEqualTo(1400.00);
        });
    }

    @Test
    @DisplayName("poupança depositada no ano: saldo anterior 0.00 e rendimento é o saldo menos o depositado")
    void savingsDepositedInYear() throws Exception {
        String token = userOn("2027-01-10", "ir-poupanca@example.com");
        UUID owner = userId("ir-poupanca@example.com");
        savingsRates("2026-10-10", "2026-11-10");
        insertSavings(owner, "2000.00", "2026-10-10");
        insertSavings(owner, "333.00", "2027-01-05"); // depois da referência

        assertThat(section(download(token, url(2026, "xlsx")), SAVINGS)).singleElement().satisfies(row -> {
            assertThat(text(row, "data_deposito")).isEqualTo("10/10/2026");
            assertThat(number(row, "saldo_referencia_brl")).isEqualTo(2020.05); // 2000 × 1,005²
            assertThat(number(row, "saldo_ano_anterior_brl")).isZero();
            assertThat(number(row, "rendimento_estimado_brl")).isEqualTo(20.05);
        });
    }

    @Test
    @DisplayName("poupança de ano anterior: rendimento é o saldo de referência menos o de 31/12 anterior")
    void savingsFromPreviousYear() throws Exception {
        String token = userOn("2027-01-10", "ir-poupanca-antiga@example.com");
        savingsRates("2025-11-10", "2025-12-10");
        insertSavings(userId("ir-poupanca-antiga@example.com"), "2000.00", "2025-11-10");

        assertThat(section(download(token, url(2026, "xlsx")), SAVINGS)).singleElement().satisfies(row -> {
            assertThat(number(row, "saldo_referencia_brl")).isEqualTo(2020.05);
            assertThat(number(row, "saldo_ano_anterior_brl")).isEqualTo(2010.00);
            assertThat(number(row, "rendimento_estimado_brl")).isEqualTo(10.05);
        });
    }

    @Test
    @DisplayName("proventos brutos do ano com total por tipo, sem somar no total de rendimentos")
    void proceedsByType() throws Exception {
        String token = userOn("2027-01-10", "ir-proventos@example.com");
        UUID owner = userId("ir-proventos@example.com");
        insertMonthlyIncome(owner, "2026-01-01", "1000.00");
        insertProceed(owner, "PETR4", "DIVIDEND", "2026-03-10", "100.00");
        insertProceed(owner, "VALE3", "DIVIDEND", "2026-06-10", "50.00");
        insertProceed(owner, "ITUB4", "JCP", "2026-09-10", "20.00");

        byte[] xlsx = download(token, url(2026, "xlsx"));

        assertThat(section(xlsx, PROCEEDS))
                .extracting(row -> String.join(" ", text(row, "data"), text(row, "ticker"), text(row, "tipo")),
                        row -> number(row, "valor_bruto_brl"))
                .containsExactly(
                        tuple("10/03/2026 PETR4 Dividendo", 100.00),
                        tuple("10/06/2026 VALE3 Dividendo", 50.00),
                        tuple("10/09/2026 ITUB4 JCP", 20.00));
        assertThat(section(xlsx, PROCEEDS_BY_TYPE))
                .extracting(row -> text(row, "tipo"), row -> number(row, "total_bruto_brl"))
                .containsExactlyInAnyOrder(tuple("Dividendo", 150.00), tuple("JCP", 20.00));
        try (var workbook = workbook(xlsx)) {
            assertThat(table(workbook, "item", "valor_brl"))
                    .filteredOn(row -> text(row, "item").equals("Total de rendimentos"))
                    .singleElement()
                    .satisfies(row -> assertThat(number(row, "valor_brl")).isEqualTo(12000.00));
        }
    }

    @Test
    @DisplayName("provento pago em outro ano não aparece")
    void proceedsOfOtherYears() throws Exception {
        String token = userOn("2027-01-10", "ir-proventos-ano@example.com");
        UUID owner = userId("ir-proventos-ano@example.com");
        insertProceed(owner, "PETR4", "DIVIDEND", "2025-12-31", "11.11");
        insertProceed(owner, "PETR4", "DIVIDEND", "2027-01-01", "22.22");

        byte[] xlsx = download(token, url(2026, "xlsx"));

        assertThat(section(xlsx, PROCEEDS)).isEmpty();
        assertThat(section(xlsx, PROCEEDS_BY_TYPE)).isEmpty();
    }

    @Test
    @DisplayName("Tesouro, poupança, proventos e LCI de terceiro não aparecem no arquivo")
    void otherUsersExpandedPortfolio() throws Exception {
        String token = userOn("2027-01-10", "ir-carteira-titular@example.com");
        token("ir-carteira-terceiro@example.com");
        UUID other = userId("ir-carteira-terceiro@example.com");
        insertTreasury(other, "SELIC", "2029-03-01", "1.00", "900.00", "2026-04-10");
        insertSavings(other, "2000.00", "2026-10-10");
        insertProceed(other, "PETR4", "DIVIDEND", "2026-03-10", "100.00");
        insertLciLca(other, "LCI", "1000.00", "2026-01-01", "2028-01-01");

        byte[] xlsx = download(token, url(2026, "xlsx"));

        for (String name : List.of(TREASURY, SAVINGS, PROCEEDS, PROCEEDS_BY_TYPE, LCI_LCA)) {
            assertThat(section(xlsx, name)).as(name).isEmpty();
        }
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
