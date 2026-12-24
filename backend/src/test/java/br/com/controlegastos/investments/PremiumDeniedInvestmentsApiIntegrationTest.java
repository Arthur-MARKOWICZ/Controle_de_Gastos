package br.com.controlegastos.investments;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.identity.application.PremiumAccess;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** O mock responde {@code false}: líquido nulo, comparação e evolução negadas, cadastro livre. */
class PremiumDeniedInvestmentsApiIntegrationTest extends AbstractInvestmentsApiTest {

    @MockitoBean PremiumAccess premium;

    @Test
    void netFieldsAreNullAndGrossRemains() throws Exception {
        String titular = token("premium-liquido@example.com");
        create(titular, API + "/cdbs", Map.of("principal", money("1000.00"), "annualRate", "0.1000",
                "startDate", "2025-01-05", "maturityDate", "2030-01-05"));
        create(titular, API + "/incomes", Map.of("ticker", "ITUB4", "type", "JCP",
                "paymentDate", "2025-03-05", "grossAmount", money("100.00")));

        getAs(titular, API + "/cdbs")
                .andExpect(jsonPath("$[0].estimatedValue.amount").exists())
                .andExpect(jsonPath("$[0].iof").value(nullValue()))
                .andExpect(jsonPath("$[0].incomeTax").value(nullValue()))
                .andExpect(jsonPath("$[0].netValue").value(nullValue()));
        getAs(titular, API + "/summary")
                .andExpect(jsonPath("$.totalCurrent.amount").exists())
                .andExpect(jsonPath("$.totalNet").value(nullValue()))
                .andExpect(jsonPath("$.cdbs[0].netValue").value(nullValue()));
        getAs(titular, API + "/incomes")
                .andExpect(jsonPath("$[0].grossAmount.amount").value("100.00"))
                .andExpect(jsonPath("$[0].incomeTax").value(nullValue()))
                .andExpect(jsonPath("$[0].netAmount").value(nullValue()));
    }

    @Test
    void indicatorsAndPriceCeilingAreForbidden() throws Exception {
        String titular = token("premium-nega-indicadores@example.com");

        for (String path : List.of("/indicators", "/price-ceiling/settings")) {
            getAs(titular, API + path)
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("PREMIUM_REQUIRED"));
        }
        for (String path : List.of("/price-ceiling/settings", "/price-ceiling/PETR4")) {
            mockMvc.perform(put(API + path).header("Authorization", "Bearer " + titular)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"defaultMethod\":\"BAZIN\",\"method\":\"BAZIN\",\"bazinYield\":\"6.00\"}"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("PREMIUM_REQUIRED"));
        }
    }

    @Test
    void salesIncomeSummaryAndReturnsAreFree() throws Exception {
        String titular = token("premium-gratis@example.com");

        for (String path : List.of("/sales", "/incomes/summary", "/returns")) {
            getAs(titular, API + path).andExpect(status().isOk());
        }
    }

    @Test
    void comparisonAndEvolutionAreForbidden() throws Exception {
        String titular = token("premium-nega-carteira@example.com");

        postAs(titular, API + "/comparisons", Map.of("amount", money("10.00"), "days", 30,
                "items", List.of(Map.of("product", "SAVINGS"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PREMIUM_REQUIRED"));
        getAs(titular, API + "/evolution")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PREMIUM_REQUIRED"));
    }
}
