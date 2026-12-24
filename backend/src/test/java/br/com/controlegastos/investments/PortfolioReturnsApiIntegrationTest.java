package br.com.controlegastos.investments;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.investments.domain.CdiRates;
import br.com.controlegastos.investments.infrastructure.CdiRatePeriodRepository;
import br.com.controlegastos.support.FixedClockTestConfiguration;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.ResultActions;

/** investments/portfolio-returns. Hoje é 2026-09-15. */
@Import(FixedClockTestConfiguration.class)
class PortfolioReturnsApiIntegrationTest extends AbstractInvestmentsApiTest {

    private static final String RETURNS = API + "/returns";

    @Autowired CdiRatePeriodRepository cdiPeriods;

    @Test
    @DisplayName("abril com compra e provento, com o CDI do mês")
    void monthWithPurchaseIncomeAndCdi() throws Exception {
        String titular = token("rend-abril@example.com");
        UUID owner = userId("rend-abril@example.com");
        snapshot(owner, "2026-03-01", "1000.00");
        snapshot(owner, "2026-04-01", "1600.00");
        jdbc.update("INSERT INTO stock_lot (id, owner_id, ticker, quantity, unit_price, purchase_date, created_at) "
                        + "VALUES (?, ?, 'RNDA3', 50, 10.00, '2026-04-15', ?)",
                UUID.randomUUID(), owner, Timestamp.from(Instant.parse("2026-04-15T12:00:00Z")));
        jdbc.update("INSERT INTO investment_income (id, owner_id, ticker, type, payment_date, gross_amount, "
                        + "created_at) VALUES (?, ?, 'RNDA3', 'DIVIDEND', '2026-04-30', 20.00, now())",
                UUID.randomUUID(), owner);

        ResultActions result = getAs(titular, RETURNS).andExpect(status().isOk());

        month(result, "2026-04", "returnPct", "9.60");
        month(result, "2026-04", "cdi", cdi("2026-04-01", "2026-05-01"));
        result.andExpect(jsonPath("$.years[*].months[?(@.month=='2026-09')]").isEmpty());
    }

    @Test
    @DisplayName("o ano encadeia os meses e traz o CDI do mesmo período")
    void yearToDate() throws Exception {
        String titular = token("rend-ano@example.com");
        UUID owner = userId("rend-ano@example.com");
        snapshot(owner, "2026-01-01", "1000.00");
        snapshot(owner, "2026-02-01", "1100.00");
        for (int month = 3; month <= 8; month++) snapshot(owner, "2026-0" + month + "-01", "1210.00");

        String year = "$.years[?(@.year==2026)]";
        getAs(titular, RETURNS)
                .andExpect(jsonPath(year + ".returnPct").value(contains("21.00")))
                .andExpect(jsonPath(year + ".fromMonth").value(contains("2026-02")))
                .andExpect(jsonPath(year + ".toMonth").value(contains("2026-08")))
                .andExpect(jsonPath(year + ".cdi").value(contains(cdi("2026-02-01", "2026-09-01"))));
    }

    @Test
    @DisplayName("sem snapshot de março, abril vem com MISSING_SNAPSHOT e o ano é null")
    void missingSnapshot() throws Exception {
        String titular = token("rend-falta@example.com");
        UUID owner = userId("rend-falta@example.com");
        for (String month : new String[] {"01", "02", "04", "05"}) snapshot(owner, "2026-" + month + "-01", "1000.00");

        ResultActions result = getAs(titular, RETURNS);

        month(result, "2026-04", "returnPct", null);
        month(result, "2026-04", "reason", "MISSING_SNAPSHOT");
        result.andExpect(jsonPath("$.years[?(@.year==2026)].returnPct").value(contains(nullValue())));
    }

    @Test
    @DisplayName("compra de março registrada depois anula março e abril")
    void retroactiveRegistration() throws Exception {
        String titular = token("rend-retro@example.com");
        UUID owner = userId("rend-retro@example.com");
        for (String month : new String[] {"02", "03", "04"}) snapshot(owner, "2026-" + month + "-01", "1000.00");
        create(titular, API + "/stocks", Map.of("ticker", "RNDB3", "quantity", 1, "unitPrice", money("10.00"),
                "purchaseDate", "2026-03-10"));

        ResultActions result = getAs(titular, RETURNS);

        month(result, "2026-03", "reason", "RETROACTIVE_ENTRY");
        month(result, "2026-04", "reason", "RETROACTIVE_ENTRY");
    }

    @Test
    @DisplayName("compra gravada depois da foto do mês, ainda dentro dele, omite o mês")
    void recordedAfterThePhoto() throws Exception {
        String titular = token("rend-foto@example.com");
        UUID owner = userId("rend-foto@example.com");
        snapshot(owner, "2026-03-01", "1000.00");
        snapshot(owner, "2026-04-01", "1000.00");
        jdbc.update("UPDATE portfolio_snapshot SET recorded_at = ? WHERE owner_id = ? AND month = '2026-04-01'",
                Timestamp.from(Instant.parse("2026-04-30T12:00:00Z")), owner);
        jdbc.update("INSERT INTO stock_lot (id, owner_id, ticker, quantity, unit_price, purchase_date, created_at) "
                        + "VALUES (?, ?, 'RNDC3', 50, 10.00, '2026-04-30', ?)",
                UUID.randomUUID(), owner, Timestamp.from(Instant.parse("2026-04-30T15:00:00Z")));

        month(getAs(titular, RETURNS), "2026-04", "reason", "RETROACTIVE_ENTRY");
    }

    @Test
    @DisplayName("sem série do CDI que cubra o mês, cdi é null")
    void uncoveredCdi() throws Exception {
        String titular = token("rend-cdi@example.com");
        UUID owner = userId("rend-cdi@example.com");
        snapshot(owner, "2022-01-01", "1000.00");
        snapshot(owner, "2022-02-01", "1100.00");

        ResultActions result = getAs(titular, RETURNS);

        month(result, "2022-02", "returnPct", "10.00");
        month(result, "2022-02", "cdi", null);
    }

    @Test
    @DisplayName("exige autenticação e reflete só o titular")
    void isolation() throws Exception {
        token("rend-dono@example.com");
        snapshot(userId("rend-dono@example.com"), "2026-01-01", "1000.00");

        getAs(token("rend-estranho@example.com"), RETURNS)
                .andExpect(jsonPath("$.years.length()").value(0));
        mockMvc.perform(get(RETURNS)).andExpect(status().isUnauthorized());
    }

    private static void month(ResultActions result, String month, String field, String expected) throws Exception {
        result.andExpect(jsonPath("$.years[*].months[?(@.month=='" + month + "')]." + field)
                .value(contains(expected == null ? nullValue() : org.hamcrest.Matchers.equalTo((Object) expected))));
    }

    private String cdi(String from, String to) {
        return new CdiRates(cdiPeriods.findAll())
                .growthFactor(LocalDate.parse(from), LocalDate.parse(to), BigDecimal.valueOf(100))
                .subtract(BigDecimal.ONE).movePointRight(2).setScale(2, RoundingMode.HALF_EVEN).toPlainString();
    }

    private void snapshot(UUID owner, String month, String stocks) {
        jdbc.update("INSERT INTO portfolio_snapshot (owner_id, month, complete, fixed_income_cost, "
                + "fixed_income_current, treasury_cost, treasury_current, savings_cost, savings_current, stocks_cost, "
                + "stocks_current, fiis_cost, fiis_current) VALUES (?, ?, true, 0, 500, 0, 0, 0, 0, 0, ?::numeric, 0, 0)",
                owner, Date.valueOf(month), stocks);
    }

    private UUID userId(String email) {
        return jdbc.queryForObject("SELECT id FROM user_account WHERE email_normalized = ?", UUID.class, email);
    }
}
