package br.com.controlegastos.sharing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** Spec sharing/expense-approval: gasto acima do limite ou da mesada fica pendente, fora do ledger. */
class ExpenseApprovalApiIntegrationTest extends AbstractSharedEnvelopeApiTest {

    /** Retorna {dono, B(MEMBER), envelopeId} com limite de aprovação 200.00. */
    private String[] shared(String prefix) throws Exception {
        String a = verifiedToken(prefix + "-a@example.com");
        String b = verifiedToken(prefix + "-b@example.com");
        String env = createEnvelope(a, "Casa", "1000.00");
        invite(a, env, prefix + "-b@example.com");
        setRules(a, env, "EQUAL", "200.00").andExpect(status().isOk());
        return new String[] {a, b, env};
    }

    private String available(String token, String env) throws Exception {
        return json(getAs(token, "/api/v1/envelopes/" + env)).get("available").get("amount").asString();
    }

    @Test
    @DisplayName("gasto acima do limite: 202 PENDING, ledger e saldo intactos")
    void gastoAcimaDoLimite() throws Exception {
        String[] t = shared("ap-lim");
        String before = available(t[0], t[2]);

        expense(t[1], t[2], "250.00").andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("PENDING"));

        assertThat(ledgerCount(t[2])).isZero();
        assertThat(available(t[0], t[2])).isEqualTo(before);
    }

    @Test
    @DisplayName("proprietário vê verba compartilhada e pendingApprovalCount; participante e verba sem participantes veem 0")
    void contagemDePendentes() throws Exception {
        String[] t = shared("ap-cnt");
        String solo = createEnvelope(t[0], "Solo", "100.00");
        expense(t[1], t[2], "250.00").andExpect(status().isAccepted());
        expense(t[1], t[2], "300.00").andExpect(status().isAccepted());

        for (String path : new String[] {"/api/v1/envelopes/" + t[2], "/api/v1/envelopes/" + t[2] + "?month=2026-09"}) {
            getAs(t[0], path).andExpect(jsonPath("$.pendingApprovalCount").value(2))
                    .andExpect(jsonPath("$.shared").value(true));
        }
        getAs(t[1], "/api/v1/envelopes/" + t[2]).andExpect(jsonPath("$.pendingApprovalCount").value(0))
                .andExpect(jsonPath("$.shared").value(true));
        getAs(t[0], "/api/v1/envelopes/" + solo).andExpect(jsonPath("$.pendingApprovalCount").value(0))
                .andExpect(jsonPath("$.shared").value(false));
        getAs(t[0], "/api/v1/envelopes").andExpect(
                jsonPath("$[?(@.id=='" + t[2] + "')].pendingApprovalCount").value(2));
        getAs(t[0], "/api/v1/ledger/summary?month=" + MONTH).andExpect(
                jsonPath("$.envelopes[?(@.id=='" + t[2] + "')].pendingApprovalCount").value(2));
        getAs(t[1], "/api/v1/ledger/summary?month=" + MONTH).andExpect(
                jsonPath("$.envelopes[?(@.id=='" + t[2] + "')].pendingApprovalCount").value(0));
    }

    @Test
    @DisplayName("gasto exatamente no limite é registrado: 201 e entra no ledger")
    void gastoNoLimite() throws Exception {
        String[] t = shared("ap-eq");

        expense(t[1], t[2], "200.00").andExpect(status().isCreated());

        assertThat(ledgerCount(t[2])).isEqualTo(1);
    }

    @Test
    @DisplayName("limite próprio do perfil tem precedência sobre o limite da verba")
    void limiteDoPerfil() throws Exception {
        String[] t = shared("ap-perfil");
        setProfile(t[0], t[2], userId("ap-perfil-b@example.com"), "MEMBER", "50.00", null)
                .andExpect(status().isOk());

        expense(t[1], t[2], "60.00").andExpect(status().isAccepted());
    }

    @Test
    @DisplayName("gasto do proprietário nunca fica pendente")
    void gastoDoProprietario() throws Exception {
        String[] t = shared("ap-dono");

        expense(t[0], t[2], "900.00").andExpect(status().isCreated());
    }

    @Test
    @DisplayName("sem limite configurado todo gasto de participante é registrado")
    void semLimite() throws Exception {
        String[] t = shared("ap-sem");
        setRules(t[0], t[2], "EQUAL", null).andExpect(status().isOk());

        expense(t[1], t[2], "900.00").andExpect(status().isCreated());
    }

    @Test
    @DisplayName("mesada: 80.00 já gastos de 100.00, novo gasto de 30.00 fica PENDING; 20.00 passa")
    void mesadaExcedida() throws Exception {
        String[] t = shared("ap-mes");
        String c = verifiedToken("ap-mes-c@example.com");
        invite(t[0], t[2], "ap-mes-c@example.com");
        setProfile(t[0], t[2], userId("ap-mes-c@example.com"), "DEPENDENT", null, "100.00")
                .andExpect(status().isOk());
        expense(c, t[2], "80.00").andExpect(status().isCreated());

        expense(c, t[2], "30.00").andExpect(status().isAccepted()).andExpect(jsonPath("$.status").value("PENDING"));
        expense(c, t[2], "20.00").andExpect(status().isCreated());
    }

    @Test
    @DisplayName("aprovar cria o lançamento com autor B e data original, status APPROVED")
    void aprovacao() throws Exception {
        String[] t = shared("ap-ok");
        String id = json(expense(t[1], t[2], "250.00").andExpect(status().isAccepted())).get("id").asString();

        postAs(t[0], envelopePath(t[2], "/approvals/" + id + "/approve"), Map.of())
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"));

        getAs(t[0], envelopePath(t[2], "/entries")).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].authorId").value(userId("ap-ok-b@example.com").toString()))
                .andExpect(jsonPath("$.items[0].occurredAt").value(DAY));
    }

    @Test
    @DisplayName("rejeitar muda só o status e o ledger fica intacto")
    void rejeicao() throws Exception {
        String[] t = shared("ap-rej");
        String id = json(expense(t[1], t[2], "250.00").andExpect(status().isAccepted())).get("id").asString();

        postAs(t[0], envelopePath(t[2], "/approvals/" + id + "/reject"), Map.of())
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REJECTED"));

        assertThat(ledgerCount(t[2])).isZero();
    }

    @Test
    @DisplayName("participante não decide o próprio pendente: 403 e continua PENDING")
    void participanteNaoDecide() throws Exception {
        String[] t = shared("ap-403");
        String id = json(expense(t[1], t[2], "250.00").andExpect(status().isAccepted())).get("id").asString();

        postAs(t[1], envelopePath(t[2], "/approvals/" + id + "/approve"), Map.of()).andExpect(status().isForbidden());

        getAs(t[0], envelopePath(t[2], "/approvals")).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].status").value("PENDING"));
        assertThat(ledgerCount(t[2])).isZero();
    }

    @Test
    @DisplayName("decidir duas vezes responde 409")
    void decisaoRepetida() throws Exception {
        String[] t = shared("ap-409");
        String id = json(expense(t[1], t[2], "250.00").andExpect(status().isAccepted())).get("id").asString();
        postAs(t[0], envelopePath(t[2], "/approvals/" + id + "/approve"), Map.of()).andExpect(status().isOk());

        postAs(t[0], envelopePath(t[2], "/approvals/" + id + "/approve"), Map.of()).andExpect(status().isConflict());
        postAs(t[0], envelopePath(t[2], "/approvals/" + id + "/reject"), Map.of()).andExpect(status().isConflict());
        assertThat(ledgerCount(t[2])).isEqualTo(1);
    }

    @Test
    @DisplayName("solicitante vê só os próprios pendentes; dono vê todos; terceiro 403/404; sem sessão 401")
    void visibilidadeDaFila() throws Exception {
        String[] t = shared("ap-vis");
        String d = verifiedToken("ap-vis-d@example.com");
        String e = verifiedToken("ap-vis-e@example.com");
        invite(t[0], t[2], "ap-vis-d@example.com");
        expense(t[1], t[2], "250.00").andExpect(status().isAccepted());
        expense(d, t[2], "260.00").andExpect(status().isAccepted());

        getAs(t[0], envelopePath(t[2], "/approvals")).andExpect(jsonPath("$.items.length()").value(2));
        JsonNode mine = json(getAs(t[1], envelopePath(t[2], "/approvals")).andExpect(status().isOk()));
        assertThat(mine.get("items")).hasSize(1);
        assertThat(mine.get("items").get(0).get("requesterId").asString())
                .isEqualTo(userId("ap-vis-b@example.com").toString());
        assertThat(getAs(e, envelopePath(t[2], "/approvals")).andReturn().getResponse().getStatus()).isIn(403, 404);
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get(envelopePath(t[2], "/approvals")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("pendência gera alerta ao dono sem valor nem descrição")
    void alertaAoDono() throws Exception {
        String[] t = shared("ap-alerta");

        expense(t[1], t[2], "250.00").andExpect(status().isAccepted());

        String alerts = null;
        for (int i = 0; i < 20 && (alerts == null || !alerts.contains("EXPENSE_PENDING_APPROVAL")); i++) {
            Thread.sleep(250);
            alerts = getAs(t[0], "/api/v1/alerts").andExpect(status().isOk()).andReturn().getResponse()
                    .getContentAsString();
        }
        assertThat(alerts).contains("EXPENSE_PENDING_APPROVAL").doesNotContain("250.00").doesNotContain("Compra");
    }
}
