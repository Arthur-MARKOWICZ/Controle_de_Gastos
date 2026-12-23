package br.com.controlegastos.support;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

/** Dados sintéticos e leitura de XLSX/PDF para os testes dos relatórios (dirigidos pela API). */
public abstract class AbstractReportFilesApiTest extends AbstractSubscriptionsApiTest {

    protected UUID userId(String email) {
        return jdbc.queryForObject("SELECT id FROM user_account WHERE email_normalized = ?", UUID.class, email);
    }

    protected UUID insertEnvelope(UUID owner, String name, boolean wealth) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO envelope(id, owner_id, name, purpose, base_amount, wealth_allocation, created_at, version)"
                        + " VALUES (?, ?, ?, 'LIMIT', 5000.00, ?, ?, 0)",
                id, owner, name, wealth, Timestamp.from(Instant.parse("2025-01-02T12:00:00Z")));
        return id;
    }

    protected void insertEntry(UUID envelope, UUID owner, String kind, String amount, String date) {
        jdbc.update("INSERT INTO ledger_entry(id, envelope_id, owner_id, author_id, amount, kind, occurred_at, created_at)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                UUID.randomUUID(), envelope, owner, owner, new BigDecimal(amount), kind,
                Date.valueOf(LocalDate.parse(date)), Timestamp.from(Instant.now()));
    }

    protected void addParticipant(UUID envelope, UUID participant, UUID owner, String profile) {
        jdbc.update("INSERT INTO envelope_participant(envelope_id, user_id, added_at, added_by, profile)"
                        + " VALUES (?, ?, ?, ?, ?)",
                envelope, participant, Timestamp.from(Instant.now()), owner, profile);
    }

    protected void insertMonthlyIncome(UUID owner, String firstDayOfMonth, String amount) {
        jdbc.update("INSERT INTO monthly_income(owner_id, effective_month, amount, updated_at) VALUES (?, ?, ?, ?)",
                owner, Date.valueOf(firstDayOfMonth), new BigDecimal(amount), Timestamp.from(Instant.now()));
    }

    protected void insertExtraIncome(UUID owner, String amount, String description, String date, boolean deleted) {
        LocalDate day = LocalDate.parse(date);
        jdbc.update("INSERT INTO income_entry(id, owner_id, amount, description, occurred_on, competence, created_at,"
                        + " deleted_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                UUID.randomUUID(), owner, new BigDecimal(amount), description, Date.valueOf(day),
                Date.valueOf(day.withDayOfMonth(1)), Timestamp.from(Instant.now()),
                deleted ? Timestamp.from(Instant.now()) : null);
    }

    protected void insertStockLot(UUID owner, String ticker, long quantity, String unitPrice, String date) {
        jdbc.update("INSERT INTO stock_lot(id, owner_id, ticker, quantity, unit_price, purchase_date, created_at)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?)",
                UUID.randomUUID(), owner, ticker, quantity, new BigDecimal(unitPrice), Date.valueOf(date),
                Timestamp.from(Instant.now()));
    }

    /** CDB prefixado a 10% ao ano. */
    protected void insertCdb(UUID owner, String principal, String start, String maturity) {
        jdbc.update("INSERT INTO cdb_position(id, owner_id, principal, indexer, annual_rate, start_date, maturity_date,"
                        + " created_at) VALUES (?, ?, ?, 'PREFIXED', 0.1000, ?, ?, ?)",
                UUID.randomUUID(), owner, new BigDecimal(principal), Date.valueOf(start), Date.valueOf(maturity),
                Timestamp.from(Instant.now()));
    }

    protected byte[] download(String token, String url) throws Exception {
        return getAs(token, url).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
    }

    protected static Workbook workbook(byte[] bytes) throws IOException {
        return WorkbookFactory.create(new ByteArrayInputStream(bytes));
    }

    /**
     * Linhas (coluna → célula) de toda tabela cujo cabeçalho tem as colunas pedidas, em qualquer aba.
     * A tabela termina na primeira linha sem valor na primeira coluna do cabeçalho.
     */
    protected static List<Map<String, Cell>> table(Workbook workbook, String... columns) {
        List<Map<String, Cell>> rows = new ArrayList<>();
        for (Sheet sheet : workbook) {
            Map<Integer, String> header = null;
            for (int index = 0; index <= sheet.getLastRowNum(); index++) {
                Row row = sheet.getRow(index);
                Map<Integer, String> candidate = new HashMap<>();
                if (row != null) {
                    for (Cell cell : row) {
                        if (cell.getCellType() == CellType.STRING) candidate.put(cell.getColumnIndex(), cell.getStringCellValue());
                    }
                }
                if (candidate.values().containsAll(List.of(columns))) {
                    header = candidate;
                } else if (header != null) {
                    int first = header.keySet().stream().min(Integer::compare).orElseThrow();
                    if (row == null || row.getCell(first) == null || row.getCell(first).getCellType() == CellType.BLANK) {
                        header = null;
                        continue;
                    }
                    Map<String, Cell> values = new HashMap<>();
                    header.forEach((column, name) -> values.put(name, row.getCell(column)));
                    rows.add(values);
                }
            }
        }
        return rows;
    }

    protected static double number(Map<String, Cell> row, String column) {
        Cell cell = row.get(column);
        if (cell.getCellType() != CellType.NUMERIC) throw new AssertionError(column + " não é numérica: " + cell);
        return cell.getNumericCellValue();
    }

    protected static String text(Map<String, Cell> row, String column) {
        return row.get(column).getStringCellValue();
    }

    /** Todo o texto da planilha, com números em duas casas. */
    protected static String allText(Workbook workbook) {
        StringBuilder text = new StringBuilder();
        for (Sheet sheet : workbook) {
            for (Row row : sheet) {
                for (Cell cell : row) {
                    text.append(cell.getCellType() == CellType.NUMERIC
                            ? BigDecimal.valueOf(cell.getNumericCellValue()).setScale(2, java.math.RoundingMode.HALF_EVEN).toPlainString()
                            : cell.toString()).append('\n');
                }
            }
        }
        return text.toString();
    }

    protected static List<String> pdfPages(byte[] bytes) throws IOException {
        PdfReader reader = new PdfReader(bytes);
        try {
            PdfTextExtractor extractor = new PdfTextExtractor(reader);
            List<String> pages = new ArrayList<>();
            for (int page = 1; page <= reader.getNumberOfPages(); page++) {
                pages.add(extractor.getTextFromPage(page).replaceAll("\\s+", " "));
            }
            return pages;
        } finally {
            reader.close();
        }
    }
}
