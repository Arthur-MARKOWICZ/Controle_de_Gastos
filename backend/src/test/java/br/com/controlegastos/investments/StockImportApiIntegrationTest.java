package br.com.controlegastos.investments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.support.FixedClockTestConfiguration;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.stream.IntStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

/**
 * Importação de lotes por planilha (spec investments/stock-import).
 * Relógio fixo: 2026-09-15 em America/Sao_Paulo.
 * {@code row} é o número da linha como a planilha mostra (cabeçalho = 1).
 */
@Import(FixedClockTestConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class StockImportApiIntegrationTest extends AbstractInvestmentsApiTest {

    private static final String STOCKS = API + "/stocks";
    private static final String IMPORT = STOCKS + "/import";
    private static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private static final Object[] HEADER = {"ticker", "quantidade", "preco_unitario", "data_compra", "tipo", "exemplo"};
    private static final LocalDate DATE = LocalDate.of(2026, 9, 1);

    // ---- modelo

    @Test
    @DisplayName("modelo traz os cabeçalhos, a linha de exemplo e as instruções em outra aba")
    void templateHasHeadersExampleAndInstructions() throws Exception {
        String titular = token("xlsx-modelo@example.com");

        byte[] template = template(titular);

        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(template))) {
            Sheet sheet = workbook.getSheetAt(0);
            DataFormatter format = new DataFormatter();
            List<String> headers = new ArrayList<>();
            sheet.getRow(0).forEach(cell -> headers.add(format.formatCellValue(cell)));
            assertThat(headers).containsExactly("ticker", "quantidade", "preco_unitario", "data_compra", "tipo",
                    "exemplo");
            assertThat(format.formatCellValue(sheet.getRow(1).getCell(5))).isEqualTo("sim");
            assertThat(workbook.getNumberOfSheets()).isGreaterThanOrEqualTo(2);
            assertThat(workbook.getSheetAt(1).getPhysicalNumberOfRows()).isPositive();
            List<String> instructions = new ArrayList<>();
            workbook.getSheetAt(1).forEach(row -> row.forEach(cell -> instructions.add(format.formatCellValue(cell))));
            assertThat(String.join(" ", instructions)).contains("fiagro");
        }
    }

    @Test
    void untouchedTemplateHasNoLinesNorRejections() throws Exception {
        String titular = token("xlsx-modelo-vazio@example.com");

        JsonNode lines = preview(titular, template(titular));

        assertThat(lines.size()).isZero();
    }

    // ---- prévia

    @Test
    void previewReportsValidAndInvalidLinesAndStoresNothing() throws Exception {
        String titular = token("xlsx-previa@example.com");

        JsonNode lines = preview(titular, sheet(
                row("PETR4", 100, "38.47", LocalDate.of(2026, 9, 3)),
                row("VALE3", 0, "60.00", DATE)));

        assertThat(lines.size()).isEqualTo(2);
        JsonNode valid = lines.get(0);
        assertThat(valid.get("row").asInt()).isEqualTo(2);
        assertThat(valid.get("status").asString()).isEqualTo("NEW");
        assertThat(valid.get("ticker").asString()).isEqualTo("PETR4");
        assertThat(valid.get("quantity").asLong()).isEqualTo(100);
        assertThat(valid.get("unitPrice").get("amount").asString()).isEqualTo("38.47");
        assertThat(valid.get("unitPrice").get("currency").asString()).isEqualTo("BRL");
        assertThat(valid.get("purchaseDate").asString()).isEqualTo("2026-09-03");
        assertThat(valid.get("assetType").asString()).isEqualTo("STOCK");
        assertThat(lines.get(1).get("row").asInt()).isEqualTo(3);
        assertThat(lines.get(1).get("status").asString()).isEqualTo("REJECTED");
        assertThat(lines.get(1).get("reason").asString()).isNotBlank();
        assertThat(lotCount("xlsx-previa@example.com")).isZero();
    }

    @Test
    @DisplayName("data como célula ou texto ISO e preço como número ou texto com ponto ou vírgula")
    void acceptsExcelCellTypes() throws Exception {
        String titular = token("xlsx-celulas@example.com");

        JsonNode lines = preview(titular, sheet(
                row(" petr4f ", 10, 38.47, DATE),
                row("PETR4", 10, "38.47", "2026-09-01"),
                row("PETR4", 10, "38,47", DATE),
                row("PETR4", 10, 10, LocalDate.of(2026, 9, 15))));

        assertThat(lines.size()).isEqualTo(4);
        for (int i = 0; i < 4; i++) {
            assertThat(lines.get(i).get("status").asString()).as("linha %d", i).isEqualTo("NEW");
            assertThat(lines.get(i).get("ticker").asString()).isEqualTo("PETR4");
        }
        for (int i = 0; i < 3; i++) {
            assertThat(lines.get(i).get("unitPrice").get("amount").asString()).isEqualTo("38.47");
            assertThat(lines.get(i).get("purchaseDate").asString()).isEqualTo("2026-09-01");
        }
        assertThat(lines.get(3).get("unitPrice").get("amount").asString()).isEqualTo("10.00");
        assertThat(lines.get(3).get("purchaseDate").asString()).isEqualTo("2026-09-15");
    }

    @Test
    void rejectsWhatManualRegistrationRejectsWithoutRounding() throws Exception {
        String titular = token("xlsx-regras@example.com");

        JsonNode lines = preview(titular, sheet(
                row("PETR", 1, "10.00", DATE),
                row("PETR4", 1, "10.00", LocalDate.of(2026, 9, 16)),
                row("PETR4", 1, 38.475, DATE),
                row("PETR4", 1, "38,475", DATE),
                row("PETR4", 1, 0, DATE),
                row("PETR4", 1, -1, DATE),
                row("PETR4", 1.5, "10.00", DATE),
                row("PETR4", -5, "10.00", DATE),
                row("PETR4", "abc", "10.00", DATE),
                row("PETR4", 1, "abc", DATE),
                row("PETR4", 1, "10.00", "01/09/2026"),
                row("PETR4", 1, "10.00", null),
                row(null, 1, "10.00", DATE)));

        assertThat(lines.size()).isEqualTo(13);
        for (JsonNode line : lines) {
            assertThat(line.get("status").asString()).as("linha %s", line.get("row")).isEqualTo("REJECTED");
            assertThat(line.get("reason").asString()).isNotBlank();
        }
        assertThat(lines.get(0).get("reason").asString()).isEqualTo("Ticker inválido");
        assertThat(lines.get(1).get("reason").asString()).isEqualTo("A data da compra não pode ser futura");
    }

    @Test
    void typeDefaultsToStockAndOnlyAcceptsAcaoFiiAndFiagro() throws Exception {
        String titular = token("xlsx-tipo@example.com");

        JsonNode lines = preview(titular, sheet(
                typed("PETR4", null), typed("PETR4", "acao"), typed("PETR4", "AÇÃO"),
                typed("MXRF11", "fii"), typed("MXRF11", "FII"), typed("SNAG11", "fiagro"), typed("SNAG11", "Fiagro"),
                typed("BOVA11", "etf")));

        List<String> types = IntStream.range(0, 7).mapToObj(i -> lines.get(i).get("assetType").asString()).toList();
        assertThat(types).containsExactly("STOCK", "STOCK", "STOCK", "FII", "FII", "FIAGRO", "FIAGRO");
        assertThat(lines.get(7).get("status").asString()).isEqualTo("REJECTED");
        assertThat(lines.get(7).get("reason").asString()).isNotBlank();
    }

    @Test
    void ignoresBlankAndExampleRowsKeepingSheetRowNumbers() throws Exception {
        String titular = token("xlsx-vazias@example.com");

        JsonNode lines = preview(titular, sheet(
                new Object[] {"PETR4", 1, "10.00", DATE, null, "sim"},
                new Object[] {},
                row("VALE3", 1, "60.00", DATE),
                new Object[] {"", "", "", "", "", ""}));

        assertThat(lines.size()).isEqualTo(1);
        assertThat(lines.get(0).get("row").asInt()).isEqualTo(4);
        assertThat(lines.get(0).get("ticker").asString()).isEqualTo("VALE3");
    }

    @Test
    void readsOnlyTheFirstSheetFindingColumnsByHeaderName() throws Exception {
        String titular = token("xlsx-colunas@example.com");
        byte[] content = workbook(
                List.<Object[]>of(new Object[] {"data_compra", "preco_unitario", "quantidade", "ticker"},
                        new Object[] {DATE, "10.00", 7, "PETR4"}),
                List.<Object[]>of(HEADER, row("VALE3", 1, "60.00", DATE)));

        JsonNode lines = preview(titular, content);

        assertThat(lines.size()).isEqualTo(1);
        assertThat(lines.get(0).get("ticker").asString()).isEqualTo("PETR4");
        assertThat(lines.get(0).get("quantity").asLong()).isEqualTo(7);
        assertThat(lines.get(0).get("status").asString()).isEqualTo("NEW");
    }

    // ---- duplicados

    @Test
    void sameFileSentAgainIsAllDuplicate() throws Exception {
        String titular = token("xlsx-reenvio@example.com");
        byte[] content = sheet(row("PETR4", 10, "30.00", DATE), row("VALE3", 1, "60.00", DATE));
        confirm(titular, confirmable(preview(titular, content), false)).andExpect(status().isOk());

        JsonNode again = preview(titular, content);

        assertThat(statuses(again)).containsExactly("DUPLICATE", "DUPLICATE");
    }

    @Test
    void eachExistingLotFlagsAtMostOneLine() throws Exception {
        String titular = token("xlsx-contagem@example.com");
        register(titular, "PETR4", 10, "30.00", "STOCK");

        JsonNode lines = preview(titular, sheet(
                row("PETR4", 10, "30.00", DATE), row("PETR4", 10, "30.00", DATE)));

        assertThat(statuses(lines)).containsExactlyInAnyOrder("DUPLICATE", "NEW");
    }

    @Test
    void equalLinesWithoutExistingLotAreDistinctPurchases() throws Exception {
        String titular = token("xlsx-distintas@example.com");

        JsonNode lines = preview(titular, sheet(
                row("PETR4", 10, "30.00", DATE), row("PETR4", 10, "30.00", DATE)));

        assertThat(statuses(lines)).containsExactly("NEW", "NEW");
    }

    @Test
    void duplicateKeyIsTickerQuantityPriceAndDateButNotType() throws Exception {
        String titular = token("xlsx-chave@example.com");
        register(titular, "PETR4", 10, "30.00", "FII");

        JsonNode lines = preview(titular, sheet(
                row("PETR4", 10, "30.00", DATE),
                row("VALE3", 10, "30.00", DATE),
                row("PETR4", 11, "30.00", DATE),
                row("PETR4", 10, "30.01", DATE),
                row("PETR4", 10, "30.00", LocalDate.of(2026, 9, 2))));

        assertThat(statuses(lines)).containsExactly("DUPLICATE", "NEW", "NEW", "NEW", "NEW");
    }

    @Test
    void anotherUsersLotIsNotADuplicate() throws Exception {
        String owner = token("xlsx-dup-a@example.com");
        String other = token("xlsx-dup-b@example.com");
        register(other, "PETR4", 10, "30.00", "STOCK");

        JsonNode lines = preview(owner, sheet(row("PETR4", 10, "30.00", DATE)));

        assertThat(statuses(lines)).containsExactly("NEW");
    }

    // ---- confirmação

    @Test
    void confirmationCreatesNewAndAcceptedDuplicate() throws Exception {
        String titular = token("xlsx-confirma@example.com");
        register(titular, "PETR4", 10, "30.00", "STOCK");

        JsonNode response = json(confirm(titular, List.of(
                line("PETR4", 10, "30.00", "STOCK", true),
                line("MXRF11", 5, "9.90", "FII", false)))
                .andExpect(status().isOk()).andReturn());

        assertThat(response.get("created").asInt()).isEqualTo(2);
        assertThat(response.get("skipped").asInt()).isZero();
        assertThat(lotCount("xlsx-confirma@example.com")).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT asset_type FROM stock_lot WHERE ticker = 'MXRF11' AND owner_id = ?",
                String.class, userId("xlsx-confirma@example.com"))).isEqualTo("FII");
    }

    @Test
    void duplicateWithoutAcceptanceIsSkipped() throws Exception {
        String titular = token("xlsx-ignora@example.com");
        register(titular, "PETR4", 10, "30.00", "STOCK");

        JsonNode response = json(confirm(titular, List.of(
                line("PETR4", 10, "30.00", "STOCK", false),
                line("PETR4", 10, "30.00", "STOCK", false)))
                .andExpect(status().isOk()).andReturn());

        assertThat(response.get("created").asInt()).isEqualTo(1);
        assertThat(response.get("skipped").asInt()).isEqualTo(1);
        assertThat(lotCount("xlsx-ignora@example.com")).isEqualTo(2);
    }

    @Test
    @DisplayName("o aceite consome o lote existente: a linha nova igual também é criada")
    void acceptedDuplicateDoesNotMakeItsTwinASecondDuplicate() throws Exception {
        String titular = token("xlsx-gemea@example.com");
        register(titular, "PETR4", 10, "30.00", "STOCK");

        JsonNode response = json(confirm(titular, List.of(
                line("PETR4", 10, "30.00", "STOCK", true),
                line("PETR4", 10, "30.00", "STOCK", false)))
                .andExpect(status().isOk()).andReturn());

        assertThat(response.get("created").asInt()).isEqualTo(2);
        assertThat(lotCount("xlsx-gemea@example.com")).isEqualTo(3);
    }

    @Test
    @DisplayName("matchOnly só conta para o casamento: a gêmea nova é criada e não entra em skipped")
    void matchOnlyLineAbsorbsTheExistingLotAndIsNeverCreated() throws Exception {
        String titular = token("xlsx-acompanha@example.com");
        register(titular, "PETR4", 10, "30.00", "STOCK");

        JsonNode response = json(confirm(titular, List.of(
                line("PETR4", 10, "30.00", "STOCK", false),
                matchOnly(line("PETR4", 10, "30.00", "STOCK", false))))
                .andExpect(status().isOk()).andReturn());

        assertThat(response.get("created").asInt()).isEqualTo(1);
        assertThat(response.get("skipped").asInt()).isZero();
        assertThat(lotCount("xlsx-acompanha@example.com")).isEqualTo(2);
    }

    @Test
    @DisplayName("lote excluído entre a prévia e a confirmação não faz a linha matchOnly ser criada")
    void matchOnlyLineIsNotCreatedWhenTheLotWasDeletedAfterThePreview() throws Exception {
        String titular = token("xlsx-excluido@example.com");
        register(titular, "PETR4", 10, "30.00", "STOCK");
        byte[] content = sheet(row("PETR4", 10, "30.00", DATE), row("PETR4", 10, "30.00", DATE));
        assertThat(statuses(preview(titular, content))).containsExactly("DUPLICATE", "NEW");
        jdbc.update("DELETE FROM stock_lot WHERE owner_id = ?", userId("xlsx-excluido@example.com"));
        Map<String, Object> unchecked = matchOnly(line("PETR4", 10, "30.00", "STOCK", true));

        JsonNode response = json(confirm(titular, List.of(unchecked, line("PETR4", 10, "30.00", "STOCK", false)))
                .andExpect(status().isOk()).andReturn());

        assertThat(response.get("created").asInt()).isEqualTo(1);
        assertThat(response.get("skipped").asInt()).isZero();
        assertThat(lotCount("xlsx-excluido@example.com")).isOne();
    }

    @Test
    void matchOnlyMustBeBoolean() throws Exception {
        String titular = token("xlsx-matchonly-tipo@example.com");
        Map<String, Object> bad = line("PETR4", 10, "30.00", "STOCK", false);
        bad.put("matchOnly", "sim");

        confirm(titular, List.of(bad)).andExpect(status().isBadRequest());

        assertThat(lotCount("xlsx-matchonly-tipo@example.com")).isZero();
    }

    @Test
    void repeatedConfirmationCreatesTheLotsOnce() throws Exception {
        String titular = token("xlsx-repete@example.com");
        List<Map<String, Object>> request = List.of(
                line("PETR4", 10, "30.00", "STOCK", false), line("VALE3", 1, "60.00", "STOCK", false));
        confirm(titular, request).andExpect(status().isOk());

        JsonNode response = json(confirm(titular, request).andExpect(status().isOk()).andReturn());

        assertThat(response.get("created").asInt()).isZero();
        assertThat(response.get("skipped").asInt()).isEqualTo(2);
        assertThat(lotCount("xlsx-repete@example.com")).isEqualTo(2);
    }

    @Test
    void simultaneousConfirmationsCreateTheLotsOnce() throws Exception {
        String titular = token("xlsx-corrida@example.com");
        List<Map<String, Object>> request = IntStream.range(1, 51)
                .mapToObj(i -> line("PETR4", i, "30.00", "STOCK", false)).toList();
        CyclicBarrier barrier = new CyclicBarrier(2);

        List<CompletableFuture<Integer>> calls = IntStream.range(0, 2)
                .mapToObj(i -> CompletableFuture.supplyAsync(() -> {
                    try {
                        barrier.await();
                        return confirm(titular, request).andReturn().getResponse().getStatus();
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                }))
                .toList();

        assertThat(calls.stream().map(CompletableFuture::join).toList()).containsExactly(200, 200);
        assertThat(lotCount("xlsx-corrida@example.com")).isEqualTo(50);
    }

    @Test
    void oneInvalidLineAtConfirmationCreatesNothing() throws Exception {
        String titular = token("xlsx-atomico@example.com");
        Map<String, Object> good = line("PETR4", 10, "30.00", "STOCK", false);

        for (var change : List.<Map.Entry<String, Object>>of(
                Map.entry("ticker", "PETR"),
                Map.entry("quantity", 0),
                Map.entry("quantity", 1.5),
                Map.entry("unitPrice", money("0.00")),
                Map.entry("unitPrice", money("1.234")),
                Map.entry("purchaseDate", "2026-09-16"),
                Map.entry("purchaseDate", "01/09/2026"),
                Map.entry("assetType", "ETF"))) {
            Map<String, Object> bad = line("VALE3", 1, "60.00", "STOCK", false);
            bad.put(change.getKey(), change.getValue());

            confirm(titular, List.of(good, bad)).andExpect(status().isBadRequest());

            assertThat(lotCount("xlsx-atomico@example.com")).as("linha com %s", change).isZero();
        }
        for (String field : List.of("ticker", "quantity", "unitPrice", "purchaseDate")) {
            Map<String, Object> bad = line("VALE3", 1, "60.00", "STOCK", false);
            bad.remove(field);

            confirm(titular, List.of(good, bad)).andExpect(status().isBadRequest());

            assertThat(lotCount("xlsx-atomico@example.com")).as("sem %s", field).isZero();
        }
    }

    @Test
    void confirmationCreatesNoLedgerEntry() throws Exception {
        String titular = token("xlsx-orcamento@example.com");

        confirm(titular, List.of(line("PETR4", 10, "30.00", "STOCK", false))).andExpect(status().isOk());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM ledger_entry WHERE owner_id = ?", Integer.class,
                userId("xlsx-orcamento@example.com"))).isZero();
    }

    // ---- limites e erros

    @Test
    void acceptsExactly500FilledLines() throws Exception {
        String titular = token("xlsx-500@example.com");
        Object[][] rows = IntStream.range(1, 501).mapToObj(i -> row("PETR4", i, "1.00", DATE))
                .toArray(Object[][]::new);

        JsonNode lines = preview(titular, sheet(rows));
        JsonNode response = json(confirm(titular, confirmable(lines, false))
                .andExpect(status().isOk()).andReturn());

        assertThat(lines.size()).isEqualTo(500);
        assertThat(response.get("created").asInt()).isEqualTo(500);
    }

    @Test
    void refuses501LinesInPreviewAndInConfirmation() throws Exception {
        String titular = token("xlsx-501@example.com");
        Object[][] rows = IntStream.range(1, 502).mapToObj(i -> row("PETR4", i, "1.00", DATE))
                .toArray(Object[][]::new);

        JsonNode problem = refused(titular, sheet(rows));
        confirm(titular, IntStream.range(1, 502).mapToObj(i -> line("PETR4", i, "1.00", "STOCK", false)).toList())
                .andExpect(status().isBadRequest());

        assertThat(problem.get("detail").asString()).contains("500");
        assertThat(lotCount("xlsx-501@example.com")).isZero();
    }

    @Test
    void fileAbove512KbResponds413() throws Exception {
        String titular = token("xlsx-grande@example.com");

        MvcResult result = upload(titular, new byte[512 * 1024 + 1]).andExpect(status().is(413)).andReturn();

        assertThat(json(result).get("detail").asString()).contains("512");
    }

    @Test
    void refusesFilesThatAreNotAnXlsxSayingWhy() throws Exception {
        String titular = token("xlsx-formato@example.com");
        ByteArrayOutputStream plainZip = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(plainZip)) {
            zip.putNextEntry(new ZipEntry("a.txt"));
            zip.write("a".getBytes(StandardCharsets.UTF_8));
        }

        for (byte[] content : List.of(
                "ticker,quantidade,preco_unitario,data_compra\nPETR4,1,10.00,2026-09-01\n"
                        .getBytes(StandardCharsets.UTF_8),
                new byte[0],
                plainZip.toByteArray())) {
            assertThat(refused(titular, content).get("detail").asString()).isNotBlank();
        }
        assertThat(lotCount("xlsx-formato@example.com")).isZero();
    }

    @Test
    void refusesMissingRequiredColumnNamingIt() throws Exception {
        String titular = token("xlsx-sem-coluna@example.com");

        for (String missing : List.of("ticker", "quantidade", "preco_unitario", "data_compra")) {
            Object[] header = Arrays.stream(HEADER).filter(name -> !name.equals(missing)).toArray();

            JsonNode problem = refused(titular, workbook(Collections.singletonList(header)));

            assertThat(problem.get("detail").asString()).contains(missing);
        }
    }

    @Test
    @DisplayName("recusa arquivo pequeno que se expande além de 5 MB")
    void refusesZipThatExpandsTooMuch() throws Exception {
        String titular = token("xlsx-bomba@example.com");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(sheet(row("PETR4", 1, "1.00", DATE))));
             ZipOutputStream out = new ZipOutputStream(bytes)) {
            for (ZipEntry entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
                out.putNextEntry(new ZipEntry(entry.getName()));
                in.transferTo(out);
            }
            out.putNextEntry(new ZipEntry("xl/media/enchimento.bin"));
            out.write(new byte[6 * 1024 * 1024]);
        }
        assertThat(bytes.size()).isLessThan(512 * 1024);

        refused(titular, bytes.toByteArray());
    }

    @Test
    @DisplayName("xlsx que abre mas tem célula corrompida é arquivo inválido, sem logar o conteúdo")
    void corruptedCellsAreAnInvalidFile(CapturedOutput output) throws Exception {
        String titular = token("xlsx-corrompido@example.com");
        String header = "<row r=\"1\">" + inline("A1", "ticker") + inline("B1", "quantidade")
                + inline("C1", "preco_unitario") + inline("D1", "data_compra") + "</row>";
        int start = output.getAll().length();

        for (String row : List.of(
                // índice de texto compartilhado que não existe
                "<row r=\"2\"><c r=\"A2\" t=\"s\"><v>999999</v></c></row>",
                // célula numérica com texto
                "<row r=\"2\">" + inline("A2", "PETR4") + "<c r=\"B2\"><v>ZZQX3</v></c></row>")) {
            JsonNode problem = refused(titular, withFirstSheet(header + row));

            assertThat(problem.get("detail").asString()).isEqualTo("O arquivo não é uma planilha xlsx válida");
        }

        assertThat(output.getAll().substring(start)).doesNotContain("ZZQX3").doesNotContain("999999");
    }

    // ---- autorização e privacidade

    @Test
    void unauthenticatedCallsRespond401() throws Exception {
        mockMvc.perform(get(IMPORT + "/template")).andExpect(status().isUnauthorized());
        mockMvc.perform(multipart(IMPORT + "/preview").file(file(sheet(row("PETR4", 1, "1.00", DATE)))))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post(IMPORT).contentType(MediaType.APPLICATION_JSON).content("{\"lines\":[]}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void envelopeParticipantImportsOnlyIntoOwnPortfolio() throws Exception {
        String owner = verified("xlsx-verba-a@example.com");
        String participant = verified("xlsx-verba-b@example.com");
        String envelope = json(postAs(owner, "/api/v1/envelopes",
                Map.of("name", "Casa", "purpose", "LIMIT", "baseAmount", money("100.00")))
                .andExpect(status().isCreated()).andReturn()).get("id").asString();
        postAs(owner, "/api/v1/envelopes/" + envelope + "/participants", Map.of("email", "xlsx-verba-b@example.com"))
                .andExpect(status().isCreated());

        confirm(participant, List.of(line("PETR4", 1, "10.00", "STOCK", false))).andExpect(status().isOk());

        assertThat(lotCount("xlsx-verba-b@example.com")).isOne();
        assertThat(lotCount("xlsx-verba-a@example.com")).isZero();
    }

    @Test
    void logsHaveNoFileNameTickerQuantityNorValue(CapturedOutput output) throws Exception {
        String titular = token("xlsx-log@example.com");
        int start = output.getAll().length();

        JsonNode lines = preview(titular, sheet(row("ZZQX3", 918273, "987.65", DATE)));
        confirm(titular, confirmable(lines, false)).andExpect(status().isOk());
        refused(titular, "ZZQX3;918273;987,65".getBytes(StandardCharsets.UTF_8));
        Map<String, Object> bad = line("ZZQX3", 918273, "987.65", "STOCK", false);
        bad.put("purchaseDate", "ZZQX3 918273 987,65");
        confirm(titular, List.of(bad)).andExpect(status().isBadRequest());

        assertThat(output.getAll().substring(start))
                .doesNotContain("carteira-sigilosa.xlsx")
                .doesNotContain("ZZQX3")
                .doesNotContain("918273")
                .doesNotContain("987.65")
                .doesNotContain("987,65");
    }

    // ---- apoio

    private String verified(String email) throws Exception {
        String token = token(email);
        jdbc.update("UPDATE user_account SET email_verified_at = now() WHERE email_normalized = ?", email);
        return token;
    }

    private static Object[] row(Object ticker, Object quantity, Object price, Object date) {
        return new Object[] {ticker, quantity, price, date};
    }

    private static Object[] typed(String ticker, String type) {
        return new Object[] {ticker, 1, "10.00", DATE, type};
    }

    private static byte[] sheet(Object[]... rows) throws IOException {
        List<Object[]> all = new ArrayList<>();
        all.add(HEADER);
        all.addAll(Arrays.asList(rows));
        return workbook(all);
    }

    /** Uma aba por lista; {@code LocalDate} vira célula de data e número vira célula numérica. */
    @SafeVarargs
    private static byte[] workbook(List<Object[]>... sheets) throws IOException {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle date = workbook.createCellStyle();
            date.setDataFormat(workbook.createDataFormat().getFormat("yyyy-mm-dd"));
            for (List<Object[]> rows : sheets) {
                Sheet sheet = workbook.createSheet();
                for (int r = 0; r < rows.size(); r++) {
                    Row row = sheet.createRow(r);
                    for (int c = 0; c < rows.get(r).length; c++) {
                        Object value = rows.get(r)[c];
                        if (value == null) continue;
                        Cell cell = row.createCell(c);
                        if (value instanceof Number number) {
                            cell.setCellValue(number.doubleValue());
                        } else if (value instanceof LocalDate day) {
                            cell.setCellValue(day);
                            cell.setCellStyle(date);
                        } else {
                            cell.setCellValue(value.toString());
                        }
                    }
                }
            }
            workbook.write(out);
            return out.toByteArray();
        }
    }

    private byte[] template(String token) throws Exception {
        // o app Android pede sempre application/json, também no download
        MvcResult result = mockMvc.perform(get(IMPORT + "/template").header("Authorization", "Bearer " + token)
                .accept(MediaType.APPLICATION_JSON)).andExpect(status().isOk()).andReturn();
        assertThat(result.getResponse().getContentType()).startsWith(XLSX);
        assertThat(result.getResponse().getHeader("Content-Disposition")).contains(".xlsx");
        return result.getResponse().getContentAsByteArray();
    }

    private static MockMultipartFile file(byte[] content) {
        return new MockMultipartFile("file", "carteira-sigilosa.xlsx", XLSX, content);
    }

    private ResultActions upload(String token, byte[] content) throws Exception {
        return mockMvc.perform(multipart(IMPORT + "/preview").file(file(content))
                .header("Authorization", "Bearer " + token));
    }

    private JsonNode preview(String token, byte[] content) throws Exception {
        return json(upload(token, content).andExpect(status().isOk()).andReturn()).get("lines");
    }

    private JsonNode refused(String token, byte[] content) throws Exception {
        return json(upload(token, content).andExpect(status().isBadRequest()).andReturn());
    }

    private static Map<String, Object> line(String ticker, long quantity, String price, String type,
                                            boolean acceptDuplicate) {
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("ticker", ticker);
        line.put("quantity", quantity);
        line.put("unitPrice", money(price));
        line.put("purchaseDate", "2026-09-01");
        line.put("assetType", type);
        line.put("acceptDuplicate", acceptDuplicate);
        return line;
    }

    private static Map<String, Object> matchOnly(Map<String, Object> line) {
        line.put("matchOnly", true);
        return line;
    }

    private static String inline(String cell, String text) {
        return "<c r=\"" + cell + "\" t=\"inlineStr\"><is><t>" + text + "</t></is></c>";
    }

    /** Planilha válida com o XML das linhas da primeira aba trocado. */
    private static byte[] withFirstSheet(String rows) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(sheet()));
             ZipOutputStream out = new ZipOutputStream(bytes)) {
            for (ZipEntry entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
                out.putNextEntry(new ZipEntry(entry.getName()));
                if (entry.getName().equals("xl/worksheets/sheet1.xml")) {
                    out.write(("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
                            + "<sheetData>" + rows + "</sheetData></worksheet>").getBytes(StandardCharsets.UTF_8));
                } else {
                    in.transferTo(out);
                }
            }
        }
        return bytes.toByteArray();
    }

    private static List<Map<String, Object>> confirmable(JsonNode lines, boolean acceptDuplicate) {
        List<Map<String, Object>> request = new ArrayList<>();
        for (JsonNode source : lines) {
            Map<String, Object> line = line(source.get("ticker").asString(), source.get("quantity").asLong(),
                    source.get("unitPrice").get("amount").asString(), source.get("assetType").asString(),
                    acceptDuplicate);
            line.put("purchaseDate", source.get("purchaseDate").asString());
            request.add(line);
        }
        return request;
    }

    private ResultActions confirm(String token, List<Map<String, Object>> lines) throws Exception {
        return postAs(token, IMPORT, Map.of("lines", lines));
    }

    private static List<String> statuses(JsonNode lines) {
        List<String> statuses = new ArrayList<>();
        lines.forEach(line -> statuses.add(line.get("status").asString()));
        return statuses;
    }

    private void register(String token, String ticker, long quantity, String price, String type) throws Exception {
        create(token, STOCKS, Map.of("ticker", ticker, "quantity", quantity, "unitPrice", money(price),
                "purchaseDate", "2026-09-01", "assetType", type));
    }

    private UUID userId(String email) {
        return jdbc.queryForObject("SELECT id FROM user_account WHERE email_normalized = ?", UUID.class, email);
    }

    private int lotCount(String email) {
        return jdbc.queryForObject("SELECT count(*) FROM stock_lot WHERE owner_id = ?", Integer.class, userId(email));
    }
}
