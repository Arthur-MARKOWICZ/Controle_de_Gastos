package br.com.controlegastos.investments.infrastructure;

import br.com.controlegastos.investments.domain.TreasuryPrice;
import br.com.controlegastos.investments.domain.TreasuryType;
import br.com.controlegastos.shared.money.Money;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Lê o precotaxatesourodireto.csv linha a linha e guarda só a última data de cada título. */
final class TreasuryCsvParser {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    // nome exato: títulos com cupom, IGPM+, RendA+ e Educa+ ficam fora
    private static final Map<String, TreasuryType> TYPES = Map.of(
            "Tesouro Prefixado", TreasuryType.PREFIXED,
            "Tesouro Selic", TreasuryType.SELIC,
            "Tesouro IPCA+", TreasuryType.IPCA);

    private TreasuryCsvParser() {
    }

    /** @throws IllegalArgumentException se o cabeçalho não tiver as colunas esperadas */
    static Collection<TreasuryPrice> latestPrices(Reader source) {
        Map<String, TreasuryPrice> latest = new HashMap<>();
        try (BufferedReader reader = new BufferedReader(source)) {
            String headerLine = reader.readLine();
            // BOM de UTF-8, decodificado ou lido byte a byte: sem tirá-lo a primeira coluna some
            List<String> header = headerLine == null ? List.of()
                    : Arrays.asList(headerLine.replaceFirst("^(\uFEFF|\u00EF\u00BB\u00BF)", "").split(";"));
            int type = column(header, "Tipo Titulo");
            int maturity = column(header, "Data Vencimento");
            int base = column(header, "Data Base");
            int sell = column(header, "PU Venda Manha");
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                String[] cells = line.split(";", -1);
                if (cells.length < header.size() || !TYPES.containsKey(cells[type])) continue;
                TreasuryPrice price;
                try {
                    BigDecimal value = new BigDecimal(cells[sell].replace(',', '.'));
                    if (value.signum() <= 0) continue;
                    price = new TreasuryPrice(TYPES.get(cells[type]), LocalDate.parse(cells[maturity], DATE),
                            LocalDate.parse(cells[base], DATE), Money.brl(value));
                } catch (DateTimeParseException | IllegalArgumentException invalidLine) {
                    continue;
                }
                latest.merge(cells[type] + cells[maturity], price,
                        (old, next) -> next.priceDate().isAfter(old.priceDate()) ? next : old);
            }
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        return latest.values();
    }

    private static int column(List<String> header, String name) {
        int index = header.indexOf(name);
        if (index < 0) throw new IllegalArgumentException("Coluna ausente no CSV do Tesouro: " + name);
        return index;
    }
}
