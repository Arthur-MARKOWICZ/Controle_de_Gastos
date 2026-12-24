package br.com.controlegastos.business;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.business.application.DasReminder;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

/** Spec business/das-reminder. */
class DasApiIntegrationTest extends AbstractBusinessApiTest {

    private static final String COMPETENCE = DAS + "/{competence}";

    @Autowired DasReminder reminder;

    @Test
    @DisplayName("últimos 12 meses até o mês corrente, vencendo no dia 20 do mês seguinte")
    void status12Months() throws Exception {
        String owner = token("das-lista@example.com");
        mei(owner, "2025-01-10");

        JsonNode items = read(owner, DAS).get("items");

        assertThat(items.findValuesAsString("competence")).hasSize(12).contains("2026-04", "2027-03")
                .doesNotContain("2026-03", "2027-04");
        for (JsonNode item : items) {
            if (item.get("competence").asString().equals("2027-01")) {
                assertThat(item.get("dueDate").asString()).isEqualTo("2027-02-20");
                assertThat(item.get("paid").asBoolean()).isFalse();
            }
            if (item.get("competence").asString().equals("2026-12")) {
                assertThat(item.get("dueDate").asString()).isEqualTo("2027-01-20");
            }
        }
    }

    @Test
    @DisplayName("não há competência anterior à abertura")
    void sinceOpening() throws Exception {
        String owner = token("das-abertura@example.com");
        mei(owner, "2027-03-15");

        assertThat(read(owner, DAS).get("items").findValuesAsString("competence")).containsExactly("2027-03");
    }

    @Test
    @DisplayName("autônomo recebe 409")
    void autonomous() throws Exception {
        String owner = token("das-autonomo@example.com");
        putAs(owner, PROFILE, Map.of("type", "AUTONOMOUS")).andExpect(status().isOk());

        getAs(owner, DAS).andExpect(status().isConflict());
        putAs(owner, COMPETENCE, Map.of(), "2027-01").andExpect(status().isConflict());
    }

    @Test
    @DisplayName("marcar duas vezes mantém um registro, não cria gasto, e desmarcar é idempotente")
    void markAndUnmark() throws Exception {
        String owner = token("das-marca@example.com");
        mei(owner, "2025-01-10");
        int entries = jdbc.queryForObject("SELECT count(*) FROM ledger_entry", Integer.class);

        putAs(owner, COMPETENCE, Map.of(), "2027-01").andExpect(status().is2xxSuccessful());
        putAs(owner, COMPETENCE, Map.of(), "2027-01").andExpect(status().is2xxSuccessful());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM das_payment WHERE owner_id = ?", Integer.class,
                userId("das-marca@example.com"))).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM ledger_entry", Integer.class)).isEqualTo(entries);
        assertThat(read(owner, DAS).toString()).contains("\"paid\":true");

        deleteAs(owner, COMPETENCE, "2027-01").andExpect(status().is2xxSuccessful());
        deleteAs(owner, COMPETENCE, "2027-01").andExpect(status().is2xxSuccessful());
        assertThat(read(owner, DAS).toString()).doesNotContain("\"paid\":true");
    }

    @Test
    @DisplayName("competência futura, anterior à abertura ou mal formada é 400")
    void invalidCompetence() throws Exception {
        String owner = token("das-invalida@example.com");
        mei(owner, "2027-02-01");

        for (String competence : new String[] {"2027-04", "2027-01", "2027-13"}) {
            putAs(owner, COMPETENCE, Map.of(), competence).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.status").value(400));
        }
    }

    @Test
    @DisplayName("do dia 15 ao 20 há um único alerta da competência anterior, sem valores")
    void reminderOnce() throws Exception {
        String owner = optedIn("das-aviso@example.com", "2027-01-02");

        clock.setDay("2027-02-14");
        owner = login("das-aviso@example.com");
        reminder.publishDueReminders();
        assertNoAlert(owner);

        clock.setDay("2027-02-15");
        owner = login("das-aviso@example.com");
        reminder.publishDueReminders();
        reminder.publishDueReminders();

        String token = owner;
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(count(token)).isEqualTo(1));
        JsonNode alert = read(owner, "/api/v1/alerts").get("items").get(0);
        assertThat(alert.get("referenceMonth").asString()).isEqualTo("2027-01");
        assertThat(alert.toString()).doesNotContain("amount");

        clock.setDay("2027-02-20");
        owner = login("das-aviso@example.com");
        reminder.publishDueReminders();
        Thread.sleep(500);
        assertThat(count(owner)).isEqualTo(1);
    }

    @Test
    @DisplayName("competência paga, tipo desligado ou fora da janela não geram alerta")
    void reminderSkipped() throws Exception {
        String paid = optedIn("das-pago@example.com", "2027-01-10");
        putAs(paid, COMPETENCE, Map.of(), "2027-01").andExpect(status().is2xxSuccessful());
        String off = token("das-desligado@example.com");
        mei(off, "2025-01-10");
        String late = optedIn("das-atrasado@example.com", "2027-01-10");

        clock.setDay("2027-02-15");
        paid = login("das-pago@example.com");
        off = login("das-desligado@example.com");
        late = login("das-atrasado@example.com");
        putAs(late, "/api/v1/notifications/preferences", preferences(false)).andExpect(status().isOk());
        reminder.publishDueReminders();
        assertNoAlert(paid);
        assertNoAlert(off);

        clock.setDay("2027-02-21");
        late = login("das-atrasado@example.com");
        putAs(late, "/api/v1/notifications/preferences", preferences(true)).andExpect(status().isOk());
        reminder.publishDueReminders();
        assertNoAlert(late);
    }

    /** Cadastra em 2027-01-10, data a partir da qual as aberturas usadas aqui são válidas. */
    private String optedIn(String email, String openingDate) throws Exception {
        clock.setDay("2027-01-10");
        String owner = token(email);
        mei(owner, openingDate);
        putAs(owner, "/api/v1/notifications/preferences", preferences(true))
                .andExpect(status().isOk()).andExpect(jsonPath("$.dasDue").value(true));
        return owner;
    }

    private static Map<String, Object> preferences(boolean dasDue) {
        return Map.of("dailyReminder", false, "negativeBalance", false, "sharedExpense", false,
                "reminderTime", "20:00", "dasDue", dasDue);
    }

    private long count(String token) throws Exception {
        return read(token, "/api/v1/alerts").get("items").findValuesAsString("type").stream()
                .filter("DAS_DUE"::equals).count();
    }

    private void assertNoAlert(String token) throws Exception {
        Thread.sleep(500);
        assertThat(count(token)).isZero();
    }
}
