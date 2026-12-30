package br.com.controlegastos.sharing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.support.AbstractTravelApiTest;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

/** Specs sharing/income-split e sharing/settlement para viagens. */
class TravelSharingApiIntegrationTest extends AbstractTravelApiTest {

    private record Trip(String owner, String member, UUID ownerId, UUID memberId, String id) { }

    private Trip trip(String prefix, String currency) throws Exception {
        String ownerEmail = prefix + "-a@example.com";
        String memberEmail = prefix + "-b@example.com";
        String owner = token(ownerEmail);
        String member = token(memberEmail);
        String id = createTravel(owner, "Europa", currency, null);
        share(id, ownerEmail, memberEmail, "MEMBER");
        return new Trip(owner, member, userId(ownerEmail), userId(memberEmail), id);
    }

    private static String path(String envelopeId, String suffix) {
        return "/api/v1/envelopes/" + envelopeId + suffix;
    }

    private JsonNode settlement(String token, String envelopeId, String query) throws Exception {
        return json(getAs(token, path(envelopeId, "/settlement" + query)).andExpect(status().isOk()).andReturn());
    }

    private static String balance(JsonNode settlement, UUID user, String field) {
        return settlement.get("balances").valueStream()
                .filter(item -> item.get("userId").asString().equals(user.toString()))
                .map(item -> item.get(field).asString()).findFirst().orElseThrow();
    }

    private ResultActions pay(String token, String envelopeId, UUID payer, String amount) throws Exception {
        return postAs(token, path(envelopeId, "/settlement/payments"),
                Map.of("payerId", payer.toString(), "amount", amount));
    }

    private int paymentCount(String envelopeId) {
        return jdbc.queryForObject("SELECT count(*) FROM settlement_payment WHERE envelope_id = ?", Integer.class,
                UUID.fromString(envelopeId));
    }

    @Test
    @DisplayName("divisão proporcional em viagem responde 400 e o modo e o limite não mudam")
    void proporcionalRecusada() throws Exception {
        Trip trip = trip("tv-prop", "EUR");
        setRules(trip.owner(), trip.id(), "EQUAL", "100.00").andExpect(status().isOk());

        setRules(trip.owner(), trip.id(), "INCOME_PROPORTIONAL", "50.00").andExpect(status().isBadRequest());

        getAs(trip.owner(), path(trip.id(), "/sharing-rules"))
                .andExpect(jsonPath("$.splitMode").value("EQUAL"))
                .andExpect(jsonPath("$.approvalThreshold").value("100.00"));
    }

    @Test
    @DisplayName("participante não altera regras da viagem: 403 e nada muda")
    void participanteNaoAlteraRegras() throws Exception {
        Trip trip = trip("tv-regra", "EUR");

        setRules(trip.member(), trip.id(), "EQUAL", "1.00").andExpect(status().isForbidden());

        getAs(trip.owner(), path(trip.id(), "/sharing-rules"))
                .andExpect(jsonPath("$.approvalThreshold").value(org.hamcrest.Matchers.nullValue()));
    }

    @Test
    @DisplayName("sem renda nem consentimento, o acerto da viagem responde 200 com partes iguais")
    void semRendaNemConsentimento() throws Exception {
        Trip trip = trip("tv-igual", "EUR");
        spent(trip.owner(), trip.id(), "80.00", "EUR", FEBRUARY, "Jantar");

        JsonNode view = settlement(trip.owner(), trip.id(), "");

        assertThat(balance(view, trip.ownerId(), "fairShare")).isEqualTo("40.00");
        assertThat(balance(view, trip.memberId(), "fairShare")).isEqualTo("40.00");
    }

    @Test
    @DisplayName("limite de aprovação vale na moeda da viagem e a pendência e a aprovação saem em EUR")
    void limiteNaMoedaDaViagem() throws Exception {
        Trip trip = trip("tv-limite", "EUR");
        setRules(trip.owner(), trip.id(), "EQUAL", "100.00").andExpect(status().isOk());
        spent(trip.member(), trip.id(), "100.00", "EUR", FEBRUARY, "No limite");

        String pending = id(spend(trip.member(), trip.id(), "150.00", "EUR", FEBRUARY, "Show")
                .andExpect(status().isAccepted()));

        for (String token : new String[] {trip.owner(), trip.member()}) {
            getAs(token, path(trip.id(), "/approvals"))
                    .andExpect(jsonPath("$.items[0].amount.amount").value("150.00"))
                    .andExpect(jsonPath("$.items[0].amount.currency").value("EUR"));
        }
        postAs(trip.owner(), path(trip.id(), "/approvals/" + pending + "/approve"), Map.of())
                .andExpect(status().isOk()).andExpect(jsonPath("$.amount.currency").value("EUR"));
    }

    @Test
    @DisplayName("três pessoas, gastos em dois meses: sem período o acerto cobre a viagem inteira em EUR")
    void viagemInteira() throws Exception {
        Trip trip = trip("tv-tres", "EUR");
        String c = token("tv-tres-c@example.com");
        UUID cId = userId("tv-tres-c@example.com");
        share(trip.id(), "tv-tres-a@example.com", "tv-tres-c@example.com", "MEMBER");
        spent(trip.owner(), trip.id(), "600.00", "EUR", JANUARY, "Hotel");
        spent(trip.member(), trip.id(), "250.00", "EUR", FEBRUARY, "Trem");
        spent(c, trip.id(), "50.00", "EUR", FEBRUARY, "Museu");

        JsonNode view = settlement(trip.owner(), trip.id(), "");

        assertThat(view.get("currency").asString()).isEqualTo("EUR");
        assertThat(balance(view, trip.ownerId(), "balance")).isEqualTo("300.00");
        assertThat(balance(view, trip.memberId(), "balance")).isEqualTo("-50.00");
        assertThat(balance(view, cId, "balance")).isEqualTo("-250.00");
        assertThat(balance(view, cId, "fairShare")).isEqualTo("300.00");
        assertThat(view.get("transfers").valueStream().map(item -> item.get("from").asString() + ">"
                + item.get("to").asString() + " " + item.get("amount").asString())).containsExactlyInAnyOrder(
                trip.memberId() + ">" + trip.ownerId() + " 50.00", cId + ">" + trip.ownerId() + " 250.00");
    }

    @Test
    @DisplayName("com from e to, o acerto da viagem considera só os gastos do período")
    void viagemComPeriodo() throws Exception {
        Trip trip = trip("tv-periodo", "EUR");
        spent(trip.owner(), trip.id(), "600.00", "EUR", JANUARY, "Hotel");
        spent(trip.owner(), trip.id(), "40.00", "EUR", FEBRUARY, "Trem");

        JsonNode view = settlement(trip.owner(), trip.id(), "?from=2027-02-01&to=2027-02-28");

        assertThat(balance(view, trip.memberId(), "balance")).isEqualTo("-20.00");
    }

    @Test
    @DisplayName("só uma das datas responde 400 na consulta e no registro de recebimento")
    void soUmaData() throws Exception {
        Trip trip = trip("tv-data", "EUR");
        spent(trip.owner(), trip.id(), "200.00", "EUR", FEBRUARY, "Hotel");

        getAs(trip.owner(), path(trip.id(), "/settlement?from=2027-01-01")).andExpect(status().isBadRequest());
        getAs(trip.owner(), path(trip.id(), "/settlement?to=2027-02-28")).andExpect(status().isBadRequest());
        postAs(trip.owner(), path(trip.id(), "/settlement/payments"), Map.of("payerId", trip.memberId().toString(),
                "amount", "10.00", "from", "2027-01-01")).andExpect(status().isBadRequest());
        postAs(trip.owner(), path(trip.id(), "/settlement/payments"), Map.of("payerId", trip.memberId().toString(),
                "amount", "10.00", "to", "2027-02-28")).andExpect(status().isBadRequest());

        assertThat(paymentCount(trip.id())).isZero();
    }

    @Test
    @DisplayName("verba LIMIT continua exigindo período e informa BRL no acerto e no recebimento")
    void verbaComum() throws Exception {
        String owner = token("tv-limit-a@example.com");
        token("tv-limit-b@example.com");
        UUID member = userId("tv-limit-b@example.com");
        String id = createEnvelope(owner, "Casa");
        share(id, "tv-limit-a@example.com", "tv-limit-b@example.com", "MEMBER");
        spent(owner, id, "200.00", "BRL", FEBRUARY, "Aluguel");

        getAs(owner, path(id, "/settlement")).andExpect(status().isBadRequest());
        getAs(owner, path(id, "/settlement?from=2027-02-01")).andExpect(status().isBadRequest());
        assertThat(settlement(owner, id, "?from=2027-02-01&to=2027-02-28").get("currency").asString()).isEqualTo("BRL");
        pay(owner, id, member, "100.00").andExpect(status().isCreated()).andExpect(jsonPath("$.currency").value("BRL"));
    }

    @Test
    @DisplayName("recebimento sem período quita a dívida formada em meses diferentes, em EUR")
    void recebimentoDaViagemInteira() throws Exception {
        Trip trip = trip("tv-quita", "EUR");
        spent(trip.owner(), trip.id(), "120.00", "EUR", JANUARY, "Hotel");
        spent(trip.owner(), trip.id(), "80.00", "EUR", FEBRUARY, "Trem");

        pay(trip.owner(), trip.id(), trip.memberId(), "100.01").andExpect(status().isBadRequest());
        pay(trip.owner(), trip.id(), trip.memberId(), "100.00").andExpect(status().isCreated())
                .andExpect(jsonPath("$.amount").value("100.00"))
                .andExpect(jsonPath("$.currency").value("EUR"));

        JsonNode view = settlement(trip.owner(), trip.id(), "");
        assertThat(balance(view, trip.memberId(), "balance")).isEqualTo("0.00");
        assertThat(view.get("transfers").size()).isZero();
        pay(trip.owner(), trip.id(), trip.memberId(), "1.00").andExpect(status().is4xxClientError());
        assertThat(paymentCount(trip.id())).isEqualTo(1);
    }

    @Test
    @DisplayName("acerto da viagem: dependente 403, terceiro sem dados e sem sessão 401")
    void permissoes() throws Exception {
        Trip trip = trip("tv-perm", "EUR");
        String dependent = token("tv-perm-c@example.com");
        String stranger = token("tv-perm-d@example.com");
        share(trip.id(), "tv-perm-a@example.com", "tv-perm-c@example.com", "DEPENDENT");

        getAs(dependent, path(trip.id(), "/settlement")).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.balances").doesNotExist());
        assertThat(getAs(stranger, path(trip.id(), "/settlement")).andExpect(jsonPath("$.balances").doesNotExist())
                .andReturn().getResponse().getStatus()).isIn(403, 404);
        mockMvc.perform(get(path(trip.id(), "/settlement"))).andExpect(status().isUnauthorized());
    }
}
