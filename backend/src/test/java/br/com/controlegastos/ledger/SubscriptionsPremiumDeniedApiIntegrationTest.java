package br.com.controlegastos.ledger;

import static org.awaitility.Awaitility.await;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.identity.application.PremiumAccess;
import br.com.controlegastos.ledger.application.BillDueNotifier;
import br.com.controlegastos.ledger.application.RecurringOccurrenceGenerator;
import br.com.controlegastos.support.AbstractSubscriptionsApiTest;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

/** O mock responde {@code false} para toda conta: a verificação premium nega. */
class SubscriptionsPremiumDeniedApiIntegrationTest extends AbstractSubscriptionsApiTest {

    @MockitoBean PremiumAccess premium;
    @Autowired RecurringOccurrenceGenerator generator;
    @Autowired BillDueNotifier billDue;

    @Test
    @DisplayName("premium negado responde 403 PREMIUM_REQUIRED em assinaturas, sugestões e calendário")
    void subscriptionEndpointsAreForbidden() throws Exception {
        String owner = token("premium-nega@example.com");
        String envelope = createEnvelope(owner, "Lazer");
        Map<String, Object> dismiss = Map.of("envelopeId", envelope, "description", "Netflix");
        Map<String, Object> accept = Map.of("envelopeId", envelope, "description", "Netflix",
                "amount", money("39.90"), "dayOfMonth", 10);

        for (ResultActions result : List.of(
                getAs(owner, "/api/v1/subscriptions"),
                getAs(owner, "/api/v1/subscriptions/suggestions"),
                getAs(owner, "/api/v1/subscriptions/calendar?month=2026-12"),
                postAs(owner, "/api/v1/subscriptions/suggestions/accept", accept),
                postAs(owner, "/api/v1/subscriptions/suggestions/dismiss", dismiss))) {
            result.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("PREMIUM_REQUIRED"));
        }
    }

    @Test
    @DisplayName("premium negado não restringe recorrências e não cria alertas de reajuste nem vencimento")
    void recurrencesKeepWorkingWithoutAlerts() throws Exception {
        clock.setDay("2026-12-10");
        String owner = token("premium-recorrencia@example.com");
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .put("/api/v1/notifications/preferences").header("Authorization", "Bearer " + owner)
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("dailyReminder", false,
                                "negativeBalance", false, "sharedExpense", false, "reminderTime", "20:00",
                                "priceIncrease", true, "billDue", true))))
                .andExpect(status().isOk());
        String envelope = createEnvelope(owner, "Lazer");
        createRecurring(owner, envelope, "EXPENSE", "39.90", 10, "Netflix");
        createRecurring(owner, envelope, "EXPENSE", "10.00", 11, "Amanhã");
        generator.generateDue();

        confirm(owner, "Netflix", "44.90");
        billDue.publishDueBills();

        await().during(java.time.Duration.ofSeconds(1)).atMost(java.time.Duration.ofSeconds(3))
                .untilAsserted(() -> assertThat(json(getAs(owner, "/api/v1/alerts").andReturn()).get("items").size())
                        .isZero());
    }
}
