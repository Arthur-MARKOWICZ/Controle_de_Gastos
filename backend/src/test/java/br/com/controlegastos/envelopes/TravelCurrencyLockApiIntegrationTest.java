package br.com.controlegastos.envelopes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.support.AbstractTravelApiTest;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;

/** Spec envelopes/travel-envelope: "Currency is locked after the first entry". */
class TravelCurrencyLockApiIntegrationTest extends AbstractTravelApiTest {

    private static final Map<String, Object> TO_EUR = Map.of("currency", "EUR");

    private void assertLocked(String owner, String id) throws Exception {
        edit(owner, id, TO_EUR).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CURRENCY_LOCKED"));
        assertThat(envelope(owner, id).get("currency").asString()).isEqualTo("USD");
    }

    @Test
    @DisplayName("sem lançamentos a moeda troca, e o gasto seguinte é na nova moeda")
    void trocaAntesDoPrimeiroGasto() throws Exception {
        String owner = token("trava-livre@example.com");
        String id = createTravel(owner, "Viagem", "USD", null);

        edit(owner, id, TO_EUR).andExpect(status().isOk()).andExpect(jsonPath("$.currency").value("EUR"));

        spend(owner, id, "10.00", "EUR", FEBRUARY, "Café").andExpect(status().isCreated());
    }

    @Test
    @DisplayName("com planejado, trocar só a moeda responde 400; com novo planejado ou null é aceito")
    void trocaComPlanejado() throws Exception {
        String owner = token("trava-planejado@example.com");
        String id = createTravel(owner, "Viagem", "USD", "1000.00");

        edit(owner, id, TO_EUR).andExpect(status().isBadRequest());
        assertThat(envelope(owner, id).get("currency").asString()).isEqualTo("USD");

        edit(owner, id, Map.of("currency", "EUR", "plannedAmount", money("900.00", "EUR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.travel.plannedAmount.amount").value("900.00"))
                .andExpect(jsonPath("$.travel.plannedAmount.currency").value("EUR"));
        Map<String, Object> removing = new HashMap<>(Map.of("currency", "GBP"));
        removing.put("plannedAmount", null);
        edit(owner, id, removing).andExpect(status().isOk()).andExpect(jsonPath("$.currency").value("GBP"));
    }

    @Test
    @DisplayName("gasto ativo trava a moeda, e o excluído continua travando")
    void gastoAtivoEExcluido() throws Exception {
        String owner = token("trava-gasto@example.com");
        String id = createTravel(owner, "Viagem", "USD", null);
        String entry = spent(owner, id, "10.00", "USD", FEBRUARY, "Café");
        assertLocked(owner, id);

        deleteAs(owner, "/api/v1/ledger/entries/" + entry).andExpect(status().isNoContent());

        assertLocked(owner, id);
    }

    @Test
    @DisplayName("gasto movido para outra verba continua travando a viagem de origem")
    void gastoMovido() throws Exception {
        String owner = token("trava-movido@example.com");
        String source = createTravel(owner, "Origem", "USD", null);
        String destination = createTravel(owner, "Destino", "USD", null);
        String entry = spent(owner, source, "10.00", "USD", FEBRUARY, "Café");
        editEntry(owner, entry, destination, "10.00", "USD", "Café").andExpect(status().isOk());

        assertLocked(owner, source);
        assertLocked(owner, destination);
    }

    @Test
    @DisplayName("gasto pendente de aprovação trava a moeda")
    void gastoPendente() throws Exception {
        String owner = token("trava-pend-dono@example.com");
        String member = token("trava-pend@example.com");
        String id = createTravel(owner, "Viagem", "USD", null);
        share(id, "trava-pend-dono@example.com", "trava-pend@example.com", "MEMBER");
        setRules(owner, id, "EQUAL", "100.00").andExpect(status().isOk());
        spend(member, id, "150.00", "USD", FEBRUARY, "Hotel").andExpect(status().isAccepted());

        assertLocked(owner, id);
    }

    @Test
    @DisplayName("repetir a moeda atual depois do primeiro gasto não é troca")
    void mesmaMoeda() throws Exception {
        String owner = token("trava-mesma@example.com");
        String id = createTravel(owner, "Viagem", "USD", null);
        spent(owner, id, "10.00", "USD", FEBRUARY, "Café");

        edit(owner, id, Map.of("currency", "USD", "name", "Miami")).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Miami"));
    }

    @ParameterizedTest(name = "gasto pendente = {0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("troca de moeda e primeiro gasto simultâneos: só uma das operações é aceita")
    void trocaEGastoSimultaneos(boolean pending) throws Exception {
        String ownerEmail = "trava-corrida-dono-" + pending + "@example.com";
        String memberEmail = "trava-corrida-" + pending + "@example.com";
        String owner = token(ownerEmail);
        String member = token(memberEmail);
        try (var pool = Executors.newFixedThreadPool(2)) {
            for (int round = 0; round < 10; round++) {
                String id = createTravel(owner, "Corrida " + round, "USD", null);
                share(id, ownerEmail, memberEmail, "MEMBER");
                if (pending) setRules(owner, id, "EQUAL", "5.00").andExpect(status().isOk());
                long version = envelope(owner, id).get("version").asLong();
                CyclicBarrier start = new CyclicBarrier(2);
                Callable<Integer> change = () -> {
                    start.await(10, TimeUnit.SECONDS);
                    return patchAs(owner, id, version, TO_EUR).andReturn().getResponse().getStatus();
                };
                Callable<Integer> expense = () -> {
                    start.await(10, TimeUnit.SECONDS);
                    return spend(member, id, "10.00", "USD", FEBRUARY, "Café").andReturn().getResponse().getStatus();
                };

                var changed = pool.submit(change);
                var spent = pool.submit(expense);
                List<Integer> statuses = List.of(changed.get(30, TimeUnit.SECONDS), spent.get(30, TimeUnit.SECONDS));

                // Gasto primeiro: troca recusada (409). Troca primeiro: gasto em USD recusado (400).
                assertThat(statuses).as("rodada %d", round)
                        .isIn(List.of(409, pending ? 202 : 201), List.of(200, 400));
                boolean accepted = statuses.getFirst() == 409;
                assertThat(envelope(owner, id).get("currency").asString()).isEqualTo(accepted ? "USD" : "EUR");
                assertThat(entryCount(id)).isEqualTo(accepted && !pending ? 1 : 0);
            }
        }
    }

    private void assertCurrencyLocked(String token, String id, Boolean expected) throws Exception {
        JsonNode summary = json(getAs(token, "/api/v1/ledger/summary?month=2027-02").andReturn()).get("envelopes");
        JsonNode listed = summary.valueStream().filter(item -> item.get("id").asString().equals(id)).findFirst().orElseThrow();
        assertThat(List.of(envelope(token, id), listed)).allSatisfy(view -> {
            JsonNode locked = view.get("travel").get("currencyLocked");
            assertThat(locked.isNull() ? null : locked.asBoolean()).isEqualTo(expected);
        });
    }

    @Test
    @DisplayName("currencyLocked é falso na viagem nova e verdadeiro com gasto ativo ou só excluído")
    void travaVisivel() throws Exception {
        String owner = token("trava-visivel@example.com");
        String id = createTravel(owner, "Viagem", "USD", null);
        assertCurrencyLocked(owner, id, false);

        String entry = spent(owner, id, "10.00", "USD", FEBRUARY, "Café");
        assertCurrencyLocked(owner, id, true);
        deleteAs(owner, "/api/v1/ledger/entries/" + entry).andExpect(status().isNoContent());

        assertCurrencyLocked(owner, id, true);
        assertThat(envelope(owner, id).at("/travel/spentAmount/amount").asString()).isEqualTo("0.00");
    }

    @Test
    @DisplayName("currencyLocked continua verdadeiro na viagem de onde o gasto saiu, e a troca segue recusada")
    void travaVisivelComGastoMovido() throws Exception {
        String owner = token("trava-visivel-movido@example.com");
        String source = createTravel(owner, "Origem", "USD", null);
        String destination = createTravel(owner, "Destino", "USD", null);
        String entry = spent(owner, source, "10.00", "USD", FEBRUARY, "Café");
        editEntry(owner, entry, destination, "10.00", "USD", "Café").andExpect(status().isOk());

        assertCurrencyLocked(owner, source, true);
        assertLocked(owner, source);
    }

    @Test
    @DisplayName("currencyLocked conta gasto pendente, aparece para MEMBER e é nulo para DEPENDENT")
    void travaVisivelPorPerfil() throws Exception {
        String owner = token("trava-perfil-a@example.com");
        String member = token("trava-perfil-b@example.com");
        String dependent = token("trava-perfil-c@example.com");
        String id = createTravel(owner, "Viagem", "USD", null);
        share(id, "trava-perfil-a@example.com", "trava-perfil-b@example.com", "MEMBER");
        share(id, "trava-perfil-a@example.com", "trava-perfil-c@example.com", "DEPENDENT");
        setRules(owner, id, "EQUAL", "100.00").andExpect(status().isOk());
        assertCurrencyLocked(owner, id, false);
        spend(member, id, "150.00", "USD", FEBRUARY, "Hotel").andExpect(status().isAccepted());

        assertCurrencyLocked(owner, id, true);
        assertCurrencyLocked(member, id, true);
        assertCurrencyLocked(dependent, id, null);
    }
}
