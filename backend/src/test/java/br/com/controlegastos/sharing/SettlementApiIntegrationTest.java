package br.com.controlegastos.sharing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** Spec sharing/settlement: saldos líquidos, transferências e registro de recebimento. */
class SettlementApiIntegrationTest extends AbstractSharedEnvelopeApiTest {

    private static final String PERIOD = "/settlement?from=2026-09-01&to=2026-09-30";

    private JsonNode balanceOf(JsonNode settlement, UUID userId) {
        for (JsonNode balance : settlement.get("balances")) {
            if (balance.get("userId").asString().equals(userId.toString())) return balance;
        }
        return null;
    }

    private String[] twoMembers(String prefix) throws Exception {
        String a = verifiedToken(prefix + "-a@example.com");
        String b = verifiedToken(prefix + "-b@example.com");
        String env = createEnvelope(a, "Casa", "1000.00");
        invite(a, env, prefix + "-b@example.com");
        return new String[] {a, b, env};
    }

    @Test
    @DisplayName("igualitário: A pagou 300, B pagou 100, parte justa 200, B transfere 100.00 a A")
    void doisMembrosIgualitario() throws Exception {
        String[] t = twoMembers("st-eq");
        expense(t[0], t[2], "300.00").andExpect(status().isCreated());
        expense(t[1], t[2], "100.00").andExpect(status().isCreated());

        JsonNode s = json(getAs(t[0], envelopePath(t[2], PERIOD)).andExpect(status().isOk())
                .andExpect(jsonPath("$.transfers.length()").value(1))
                .andExpect(jsonPath("$.transfers[0].from").value(userId("st-eq-b@example.com").toString()))
                .andExpect(jsonPath("$.transfers[0].to").value(userId("st-eq-a@example.com").toString()))
                .andExpect(jsonPath("$.transfers[0].amount").value("100.00")));

        JsonNode a = balanceOf(s, userId("st-eq-a@example.com"));
        assertThat(a.get("paid").asString()).isEqualTo("300.00");
        assertThat(a.get("fairShare").asString()).isEqualTo("200.00");
        assertThat(a.get("balance").asString()).isEqualTo("100.00");
        assertThat(balanceOf(s, userId("st-eq-b@example.com")).get("balance").asString()).isEqualTo("-100.00");
    }

    @Test
    @DisplayName("proporcional à renda: despesas 500.00 pagas só por B; A deve 300.00 a B")
    void proporcionalARenda() throws Exception {
        String[] t = twoMembers("st-pr");
        setIncome(t[0], "6000.00");
        setIncome(t[1], "4000.00");
        setRules(t[0], t[2], "INCOME_PROPORTIONAL", null).andExpect(status().isOk());
        consent(t[0], t[2], true, false).andExpect(status().isOk());
        consent(t[1], t[2], true, false).andExpect(status().isOk());
        expense(t[1], t[2], "500.00").andExpect(status().isCreated());

        JsonNode s = json(getAs(t[0], envelopePath(t[2], PERIOD)).andExpect(status().isOk())
                .andExpect(jsonPath("$.transfers[0].from").value(userId("st-pr-a@example.com").toString()))
                .andExpect(jsonPath("$.transfers[0].amount").value("300.00")));

        assertThat(balanceOf(s, userId("st-pr-a@example.com")).get("fairShare").asString()).isEqualTo("300.00");
        assertThat(balanceOf(s, userId("st-pr-b@example.com")).get("fairShare").asString()).isEqualTo("200.00");
    }

    @Test
    @DisplayName("modo proporcional sem consentimento: 409 INCOME_CONSENT_MISSING")
    void consentimentoAusente() throws Exception {
        String[] t = twoMembers("st-409");
        setIncome(t[0], "6000.00");
        setIncome(t[1], "4000.00");
        setRules(t[0], t[2], "INCOME_PROPORTIONAL", null).andExpect(status().isOk());

        getAs(t[0], envelopePath(t[2], PERIOD)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INCOME_CONSENT_MISSING"));
    }

    @Test
    @DisplayName("gasto removido logicamente, gasto pendente e gasto de dependente não entram em paid")
    void exclusoes() throws Exception {
        String[] t = twoMembers("st-ex");
        String c = verifiedToken("st-ex-c@example.com");
        invite(t[0], t[2], "st-ex-c@example.com");
        setProfile(t[0], t[2], userId("st-ex-c@example.com"), "DEPENDENT", null, null).andExpect(status().isOk());
        setRules(t[0], t[2], "EQUAL", "200.00").andExpect(status().isOk());
        expense(t[0], t[2], "100.00").andExpect(status().isCreated());
        String removedId = json(expense(t[0], t[2], "40.00").andExpect(status().isCreated())).get("id").asString();
        mockMvc.perform(delete("/api/v1/ledger/entries/" + removedId).header("Authorization", "Bearer " + t[0]))
                .andExpect(status().is2xxSuccessful());
        expense(t[1], t[2], "250.00").andExpect(status().isAccepted());
        expense(c, t[2], "30.00").andExpect(status().isCreated());

        JsonNode s = json(getAs(t[0], envelopePath(t[2], PERIOD)).andExpect(status().isOk()));

        assertThat(balanceOf(s, userId("st-ex-a@example.com")).get("paid").asString()).isEqualTo("100.00");
        assertThat(balanceOf(s, userId("st-ex-b@example.com")).get("paid").asString()).isEqualTo("0.00");
        assertThat(balanceOf(s, userId("st-ex-c@example.com"))).isNull();
    }

    @Test
    @DisplayName("dependente 403; terceiro 403/404; sem sessão 401")
    void permissoes() throws Exception {
        String[] t = twoMembers("st-pm");
        String c = verifiedToken("st-pm-c@example.com");
        String d = verifiedToken("st-pm-d@example.com");
        invite(t[0], t[2], "st-pm-c@example.com");
        setProfile(t[0], t[2], userId("st-pm-c@example.com"), "DEPENDENT", null, null).andExpect(status().isOk());

        getAs(c, envelopePath(t[2], PERIOD)).andExpect(status().isForbidden());
        assertThat(getAs(d, envelopePath(t[2], PERIOD)).andReturn().getResponse().getStatus()).isIn(403, 404);
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get(envelopePath(t[2], PERIOD)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("credor registra 40.00 recebidos e o saldo de B passa a -60.00; soma dos saldos continua 0.00")
    void credorRegistraRecebimento() throws Exception {
        String[] t = twoMembers("st-pay");
        expense(t[0], t[2], "200.00").andExpect(status().isCreated()); // B deve 100.00 a A
        UUID b = userId("st-pay-b@example.com");

        postAs(t[0], envelopePath(t[2], "/settlement/payments"), Map.of("payerId", b.toString(), "amount", "40.00"))
                .andExpect(status().isCreated());

        JsonNode s = json(getAs(t[0], envelopePath(t[2], PERIOD)).andExpect(status().isOk()));
        assertThat(balanceOf(s, b).get("balance").asString()).isEqualTo("-60.00");
        assertThat(balanceOf(s, userId("st-pay-a@example.com")).get("balance").asString()).isEqualTo("60.00");
    }

    @Test
    @DisplayName("devedor não registra recebimento: 403 e nada gravado")
    void devedorNaoRegistra() throws Exception {
        String[] t = twoMembers("st-dev");
        expense(t[0], t[2], "200.00").andExpect(status().isCreated());

        postAs(t[1], envelopePath(t[2], "/settlement/payments"),
                Map.of("payerId", userId("st-dev-b@example.com").toString(), "amount", "40.00"))
                .andExpect(status().isForbidden());

        Integer count = jdbc.queryForObject("SELECT count(*) FROM settlement_payment WHERE envelope_id = ?",
                Integer.class, UUID.fromString(t[2]));
        assertThat(count).isZero();
    }

    @Test
    @DisplayName("recebimento acima da dívida ou não positivo é 400 INVALID_REQUEST")
    void valorAcimaDaDivida() throws Exception {
        String[] t = twoMembers("st-ac");
        expense(t[0], t[2], "200.00").andExpect(status().isCreated());
        String b = userId("st-ac-b@example.com").toString();

        postAs(t[0], envelopePath(t[2], "/settlement/payments"), Map.of("payerId", b, "amount", "150.00"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        postAs(t[0], envelopePath(t[2], "/settlement/payments"), Map.of("payerId", b, "amount", "0.00"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }
}
