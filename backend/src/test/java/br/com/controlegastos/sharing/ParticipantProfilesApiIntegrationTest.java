package br.com.controlegastos.sharing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/** Spec sharing/participant-profiles e participants-api (MODIFIED). */
class ParticipantProfilesApiIntegrationTest extends AbstractSharedEnvelopeApiTest {

    @Test
    @DisplayName("dono define dependente com limite e mesada e recebe 200 com o perfil gravado")
    void donoCriaDependente() throws Exception {
        String owner = verifiedToken("pf-dono@example.com");
        verifiedToken("pf-c@example.com");
        String env = createEnvelope(owner, "Mesada", "300.00");
        invite(owner, env, "pf-c@example.com");

        setProfile(owner, env, userId("pf-c@example.com"), "DEPENDENT", "50.00", "150.00")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profile").value("DEPENDENT"))
                .andExpect(jsonPath("$.approvalLimit").value("50.00"))
                .andExpect(jsonPath("$.monthlyAllowance").value("150.00"));
    }

    @Test
    @DisplayName("convite cria MEMBER por padrão e a listagem traz o perfil sem renda")
    void conviteECriaMemberPorPadrao() throws Exception {
        String owner = verifiedToken("pf-padrao-dono@example.com");
        verifiedToken("pf-padrao-b@example.com");
        String env = createEnvelope(owner, "Casa", "300.00");
        setIncome(owner, "5000.00");

        postAs(owner, envelopePath(env, "/participants"), java.util.Map.of("email", "pf-padrao-b@example.com"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.profile").value("MEMBER"));

        String body = getAs(owner, envelopePath(env, "/participants")).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].profile").value("MEMBER"))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("income").doesNotContain("5000.00");
    }

    @Test
    @DisplayName("convite repetido mantém o perfil DEPENDENT")
    void conviteRepetidoMantemPerfil() throws Exception {
        String owner = verifiedToken("pf-rep-dono@example.com");
        verifiedToken("pf-rep-b@example.com");
        String env = createEnvelope(owner, "Casa", "300.00");
        invite(owner, env, "pf-rep-b@example.com");
        setProfile(owner, env, userId("pf-rep-b@example.com"), "DEPENDENT", null, null).andExpect(status().isOk());

        postAs(owner, envelopePath(env, "/participants"), java.util.Map.of("email", "pf-rep-b@example.com"))
                .andExpect(status().is2xxSuccessful())
                .andExpect(jsonPath("$.profile").value("DEPENDENT"));
    }

    @Test
    @DisplayName("participante não muda o próprio perfil nem o de outro: 403")
    void participanteNaoMudaPerfil() throws Exception {
        String owner = verifiedToken("pf-self-dono@example.com");
        String c = verifiedToken("pf-self-c@example.com");
        verifiedToken("pf-self-d@example.com");
        String env = createEnvelope(owner, "Casa", "300.00");
        invite(owner, env, "pf-self-c@example.com");
        invite(owner, env, "pf-self-d@example.com");
        setProfile(owner, env, userId("pf-self-c@example.com"), "DEPENDENT", null, null).andExpect(status().isOk());

        setProfile(c, env, userId("pf-self-c@example.com"), "MEMBER", null, null).andExpect(status().isForbidden());
        setProfile(c, env, userId("pf-self-d@example.com"), "DEPENDENT", null, null).andExpect(status().isForbidden());
        assertThat(jdbc.queryForObject("SELECT profile FROM envelope_participant WHERE envelope_id = ? AND user_id = ?",
                String.class, UUID.fromString(env), userId("pf-self-c@example.com"))).isEqualTo("DEPENDENT");
    }

    @Test
    @DisplayName("terceiro recebe 403/404, sem sessão 401, valores inválidos 400")
    void terceiroSemSessaoEValidacao() throws Exception {
        String owner = verifiedToken("pf-val-dono@example.com");
        String stranger = verifiedToken("pf-val-estranho@example.com");
        verifiedToken("pf-val-b@example.com");
        String env = createEnvelope(owner, "Casa", "300.00");
        invite(owner, env, "pf-val-b@example.com");
        UUID b = userId("pf-val-b@example.com");

        assertThat(setProfile(stranger, env, b, "DEPENDENT", null, null).andReturn().getResponse().getStatus())
                .isIn(403, 404);
        mockMvc.perform(put(envelopePath(env, "/participants/" + b + "/profile"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"profile\":\"MEMBER\"}"))
                .andExpect(status().isUnauthorized());
        setProfile(owner, env, b, "ADMIN", null, null)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        setProfile(owner, env, b, "DEPENDENT", "0.00", null)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        setProfile(owner, env, b, "DEPENDENT", null, "-5.00")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    @DisplayName("dependente só vê os próprios lançamentos; membro vê todos")
    void filtroDeLeituraPorPerfil() throws Exception {
        String owner = verifiedToken("pf-fil-dono@example.com");
        String member = verifiedToken("pf-fil-b@example.com");
        String dependent = verifiedToken("pf-fil-c@example.com");
        String env = createEnvelope(owner, "Casa", "1000.00");
        invite(owner, env, "pf-fil-b@example.com");
        invite(owner, env, "pf-fil-c@example.com");
        setProfile(owner, env, userId("pf-fil-c@example.com"), "DEPENDENT", null, null).andExpect(status().isOk());
        expense(owner, env, "10.00").andExpect(status().isCreated());
        expense(member, env, "20.00").andExpect(status().isCreated());
        expense(dependent, env, "30.00").andExpect(status().isCreated());

        getAs(dependent, envelopePath(env, "/entries")).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].authorId").value(userId("pf-fil-c@example.com").toString()));
        getAs(member, envelopePath(env, "/entries")).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(3));
    }

    @Test
    @DisplayName("dependente recebe 403 em divisão, acerto, participantes, regras e aporte")
    void dependenteNaoAcessaRecursosDeGestao() throws Exception {
        String owner = verifiedToken("pf-bloq-dono@example.com");
        String dependent = verifiedToken("pf-bloq-c@example.com");
        String env = createEnvelope(owner, "Casa", "1000.00");
        invite(owner, env, "pf-bloq-c@example.com");
        setProfile(owner, env, userId("pf-bloq-c@example.com"), "DEPENDENT", null, null).andExpect(status().isOk());

        getAs(dependent, envelopePath(env, "/split?month=" + MONTH)).andExpect(status().isForbidden());
        getAs(dependent, envelopePath(env, "/settlement?from=2026-09-01&to=2026-09-30"))
                .andExpect(status().isForbidden());
        getAs(dependent, envelopePath(env, "/participants")).andExpect(status().isForbidden());
        postAs(dependent, envelopePath(env, "/entries"), java.util.Map.of(
                "kind", "CONTRIBUTION", "amount", java.util.Map.of("amount", "10.00", "currency", "BRL"),
                "occurredAt", DAY)).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("remover o dependente revoga o acesso à verba")
    void remocaoRevogaAcesso() throws Exception {
        String owner = verifiedToken("pf-rem-dono@example.com");
        String dependent = verifiedToken("pf-rem-c@example.com");
        String env = createEnvelope(owner, "Casa", "1000.00");
        invite(owner, env, "pf-rem-c@example.com");
        setProfile(owner, env, userId("pf-rem-c@example.com"), "DEPENDENT", null, null).andExpect(status().isOk());

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .delete(envelopePath(env, "/participants/" + userId("pf-rem-c@example.com")))
                        .header("Authorization", "Bearer " + owner))
                .andExpect(status().isNoContent());

        assertThat(getAs(dependent, envelopePath(env, "/entries")).andReturn().getResponse().getStatus())
                .isIn(403, 404);
        assertThat(getAs(dependent, envelopePath(env, "/approvals")).andReturn().getResponse().getStatus())
                .isIn(403, 404);
    }
}
