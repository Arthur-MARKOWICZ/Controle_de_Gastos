package br.com.controlegastos.notifications;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.support.AbstractTravelApiTest;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Spec notifications/event-alerts: alerta de viagem acima do planejado. */
class TravelAlertsApiIntegrationTest extends AbstractTravelApiTest {

    private List<String> activeEnvelopes(String token) throws Exception {
        return json(getAs(token, "/api/v1/alerts").andExpect(status().isOk()).andReturn()).get("items").valueStream()
                .filter(item -> item.get("type").asString().equals("NEGATIVE_BALANCE"))
                .map(item -> item.get("envelopeId").asString()).toList();
    }

    private void awaitActive(String token, String... envelopeIds) {
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(activeEnvelopes(token)).containsExactlyInAnyOrder(envelopeIds));
    }

    /** Alertas já criados para a verba, ativos ou não. */
    private int created(String envelopeId) {
        return jdbc.queryForObject("SELECT count(*) FROM in_app_alert WHERE envelope_id = ?", Integer.class,
                UUID.fromString(envelopeId));
    }

    /** Os alertas são assíncronos: estoura outra viagem e espera o alerta dela para provar a ausência do primeiro. */
    private String sentinel(String owner) throws Exception {
        String id = createTravel(owner, "Sentinela", "BRL", "1.00");
        spent(owner, id, "2.00", "BRL", FEBRUARY, "Sentinela");
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(activeEnvelopes(owner)).contains(id));
        return id;
    }

    @Test
    @DisplayName("cruzar o planejado alerta só o dono, sem valores nem moeda")
    void cruzaOPlanejado() throws Exception {
        String owner = token("alerta-dono@example.com");
        String member = token("alerta-membro@example.com");
        String trip = createTravel(owner, "Europa", "EUR", "1500.00");
        share(trip, "alerta-dono@example.com", "alerta-membro@example.com", "MEMBER");
        spent(owner, trip, "1450.00", "EUR", FEBRUARY, "Hotel");

        spent(owner, trip, "270.00", "EUR", FEBRUARY, "Passeio");

        awaitActive(owner, trip);
        assertThat(getAs(owner, "/api/v1/alerts").andReturn().getResponse().getContentAsString())
                .doesNotContain("1500.00", "1720.00", "270.00", "220.00", "EUR", "€");
        assertThat(activeEnvelopes(member)).isEmpty();
    }

    @Test
    @DisplayName("a lista de alertas informa o propósito da viagem, sem valor nem moeda")
    void propositoNaLista() throws Exception {
        String owner = token("alerta-proposito@example.com");
        String trip = createTravel(owner, "Europa", "EUR", "100.00");
        spent(owner, trip, "150.00", "EUR", FEBRUARY, "Hotel");
        awaitActive(owner, trip);

        var items = json(getAs(owner, "/api/v1/alerts").andExpect(status().isOk()).andReturn()).get("items");
        assertThat(items.valueStream()
                .filter(item -> item.get("envelopeId").asString().equals(trip))
                .map(item -> item.get("envelopePurpose").asString())
                .toList()).containsExactly("TRAVEL");
        assertThat(getAs(owner, "/api/v1/alerts").andReturn().getResponse().getContentAsString())
                .doesNotContain("150.00", "EUR", "€");
    }

    @Test
    @DisplayName("já acima do planejado, gasto em outro mês não cria alerta novo")
    void jaEstavaAcima() throws Exception {
        String owner = token("alerta-acima@example.com");
        String trip = createTravel(owner, "Europa", "EUR", "100.00");
        spent(owner, trip, "150.00", "EUR", JANUARY, "Hotel");
        awaitActive(owner, trip);

        spent(owner, trip, "10.00", "EUR", FEBRUARY, "Café");
        spent(owner, trip, "10.00", "EUR", "2026-12-10", "Seguro");

        String other = sentinel(owner);
        awaitActive(owner, trip, other);
        assertThat(created(trip)).isEqualTo(1);
    }

    @Test
    @DisplayName("excluir gasto de outro mês e voltar para dentro do planejado resolve o alerta")
    void voltaParaDentroPorExclusao() throws Exception {
        String owner = token("alerta-exclui@example.com");
        String trip = createTravel(owner, "Europa", "EUR", "100.00");
        String january = spent(owner, trip, "60.00", "EUR", JANUARY, "Trem");
        spent(owner, trip, "60.00", "EUR", FEBRUARY, "Hotel");
        awaitActive(owner, trip);

        deleteAs(owner, "/api/v1/ledger/entries/" + january).andExpect(status().isNoContent());

        awaitActive(owner);
    }

    @Test
    @DisplayName("aumentar o planejado até o total gasto resolve o alerta; aumento insuficiente não")
    void planejadoAumentado() throws Exception {
        String owner = token("alerta-aumenta@example.com");
        String trip = createTravel(owner, "Europa", "EUR", "100.00");
        spent(owner, trip, "150.00", "EUR", JANUARY, "Hotel");
        awaitActive(owner, trip);

        edit(owner, trip, Map.of("plannedAmount", money("149.99", "EUR"))).andExpect(status().isOk());
        String other = sentinel(owner);
        awaitActive(owner, trip, other);
        edit(owner, trip, Map.of("plannedAmount", money("150.00", "EUR"))).andExpect(status().isOk());

        awaitActive(owner, other);
    }

    @Test
    @DisplayName("remover o planejado resolve o alerta")
    void planejadoRemovido() throws Exception {
        String owner = token("alerta-remove@example.com");
        String trip = createTravel(owner, "Europa", "EUR", "100.00");
        spent(owner, trip, "150.00", "EUR", FEBRUARY, "Hotel");
        awaitActive(owner, trip);
        Map<String, Object> removal = new HashMap<>();
        removal.put("plannedAmount", null);

        edit(owner, trip, removal).andExpect(status().isOk());

        awaitActive(owner);
    }

    @Test
    @DisplayName("viagem sem planejado e gasto exatamente no planejado não geram alerta")
    void semCruzar() throws Exception {
        String owner = token("alerta-sem@example.com");
        String unplanned = createTravel(owner, "Bahia", "BRL", null);
        String exact = createTravel(owner, "Europa", "EUR", "100.00");
        spent(owner, unplanned, "9000.00", "BRL", FEBRUARY, "Hotel");
        spent(owner, exact, "100.00", "EUR", FEBRUARY, "Hotel");

        String other = sentinel(owner);

        awaitActive(owner, other);
        assertThat(created(unplanned) + created(exact)).isZero();
    }

    @Test
    @DisplayName("reduzir o planejado abaixo do já gasto alerta o dono; reduzir até o gasto não")
    void planejadoReduzido() throws Exception {
        String owner = token("alerta-reduz@example.com");
        String trip = createTravel(owner, "Europa", "EUR", "1000.00");
        spent(owner, trip, "900.00", "EUR", JANUARY, "Hotel");
        edit(owner, trip, Map.of("plannedAmount", money("900.00", "EUR"))).andExpect(status().isOk());
        String other = sentinel(owner);
        awaitActive(owner, other);

        edit(owner, trip, Map.of("plannedAmount", money("800.00", "EUR"))).andExpect(status().isOk());

        awaitActive(owner, trip, other);
    }
}
