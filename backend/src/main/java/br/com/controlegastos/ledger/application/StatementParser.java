package br.com.controlegastos.ledger.application;

import br.com.controlegastos.shared.money.Money;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.web.util.HtmlUtils;

/**
 * Leitura do subconjunto de OFX (SGML e XML) e CSV que a importação precisa (ADR-0044).
 * O OFX é lido por marcação, sem parser de XML, portanto sem risco de XXE.
 */
public final class StatementParser {

    static final int MAX_TRANSACTIONS = 1000;

    private static final List<String> DATE_HEADERS = List.of("data", "date");
    private static final List<String> DESCRIPTION_HEADERS = List.of("descricao", "title", "historico", "lancamento");
    private static final List<String> AMOUNT_HEADERS = List.of("valor", "amount");
    private static final Pattern BRAZILIAN = Pattern.compile("[+-]?(\\d{1,3}(\\.\\d{3})+|\\d+),\\d{1,2}");
    private static final Pattern PLAIN = Pattern.compile("[+-]?\\d+(\\.\\d{1,2})?");
    private static final DateTimeFormatter BRAZILIAN_DATE =
            DateTimeFormatter.ofPattern("dd/MM/uuuu").withResolverStyle(ResolverStyle.STRICT);
    private static final Pattern ACCOUNT = Pattern.compile("(?i)<ACCTID>([^<\\r\\n]*)");

    private StatementParser() {
    }

    public static List<StatementLine> parse(byte[] content, StatementSource source, LocalDate today) {
        String text = decode(content);
        List<StatementLine> lines = text.toUpperCase(Locale.ROOT).contains("<OFX>")
                ? ofx(text, today)
                : csv(text, source, today);
        if (lines.isEmpty()) throw new StatementImportException("Nenhuma transação encontrada no arquivo");
        return lines;
    }

    /** Para sugerir verba: ignora maiúsculas, acentos, números e espaços repetidos. */
    public static String normalizeDescription(String description) {
        if (description == null) return "";
        return collapse(fold(description).replaceAll("\\d", ""));
    }

    private static String collapse(String text) {
        return text.replaceAll("\\s+", " ").trim();
    }

    private static String fold(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    private static String decode(byte[] content) {
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(content)).toString();
        } catch (CharacterCodingException notUtf8) {
            text = new String(content, Charset.forName("windows-1252"));
        }
        return text.startsWith("\uFEFF") ? text.substring(1) : text;
    }

    // ---- OFX

    private static List<StatementLine> ofx(String text, LocalDate today) {
        String[] segments = text.split("(?i)<STMTTRN>", -1);
        checkLimit(segments.length - 1);
        List<StatementLine> lines = new ArrayList<>();
        Map<String, Integer> repeats = new HashMap<>();
        String account = lastAccount(segments[0], "");
        for (int i = 1; i < segments.length; i++) {
            // O que vem depois do fechamento pode declarar a conta do próximo extrato.
            String[] parts = segments[i].split("(?i)</STMTTRN>|</BANKTRANLIST>", 2);
            String block = parts[0];
            String memo = tag(block, "MEMO");
            String description = clean(HtmlUtils.htmlUnescape(memo.isEmpty() ? tag(block, "NAME") : memo));
            String date = tag(block, "DTPOSTED");
            LocalDate occurredAt = date.length() < 8 ? null
                    : date(date.substring(0, 8), DateTimeFormatter.BASIC_ISO_DATE);
            BigDecimal value = amount(tag(block, "TRNAMT"));
            String fitid = tag(block, "FITID");
            String key = fitid.isEmpty() ? null : account + "|" + fitid;
            // No OFX a saída é sempre negativa, inclusive em fatura.
            lines.add(line(i, occurredAt, value, value != null && value.signum() > 0, description, key, repeats, today));
            if (parts.length > 1) account = lastAccount(parts[1], account);
        }
        return lines;
    }

    private static String lastAccount(String text, String current) {
        Matcher matcher = ACCOUNT.matcher(text);
        while (matcher.find()) current = matcher.group(1).trim();
        return current;
    }

    private static String tag(String block, String name) {
        Matcher matcher = Pattern.compile("(?i)<" + name + ">([^<\\r\\n]*)").matcher(block);
        return matcher.find() ? matcher.group(1).trim() : "";
    }

    // ---- CSV

    private static List<StatementLine> csv(String text, StatementSource source, LocalDate today) {
        String header = text.lines().findFirst().orElse("");
        char separator = header.chars().filter(c -> c == ';').count() >= header.chars().filter(c -> c == ',').count()
                ? ';' : ',';
        List<List<String>> rows = rows(text, separator);
        List<String> columns = rows.isEmpty() ? List.of()
                : rows.getFirst().stream().map(column -> fold(column).trim()).toList();
        int dateColumn = column(columns, DATE_HEADERS);
        int descriptionColumn = column(columns, DESCRIPTION_HEADERS);
        int amountColumn = column(columns, AMOUNT_HEADERS);
        checkLimit(rows.size() - 1);

        List<StatementLine> lines = new ArrayList<>();
        Map<String, Integer> repeats = new HashMap<>();
        for (int i = 1; i < rows.size(); i++) {
            List<String> row = rows.get(i);
            String rawDate = cell(row, dateColumn);
            LocalDate occurredAt = date(rawDate, rawDate.contains("/") ? BRAZILIAN_DATE : DateTimeFormatter.ISO_LOCAL_DATE);
            BigDecimal value = amount(cell(row, amountColumn));
            // Em fatura CSV a compra é positiva; em extrato, a saída é negativa.
            boolean credit = value != null && value.signum() == (source == StatementSource.CARD ? -1 : 1);
            lines.add(line(i, occurredAt, value, credit, clean(cell(row, descriptionColumn)), null, repeats, today));
        }
        return lines;
    }

    private static int column(List<String> columns, List<String> names) {
        for (int i = 0; i < columns.size(); i++) {
            if (names.contains(columns.get(i))) return i;
        }
        throw new StatementImportException(
                "Formato de arquivo não reconhecido. Envie um OFX ou um CSV com colunas de data, descrição e valor");
    }

    private static String cell(List<String> row, int column) {
        return column < row.size() ? row.get(column).trim() : "";
    }

    /** Separa campos respeitando aspas (inclusive aspas duplicadas e quebras de linha); pula linhas em branco. */
    private static List<List<String>> rows(String text, char separator) {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i <= text.length(); i++) {
            char c = i < text.length() ? text.charAt(i) : '\n';
            if (quoted && i < text.length()) {
                if (c != '"') field.append(c);
                else if (i + 1 < text.length() && text.charAt(i + 1) == '"') field.append(text.charAt(++i));
                else quoted = false;
            } else if (c == '"' && field.isEmpty()) {
                quoted = true;
            } else if (c == separator) {
                row.add(field.toString());
                field.setLength(0);
            } else if (c == '\n') {
                row.add(field.toString().stripTrailing());
                field.setLength(0);
                if (row.stream().anyMatch(value -> !value.isBlank())) rows.add(row);
                row = new ArrayList<>();
            } else {
                field.append(c);
            }
        }
        return rows;
    }

    // ---- comum

    private static void checkLimit(int transactions) {
        if (transactions > MAX_TRANSACTIONS) {
            throw new StatementImportException("O arquivo tem mais de 1.000 transações. Divida-o em períodos menores");
        }
    }

    /** {@code bankKey} é o identificador do banco (OFX); sem ele, data, valor, descrição e ordem entre iguais. */
    private static StatementLine line(int index, LocalDate occurredAt, BigDecimal value, boolean credit,
                                      String description, String bankKey, Map<String, Integer> repeats,
                                      LocalDate today) {
        Money amount = null;
        String reason = null;
        if (occurredAt == null) {
            reason = "Data ilegível";
        } else if (occurredAt.isAfter(today.plusDays(1))) {
            reason = "Data no futuro";
        }
        if (value == null || value.precision() - value.scale() > Money.PRECISION - Money.SCALE) {
            reason = "Valor inválido (use até duas casas decimais)";
        } else if (value.signum() == 0) {
            reason = "Valor zero";
        } else {
            amount = Money.brl(value.abs());
        }
        String key = bankKey;
        if (key == null && reason == null) {
            String content = occurredAt + "|" + value.setScale(Money.SCALE) + "|"
                    // Números ficam: "PIX 111" e "PIX 222" são transações diferentes.
                    + collapse(fold(description));
            key = content + "|" + repeats.merge(content, 1, Integer::sum);
        }
        if (reason != null) key = "rejected|" + index;
        return new StatementLine(occurredAt, amount, description, sha256(key), reason == null && credit, reason);
    }

    private static LocalDate date(String text, DateTimeFormatter format) {
        try {
            return LocalDate.parse(text, format);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    /** {@code 1.234,56} ou {@code 1234.56}; nulo quando ilegível ou com mais de duas casas. */
    private static BigDecimal amount(String text) {
        if (BRAZILIAN.matcher(text).matches()) return new BigDecimal(text.replace(".", "").replace(',', '.'));
        return PLAIN.matcher(text).matches() ? new BigDecimal(text) : null;
    }

    static String clean(String description) {
        return description.replaceAll("\\p{Cntrl}+", " ").strip();
    }

    private static String sha256(String key) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
