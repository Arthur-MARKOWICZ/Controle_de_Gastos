package br.com.controlegastos.business;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Spec business/business-revenue: alertas de 80% e 100%. */
class MeiLimitAlertApiIntegrationTest extends AbstractBusinessApiTest {

    @Test
    @DisplayName("80% sem arredondar cria um alerta sem valores; 100% cria o segundo")
    void crossingBands() throws Exception {
        String owner = optedIn("lim-80@example.com", "2025-01-10");
        revenue(owner, "87999.99", "2027-02-10");
        assertNoAlert(owner);

        revenue(owner, "0.01", "2027-02-11");

        awaitAlerts(owner, 1);
        assertThat(read(owner, "/api/v1/alerts").toString()).doesNotContain("88000").doesNotContain("110000");

        revenue(owner, "22000.00", "2027-02-12");
        awaitAlerts(owner, 2);
        revenue(owner, "1.00", "2027-02-13");
        Thread.sleep(500);
        assertThat(count(owner)).isEqualTo(2);
    }

    @Test
    @DisplayName("remover e registrar de novo não repete o alerta do ano")
    void removedAndRegisteredAgain() throws Exception {
        String owner = optedIn("lim-repete@example.com", "2025-01-10");
        String id = revenue(owner, "88000.00", "2027-02-10");
        awaitAlerts(owner, 1);

        deleteAs(owner, REVENUES + "/{id}", id).andExpect(status().isNoContent());
        revenue(owner, "88000.00", "2027-02-10");

        Thread.sleep(500);
        assertThat(count(owner)).isEqualTo(1);
    }

    @Test
    @DisplayName("cruzar as duas faixas de uma vez cria só o alerta de 100%")
    void bothBandsAtOnce() throws Exception {
        String owner = optedIn("lim-duas@example.com", "2025-01-10");

        revenue(owner, "120000.00", "2027-02-10");

        awaitAlerts(owner, 1);
        Thread.sleep(500);
        assertThat(count(owner)).isEqualTo(1);
    }

    @Test
    @DisplayName("no ano de abertura o alerta usa o limite proporcional")
    void proportional() throws Exception {
        String owner = optedIn("lim-proporcional@example.com", "2027-03-15");

        revenue(owner, "73333.36", "2027-03-16");

        awaitAlerts(owner, 1);
    }

    @Test
    @DisplayName("com MEI_LIMIT desligado não há alerta e a consulta mostra o percentual")
    void optOut() throws Exception {
        String owner = token("lim-off@example.com");
        mei(owner, "2025-01-10");

        revenue(owner, "121000.00", "2027-02-10");

        assertNoAlert(owner);
        getAs(owner, SUMMARY, 2027).andExpect(jsonPath("$.percent").value(110.0));
    }

    private String optedIn(String email, String openingDate) throws Exception {
        String owner = token(email);
        mei(owner, openingDate);
        putAs(owner, "/api/v1/notifications/preferences", Map.of("dailyReminder", false, "negativeBalance", false,
                "sharedExpense", false, "reminderTime", "20:00", "meiLimit", true))
                .andExpect(status().isOk()).andExpect(jsonPath("$.meiLimit").value(true));
        return owner;
    }

    private long count(String token) throws Exception {
        return read(token, "/api/v1/alerts").get("items").findValuesAsString("type").stream()
                .filter("MEI_LIMIT"::equals).count();
    }

    private void awaitAlerts(String token, int expected) {
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(count(token)).isEqualTo(expected));
    }

    private void assertNoAlert(String token) throws Exception {
        Thread.sleep(500); // alertas nascem de evento assíncrono
        assertThat(count(token)).isZero();
    }
}
