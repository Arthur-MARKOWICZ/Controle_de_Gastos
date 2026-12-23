package br.com.controlegastos.investments.infrastructure;

import br.com.controlegastos.investments.domain.TreasuryPrice;
import br.com.controlegastos.investments.domain.TreasuryType;
import br.com.controlegastos.shared.money.Money;
import java.sql.Date;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class TreasuryPriceRepository {

    private final JdbcTemplate jdbc;

    public TreasuryPriceRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<TreasuryPrice> findAll() {
        return jdbc.query(
                "SELECT type, maturity_date, price_date, sell_price FROM treasury_price ORDER BY type, maturity_date",
                (rs, row) -> new TreasuryPrice(TreasuryType.valueOf(rs.getString("type")),
                        rs.getObject("maturity_date", LocalDate.class), rs.getObject("price_date", LocalDate.class),
                        Money.brl(rs.getBigDecimal("sell_price"))));
    }

    public boolean isEmpty() {
        return Boolean.FALSE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM treasury_price)", Boolean.class));
    }

    /** Nunca troca um preço mais novo por um mais antigo. */
    @Transactional
    public void upsert(Collection<TreasuryPrice> prices) {
        jdbc.batchUpdate("""
                INSERT INTO treasury_price (type, maturity_date, price_date, sell_price) VALUES (?, ?, ?, ?)
                ON CONFLICT (type, maturity_date) DO UPDATE
                   SET price_date = EXCLUDED.price_date, sell_price = EXCLUDED.sell_price
                 WHERE treasury_price.price_date <= EXCLUDED.price_date
                """, prices.stream().map(p -> new Object[] {p.type().name(), Date.valueOf(p.maturityDate()),
                        Date.valueOf(p.priceDate()), p.sellPrice().amount()}).toList());
    }
}
