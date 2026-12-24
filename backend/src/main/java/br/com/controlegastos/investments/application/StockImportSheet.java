package br.com.controlegastos.investments.application;

import br.com.controlegastos.investments.domain.AssetType;
import br.com.controlegastos.investments.domain.B3Ticker;
import br.com.controlegastos.shared.money.Money;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.zip.ZipInputStream;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.NumberToTextConverter;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.STCellType;

/** Planilha-modelo e leitura dela (ADR-0049). Cabeçalhos e parser juntos para não divergirem. */
final class StockImportSheet {

    static final int MAX_LINES = 500;
    static final String TOO_MANY_LINES = "A planilha pode ter no máximo 500 linhas de dados";

    private static final long MAX_EXPANDED_BYTES = 5 * 1024 * 1024;
    private static final List<String> HEADERS =
            List.of("ticker", "quantidade", "preco_unitario", "data_compra", "tipo", "exemplo");
    private static final List<String> REQUIRED = HEADERS.subList(0, 4);
    private static final List<String> DATA = HEADERS.subList(0, 5);
    private static final String NOT_XLSX = "O arquivo não é uma planilha xlsx válida";

    private StockImportSheet() {
    }

    /** Linha preenchida: {@code command} quando legível, senão {@code reason}. */
    record Line(int row, StockLotService.Command command, String reason) { }

    static byte[] template() {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle date = workbook.createCellStyle();
            date.setDataFormat(workbook.createDataFormat().getFormat("yyyy-mm-dd"));
            Sheet lots = workbook.createSheet("Lotes");
            Row header = lots.createRow(0);
            for (int i = 0; i < HEADERS.size(); i++) {
                header.createCell(i).setCellValue(HEADERS.get(i));
                lots.setColumnWidth(i, 18 * 256);
            }
            lots.setDefaultColumnStyle(3, date);
            Row example = lots.createRow(1);
            example.createCell(0).setCellValue("PETR4");
            example.createCell(1).setCellValue(100);
            example.createCell(2).setCellValue(38.47);
            Cell day = example.createCell(3);
            day.setCellValue(LocalDate.of(2026, 1, 15));
            day.setCellStyle(date);
            example.createCell(4).setCellValue("acao");
            example.createCell(5).setCellValue("sim");

            Sheet help = workbook.createSheet("Instruções");
            List<String> instructions = List.of(
                    "Preencha a aba Lotes com uma compra por linha e salve como xlsx.",
                    "ticker: código na B3, como PETR4 ou MXRF11.",
                    "quantidade: número inteiro maior que zero.",
                    "preco_unitario: preço de uma unidade em reais, com até duas casas.",
                    "data_compra: data da compra (AAAA-MM-DD), sem ser futura.",
                    "tipo: acao (padrão, se vazio), fii ou fiagro.",
                    "Linhas com exemplo = sim são ignoradas.");
            for (int i = 0; i < instructions.size(); i++) {
                help.createRow(i).createCell(0).setCellValue(instructions.get(i));
            }
            help.setColumnWidth(0, 80 * 256);
            workbook.write(out);
            return out.toByteArray();
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    /**
     * @param validate regra do domínio aplicada a cada linha legível; a mensagem vira o motivo
     */
    static List<Line> parse(byte[] content, Consumer<StockLotService.Command> validate) {
        requireSafeSize(content);
        try (XSSFWorkbook workbook = open(content)) {
            Sheet sheet = workbook.getSheetAt(0);
            requireSharedStrings(sheet, workbook.getSharedStringSource().getSharedStringItems().size());
            Map<String, Integer> columns = columns(sheet.getRow(0));
            List<Line> lines = new ArrayList<>();
            for (Row row : sheet) {
                if (row.getRowNum() == 0
                        || DATA.stream().allMatch(name -> text(cell(row, columns, name)).isEmpty())
                        || text(cell(row, columns, "exemplo")).equalsIgnoreCase("sim")) {
                    continue;
                }
                if (lines.size() == MAX_LINES) throw new StockImportException(TOO_MANY_LINES);
                lines.add(line(row, columns, validate));
            }
            return lines;
        } catch (StockImportException exception) {
            throw exception;
        } catch (IOException | RuntimeException corrupted) {
            // Abriu, mas o conteúdo está corrompido: a mensagem do POI pode citar células, então não sobe nem vai a log.
            throw new StockImportException(NOT_XLSX);
        }
    }

    /** 512 KB comprimidos podem virar um DOM grande demais: mede o tamanho real antes de abrir. */
    private static void requireSafeSize(byte[] content) {
        long total = 0;
        byte[] buffer = new byte[8192];
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(content))) {
            while (zip.getNextEntry() != null) {
                for (int read = zip.read(buffer); read >= 0; read = zip.read(buffer)) {
                    total += read;
                    if (total > MAX_EXPANDED_BYTES) {
                        throw new StockImportException("A planilha é grande demais depois de descompactada");
                    }
                }
            }
        } catch (IOException exception) {
            throw new StockImportException(NOT_XLSX);
        }
    }

    /** Índice de texto inexistente o POI lê como vazio e loga o valor da célula: recusa antes de ler. */
    private static void requireSharedStrings(Sheet sheet, int count) {
        for (Row row : sheet) {
            for (Cell cell : row) {
                var xml = ((XSSFCell) cell).getCTCell();
                if (xml.getT() == STCellType.S && xml.isSetV()) {
                    int index = Integer.parseInt(xml.getV());
                    if (index < 0 || index >= count) throw new StockImportException(NOT_XLSX);
                }
            }
        }
    }

    private static XSSFWorkbook open(byte[] content) {
        try {
            XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(content));
            if (workbook.getNumberOfSheets() == 0) throw new StockImportException(NOT_XLSX);
            return workbook;
        } catch (IOException | RuntimeException exception) {
            // O POI recusa o que não é xlsx com exceções variadas; a mensagem dele não interessa ao titular.
            throw new StockImportException(NOT_XLSX);
        }
    }

    private static Map<String, Integer> columns(Row header) {
        Map<String, Integer> columns = new HashMap<>();
        if (header != null) {
            header.forEach(cell -> columns.putIfAbsent(
                    text(cell).toLowerCase(Locale.ROOT), cell.getColumnIndex()));
        }
        for (String name : REQUIRED) {
            if (!columns.containsKey(name)) throw new StockImportException("Falta a coluna " + name);
        }
        return columns;
    }

    private static Line line(Row row, Map<String, Integer> columns, Consumer<StockLotService.Command> validate) {
        int number = row.getRowNum() + 1;
        try {
            var command = new StockLotService.Command(
                    B3Ticker.of(text(cell(row, columns, "ticker"))),
                    quantity(cell(row, columns, "quantidade")),
                    price(cell(row, columns, "preco_unitario")),
                    date(cell(row, columns, "data_compra")),
                    assetType(text(cell(row, columns, "tipo"))));
            validate.accept(command);
            return new Line(number, command, null);
        } catch (NumberFormatException corrupted) {
            throw corrupted; // só o POI lança aqui: número ilegível é arquivo corrompido, não linha recusada
        } catch (IllegalArgumentException rejected) {
            return new Line(number, null, rejected.getMessage());
        }
    }

    private static Cell cell(Row row, Map<String, Integer> columns, String name) {
        Integer index = columns.get(name);
        return index == null ? null : row.getCell(index);
    }

    private static CellType type(Cell cell) {
        if (cell == null) return CellType.BLANK;
        return cell.getCellType() == CellType.FORMULA ? cell.getCachedFormulaResultType() : cell.getCellType();
    }

    private static String text(Cell cell) {
        return switch (type(cell)) {
            case STRING -> cell.getStringCellValue().strip();
            case NUMERIC -> NumberToTextConverter.toText(cell.getNumericCellValue());
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
            case ERROR -> "#ERRO";
            default -> "";
        };
    }

    private static long quantity(Cell cell) {
        String message = "A quantidade deve ser um número inteiro";
        if (type(cell) == CellType.NUMERIC) {
            try {
                return BigDecimal.valueOf(cell.getNumericCellValue()).longValueExact();
            } catch (ArithmeticException exception) {
                throw new IllegalArgumentException(message, exception);
            }
        }
        String text = text(cell);
        if (!text.matches("-?\\d{1,18}")) throw new IllegalArgumentException(message);
        return Long.parseLong(text);
    }

    /** O {@code double} é só o armazenamento do Excel: {@code valueOf} devolve o que foi digitado. */
    private static Money price(Cell cell) {
        if (type(cell) == CellType.NUMERIC) return Money.brl(BigDecimal.valueOf(cell.getNumericCellValue()));
        String text = text(cell);
        // Sem separador de milhar: "1.000" seria lido como 1,00.
        if (!text.matches("-?\\d{1,17}([.,]\\d{1,2})?")) {
            throw new IllegalArgumentException("O preço unitário deve ser um valor com até duas casas decimais");
        }
        return Money.brl(text.replace(',', '.'));
    }

    private static LocalDate date(Cell cell) {
        String message = "Informe a data da compra como data ou no formato AAAA-MM-DD";
        if (type(cell) == CellType.NUMERIC) {
            if (!DateUtil.isCellDateFormatted(cell)) throw new IllegalArgumentException(message);
            return cell.getLocalDateTimeCellValue().toLocalDate();
        }
        try {
            return LocalDate.parse(text(cell));
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException(message, exception);
        }
    }

    private static AssetType assetType(String text) {
        return switch (text.toLowerCase(Locale.ROOT)) {
            case "", "acao", "ação" -> AssetType.STOCK;
            case "fii" -> AssetType.FII;
            case "fiagro" -> AssetType.FIAGRO;
            default -> throw new IllegalArgumentException("O tipo deve ser acao, fii ou fiagro");
        };
    }
}
