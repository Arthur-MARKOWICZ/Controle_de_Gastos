package br.com.controlegastos.sharing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** Spec sharing/income-split: regras de compartilhamento e divisão do aporte. */
class IncomeSplitApiIntegrationTest extends AbstractSharedEnvelopeApiTest {

    private String shareOf(JsonNode split, UUID userId) {
        for (JsonNode share : split.get("shares")) {
            if (share.get("userId").asString().equals(userId.toString())) return share.get("share").asString();
        }
        return null;
    }

    @Test
    @DisplayName("dono define regras e o GET devolve o que foi gravado")
    void donoDefineRegras() throws Exception {
        String owner = verifiedToken("sp-regras-dono@example.com");
        String env = createEnvelope(owner, "Casa", "1000.00");

        setRules(owner, env, "INCOME_PROPORTIONAL", "200.00").andExpect(status().isOk())
                .andExpect(jsonPath("$.splitMode").value("INCOME_PROPORTIONAL"))
                .andExpect(jsonPath("$.approvalThreshold").value("200.00"));
        getAs(owner, envelopePath(env, "/sharing-rules")).andExpect(status().isOk())
                .andExpect(jsonPath("$.splitMode").value("INCOME_PROPORTIONAL"));
    }

    @Test
    @DisplayName("regras novas começam EQUAL e sem limite de aprovação")
    void padraoDasRegras() throws Exception {
        String owner = verifiedToken("sp-padrao-dono@example.com");
        String env = createEnvelope(owner, "Casa", "1000.00");

        getAs(owner, envelopePath(env, "/sharing-rules")).andExpect(status().isOk())
                .andExpect(jsonPath("$.splitMode").value("EQUAL"))
                .andExpect(jsonPath("$.approvalThreshold").doesNotExist());
    }

    @Test
    @DisplayName("participante lê mas não altera as regras: 403 e nada muda; terceiro 403/404; sem sessão 401")
    void permissoesDasRegras() throws Exception {
        String owner = verifiedToken("sp-perm-dono@example.com");
        String b = verifiedToken("sp-perm-b@example.com");
        String stranger = verifiedToken("sp-perm-d@example.com");
        String env = createEnvelope(owner, "Casa", "1000.00");
        invite(owner, env, "sp-perm-b@example.com");

        getAs(b, envelopePath(env, "/sharing-rules")).andExpect(status().isOk());
        setRules(b, env, "INCOME_PROPORTIONAL", "10.00").andExpect(status().isForbidden());
        getAs(owner, envelopePath(env, "/sharing-rules"))
                .andExpect(jsonPath("$.splitMode").value("EQUAL"));
        assertThat(setRules(stranger, env, "EQUAL", null).andReturn().getResponse().getStatus()).isIn(403, 404);
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .put(envelopePath(env, "/sharing-rules")).contentType("application/json")
                        .content("{\"splitMode\":\"EQUAL\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("limite de aprovação zero ou modo desconhecido é 400 INVALID_REQUEST")
    void regrasInvalidas() throws Exception {
        String owner = verifiedToken("sp-inv-dono@example.com");
        String env = createEnvelope(owner, "Casa", "1000.00");

        setRules(owner, env, "EQUAL", "0.00").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        setRules(owner, env, "RANDOM", null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    @DisplayName("divisão proporcional: percentual 10.00 e partes 600.00 e 400.00 somando a meta")
    void divisaoProporcionalDeDoisMembros() throws Exception {
        String a = verifiedToken("sp-prop-a@example.com");
        String b = verifiedToken("sp-prop-b@example.com");
        String env = createEnvelope(a, "Casa", "1000.00");
        invite(a, env, "sp-prop-b@example.com");
        setIncome(a, "6000.00");
        setIncome(b, "4000.00");
        setRules(a, env, "INCOME_PROPORTIONAL", null).andExpect(status().isOk());
        consent(a, env, true, false).andExpect(status().isOk());
        consent(b, env, true, false).andExpect(status().isOk());

        JsonNode split = json(getAs(a, envelopePath(env, "/split?month=" + MONTH)).andExpect(status().isOk())
                .andExpect(jsonPath("$.percentage").value("10.00")));

        assertThat(shareOf(split, userId("sp-prop-a@example.com"))).isEqualTo("600.00");
        assertThat(shareOf(split, userId("sp-prop-b@example.com"))).isEqualTo("400.00");
    }

    @Test
    @DisplayName("divisão igualitária: 500.00 cada, sem exigir consentimento de renda")
    void divisaoIgualitaria() throws Exception {
        String a = verifiedToken("sp-eq-a@example.com");
        verifiedToken("sp-eq-b@example.com");
        String env = createEnvelope(a, "Casa", "1000.00");
        invite(a, env, "sp-eq-b@example.com");

        JsonNode split = json(getAs(a, envelopePath(env, "/split?month=" + MONTH)).andExpect(status().isOk()));

        assertThat(shareOf(split, userId("sp-eq-a@example.com"))).isEqualTo("500.00");
        assertThat(shareOf(split, userId("sp-eq-b@example.com"))).isEqualTo("500.00");
    }

    @Test
    @DisplayName("modo proporcional sem consentimento de B: 409 INCOME_CONSENT_MISSING lista B e não expõe renda")
    void consentimentoFaltando() throws Exception {
        String a = verifiedToken("sp-409-a@example.com");
        String b = verifiedToken("sp-409-b@example.com");
        String env = createEnvelope(a, "Casa", "1000.00");
        invite(a, env, "sp-409-b@example.com");
        setIncome(a, "6000.00");
        setIncome(b, "4000.00");
        setRules(a, env, "INCOME_PROPORTIONAL", null).andExpect(status().isOk());
        consent(a, env, true, false).andExpect(status().isOk());

        String body = getAs(a, envelopePath(env, "/split?month=" + MONTH)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INCOME_CONSENT_MISSING"))
                .andExpect(jsonPath("$.missingUserIds[0]").value(userId("sp-409-b@example.com").toString()))
                .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain("4000.00").doesNotContain("6000.00");
    }

    @Test
    @DisplayName("dependente fica fora das partes da divisão")
    void dependenteForaDaDivisao() throws Exception {
        String a = verifiedToken("sp-dep-a@example.com");
        verifiedToken("sp-dep-c@example.com");
        String env = createEnvelope(a, "Casa", "1000.00");
        invite(a, env, "sp-dep-c@example.com");
        setProfile(a, env, userId("sp-dep-c@example.com"), "DEPENDENT", null, null).andExpect(status().isOk());

        JsonNode split = json(getAs(a, envelopePath(env, "/split?month=" + MONTH)).andExpect(status().isOk()));

        assertThat(shareOf(split, userId("sp-dep-c@example.com"))).isNull();
        assertThat(shareOf(split, userId("sp-dep-a@example.com"))).isEqualTo("1000.00");
    }

    @Test
    @DisplayName("terceiro 403/404 sem dados; participante MEMBER lê a divisão; sem sessão 401")
    void permissoesDaDivisao() throws Exception {
        String a = verifiedToken("sp-pm-a@example.com");
        String b = verifiedToken("sp-pm-b@example.com");
        String d = verifiedToken("sp-pm-d@example.com");
        String env = createEnvelope(a, "Casa Secreta", "1000.00");
        invite(a, env, "sp-pm-b@example.com");

        getAs(b, envelopePath(env, "/split?month=" + MONTH)).andExpect(status().isOk());
        var denied = getAs(d, envelopePath(env, "/split?month=" + MONTH)).andReturn().getResponse();
        assertThat(denied.getStatus()).isIn(403, 404);
        assertThat(denied.getContentAsString()).doesNotContain("Casa Secreta");
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get(envelopePath(env, "/split?month=" + MONTH)))
                .andExpect(status().isUnauthorized());
    }
}
