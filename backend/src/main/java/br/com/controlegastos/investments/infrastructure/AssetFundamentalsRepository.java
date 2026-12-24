package br.com.controlegastos.investments.infrastructure;

import br.com.controlegastos.investments.application.Fundamentals;
import br.com.controlegastos.investments.domain.AssetType;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Fundamentos por ticker: dado global, sem titular (ADR-0054). */
@Repository
public class AssetFundamentalsRepository {

    /** Tickers em que algum titular tem quantidade líquida maior que zero. */
    private static final String HELD = """
            SELECT DISTINCT l.ticker FROM stock_lot l
             GROUP BY l.owner_id, l.ticker
            HAVING SUM(l.quantity) > COALESCE((SELECT SUM(s.quantity) FROM stock_sale s
                                                WHERE s.owner_id = l.owner_id AND s.ticker = l.ticker), 0)
            """;

    private final JdbcTemplate jdbc;

    public AssetFundamentalsRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Due(String ticker, AssetType assetType) {
    }

    public int deleteOrphans() {
        return jdbc.update("DELETE FROM asset_fundamentals WHERE ticker NOT IN (" + HELD + ")");
    }

    /** Nunca consultados primeiro, depois os de consulta ou falha mais antiga. */
    public List<Due> findDue(Instant fetchedBefore, int limit) {
        return jdbc.query("SELECT h.ticker, COALESCE((SELECT MIN(l.asset_type) FROM stock_lot l "
                        + "WHERE l.ticker = h.ticker AND l.asset_type <> 'STOCK'), 'STOCK') AS asset_type "
                        + "FROM (" + HELD + ") h LEFT JOIN asset_fundamentals f ON f.ticker = h.ticker "
                        + "WHERE f.fetched_at IS NULL OR f.fetched_at < ? "
                        + "ORDER BY GREATEST(f.fetched_at, f.attempted_at) NULLS FIRST, h.ticker LIMIT ?",
                (rs, row) -> new Due(rs.getString("ticker"), AssetType.valueOf(rs.getString("asset_type"))),
                Timestamp.from(fetchedBefore), limit);
    }

    public void save(String ticker, Fundamentals f, Instant now) {
        jdbc.update("""
                INSERT INTO asset_fundamentals (ticker, reference_date, reference_price, lpa, vpa, dividend_yield,
                    roe, roic, gross_margin, ebitda_margin, net_margin, net_debt_ebitda, debt_equity, ev_ebitda,
                    vacancy, fetched_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (ticker) DO UPDATE SET reference_date = EXCLUDED.reference_date,
                    reference_price = EXCLUDED.reference_price, lpa = EXCLUDED.lpa, vpa = EXCLUDED.vpa,
                    dividend_yield = EXCLUDED.dividend_yield, roe = EXCLUDED.roe, roic = EXCLUDED.roic,
                    gross_margin = EXCLUDED.gross_margin, ebitda_margin = EXCLUDED.ebitda_margin,
                    net_margin = EXCLUDED.net_margin, net_debt_ebitda = EXCLUDED.net_debt_ebitda,
                    debt_equity = EXCLUDED.debt_equity, ev_ebitda = EXCLUDED.ev_ebitda,
                    vacancy = EXCLUDED.vacancy, fetched_at = EXCLUDED.fetched_at
                """,
                ticker, f.referenceDate() == null ? null : Date.valueOf(f.referenceDate()), f.referencePrice(),
                f.lpa(), f.vpa(), f.dividendYield(), f.roe(), f.roic(), f.grossMargin(), f.ebitdaMargin(),
                f.netMargin(), f.netDebtEbitda(), f.debtEquity(), f.evEbitda(), f.vacancy(), Timestamp.from(now));
    }

    /** Ativo sem cobertura: linha vazia, ou só a nova data, mantendo o dado anterior. */
    public void markChecked(String ticker, Instant now) {
        jdbc.update("INSERT INTO asset_fundamentals (ticker, fetched_at) VALUES (?, ?) "
                + "ON CONFLICT (ticker) DO UPDATE SET fetched_at = EXCLUDED.fetched_at", ticker, Timestamp.from(now));
    }

    /** Falha passageira: o ticker vai para o fim da fila e continua pendente. */
    public void markAttempted(String ticker, Instant now) {
        jdbc.update("INSERT INTO asset_fundamentals (ticker, attempted_at) VALUES (?, ?) "
                + "ON CONFLICT (ticker) DO UPDATE SET attempted_at = EXCLUDED.attempted_at",
                ticker, Timestamp.from(now));
    }

    public Map<String, Fundamentals> findAll(Collection<String> tickers) {
        Map<String, Fundamentals> found = new HashMap<>();
        if (tickers.isEmpty()) return found;
        String marks = String.join(",", java.util.Collections.nCopies(tickers.size(), "?"));
        jdbc.query("SELECT * FROM asset_fundamentals WHERE ticker IN (" + marks + ")",
                rs -> {
                    found.put(rs.getString("ticker"), fundamentals(rs));
                }, tickers.toArray());
        return found;
    }

    private static Fundamentals fundamentals(ResultSet rs) throws SQLException {
        return new Fundamentals(rs.getObject("reference_date", LocalDate.class), rs.getBigDecimal("reference_price"),
                rs.getBigDecimal("lpa"), rs.getBigDecimal("vpa"), rs.getBigDecimal("dividend_yield"),
                rs.getBigDecimal("roe"), rs.getBigDecimal("roic"), rs.getBigDecimal("gross_margin"),
                rs.getBigDecimal("ebitda_margin"), rs.getBigDecimal("net_margin"),
                rs.getBigDecimal("net_debt_ebitda"), rs.getBigDecimal("debt_equity"), rs.getBigDecimal("ev_ebitda"),
                rs.getBigDecimal("vacancy"));
    }
}
