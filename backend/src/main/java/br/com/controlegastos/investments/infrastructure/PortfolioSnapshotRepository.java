package br.com.controlegastos.investments.infrastructure;

import br.com.controlegastos.investments.domain.PortfolioSnapshot;
import br.com.controlegastos.investments.domain.PortfolioSnapshot.Bucket;
import br.com.controlegastos.shared.money.Money;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class PortfolioSnapshotRepository {

    private final JdbcTemplate jdbc;

    public PortfolioSnapshotRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Inclui quem já tem o mês gravado, para excluir tudo zerar o mês em vez de deixá-lo velho. */
    public List<UUID> findOwnersWithPositions(YearMonth month) {
        return jdbc.queryForList("""
                SELECT owner_id FROM cdb_position
                UNION SELECT owner_id FROM stock_lot
                UNION SELECT owner_id FROM treasury_position
                UNION SELECT owner_id FROM savings_deposit
                UNION SELECT owner_id FROM portfolio_snapshot WHERE month = ?
                """, UUID.class, Date.valueOf(month.atDay(1)));
    }

    public void upsert(UUID ownerId, PortfolioSnapshot s) {
        jdbc.update("""
                INSERT INTO portfolio_snapshot (owner_id, month, complete,
                    fixed_income_cost, fixed_income_current, treasury_cost, treasury_current,
                    savings_cost, savings_current, stocks_cost, stocks_current, fiis_cost, fiis_current,
                    fiagros_cost, fiagros_current, recorded_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (owner_id, month) DO UPDATE SET complete = EXCLUDED.complete,
                    fixed_income_cost = EXCLUDED.fixed_income_cost,
                    fixed_income_current = EXCLUDED.fixed_income_current,
                    treasury_cost = EXCLUDED.treasury_cost, treasury_current = EXCLUDED.treasury_current,
                    savings_cost = EXCLUDED.savings_cost, savings_current = EXCLUDED.savings_current,
                    stocks_cost = EXCLUDED.stocks_cost, stocks_current = EXCLUDED.stocks_current,
                    fiis_cost = EXCLUDED.fiis_cost, fiis_current = EXCLUDED.fiis_current,
                    fiagros_cost = EXCLUDED.fiagros_cost, fiagros_current = EXCLUDED.fiagros_current,
                    recorded_at = EXCLUDED.recorded_at
                """,
                ownerId, Date.valueOf(s.month().atDay(1)), s.complete(),
                s.fixedIncome().cost().amount(), s.fixedIncome().current().amount(),
                s.treasury().cost().amount(), s.treasury().current().amount(),
                s.savings().cost().amount(), s.savings().current().amount(),
                s.stocks().cost().amount(), s.stocks().current().amount(),
                s.fiis().cost().amount(), s.fiis().current().amount(),
                s.fiagros().cost().amount(), s.fiagros().current().amount(),
                s.recordedAt() == null ? null : Timestamp.from(s.recordedAt()));
    }

    public List<PortfolioSnapshot> findHistory(UUID ownerId) {
        return jdbc.query("SELECT * FROM portfolio_snapshot WHERE owner_id = ? ORDER BY month",
                (rs, row) -> new PortfolioSnapshot(
                        YearMonth.from(rs.getObject("month", LocalDate.class)), rs.getBoolean("complete"),
                        bucket(rs, "fixed_income"), bucket(rs, "treasury"), bucket(rs, "savings"),
                        bucket(rs, "stocks"), bucket(rs, "fiis"), bucket(rs, "fiagros"),
                        instant(rs.getTimestamp("recorded_at"))),
                ownerId);
    }

    private static Instant instant(Timestamp value) {
        return value == null ? null : value.toInstant();
    }

    private static Bucket bucket(ResultSet rs, String prefix) throws SQLException {
        return new Bucket(Money.brl(rs.getBigDecimal(prefix + "_cost")),
                Money.brl(rs.getBigDecimal(prefix + "_current")));
    }
}
