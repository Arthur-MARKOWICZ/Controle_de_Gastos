package br.com.controlegastos.reporting;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.identity.application.PremiumAccess;
import br.com.controlegastos.support.AbstractSubscriptionsApiTest;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** O mock responde {@code false} para toda conta: a verificação premium nega. */
class ReportsPremiumDeniedApiIntegrationTest extends AbstractSubscriptionsApiTest {

    @MockitoBean PremiumAccess premium;

    @Test
    @DisplayName("premium negado: relatórios novos 403 PREMIUM_REQUIRED, antigos continuam respondendo")
    void newReportsArePremium() throws Exception {
        String token = token("relatorio-premium-nega@example.com");

        for (String url : List.of(
                "/api/v1/reports/period-summary?from=2026-01-01&to=2026-01-31&format=pdf",
                "/api/v1/reports/tax-support?year=2026&format=xlsx")) {
            getAs(token, url).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("PREMIUM_REQUIRED"));
        }
        getAs(token, "/api/v1/reports/expenses-by-purpose?from=2026-01-01&to=2026-01-31&format=csv")
                .andExpect(status().isOk());
    }
}
