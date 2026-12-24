package br.com.controlegastos.investments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.investments.application.PortfolioSnapshotJob;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** Contrato HTTP da change add-portfolio-asset-classes: classe FIAGRO e alteração de classe por ticker. */
class FiagroPortfolioApiIntegrationTest extends AbstractInvestmentsApiTest {

    private static final String STOCKS = API + "/stocks";
    private static final String SUMMARY = API + "/summary";
    private static final String EVOLUTION = API + "/evolution";

    @Autowired PortfolioSnapshotJob snapshotJob;

    @Test
    void fiagroLotIsStoredListedAndExported() throws Exception {
        String titular = token("fiagro-lote@example.com");

        postAs(titular, STOCKS, lot("SNAG11", 100, "10.00", "FIAGRO"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.assetType").value("FIAGRO"));

        getAs(titular, STOCKS).andExpect(jsonPath("$[0].assetType").value("FIAGRO"));
        getAs(titular, "/api/v1/privacy/export").andExpect(jsonPath("$.stockLots[0].assetType").value("FIAGRO"));
    }

    @Test
    void fiagroAppearsOnlyInItsListAndOnlyForTheTitular() throws Exception {
        String titular = token("fiagro-resumo@example.com");
        create(titular, STOCKS, lot("RZAG11", 100, "10.00", "FIAGRO"));

        getAs(titular, SUMMARY)
                .andExpect(jsonPath("$.fiagros[0].ticker").value("RZAG11"))
                .andExpect(jsonPath("$.stocks.length()").value(0))
                .andExpect(jsonPath("$.fiis.length()").value(0))
                .andExpect(jsonPath("$.fiagros[0].currentValue").value(nullValue()))
                .andExpect(jsonPath("$.complete").value(false))
                .andExpect(jsonPath("$.totalCost.amount").value("0.00"))
                .andExpect(jsonPath("$.totalCurrent.amount").value("0.00"));
        getAs(token("fiagro-resumo-outro@example.com"), SUMMARY).andExpect(jsonPath("$.fiagros.length()").value(0));
    }

    @Test
    void quotedFiagroEntersTheTotals() throws Exception {
        String titular = token("fiagro-total@example.com");
        create(titular, STOCKS, lot("VGIA11", 100, "10.00", "FIAGRO"));
        quote("VGIA11", "11.00");

        getAs(titular, SUMMARY)
                .andExpect(jsonPath("$.complete").value(true))
                .andExpect(jsonPath("$.totalCost.amount").value("1000.00"))
                .andExpect(jsonPath("$.totalCurrent.amount").value("1100.00"))
                .andExpect(jsonPath("$.totalPnl.amount").value("100.00"));
    }

    @Test
    void snapshotKeepsFiagrosApartAndOlderMonthsReadZero() throws Exception {
        String titular = token("fiagro-evolucao@example.com");
        create(titular, STOCKS, lot("FGAA11", 100, "10.00", "FIAGRO"));
        quote("FGAA11", "11.00");
        // mês gravado antes da classe: sem as colunas de Fiagro
        jdbc.update("INSERT INTO portfolio_snapshot (owner_id, month, complete, fixed_income_cost, "
                + "fixed_income_current, treasury_cost, treasury_current, savings_cost, savings_current, stocks_cost, "
                + "stocks_current, fiis_cost, fiis_current) SELECT id, DATE '2025-01-01', true, 0, 0, 0, 0, 0, 0, "
                + "50, 60, 0, 0 FROM user_account WHERE email_normalized = 'fiagro-evolucao@example.com'");
        snapshotJob.run();

        getAs(titular, EVOLUTION)
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].fiagros.cost.amount").value("0.00"))
                .andExpect(jsonPath("$[0].fiagros.current.amount").value("0.00"))
                .andExpect(jsonPath("$[0].stocks.current.amount").value("60.00"))
                .andExpect(jsonPath("$[1].fiagros.cost.amount").value("1000.00"))
                .andExpect(jsonPath("$[1].fiagros.current.amount").value("1100.00"))
                .andExpect(jsonPath("$[1].stocks.current.amount").value("0.00"))
                .andExpect(jsonPath("$[1].fiis.current.amount").value("0.00"));
    }

    // ---- alteração de classe ----

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void changingTheClassMovesEveryLotOfTheTickerWithoutChangingThem(CapturedOutput output) throws Exception {
        String titular = token("classe-move@example.com");
        create(titular, STOCKS, lot("KNCA11", 3, "10.00", "STOCK"));
        create(titular, STOCKS, lot("KNCA11", 4, "11.00", "STOCK"));
        create(titular, STOCKS, lot("PETR4", 1, "30.00", "STOCK"));
        List<Map<String, Object>> before = lots("classe-move@example.com", "KNCA11");

        change(titular, "KNCA11", "{\"assetType\":\"FII\"}").andExpect(status().isNoContent());

        assertThat(lots("classe-move@example.com", "KNCA11")).isEqualTo(before);
        assertThat(types("classe-move@example.com", "KNCA11")).containsExactly("FII", "FII");
        assertThat(types("classe-move@example.com", "PETR4")).containsExactly("STOCK");
        getAs(titular, SUMMARY)
                .andExpect(jsonPath("$.fiis[0].ticker").value("KNCA11"))
                .andExpect(jsonPath("$.stocks[?(@.ticker=='KNCA11')]").isEmpty());
        assertThat(output.getAll()).doesNotContain("KNCA11");
    }

    @Test
    void anotherUsersLotsAreUntouched() throws Exception {
        String a = token("classe-a@example.com");
        String b = token("classe-b@example.com");
        create(a, STOCKS, lot("XPCA11", 1, "10.00", "STOCK"));
        create(b, STOCKS, lot("XPCA11", 1, "10.00", "STOCK"));

        change(a, "XPCA11", "{\"assetType\":\"FIAGRO\"}").andExpect(status().isNoContent());

        assertThat(types("classe-a@example.com", "XPCA11")).containsExactly("FIAGRO");
        assertThat(types("classe-b@example.com", "XPCA11")).containsExactly("STOCK");
    }

    @Test
    void tickerWithoutALotOfTheTitularIsNotFound() throws Exception {
        String owner = token("classe-dono@example.com");
        create(owner, STOCKS, lot("SNFZ11", 1, "10.00", "STOCK"));

        change(token("classe-terceiro@example.com"), "SNFZ11", "{\"assetType\":\"FIAGRO\"}")
                .andExpect(status().isNotFound());

        assertThat(types("classe-dono@example.com", "SNFZ11")).containsExactly("STOCK");
    }

    @Test
    void invalidClassOrTickerIsRejectedAndNothingChanges() throws Exception {
        String titular = token("classe-invalida@example.com");
        create(titular, STOCKS, lot("RURA11", 1, "10.00", "STOCK"));

        for (String body : new String[] {"{\"assetType\":\"ETF\"}", "{\"assetType\":null}", "{}"}) {
            change(titular, "RURA11", body).andExpect(status().isBadRequest());
        }
        change(titular, "PE4", "{\"assetType\":\"FII\"}").andExpect(status().isBadRequest());

        assertThat(types("classe-invalida@example.com", "RURA11")).containsExactly("STOCK");
    }

    @Test
    void changingTheClassRequiresAuthentication() throws Exception {
        mockMvc.perform(put(STOCKS + "/tickers/RURA11/asset-type").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assetType\":\"FII\"}"))
                .andExpect(status().isUnauthorized());
    }

    // ---- helpers ----

    private ResultActions change(String token, String ticker, String body) throws Exception {
        return mockMvc.perform(put(STOCKS + "/tickers/" + ticker + "/asset-type")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private List<Map<String, Object>> lots(String email, String ticker) {
        return jdbc.queryForList("SELECT l.id, l.quantity, l.unit_price, l.purchase_date FROM stock_lot l "
                + "JOIN user_account u ON u.id = l.owner_id WHERE u.email_normalized = ? AND l.ticker = ? "
                + "ORDER BY l.unit_price", email, ticker);
    }

    private List<String> types(String email, String ticker) {
        return jdbc.queryForList("SELECT l.asset_type FROM stock_lot l JOIN user_account u ON u.id = l.owner_id "
                + "WHERE u.email_normalized = ? AND l.ticker = ?", String.class, email, ticker);
    }

    private static Map<String, Object> lot(String ticker, long quantity, String unitPrice, String assetType) {
        return Map.of("ticker", ticker, "quantity", quantity, "unitPrice", money(unitPrice),
                "purchaseDate", "2026-01-05", "assetType", assetType);
    }
}
