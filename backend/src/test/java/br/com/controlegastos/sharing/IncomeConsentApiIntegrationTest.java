package br.com.controlegastos.sharing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/** Spec sharing/income-consent (LGPD): consentimento separado, revogável e só do titular. */
class IncomeConsentApiIntegrationTest extends AbstractSharedEnvelopeApiTest {

    private String shared(String ownerEmail, String memberEmail, String[] holder) throws Exception {
        holder[0] = verifiedToken(ownerEmail);
        holder[1] = verifiedToken(memberEmail);
        String env = createEnvelope(holder[0], "Casa", "1000.00");
        invite(holder[0], env, memberEmail);
        setIncome(holder[0], "6000.00");
        setIncome(holder[1], "4000.00");
        setRules(holder[0], env, "INCOME_PROPORTIONAL", null).andExpect(status().isOk());
        return env;
    }

    @Test
    @DisplayName("participante consente o uso e a data do consentimento fica registrada")
    void participanteConsenteUso() throws Exception {
        String[] t = new String[2];
        String env = shared("ic-dono@example.com", "ic-b@example.com", t);

        consent(t[1], env, true, false).andExpect(status().isOk())
                .andExpect(jsonPath("$.useInSplit").value(true))
                .andExpect(jsonPath("$.showAmount").value(false));

        assertThat(jdbc.queryForObject(
                "SELECT income_use_consent_at FROM envelope_participant WHERE envelope_id = ? AND user_id = ?",
                java.sql.Timestamp.class, UUID.fromString(env), userId("ic-b@example.com"))).isNotNull();
    }

    @Test
    @DisplayName("GET lê o consentimento atual do próprio usuário (participante e dono); padrão é desligado")
    void leConsentimentoProprio() throws Exception {
        String[] t = new String[2];
        String env = shared("ic-get-dono@example.com", "ic-get-b@example.com", t);

        getAs(t[1], envelopePath(env, "/participants/me/income-consent")).andExpect(status().isOk())
                .andExpect(jsonPath("$.useInSplit").value(false)).andExpect(jsonPath("$.showAmount").value(false));

        consent(t[1], env, true, true).andExpect(status().isOk());
        consent(t[0], env, true, false).andExpect(status().isOk());

        getAs(t[1], envelopePath(env, "/participants/me/income-consent")).andExpect(status().isOk())
                .andExpect(jsonPath("$.useInSplit").value(true)).andExpect(jsonPath("$.showAmount").value(true));
        getAs(t[0], envelopePath(env, "/participants/me/income-consent")).andExpect(status().isOk())
                .andExpect(jsonPath("$.useInSplit").value(true)).andExpect(jsonPath("$.showAmount").value(false));
    }

    @Test
    @DisplayName("GET do consentimento: terceiro 403/404 e sem sessão 401")
    void leConsentimentoTerceiroESemSessao() throws Exception {
        String[] t = new String[2];
        String env = shared("ic-gt-dono@example.com", "ic-gt-b@example.com", t);
        String stranger = verifiedToken("ic-gt-estranho@example.com");

        assertThat(getAs(stranger, envelopePath(env, "/participants/me/income-consent"))
                .andReturn().getResponse().getStatus()).isIn(403, 404);
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get(envelopePath(env, "/participants/me/income-consent")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("exibir sem usar é 400 INVALID_REQUEST")
    void exibirSemUsar() throws Exception {
        String[] t = new String[2];
        String env = shared("ic-ex-dono@example.com", "ic-ex-b@example.com", t);

        consent(t[1], env, false, true).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    @DisplayName("dono não consente pelo participante: não há caminho para isso")
    void donoNaoConsentePorOutro() throws Exception {
        String[] t = new String[2];
        String env = shared("ic-por-dono@example.com", "ic-por-b@example.com", t);

        putAs(t[0], envelopePath(env, "/participants/" + userId("ic-por-b@example.com") + "/income-consent"),
                java.util.Map.of("useInSplit", true, "showAmount", false))
                .andExpect(status().is4xxClientError());

        assertThat(jdbc.queryForObject(
                "SELECT income_use_consent_at FROM envelope_participant WHERE envelope_id = ? AND user_id = ?",
                java.sql.Timestamp.class, UUID.fromString(env), userId("ic-por-b@example.com"))).isNull();
    }

    @Test
    @DisplayName("terceiro 403/404 e sem sessão 401")
    void terceiroESemSessao() throws Exception {
        String[] t = new String[2];
        String env = shared("ic-t-dono@example.com", "ic-t-b@example.com", t);
        String stranger = verifiedToken("ic-t-estranho@example.com");

        assertThat(consent(stranger, env, true, false).andReturn().getResponse().getStatus()).isIn(403, 404);
        mockMvc.perform(put(envelopePath(env, "/participants/me/income-consent"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"useInSplit\":true,\"showAmount\":false}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("sem consentimento de exibição a divisão traz percentual e parte, nunca a renda")
    void rendaOcultaSemConsentimentoDeExibicao() throws Exception {
        String[] t = new String[2];
        String env = shared("ic-oc-dono@example.com", "ic-oc-b@example.com", t);
        consent(t[0], env, true, false).andExpect(status().isOk());
        consent(t[1], env, true, false).andExpect(status().isOk());

        String body = getAs(t[0], envelopePath(env, "/split?month=" + MONTH)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(body).contains("400.00").doesNotContain("4000.00");
    }

    @Test
    @DisplayName("com consentimento de exibição a renda aparece como string de duas casas; revogar remove na hora")
    void rendaExibidaERevogada() throws Exception {
        String[] t = new String[2];
        String env = shared("ic-ex2-dono@example.com", "ic-ex2-b@example.com", t);
        consent(t[0], env, true, false).andExpect(status().isOk());
        consent(t[1], env, true, true).andExpect(status().isOk());
        String bId = userId("ic-ex2-b@example.com").toString();

        getAs(t[0], envelopePath(env, "/split?month=" + MONTH)).andExpect(status().isOk())
                .andExpect(jsonPath("$.shares[?(@.userId=='" + bId + "')].income").value("4000.00"));

        consent(t[1], env, true, false).andExpect(status().isOk());

        String after = getAs(t[0], envelopePath(env, "/split?month=" + MONTH)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(after).doesNotContain("4000.00");
    }

    @Test
    @DisplayName("remover o participante apaga os consentimentos dele naquela verba")
    void remocaoApagaConsentimento() throws Exception {
        String[] t = new String[2];
        String env = shared("ic-rm-dono@example.com", "ic-rm-b@example.com", t);
        consent(t[1], env, true, true).andExpect(status().isOk());

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .delete(envelopePath(env, "/participants/" + userId("ic-rm-b@example.com")))
                        .header("Authorization", "Bearer " + t[0]))
                .andExpect(status().isNoContent());
        invite(t[0], env, "ic-rm-b@example.com");

        assertThat(jdbc.queryForObject(
                "SELECT income_use_consent_at FROM envelope_participant WHERE envelope_id = ? AND user_id = ?",
                java.sql.Timestamp.class, UUID.fromString(env), userId("ic-rm-b@example.com"))).isNull();
    }
}
