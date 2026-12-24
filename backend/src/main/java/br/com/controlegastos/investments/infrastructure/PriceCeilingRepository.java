package br.com.controlegastos.investments.infrastructure;

import br.com.controlegastos.investments.domain.PriceCeiling.Asset;
import br.com.controlegastos.investments.domain.PriceCeiling.Method;
import br.com.controlegastos.investments.domain.PriceCeiling.Setting;
import br.com.controlegastos.shared.money.Money;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Preferências de preço-teto do titular (ADR-0054). */
@Repository
public class PriceCeilingRepository {

    private final JdbcTemplate jdbc;

    public PriceCeilingRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Setting> findSetting(UUID ownerId) {
        return jdbc.query("SELECT default_method, bazin_yield FROM price_ceiling_setting WHERE owner_id = ?",
                (rs, row) -> new Setting(method(rs, "default_method"), rs.getBigDecimal("bazin_yield")),
                ownerId).stream().findFirst();
    }

    public void save(UUID ownerId, Setting setting) {
        jdbc.update("INSERT INTO price_ceiling_setting (owner_id, default_method, bazin_yield) VALUES (?, ?, ?) "
                        + "ON CONFLICT (owner_id) DO UPDATE SET default_method = EXCLUDED.default_method, "
                        + "bazin_yield = EXCLUDED.bazin_yield",
                ownerId, name(setting.defaultMethod()), setting.bazinYield());
    }

    public Map<String, Asset> findAssets(UUID ownerId) {
        return jdbc.query("SELECT * FROM price_ceiling_asset WHERE owner_id = ?",
                        (rs, row) -> Map.entry(rs.getString("ticker"), new Asset(method(rs, "method"),
                                money(rs, "manual_price"), money(rs, "annual_dividend_per_share"),
                                rs.getBigDecimal("bazin_yield"), rs.getBigDecimal("lpa"), rs.getBigDecimal("vpa"))),
                        ownerId).stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    public void save(UUID ownerId, String ticker, Asset asset) {
        jdbc.update("""
                INSERT INTO price_ceiling_asset (owner_id, ticker, method, manual_price, annual_dividend_per_share,
                    bazin_yield, lpa, vpa)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (owner_id, ticker) DO UPDATE SET method = EXCLUDED.method,
                    manual_price = EXCLUDED.manual_price,
                    annual_dividend_per_share = EXCLUDED.annual_dividend_per_share,
                    bazin_yield = EXCLUDED.bazin_yield, lpa = EXCLUDED.lpa, vpa = EXCLUDED.vpa
                """,
                ownerId, ticker, name(asset.method()), amount(asset.manualPrice()),
                amount(asset.annualDividendPerShare()), asset.bazinYield(), asset.lpa(), asset.vpa());
    }

    private static Method method(ResultSet rs, String column) throws SQLException {
        String value = rs.getString(column);
        return value == null ? null : Method.valueOf(value);
    }

    private static Money money(ResultSet rs, String column) throws SQLException {
        BigDecimal value = rs.getBigDecimal(column);
        return value == null ? null : Money.brl(value);
    }

    private static String name(Method method) {
        return method == null ? null : method.name();
    }

    private static BigDecimal amount(Money money) {
        return money == null ? null : money.amount();
    }
}
