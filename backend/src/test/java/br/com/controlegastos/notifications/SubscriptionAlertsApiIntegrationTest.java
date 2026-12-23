package br.com.controlegastos.notifications;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.ledger.application.BillDueNotifier;
import br.com.controlegastos.ledger.application.RecurringOccurrenceGenerator;
import br.com.controlegastos.support.AbstractSubscriptionsApiTest;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import tools.jackson.databind.JsonNode;

/** Spec notifications/event-alerts: reajuste e conta a vencer. */
class SubscriptionAlertsApiIntegrationTest extends AbstractSubscriptionsApiTest {

    @Autowired RecurringOccurrenceGenerator generator;
    @Autowired BillDueNotifier billDue;

    @Test
    @DisplayName("reajuste com o tipo ligado cria um alerta só para o dono, sem valor nem descrição")
    void priceIncreaseAlert() throws Exception {
        clock.setDay("2026-12-10");
        String owner = verifiedToken("alerta-reajuste@example.com");
        String participant = verifiedToken("alerta-reajuste-part@example.com");
        enable(owner, true, false);
        enable(participant, true, false);
        String envelope = createEnvelope(owner, "Lazer");
        invite(owner, envelope, "alerta-reajuste-part@example.com");
        createRecurring(owner, envelope, "EXPENSE", "39.90", 10, "Netflix");
        generator.generateDue();

        confirm(owner, "Netflix", "44.90");

        awaitAlerts(owner, "PRICE_INCREASE", 1);
        assertThat(alerts(participant).toString()).doesNotContain("PRICE_INCREASE");
        assertThat(alerts(owner).toString()).doesNotContain("44.90").doesNotContain("Netflix");
    }

    @Test
    @DisplayName("reajuste com o tipo desligado não cria alerta")
    void priceIncreaseOff() throws Exception {
        clock.setDay("2026-12-10");
        String owner = token("alerta-reajuste-off@example.com");
        String envelope = createEnvelope(owner, "Lazer");
        createRecurring(owner, envelope, "EXPENSE", "39.90", 10, "Netflix");
        generator.generateDue();

        confirm(owner, "Netflix", "44.90");

        assertNoAlerts(owner, "PRICE_INCREASE");
    }

    @Test
    @DisplayName("na véspera há um único alerta por vencimento, mesmo após repetir e dispensar")
    void billDueOncePerDueDate() throws Exception {
        String owner = token("alerta-vencimento@example.com");
        enable(owner, false, true);
        String envelope = createEnvelope(owner, "Lazer");
        createRecurring(owner, envelope, "EXPENSE", "39.90", 10, "Netflix");
        clock.setDay("2027-01-09");
        owner = login("alerta-vencimento@example.com");

        billDue.publishDueBills();
        billDue.publishDueBills();

        awaitAlerts(owner, "BILL_DUE", 1);
        JsonNode alert = alerts(owner).get(0);
        assertThat(alert.get("envelopeName").asString()).isEqualTo("Lazer");
        assertThat(alert.get("referenceMonth").asString()).isEqualTo("2027-01");
        assertThat(alert.toString()).doesNotContain("39.90").doesNotContain("Netflix");

        postAs(owner, "/api/v1/alerts/{id}/dismiss", Map.of(), alert.get("id").asString())
                .andExpect(status().isNoContent());
        billDue.publishDueBills();
        assertNoAlerts(owner, "BILL_DUE");
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM in_app_alert a JOIN user_account u ON u.id = a.owner_id
                WHERE u.email_normalized = 'alerta-vencimento@example.com' AND a.alert_type = 'BILL_DUE'
                """, Integer.class)).isEqualTo(1);
    }

    @Test
    @DisplayName("duas contas que vencem amanhã, uma delas gasto anual, geram um alerta cada")
    void billDueForRecurrenceAndAnnualExpense() throws Exception {
        String owner = token("alerta-anual@example.com");
        enable(owner, false, true);
        createRecurring(owner, createEnvelope(owner, "Lazer"), "EXPENSE", "39.90", 10, "Netflix");
        createAnnual(owner, "IPVA", "1200.00", 1, 10);
        clock.setDay("2027-01-09");
        owner = login("alerta-anual@example.com");

        billDue.publishDueBills();

        awaitAlerts(owner, "BILL_DUE", 2);
    }

    @Test
    @DisplayName("tipo desligado, recorrência pausada ou excluída não geram alerta")
    void billDueSkipped() throws Exception {
        String off = token("alerta-off@example.com");
        createRecurring(off, createEnvelope(off, "Lazer"), "EXPENSE", "39.90", 10, "Netflix");
        String owner = token("alerta-pausada@example.com");
        enable(owner, false, true);
        String envelope = createEnvelope(owner, "Lazer");
        String paused = createRecurring(owner, envelope, "EXPENSE", "10.00", 10, "Pausada");
        jdbc.update("UPDATE recurring_entry SET active = false WHERE id = ?::uuid", paused);
        String deleted = createRecurring(owner, envelope, "EXPENSE", "10.00", 10, "Excluída");
        deleteAs(owner, "/api/v1/envelopes/{id}/recurring-entries/{rid}", envelope, deleted)
                .andExpect(status().isNoContent());
        clock.setDay("2027-01-09");
        off = login("alerta-off@example.com");
        owner = login("alerta-pausada@example.com");

        billDue.publishDueBills();

        assertNoAlerts(off, "BILL_DUE");
        assertNoAlerts(owner, "BILL_DUE");
    }

    @Test
    @DisplayName("participante com o tipo ligado não recebe a conta da dona")
    void billDueNotForParticipants() throws Exception {
        String owner = verifiedToken("alerta-dona@example.com");
        String participant = verifiedToken("alerta-part@example.com");
        enable(owner, false, true);
        enable(participant, false, true);
        String envelope = createEnvelope(owner, "Casa");
        invite(owner, envelope, "alerta-part@example.com");
        createRecurring(owner, envelope, "EXPENSE", "39.90", 10, "Netflix");
        clock.setDay("2027-01-09");
        owner = login("alerta-dona@example.com");
        participant = login("alerta-part@example.com");

        billDue.publishDueBills();

        awaitAlerts(owner, "BILL_DUE", 1);
        assertNoAlerts(participant, "BILL_DUE");
    }

    private void enable(String token, boolean priceIncrease, boolean billDueOn) throws Exception {
        mockMvc.perform(put("/api/v1/notifications/preferences").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("dailyReminder", false,
                                "negativeBalance", false, "sharedExpense", false, "reminderTime", "20:00",
                                "priceIncrease", priceIncrease, "billDue", billDueOn))))
                .andExpect(status().isOk());
    }

    private JsonNode alerts(String token) throws Exception {
        return json(getAs(token, "/api/v1/alerts").andReturn()).get("items");
    }

    private long count(String token, String type) throws Exception {
        return alerts(token).findValuesAsString("type").stream().filter(type::equals).count();
    }

    private void awaitAlerts(String token, String type, int expected) {
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(count(token, type)).isEqualTo(expected));
    }

    private void assertNoAlerts(String token, String type) throws Exception {
        Thread.sleep(500); // alertas nascem de evento assíncrono
        assertThat(count(token, type)).isZero();
    }
}
