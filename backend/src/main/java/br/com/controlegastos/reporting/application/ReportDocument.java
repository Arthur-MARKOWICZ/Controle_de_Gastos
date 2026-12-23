package br.com.controlegastos.reporting.application;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import org.apache.commons.compress.archivers.zip.Zip64Mode;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.openpdf.text.Document;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfWriter;

/**
 * Título, avisos e tabelas de um relatório. Células são texto ou número ({@link BigDecimal} é dinheiro,
 * {@link Integer} é contagem). Sem avisos, o XLSX começa direto no cabeçalho.
 */
public record ReportDocument(String filename, ReportFormat format, String title, List<String> notes,
                             List<Table> tables) {

    /** {@code emptyText} nulo deixa a tabela vazia só com o cabeçalho. */
    public record Table(String name, List<String> headers, List<List<Object>> rows, String emptyText) {

        public Table {
            headers = List.copyOf(headers);
            rows = rows.stream().map(List::copyOf).toList();
        }
    }

    private static final Locale PT_BR = Locale.forLanguageTag("pt-BR");
    private static final int NOTE_COLUMNS = 6;

    public ReportDocument {
        notes = List.copyOf(notes);
        tables = List.copyOf(tables);
    }

    /** Linhas da primeira tabela como texto: é o que o CSV (só dos relatórios de uma tabela) escreve. */
    public List<List<String>> rows() {
        return tables.getFirst().rows().stream()
                .map(row -> row.stream().map(value -> text(value, "0.00")).toList())
                .toList();
    }

    public byte[] toBytes() {
        try {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            writeTo(buffer);
            return buffer.toByteArray();
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    public void writeTo(OutputStream output) throws IOException {
        switch (format) {
            case CSV -> writeCsv(output);
            case XLSX -> writeXlsx(output);
            case PDF -> writePdf(output);
        }
    }

    private static String text(Object value, String moneyPattern) {
        if (value instanceof BigDecimal money) {
            return new DecimalFormat(moneyPattern, DecimalFormatSymbols.getInstance(PT_BR)).format(money);
        }
        return String.valueOf(value);
    }

    private void writeCsv(OutputStream output) throws IOException {
        output.write(0xEF);
        output.write(0xBB);
        output.write(0xBF);
        writeCsvLine(output, tables.getFirst().headers());
        for (List<String> row : rows()) writeCsvLine(output, row);
    }

    private void writeCsvLine(OutputStream output, List<String> values) throws IOException {
        String line = values.stream().map(this::csvField).collect(Collectors.joining(";")) + "\r\n";
        output.write(line.getBytes(StandardCharsets.UTF_8));
    }

    private String csvField(String value) {
        String safe = value == null ? "" : value;
        if (safe.contains(";") || safe.contains("\"") || safe.contains("\n") || safe.contains("\r")) {
            return "\"" + safe.replace("\"", "\"\"") + "\"";
        }
        return safe;
    }

    private void writeXlsx(OutputStream output) throws IOException {
        SXSSFWorkbook workbook = new SXSSFWorkbook(100);
        workbook.setCompressTempFiles(true);
        // com o ZIP64 padrão do POI o LibreOffice não abre o arquivo
        workbook.setZip64Mode(Zip64Mode.Never);
        try {
            CellStyle money = workbook.createCellStyle();
            money.setDataFormat(workbook.createDataFormat().getFormat("#,##0.00"));
            for (int index = 0; index < tables.size(); index++) {
                Table table = tables.get(index);
                Sheet sheet = workbook.createSheet(table.name());
                int row = index == 0 && !notes.isEmpty() ? writeNotes(workbook, sheet) : 0;
                writeSheetRow(sheet, row++, table.headers(), money);
                for (List<Object> values : table.rows()) writeSheetRow(sheet, row++, values, money);
                if (table.rows().isEmpty() && table.emptyText() != null) {
                    writeSheetRow(sheet, row, List.of(table.emptyText()), money);
                }
                for (int column = 0; column < table.headers().size(); column++) sheet.setColumnWidth(column, 28 * 256);
            }
            workbook.write(output);
        } finally {
            workbook.dispose();
            workbook.close();
        }
    }

    /** Título e avisos no topo da primeira aba; devolve a linha onde a tabela começa. */
    private int writeNotes(SXSSFWorkbook workbook, Sheet sheet) {
        CellStyle wrap = workbook.createCellStyle();
        wrap.setWrapText(true);
        wrap.setVerticalAlignment(org.apache.poi.ss.usermodel.VerticalAlignment.TOP);
        sheet.createRow(0).createCell(0).setCellValue(title);
        int index = 1;
        for (String note : notes) {
            var row = sheet.createRow(index);
            var cell = row.createCell(0);
            cell.setCellValue(note);
            cell.setCellStyle(wrap);
            // célula mesclada não ajusta a altura sozinha
            row.setHeightInPoints(16f * (1 + note.length() / 120));
            sheet.addMergedRegion(new CellRangeAddress(index, index, 0, NOTE_COLUMNS - 1));
            index++;
        }
        return index + 1;
    }

    private void writeSheetRow(Sheet sheet, int rowIndex, List<?> values, CellStyle money) {
        var row = sheet.createRow(rowIndex);
        for (int index = 0; index < values.size(); index++) {
            var cell = row.createCell(index);
            switch (values.get(index)) {
                // O POI só aceita double: conversão no último passo, sem aritmética.
                case BigDecimal amount -> {
                    cell.setCellValue(amount.doubleValue());
                    cell.setCellStyle(money);
                }
                case Integer count -> cell.setCellValue(count);
                case Object other -> cell.setCellValue(other.toString());
            }
        }
    }

    private void writePdf(OutputStream output) {
        Font heading = new Font(Font.HELVETICA, 14, Font.BOLD);
        Font section = new Font(Font.HELVETICA, 11, Font.BOLD);
        Font body = new Font(Font.HELVETICA, 9);
        Font header = new Font(Font.HELVETICA, 9, Font.BOLD);
        try (Document document = new Document(PageSize.A4.rotate())) {
            PdfWriter.getInstance(document, output);
            document.open();
            document.add(new Paragraph(title, heading));
            for (String note : notes) document.add(new Paragraph(note, body));
            for (Table table : tables) {
                int columns = table.headers().size();
                PdfPTable grid = new PdfPTable(columns);
                grid.setWidthPercentage(100);
                grid.setSpacingBefore(12);
                // o nome da seção é linha de cabeçalho: não fica órfão no fim da página
                grid.setHeaderRows(2);
                PdfPCell name = spanning(table.name(), section, columns);
                name.setBorder(Rectangle.NO_BORDER);
                name.setPaddingBottom(4);
                grid.addCell(name);
                table.headers().forEach(label -> grid.addCell(new Phrase(label, header)));
                for (List<Object> row : table.rows()) {
                    for (Object value : row) {
                        PdfPCell cell = new PdfPCell(new Phrase(text(value, "#,##0.00"), body));
                        if (!(value instanceof String)) cell.setHorizontalAlignment(Element.ALIGN_RIGHT);
                        grid.addCell(cell);
                    }
                }
                if (table.rows().isEmpty() && table.emptyText() != null) {
                    grid.addCell(spanning(table.emptyText(), body, columns));
                }
                document.add(grid);
            }
        }
    }

    private static PdfPCell spanning(String text, Font font, int columns) {
        PdfPCell cell = new PdfPCell(new Phrase(text, font));
        cell.setColspan(columns);
        return cell;
    }
}
