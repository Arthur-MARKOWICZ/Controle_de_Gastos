package br.com.controlegastos.envelopes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.support.AbstractTravelApiTest;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import tools.jackson.databind.JsonNode;

/** Spec envelopes/travel-envelope: criação, edição, leitura e autorização. */
class TravelEnvelopeApiIntegrationTest extends AbstractTravelApiTest {

    private static Map<String, Object> nullable(String field, Object value) {
        Map<String, Object> body = new HashMap<>();
        body.put(field, value);
        return body;
    }

    private int envelopeCount(String email) {
        return jdbc.queryForObject("SELECT count(*) FROM envelope WHERE owner_id = ?", Integer.class, userId(email));
    }

    @Test
    @DisplayName("viagem só com nome nasce em BRL, sem planejado e sem datas")
    void soComNome() throws Exception {
        String owner = token("viagem-nome@example.com");

        create(owner, travel("Bahia")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.purpose").value("TRAVEL"))
                .andExpect(jsonPath("$.currency").value("BRL"))
                .andExpect(jsonPath("$.role").value("OWNER"))
                .andExpect(jsonPath("$.isNegative").value(false))
                .andExpect(jsonPath("$.travel.plannedAmount").value(nullValue()))
                .andExpect(jsonPath("$.travel.spentAmount.amount").value("0.00"))
                .andExpect(jsonPath("$.travel.remainingAmount").value(nullValue()))
                .andExpect(jsonPath("$.travel.exceededAmount").value(nullValue()))
                .andExpect(jsonPath("$.travel.startDate").value(nullValue()))
                .andExpect(jsonPath("$.travel.endDate").value(nullValue()));
    }

    @Test
    @DisplayName("viagem completa devolve moeda, planejado e datas também na leitura e na lista")
    void completa() throws Exception {
        String owner = token("viagem-completa@example.com");
        Map<String, Object> body = travel("Europa");
        body.put("currency", "EUR");
        body.put("plannedAmount", money("1500.00", "EUR"));
        body.put("startDate", "2027-01-20");
        body.put("endDate", "2027-02-05");

        JsonNode created = json(create(owner, body).andExpect(status().isCreated()).andReturn());
        JsonNode read = envelope(owner, created.get("id").asString());
        JsonNode listed = json(getAs(owner, "/api/v1/envelopes").andReturn()).get(0);

        assertThat(List.of(created, read, listed)).allSatisfy(view -> {
            assertThat(view.get("currency").asString()).isEqualTo("EUR");
            assertThat(view.at("/travel/plannedAmount/amount").asString()).isEqualTo("1500.00");
            assertThat(view.at("/travel/plannedAmount/currency").asString()).isEqualTo("EUR");
            assertThat(view.at("/travel/spentAmount/currency").asString()).isEqualTo("EUR");
            assertThat(view.at("/travel/remainingAmount/amount").asString()).isEqualTo("1500.00");
            assertThat(view.at("/travel/exceededAmount/amount").asString()).isEqualTo("0.00");
            assertThat(view.at("/available/currency").asString()).isEqualTo("EUR");
            assertThat(view.at("/travel/startDate").asString()).isEqualTo("2027-01-20");
            assertThat(view.at("/travel/endDate").asString()).isEqualTo("2027-02-05");
        });
    }

    @Test
    @DisplayName("verba comum continua em BRL e sem dados de viagem")
    void verbaComum() throws Exception {
        String owner = token("viagem-comum@example.com");

        JsonNode view = envelope(owner, createEnvelope(owner, "Mercado"));

        assertThat(view.get("currency").asString()).isEqualTo("BRL");
        assertThat(view.path("travel").isNull() || view.path("travel").isMissingNode()).isTrue();
    }

    @Test
    @DisplayName("campos de outros propósitos são recusados e nada é criado")
    void camposDeOutroProposito() throws Exception {
        String owner = token("viagem-campos@example.com");
        Map<String, Object> invalid = Map.of("baseAmount", money("100.00"), "targetAmount", money("100.00"),
                "targetMonth", "2027-12", "annualAmount", money("100.00"), "dueMonth", 3, "dueDay", 10,
                "fundingMode", "MONTHLY", "wealthAllocation", true);

        for (var field : invalid.entrySet()) {
            Map<String, Object> body = travel("Bahia");
            body.put(field.getKey(), field.getValue());
            assertThat(create(owner, body).andReturn().getResponse().getStatus()).as(field.getKey()).isEqualTo(400);
        }
        assertThat(envelopeCount("viagem-campos@example.com")).isZero();
    }

    @Test
    @DisplayName("sem sessão a criação responde 401")
    void semSessao() throws Exception {
        mockMvc.perform(post("/api/v1/envelopes").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(travel("Bahia")))).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("planejado acima da renda é aceito")
    void planejadoAcimaDaRenda() throws Exception {
        String owner = token("viagem-renda@example.com");
        insertMonthlyIncome(userId("viagem-renda@example.com"), "2027-01-01", "5000.00");

        String id = createTravel(owner, "Volta ao mundo", "BRL", "80000.00");

        assertThat(envelope(owner, id).at("/travel/plannedAmount/amount").asString()).isEqualTo("80000.00");
    }

    @Test
    @DisplayName("sem renda cadastrada, criar viagem e gastar são aceitos")
    void semRenda() throws Exception {
        String owner = token("viagem-sem-renda@example.com");
        String id = createTravel(owner, "Bahia", "BRL", "1000.00");

        spend(owner, id, "50.00", "BRL", FEBRUARY, "Almoço").andExpect(status().isCreated());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.00", "-10.00", "10.123", "10.5"})
    @DisplayName("planejado zero, negativo ou fora de duas casas responde 400")
    void planejadoInvalido(String amount) throws Exception {
        String email = "viagem-plan" + Integer.toHexString(amount.hashCode()) + "@example.com";
        String owner = token(email);
        Map<String, Object> body = travel("Bahia");
        body.put("plannedAmount", money(amount));

        create(owner, body).andExpect(status().isBadRequest());

        assertThat(envelopeCount(email)).isZero();
    }

    @Test
    @DisplayName("planejado em moeda diferente da viagem responde 400 ao criar e ao editar")
    void planejadoEmOutraMoeda() throws Exception {
        String owner = token("viagem-plan-moeda@example.com");
        Map<String, Object> body = travel("Europa");
        body.put("currency", "EUR");
        body.put("plannedAmount", money("100.00", "BRL"));

        create(owner, body).andExpect(status().isBadRequest());
        String id = createTravel(owner, "Europa", "EUR", "1500.00");
        edit(owner, id, Map.of("plannedAmount", money("100.00", "BRL"))).andExpect(status().isBadRequest());

        assertThat(envelope(owner, id).at("/travel/plannedAmount/amount").asString()).isEqualTo("1500.00");
    }

    @Test
    @DisplayName("PATCH: null remove o planejado e mantém os gastos; ausente mantém os demais campos")
    void removerPlanejado() throws Exception {
        String owner = token("viagem-remove@example.com");
        Map<String, Object> body = travel("Europa");
        body.putAll(Map.of("currency", "EUR", "plannedAmount", money("1500.00", "EUR"), "startDate", "2027-01-20"));
        String id = id(create(owner, body).andExpect(status().isCreated()));
        spent(owner, id, "40.00", "EUR", JANUARY, "Museu");

        edit(owner, id, Map.of("name", "Eurotrip")).andExpect(status().isOk())
                .andExpect(jsonPath("$.travel.plannedAmount.amount").value("1500.00"));
        edit(owner, id, nullable("plannedAmount", null)).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Eurotrip"))
                .andExpect(jsonPath("$.travel.plannedAmount").value(nullValue()))
                .andExpect(jsonPath("$.travel.remainingAmount").value(nullValue()))
                .andExpect(jsonPath("$.travel.spentAmount.amount").value("40.00"))
                .andExpect(jsonPath("$.travel.startDate").value("2027-01-20"));
    }

    @Test
    @DisplayName("fim anterior ao início responde 400 ao criar e ao editar só uma das datas")
    void datasInvertidas() throws Exception {
        String owner = token("viagem-datas@example.com");
        Map<String, Object> inverted = travel("Europa");
        inverted.putAll(Map.of("startDate", "2027-02-05", "endDate", "2027-01-20"));
        create(owner, inverted).andExpect(status().isBadRequest());

        Map<String, Object> valid = travel("Europa");
        valid.putAll(Map.of("startDate", "2027-01-20", "endDate", "2027-02-05"));
        String id = id(create(owner, valid).andExpect(status().isCreated()));

        edit(owner, id, Map.of("endDate", "2027-01-19")).andExpect(status().isBadRequest());
        edit(owner, id, nullable("startDate", null)).andExpect(status().isOk())
                .andExpect(jsonPath("$.travel.startDate").value(nullValue()))
                .andExpect(jsonPath("$.travel.endDate").value("2027-02-05"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"JPY", "XXX"})
    @DisplayName("moeda fora da lista responde 400 com mensagem de moeda não suportada")
    void moedaForaDaLista(String currency) throws Exception {
        String owner = token("viagem-" + currency.toLowerCase() + "@example.com");
        Map<String, Object> body = travel("Longe");
        body.put("currency", currency);

        create(owner, body).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("não suportada")));
    }

    @Test
    @DisplayName("verba LIMIT em USD responde 400")
    void moedaEmOutroProposito() throws Exception {
        String owner = token("viagem-limit-usd@example.com");

        create(owner, new HashMap<>(Map.of("name", "Mercado", "purpose", "LIMIT", "baseAmount", money("100.00"),
                "currency", "USD"))).andExpect(status().isBadRequest());

        assertThat(envelopeCount("viagem-limit-usd@example.com")).isZero();
    }

    @Test
    @DisplayName("viagem não vira LIMIT e LIMIT não vira viagem")
    void trocaDeProposito() throws Exception {
        String owner = token("viagem-proposito@example.com");
        String trip = createTravel(owner, "Bahia", "BRL", null);
        String limit = createEnvelope(owner, "Mercado");

        edit(owner, trip, Map.of("purpose", "LIMIT")).andExpect(status().isBadRequest());
        edit(owner, trip, Map.of("purpose", "LIMIT", "baseAmount", money("10.00"))).andExpect(status().isBadRequest());
        edit(owner, limit, Map.of("purpose", "TRAVEL")).andExpect(status().isBadRequest());

        assertThat(envelope(owner, trip).get("purpose").asString()).isEqualTo("TRAVEL");
        assertThat(envelope(owner, limit).get("purpose").asString()).isEqualTo("LIMIT");
    }

    @Test
    @DisplayName("MEMBER vê planejado e total e registra gasto, mas não edita nem arquiva")
    void participanteMembro() throws Exception {
        String owner = token("viagem-dono@example.com");
        String member = token("viagem-membro@example.com");
        String id = createTravel(owner, "Europa", "EUR", "1500.00");
        share(id, "viagem-dono@example.com", "viagem-membro@example.com", "MEMBER");
        spent(member, id, "40.00", "EUR", FEBRUARY, "Metrô");

        JsonNode view = envelope(member, id);
        assertThat(view.get("role").asString()).isEqualTo("PARTICIPANT");
        assertThat(view.at("/travel/plannedAmount/amount").asString()).isEqualTo("1500.00");
        assertThat(view.at("/travel/spentAmount/amount").asString()).isEqualTo("40.00");

        patchAs(member, id, view.get("version").asLong(), Map.of("plannedAmount", money("9000.00", "EUR")))
                .andExpect(status().isForbidden());
        postAs(member, "/api/v1/envelopes/" + id + "/archive", Map.of()).andExpect(status().isForbidden());
        assertThat(envelope(owner, id).at("/travel/plannedAmount/amount").asString()).isEqualTo("1500.00");
    }

    @Test
    @DisplayName("DEPENDENT registra gasto e vê a moeda, sem planejado nem totais em nenhuma leitura")
    void dependente() throws Exception {
        String owner = token("viagem-dono-dep@example.com");
        String dependent = token("viagem-dep@example.com");
        String id = createTravel(owner, "Europa", "EUR", "100.00");
        share(id, "viagem-dono-dep@example.com", "viagem-dep@example.com", "DEPENDENT");
        spent(owner, id, "150.00", "EUR", FEBRUARY, "Hotel");
        spent(dependent, id, "10.00", "EUR", FEBRUARY, "Sorvete");

        JsonNode summary = json(getAs(dependent, "/api/v1/ledger/summary?month=2027-02").andReturn())
                .get("envelopes").get(0);
        assertThat(List.of(envelope(dependent, id), summary)).allSatisfy(view -> {
            assertThat(view.get("currency").asString()).isEqualTo("EUR");
            for (String field : List.of("plannedAmount", "spentAmount", "remainingAmount", "exceededAmount")) {
                assertThat(view.get("travel").get(field).isNull()).as(field).isTrue();
            }
            // O saldo negativo revelaria que a viagem passou do planejado.
            assertThat(view.get("isNegative").asBoolean()).isFalse();
            assertThat(view.at("/available/amount").asString()).isEqualTo("0.00");
        });
        patchAs(dependent, id, 0, Map.of("plannedAmount", money("1.00", "EUR"))).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("terceiro recebe 404 ao consultar, registrar gasto ou editar, e não vê a viagem na lista")
    void terceiro() throws Exception {
        String owner = token("viagem-dono-ter@example.com");
        String stranger = token("viagem-ter@example.com");
        String id = createTravel(owner, "Europa", "EUR", null);

        getAs(stranger, "/api/v1/envelopes/" + id).andExpect(status().isNotFound());
        spend(stranger, id, "10.00", "EUR", FEBRUARY, "Café").andExpect(status().isNotFound());
        // Nem a moeda errada pode revelar a existência da viagem.
        spend(stranger, id, "10.00", "BRL", FEBRUARY, "Café").andExpect(status().isNotFound());
        patchAs(stranger, id, 0, Map.of("plannedAmount", money("10.00", "EUR"))).andExpect(status().isNotFound());
        getAs(stranger, "/api/v1/envelopes").andExpect(jsonPath("$.length()").value(0));
        assertThat(entryCount(id)).isZero();
    }

    @Test
    @DisplayName("arquivar encerra novos gastos e preserva os antigos no histórico em EUR")
    void arquivada() throws Exception {
        String owner = token("viagem-arquivo@example.com");
        String id = createTravel(owner, "Europa", "EUR", "1500.00");
        spent(owner, id, "1720.00", "EUR", JANUARY, "Hotel");

        postAs(owner, "/api/v1/envelopes/" + id + "/archive", Map.of()).andExpect(status().isNoContent());

        spend(owner, id, "10.00", "EUR", FEBRUARY, "Café").andExpect(status().is4xxClientError());
        assertThat(entryCount(id)).isEqualTo(1);
        getAs(owner, "/api/v1/history?from=2027-01-01&to=2027-02-28").andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].entry.amount.amount").value("1720.00"))
                .andExpect(jsonPath("$.items[0].entry.amount.currency").value("EUR"))
                .andExpect(jsonPath("$.items[0].purpose").value("TRAVEL"));
        getAs(owner, "/api/v1/history/summary?from=2027-01-01&to=2027-02-28")
                .andExpect(jsonPath("$.foreignTotals[0].amount").value("1720.00"));
    }

    @Test
    @DisplayName("terceiro recebe 404 ao arquivar, renomear ou gerenciar a viagem, e nada muda")
    void terceiroNaoDescobre() throws Exception {
        String owner = token("viagem-dono-arq@example.com");
        String stranger = token("viagem-arq@example.com");
        String id = createTravel(owner, "Europa", "EUR", null);

        postAs(stranger, "/api/v1/envelopes/" + id + "/archive", Map.of()).andExpect(status().isNotFound());
        patchAs(stranger, id, 0, Map.of("name", "Minha")).andExpect(status().isNotFound());
        patchAs(stranger, id, 0, Map.of("dueMonth", 3, "dueDay", 1)).andExpect(status().isNotFound());
        setRules(stranger, id, "EQUAL", null).andExpect(status().isNotFound());
        getAs(stranger, "/api/v1/envelopes/" + id + "/participants").andExpect(status().isNotFound());

        JsonNode view = envelope(owner, id);
        assertThat(view.get("archivedAt").isNull()).isTrue();
        assertThat(view.get("name").asString()).isEqualTo("Europa");
    }
}
