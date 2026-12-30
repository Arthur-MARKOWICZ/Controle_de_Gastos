package br.com.controlegastos.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.support.AbstractTravelApiTest;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** Spec envelopes/travel-envelope: lançamentos, total acumulado e moeda do lançamento. */
class TravelEntriesApiIntegrationTest extends AbstractTravelApiTest {

    private static final String PERIOD = "from=2027-01-01&to=2027-02-28";

    /** A mesma viagem em /envelopes/{id} e em /ledger/summary do mês. */
    private List<JsonNode> views(String token, String id, String month) throws Exception {
        JsonNode single = json(getAs(token, "/api/v1/envelopes/" + id + "?month=" + month).andReturn());
        for (JsonNode item : json(getAs(token, "/api/v1/ledger/summary?month=" + month).andReturn()).get("envelopes")) {
            if (item.get("id").asString().equals(id)) return List.of(single, item);
        }
        throw new AssertionError("Viagem fora do resumo de " + month);
    }

    @Test
    @DisplayName("gasto acima do planejado é aceito e a viagem mostra gasto, restante zero e excedido")
    void passouDoPlanejado() throws Exception {
        String owner = token("tot-excede@example.com");
        String id = createTravel(owner, "Europa", "EUR", "1500.00");
        spent(owner, id, "1450.00", "EUR", JANUARY, "Hotel");
        assertThat(views(owner, id, "2027-02")).allSatisfy(view -> {
            assertThat(view.at("/travel/remainingAmount/amount").asString()).isEqualTo("50.00");
            assertThat(view.at("/travel/exceededAmount/amount").asString()).isEqualTo("0.00");
            assertThat(view.get("isNegative").asBoolean()).isFalse();
        });

        spent(owner, id, "270.00", "EUR", FEBRUARY, "Passeio");

        assertThat(views(owner, id, "2027-02")).allSatisfy(view -> {
            assertThat(view.get("currency").asString()).isEqualTo("EUR");
            assertThat(view.at("/travel/spentAmount/amount").asString()).isEqualTo("1720.00");
            assertThat(view.at("/travel/spentAmount/currency").asString()).isEqualTo("EUR");
            assertThat(view.at("/travel/remainingAmount/amount").asString()).isEqualTo("0.00");
            assertThat(view.at("/travel/exceededAmount/amount").asString()).isEqualTo("220.00");
            assertThat(view.at("/travel/exceededAmount/currency").asString()).isEqualTo("EUR");
            assertThat(view.get("isNegative").asBoolean()).isTrue();
            assertThat(view.at("/available/amount").asString()).isEqualTo("-220.00");
            assertThat(view.at("/available/currency").asString()).isEqualTo("EUR");
        });
    }

    @Test
    @DisplayName("gastar exatamente o planejado não excede nem fica negativo")
    void exatamenteOPlanejado() throws Exception {
        String owner = token("tot-exato@example.com");
        String id = createTravel(owner, "Bahia", "BRL", "100.00");

        spent(owner, id, "100.00", "BRL", FEBRUARY, "Hotel");

        assertThat(views(owner, id, "2027-02")).allSatisfy(view -> {
            assertThat(view.at("/travel/remainingAmount/amount").asString()).isEqualTo("0.00");
            assertThat(view.at("/travel/exceededAmount/amount").asString()).isEqualTo("0.00");
            assertThat(view.get("isNegative").asBoolean()).isFalse();
        });
    }

    @Test
    @DisplayName("sem planejado só há total gasto, sem restante, excedido nem saldo negativo")
    void semPlanejado() throws Exception {
        String owner = token("tot-sem@example.com");
        String id = createTravel(owner, "Bahia", "BRL", null);
        spent(owner, id, "2000.00", "BRL", JANUARY, "Hotel");
        spent(owner, id, "300.00", "BRL", FEBRUARY, "Passeio");

        assertThat(views(owner, id, "2027-02")).allSatisfy(view -> {
            assertThat(view.at("/travel/spentAmount/amount").asString()).isEqualTo("2300.00");
            assertThat(view.get("travel").get("remainingAmount").isNull()).isTrue();
            assertThat(view.get("travel").get("exceededAmount").isNull()).isTrue();
            assertThat(view.get("isNegative").asBoolean()).isFalse();
            assertThat(view.at("/available/amount").asString()).isEqualTo("0.00");
        });
    }

    @Test
    @DisplayName("o total acumula entre meses e não muda com o mês consultado, nem antes da criação")
    void acumulaEntreMeses() throws Exception {
        String owner = token("tot-meses@example.com");
        String id = createTravel(owner, "Europa", "EUR", "2000.00");
        spent(owner, id, "800.00", "EUR", JANUARY, "Hotel");
        spent(owner, id, "500.00", "EUR", FEBRUARY, "Trem");

        for (String month : List.of("2026-12", "2027-01", "2027-02", "2027-03")) {
            assertThat(views(owner, id, month)).as(month).allSatisfy(view ->
                    assertThat(view.at("/travel/spentAmount/amount").asString()).isEqualTo("1300.00"));
        }
    }

    @Test
    @DisplayName("passagem anterior à criação e gasto depois do fim da viagem são aceitos e somam")
    void datasNaoRestringem() throws Exception {
        String owner = token("tot-datas@example.com");
        Map<String, Object> body = travel("Europa");
        body.putAll(Map.of("startDate", "2027-01-20", "endDate", "2027-02-05"));
        String id = id(create(owner, body).andExpect(status().isCreated()));

        spent(owner, id, "900.00", "BRL", "2026-12-10", "Passagem");
        spent(owner, id, "35.00", "BRL", "2027-02-08", "Táxi");

        JsonNode view = envelope(owner, id);
        assertThat(view.at("/travel/spentAmount/amount").asString()).isEqualTo("935.00");
        assertThat(view.get("archivedAt").isNull()).isTrue();
    }

    @Test
    @DisplayName("excluído e pendente não contam no total; aprovado passa a contar")
    void excluidoEPendente() throws Exception {
        String owner = token("tot-exc-dono@example.com");
        String member = token("tot-exc@example.com");
        String id = createTravel(owner, "Europa", "EUR", null);
        share(id, "tot-exc-dono@example.com", "tot-exc@example.com", "MEMBER");
        setRules(owner, id, "EQUAL", "60.00").andExpect(status().isOk());
        spent(owner, id, "100.00", "EUR", FEBRUARY, "Hotel");
        String removed = spent(owner, id, "50.00", "EUR", FEBRUARY, "Engano");
        deleteAs(owner, "/api/v1/ledger/entries/" + removed).andExpect(status().isNoContent());
        String pending = id(spend(member, id, "70.00", "EUR", FEBRUARY, "Show").andExpect(status().isAccepted()));

        assertThat(envelope(owner, id).at("/travel/spentAmount/amount").asString()).isEqualTo("100.00");

        postAs(owner, "/api/v1/envelopes/" + id + "/approvals/" + pending + "/approve", Map.of())
                .andExpect(status().isOk());
        assertThat(envelope(owner, id).at("/travel/spentAmount/amount").asString()).isEqualTo("170.00");
    }

    @Test
    @DisplayName("gasto em BRL na viagem em EUR responde 400 CURRENCY_MISMATCH e nada é gravado")
    void clienteAntigoEnviaBrl() throws Exception {
        String owner = token("moeda-antigo@example.com");
        String trip = createTravel(owner, "Europa", "EUR", null);
        String limit = createEnvelope(owner, "Mercado");

        spend(owner, trip, "50.00", "BRL", FEBRUARY, "Café").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CURRENCY_MISMATCH"));
        spend(owner, limit, "50.00", "EUR", FEBRUARY, "Café").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CURRENCY_MISMATCH"));

        assertThat(entryCount(trip)).isZero();
        assertThat(entryCount(limit)).isZero();
    }

    @Test
    @DisplayName("moeda divergente de participante com limite não vira pendência")
    void divergenteNaoViraPendencia() throws Exception {
        String owner = token("moeda-pend-dono@example.com");
        String member = token("moeda-pend@example.com");
        String id = createTravel(owner, "Europa", "EUR", null);
        share(id, "moeda-pend-dono@example.com", "moeda-pend@example.com", "MEMBER");
        setRules(owner, id, "EQUAL", "10.00").andExpect(status().isOk());

        spend(member, id, "50.00", "BRL", FEBRUARY, "Café").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CURRENCY_MISMATCH"));

        getAs(owner, "/api/v1/envelopes/" + id + "/approvals").andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    @DisplayName("editar com outra moeda ou mover entre moedas responde CURRENCY_MISMATCH e o gasto não muda")
    void editarEMoverEntreMoedas() throws Exception {
        String owner = token("moeda-mover@example.com");
        String trip = createTravel(owner, "Europa", "EUR", null);
        String limit = createEnvelope(owner, "Mercado");
        String entry = spent(owner, trip, "50.00", "EUR", FEBRUARY, "Café");

        editEntry(owner, entry, trip, "60.00", "BRL", "Café").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CURRENCY_MISMATCH"));
        for (String currency : List.of("EUR", "BRL")) {
            editEntry(owner, entry, limit, "50.00", currency, "Café").andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("CURRENCY_MISMATCH"));
        }

        getAs(owner, "/api/v1/envelopes/" + trip + "/entries").andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].amount.amount").value("50.00"))
                .andExpect(jsonPath("$.items[0].amount.currency").value("EUR"));
        getAs(owner, "/api/v1/ledger/entries/" + entry + "/revisions").andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    @DisplayName("mover de viagem em BRL para LIMIT do mesmo dono é aceito")
    void moverNaMesmaMoeda() throws Exception {
        String owner = token("moeda-mesma@example.com");
        String trip = createTravel(owner, "Bahia", "BRL", null);
        String limit = createEnvelope(owner, "Mercado");
        String entry = spent(owner, trip, "50.00", "BRL", FEBRUARY, "Almoço");

        editEntry(owner, entry, limit, "50.00", "BRL", "Almoço").andExpect(status().isOk())
                .andExpect(jsonPath("$.envelopeId").value(limit));

        assertThat(envelope(owner, trip).at("/travel/spentAmount/amount").asString()).isEqualTo("0.00");
    }

    @Test
    @DisplayName("registro, edição, listagem, revisão e histórico informam a moeda da viagem")
    void moedaEmTodasAsRespostas() throws Exception {
        String owner = token("moeda-respostas@example.com");
        String id = createTravel(owner, "Europa", "EUR", null);

        String entry = id(spend(owner, id, "18.00", "EUR", FEBRUARY, "Museu").andExpect(status().isCreated())
                .andExpect(jsonPath("$.amount.currency").value("EUR")));
        editEntry(owner, entry, id, "20.00", "EUR", "Museu").andExpect(status().isOk())
                .andExpect(jsonPath("$.amount.currency").value("EUR"));

        getAs(owner, "/api/v1/envelopes/" + id + "/entries")
                .andExpect(jsonPath("$.items[0].amount.currency").value("EUR"));
        getAs(owner, "/api/v1/ledger/entries/" + entry + "/revisions")
                .andExpect(jsonPath("$.items[0].previousAmount.amount").value("18.00"))
                .andExpect(jsonPath("$.items[0].previousAmount.currency").value("EUR"));
        getAs(owner, "/api/v1/history?" + PERIOD)
                .andExpect(jsonPath("$.items[0].entry.amount.currency").value("EUR"));
    }

    @Test
    @DisplayName("aporte em viagem responde 400 e nada é gravado")
    void aporte() throws Exception {
        String owner = token("aporte-viagem@example.com");
        String id = createTravel(owner, "Europa", "EUR", null);

        postAs(owner, "/api/v1/envelopes/" + id + "/entries", Map.of("kind", "CONTRIBUTION",
                "amount", money("100.00", "EUR"), "occurredAt", FEBRUARY)).andExpect(status().isBadRequest());

        assertThat(entryCount(id)).isZero();
    }

    @Test
    @DisplayName("recorrência em viagem responde 400 e nada é criado")
    void recorrencia() throws Exception {
        String owner = token("recorrencia-viagem@example.com");
        String brl = createTravel(owner, "Bahia", "BRL", null);
        String eur = createTravel(owner, "Europa", "EUR", null);

        for (var trip : Map.of(brl, "BRL", eur, "EUR").entrySet()) {
            String url = "/api/v1/envelopes/" + trip.getKey() + "/recurring-entries";
            postAs(owner, url, Map.of("kind", "EXPENSE", "amount", money("30.00", trip.getValue()), "dayOfMonth", 5))
                    .andExpect(status().isBadRequest());
            getAs(owner, url).andExpect(jsonPath("$.length()").value(0));
        }
    }

    @Test
    @DisplayName("planejar e gastar em viagem não muda alocado, não alocado nem percentual de uso")
    void independenteDaRenda() throws Exception {
        String owner = token("independente@example.com");
        insertMonthlyIncome(userId("independente@example.com"), "2027-01-01", "5000.00");
        postAs(owner, "/api/v1/envelopes", Map.of("name", "Casa", "purpose", "FIXED", "baseAmount", money("4000.00")))
                .andExpect(status().isCreated());

        String id = createTravel(owner, "Bahia", "BRL", "3000.00");
        spent(owner, id, "800.00", "BRL", FEBRUARY, "Hotel");

        getAs(owner, "/api/v1/ledger/summary?month=2027-02").andExpect(status().isOk())
                .andExpect(jsonPath("$.allocated.amount").value("4000.00"))
                .andExpect(jsonPath("$.unallocated.amount").value("1000.00"))
                .andExpect(jsonPath("$.usagePct").value(80.0));
        // Com o planejado somado à base, esta verba não caberia na renda.
        postAs(owner, "/api/v1/envelopes", Map.of("name", "Lazer", "purpose", "LIMIT", "baseAmount", money("1000.00")))
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("a projeção de saldo não muda ao criar viagem e gastar nela")
    void projecaoIgnoraViagem() throws Exception {
        String owner = token("projecao-viagem@example.com");
        insertMonthlyIncome(userId("projecao-viagem@example.com"), "2027-01-01", "5000.00");
        createEnvelope(owner, "Mercado");
        JsonNode before = json(postAs(owner, "/api/v1/projections", Map.of()).andExpect(status().isOk()).andReturn());

        String id = createTravel(owner, "Bahia", "BRL", "3000.00");
        spent(owner, id, "800.00", "BRL", FEBRUARY, "Hotel");

        JsonNode after = json(postAs(owner, "/api/v1/projections", Map.of()).andExpect(status().isOk()).andReturn());
        assertThat(after).isEqualTo(before);
    }

    @Test
    @DisplayName("resumo sem planejado mantém os campos opcionais nulos")
    void resumoSemPlanejado() throws Exception {
        String owner = token("resumo-nulos@example.com");
        createTravel(owner, "Bahia", "BRL", null);

        getAs(owner, "/api/v1/ledger/summary?month=2027-02")
                .andExpect(jsonPath("$.envelopes[0].travel.plannedAmount").value(nullValue()))
                .andExpect(jsonPath("$.envelopes[0].travel.startDate").value(nullValue()));
    }
}
