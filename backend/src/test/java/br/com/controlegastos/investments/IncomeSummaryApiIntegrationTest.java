package br.com.controlegastos.investments;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.support.FixedClockTestConfiguration;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Import;

/** investments/investment-income: agregados de 12 meses. Hoje é 2026-09-15. */
@Import(FixedClockTestConfiguration.class)
class IncomeSummaryApiIntegrationTest extends AbstractInvestmentsApiTest {

    private static final String INCOMES = API + "/incomes";
    private static final String SUMMARY = INCOMES + "/summary";

    @Test
    @DisplayName("só os 12 meses entram, por ticker e por mês, só do titular")
    void lastTwelveMonths() throws Exception {
        String titular = token("prov-12m@example.com");
        income(titular, "PRVA3", "DIVIDEND", "2026-07-15", "10.00");
        income(titular, "PRVB11", "FII_INCOME", "2026-07-20", "5.00");
        income(titular, "PRVA3", "JCP", "2025-08-10", "50.00");

        getAs(titular, SUMMARY)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total.amount").value("15.00"))
                .andExpect(jsonPath("$.tickers.length()").value(2))
                .andExpect(jsonPath("$.tickers[0].ticker").value("PRVA3"))
                .andExpect(jsonPath("$.tickers[0].total.amount").value("10.00"))
                .andExpect(jsonPath("$.months.length()").value(1))
                .andExpect(jsonPath("$.months[0].month").value("2026-07"))
                .andExpect(jsonPath("$.months[0].total.amount").value("15.00"));
        getAs(token("prov-outro@example.com"), SUMMARY).andExpect(jsonPath("$.total.amount").value("0.00"));
    }

    @Test
    @DisplayName("yields sobre custo e valor e estimativa ignoram amortização")
    void yieldsAndEstimate() throws Exception {
        String titular = token("prov-yield@example.com");
        create(titular, API + "/stocks", Map.of("ticker", "PRVC11", "quantity", 100, "unitPrice", money("10.00"),
                "purchaseDate", "2025-01-10", "assetType", "FII"));
        quote("PRVC11", "12.50");
        income(titular, "PRVC11", "FII_INCOME", "2026-06-15", "100.00");
        income(titular, "PRVC11", "AMORTIZATION", "2026-06-15", "50.00");

        getAs(titular, SUMMARY)
                .andExpect(jsonPath("$.total.amount").value("150.00"))
                .andExpect(jsonPath("$.tickers[0].yieldOnCost").value("10.00"))
                .andExpect(jsonPath("$.tickers[0].yieldOnValue").value("8.00"))
                .andExpect(jsonPath("$.nextTwelveMonths.amount").value("100.00"))
                .andExpect(jsonPath("$.estimate").value(true));
    }

    @Test
    @DisplayName("ticker totalmente vendido ou sem cotação tem yields nulos")
    void nullYields() throws Exception {
        String titular = token("prov-zero@example.com");
        create(titular, API + "/stocks", Map.of("ticker", "PRVD3", "quantity", 10, "unitPrice", money("10.00"),
                "purchaseDate", "2025-01-10"));
        create(titular, API + "/sales", Map.of("ticker", "PRVD3", "quantity", 10, "unitPrice", money("11.00"),
                "saleDate", "2026-02-10"));
        create(titular, API + "/stocks", Map.of("ticker", "PRVE3", "quantity", 10, "unitPrice", money("10.00"),
                "purchaseDate", "2025-01-10"));
        income(titular, "PRVD3", "DIVIDEND", "2026-03-15", "10.00");
        income(titular, "PRVE3", "DIVIDEND", "2026-03-15", "10.00");

        getAs(titular, SUMMARY)
                .andExpect(jsonPath("$.tickers[0].yieldOnCost").value(nullValue()))
                .andExpect(jsonPath("$.tickers[0].yieldOnValue").value(nullValue()))
                .andExpect(jsonPath("$.tickers[1].yieldOnCost").value("10.00"))
                .andExpect(jsonPath("$.tickers[1].yieldOnValue").value(nullValue()));
    }

    @Test
    @DisplayName("ticker com lotes de classes diferentes soma custo e valor")
    void mixedClassesAreSummed() throws Exception {
        String titular = token("prov-misto@example.com");
        for (String type : new String[] {"STOCK", "FII"}) {
            create(titular, API + "/stocks", Map.of("ticker", "PRVF11", "quantity", 50, "unitPrice", money("10.00"),
                    "purchaseDate", "2025-01-10", "assetType", type));
        }
        quote("PRVF11", "20.00");
        income(titular, "PRVF11", "FII_INCOME", "2026-06-15", "100.00");

        getAs(titular, SUMMARY)
                .andExpect(jsonPath("$.tickers[0].yieldOnCost").value("10.00"))
                .andExpect(jsonPath("$.tickers[0].yieldOnValue").value("5.00"));
    }

    @Test
    void requiresAuthentication() throws Exception {
        mockMvc.perform(get(SUMMARY)).andExpect(status().isUnauthorized());
    }

    private void income(String token, String ticker, String type, String date, String amount) throws Exception {
        create(token, INCOMES, Map.of("ticker", ticker, "type", type, "paymentDate", date,
                "grossAmount", money(amount)));
    }
}
