package br.com.controlegastos.sharing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

/** Achados do verify da change add-advanced-shared-envelopes: saldo do dependente, concorrência, acerto e remoção. */
class SharedEnvelopeHardeningApiIntegrationTest extends AbstractSharedEnvelopeApiTest {

    private static final String BALANCE = "1000.00";

    @Test
    @DisplayName("dependente não recebe saldo, meta nem valor da verba em summary, listagem, detalhe e histórico")
    void dependenteNaoVeSaldo() throws Exception {
        String owner = verifiedToken("hd-sal-a@example.com");
        String dependent = verifiedToken("hd-sal-c@example.com");
        String env = createEnvelope(owner, "Mesada", BALANCE);
        invite(owner, env, "hd-sal-c@example.com");
        setProfile(owner, env, userId("hd-sal-c@example.com"), "DEPENDENT", null, null).andExpect(status().isOk());
        expense(dependent, env, "30.00").andExpect(status().isCreated());

        String summary = getAs(dependent, "/api/v1/ledger/summary?month=" + MONTH).andExpect(status().isOk())
                .andExpect(jsonPath("$.envelopes[0].available.amount").value("0.00"))
                .andExpect(jsonPath("$.envelopes[0].baseAmount.amount").value("0.00"))
                .andExpect(jsonPath("$.envelopes[0].isNegative").value(false))
                .andExpect(jsonPath("$.envelopes[0].participantProfile").value("DEPENDENT"))
                .andExpect(jsonPath("$.allocated.amount").value("0.00"))
                .andReturn().getResponse().getContentAsString();
        String list = getAs(dependent, "/api/v1/envelopes").andExpect(status().isOk())
                .andExpect(jsonPath("$[0].participantProfile").value("DEPENDENT"))
                .andReturn().getResponse().getContentAsString();
        String detail = getAs(dependent, "/api/v1/envelopes/" + env).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String history = getAs(dependent, "/api/v1/history/summary?from=2026-09-01&to=2026-09-30")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accumulatedBalance.amount").value("0.00"))
                .andReturn().getResponse().getContentAsString();

        assertThat(summary + list + detail + history).doesNotContain(BALANCE).doesNotContain("970.00");
    }

    @Test
    @DisplayName("dependente não vê base, saldo nem meta nos relatórios; timeline e histórico só trazem o dele")
    void dependenteNosRelatoriosETimeline() throws Exception {
        String owner = verifiedToken("hd-rel-a@example.com");
        String dependent = verifiedToken("hd-rel-c@example.com");
        String env = createEnvelope(owner, "Mesada", "777.00");
        String goal = json(postAs(owner, "/api/v1/envelopes", Map.of("name", "Meta", "purpose", "GOAL",
                "baseAmount", Map.of("amount", "555.00", "currency", "BRL"))).andExpect(status().isCreated()))
                .get("id").asString();
        invite(owner, env, "hd-rel-c@example.com");
        invite(owner, goal, "hd-rel-c@example.com");
        setProfile(owner, env, userId("hd-rel-c@example.com"), "DEPENDENT", null, null).andExpect(status().isOk());
        setProfile(owner, goal, userId("hd-rel-c@example.com"), "DEPENDENT", null, null).andExpect(status().isOk());
        expense(owner, env, "13.37").andExpect(status().isCreated());
        expense(dependent, env, "31.00").andExpect(status().isCreated());

        String period = "from=2026-09-01&to=2026-09-30";
        StringBuilder body = new StringBuilder();
        for (String report : List.of("expenses-by-purpose", "limit-exceeded-months", "goals-below-target", "limit-spending-pace")) {
            String path = report.equals("limit-spending-pace")
                    ? "/api/v1/reports/limit-spending-pace?month=" + MONTH : "/api/v1/reports/" + report + "?" + period + "&format=csv";
            body.append(getAs(dependent, path).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        }
        String timeline = getAs(dependent, "/api/v1/timeline?" + period).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        getAs(dependent, "/api/v1/history?" + period).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1));
        getAs(dependent, envelopePath(env, "/entries")).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1));

        // Relatórios ignoram as verbas do dependente, inclusive os gastos dele nelas.
        assertThat(body.toString()).doesNotContain("777.00").doesNotContain("555.00")
                .doesNotContain("13.37").doesNotContain("31.00");
        assertThat(timeline).doesNotContain("13.37").doesNotContain("777.00");
    }

    @Test
    @DisplayName("dois recebimentos sequenciais de período passado não passam da dívida de 100.00")
    void recebimentosSequenciaisNaoPassamDaDivida() throws Exception {
        String a = verifiedToken("hd-seq-a@example.com");
        verifiedToken("hd-seq-b@example.com");
        String env = createEnvelope(a, "Casa", BALANCE);
        invite(a, env, "hd-seq-b@example.com");
        expenseOn(a, env, "200.00", "2026-08-10").andExpect(status().isCreated());
        String payer = userId("hd-seq-b@example.com").toString();
        Map<String, Object> sixty = Map.of("payerId", payer, "amount", "60.00", "from", "2026-08-01", "to", "2026-08-31");

        postAs(a, envelopePath(env, "/settlement/payments"), sixty).andExpect(status().isCreated());
        postAs(a, envelopePath(env, "/settlement/payments"), sixty).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("proprietário continua vendo o saldo da própria verba")
    void donoVeSaldo() throws Exception {
        String owner = verifiedToken("hd-dono-a@example.com");
        String env = createEnvelope(owner, "Casa", BALANCE);

        getAs(owner, "/api/v1/ledger/summary?month=" + MONTH).andExpect(status().isOk())
                .andExpect(jsonPath("$.envelopes[0].available.amount").value(BALANCE));
        getAs(owner, "/api/v1/envelopes/" + env).andExpect(jsonPath("$.baseAmount.amount").value(BALANCE));
    }

    @Test
    @DisplayName("aprovação concorrente: uma decide, a outra recebe 409 e há um só lançamento")
    void aprovacaoConcorrente() throws Exception {
        String owner = verifiedToken("hd-conc-a@example.com");
        String b = verifiedToken("hd-conc-b@example.com");
        String env = createEnvelope(owner, "Casa", BALANCE);
        invite(owner, env, "hd-conc-b@example.com");
        setRules(owner, env, "EQUAL", "100.00").andExpect(status().isOk());
        String id = json(expense(b, env, "250.00").andExpect(status().isAccepted())).get("id").asString();

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Callable<Integer> approve = () -> postAs(owner, envelopePath(env, "/approvals/" + id + "/approve"), Map.of())
                    .andReturn().getResponse().getStatus();
            List<Future<Integer>> results = pool.invokeAll(List.of(approve, approve));
            List<Integer> statuses = List.of(results.get(0).get(), results.get(1).get());
            assertThat(statuses).containsExactlyInAnyOrder(200, 409);
        } finally {
            pool.shutdownNow();
        }
        assertThat(ledgerCount(env)).isEqualTo(1);
    }

    private void insertPayment(String env, String payer, String receiver, String amount, Instant at) {
        jdbc.update("INSERT INTO settlement_payment (id, envelope_id, payer_id, receiver_id, amount, registered_at)"
                        + " VALUES (?, ?, ?, ?, ?::numeric, ?)",
                UUID.randomUUID(), UUID.fromString(env), userId(payer), userId(receiver), amount, Timestamp.from(at));
    }

    private ResultActions expenseOn(String token, String env, String amount, String day) throws Exception {
        return postAs(token, envelopePath(env, "/entries"), Map.of("kind", "EXPENSE",
                "amount", Map.of("amount", amount, "currency", "BRL"), "occurredAt", day, "description", "x"));
    }

    @Test
    @DisplayName("acerto abate recebimentos registrados antes do início e dentro do período, mas não depois do fim")
    void acertoAbatePagamentosAteOFimDoPeriodo() throws Exception {
        String a = verifiedToken("hd-ac-a@example.com");
        String b = verifiedToken("hd-ac-b@example.com");
        String env = createEnvelope(a, "Casa", BALANCE);
        invite(a, env, "hd-ac-b@example.com");
        expenseOn(a, env, "200.00", "2026-09-10").andExpect(status().isCreated()); // B deve 100.00
        // recebimento de 30.00 registrado em agosto (antes do período) e de 20.00 em outubro (depois dele)
        insertPayment(env, "hd-ac-b@example.com", "hd-ac-a@example.com", "30.00", Instant.parse("2026-08-20T12:00:00Z"));
        insertPayment(env, "hd-ac-b@example.com", "hd-ac-a@example.com", "20.00", Instant.parse("2026-10-05T12:00:00Z"));

        JsonNode s = json(getAs(a, envelopePath(env, "/settlement?from=2026-09-01&to=2026-09-30")).andExpect(status().isOk()));

        for (JsonNode balance : s.get("balances")) {
            if (balance.get("userId").asString().equals(userId("hd-ac-b@example.com").toString())) {
                assertThat(balance.get("balance").asString()).isEqualTo("-70.00");
            }
        }
    }

    @Test
    @DisplayName("recebimento usa o mesmo período da consulta: sem período vale o mês corrente; com período, o informado")
    void recebimentoUsaMesmoPeriodo() throws Exception {
        String a = verifiedToken("hd-rp-a@example.com");
        verifiedToken("hd-rp-b@example.com");
        String env = createEnvelope(a, "Casa", BALANCE);
        invite(a, env, "hd-rp-b@example.com");
        expenseOn(a, env, "200.00", "2026-08-10").andExpect(status().isCreated()); // dívida só em agosto
        String payer = userId("hd-rp-b@example.com").toString();

        postAs(a, envelopePath(env, "/settlement/payments"), Map.of("payerId", payer, "amount", "40.00"))
                .andExpect(status().isForbidden()); // setembro (mês corrente) não tem dívida
        postAs(a, envelopePath(env, "/settlement/payments"),
                Map.of("payerId", payer, "amount", "40.00", "from", "2026-08-01", "to", "2026-08-31"))
                .andExpect(status().isCreated());
        postAs(a, envelopePath(env, "/settlement/payments"),
                Map.of("payerId", payer, "amount", "150.00", "from", "2026-08-01", "to", "2026-08-31"))
                .andExpect(status().isBadRequest()); // acima da dívida do período (100.00)
    }

    @Test
    @DisplayName("remover o participante rejeita os pendentes dele; o reconvite não herda pendências")
    void remocaoRejeitaPendentes() throws Exception {
        String a = verifiedToken("hd-rm-a@example.com");
        String b = verifiedToken("hd-rm-b@example.com");
        String env = createEnvelope(a, "Casa", BALANCE);
        invite(a, env, "hd-rm-b@example.com");
        setRules(a, env, "EQUAL", "100.00").andExpect(status().isOk());
        String id = json(expense(b, env, "250.00").andExpect(status().isAccepted())).get("id").asString();

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .delete(envelopePath(env, "/participants/" + userId("hd-rm-b@example.com")))
                        .header("Authorization", "Bearer " + a))
                .andExpect(status().isNoContent());
        invite(a, env, "hd-rm-b@example.com");

        String status = jdbc.queryForObject("SELECT status FROM pending_expense WHERE id = ?", String.class, UUID.fromString(id));
        assertThat(status).isEqualTo("REJECTED");
        postAs(a, envelopePath(env, "/approvals/" + id + "/approve"), Map.of()).andExpect(status().isConflict());
        assertThat(ledgerCount(env)).isZero();
    }

    @Test
    @DisplayName("dependente: 403 em regras; vê só os próprios pendentes e não decide")
    void dependenteEmRegrasEAprovacoes() throws Exception {
        String a = verifiedToken("hd-dep-a@example.com");
        String c = verifiedToken("hd-dep-c@example.com");
        String env = createEnvelope(a, "Casa", BALANCE);
        invite(a, env, "hd-dep-c@example.com");
        setProfile(a, env, userId("hd-dep-c@example.com"), "DEPENDENT", null, null).andExpect(status().isOk());
        setRules(a, env, "EQUAL", "100.00").andExpect(status().isOk());
        String id = json(expense(c, env, "250.00").andExpect(status().isAccepted())).get("id").asString();

        getAs(c, envelopePath(env, "/sharing-rules")).andExpect(status().isForbidden());
        setRules(c, env, "EQUAL", null).andExpect(status().isForbidden());
        getAs(c, envelopePath(env, "/approvals")).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1));
        postAs(c, envelopePath(env, "/approvals/" + id + "/approve"), Map.of()).andExpect(status().isForbidden());
    }
}
