package br.com.controlegastos.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

/** Base dos testes de API da verba de viagem (change add-travel-envelope). Hoje é 2027-02-10. */
public abstract class AbstractTravelApiTest extends AbstractReportFilesApiTest {

    protected static final String TODAY = "2027-02-10";
    protected static final String JANUARY = "2027-01-22";
    protected static final String FEBRUARY = "2027-02-03";

    @BeforeEach
    void setTravelToday() {
        clock.setDay(TODAY);
    }

    protected static Map<String, String> money(String amount, String currency) {
        return Map.of("amount", amount, "currency", currency);
    }

    protected static Map<String, Object> travel(String name) {
        return new HashMap<>(Map.of("name", name, "purpose", "TRAVEL"));
    }

    protected ResultActions create(String token, Map<String, Object> body) throws Exception {
        return postAs(token, "/api/v1/envelopes", body);
    }

    /** {@code planned} nulo cria sem planejado. */
    protected String createTravel(String token, String name, String currency, String planned) throws Exception {
        Map<String, Object> body = travel(name);
        body.put("currency", currency);
        if (planned != null) body.put("plannedAmount", money(planned, currency));
        return id(create(token, body).andExpect(status().isCreated()));
    }

    protected JsonNode envelope(String token, String envelopeId) throws Exception {
        return json(getAs(token, "/api/v1/envelopes/" + envelopeId).andExpect(status().isOk()).andReturn());
    }

    /** Edita com a versão atual, lida pela API com o token do dono. */
    protected ResultActions edit(String owner, String envelopeId, Map<String, Object> changes) throws Exception {
        return patchAs(owner, envelopeId, envelope(owner, envelopeId).get("version").asLong(), changes);
    }

    protected ResultActions patchAs(String token, String envelopeId, long version, Map<String, Object> changes)
            throws Exception {
        Map<String, Object> body = new HashMap<>(changes);
        body.put("version", version);
        return mockMvc.perform(patch("/api/v1/envelopes/{id}", envelopeId).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body)));
    }

    protected ResultActions putAs(String token, String url, Object body) throws Exception {
        return mockMvc.perform(put(url).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body)));
    }

    protected ResultActions spend(String token, String envelopeId, String amount, String currency, String date,
                                  String description) throws Exception {
        return postAs(token, "/api/v1/envelopes/" + envelopeId + "/entries", Map.of("kind", "EXPENSE",
                "amount", money(amount, currency), "occurredAt", date, "description", description));
    }

    /** Gasto aceito; devolve o id. */
    protected String spent(String token, String envelopeId, String amount, String currency, String date,
                           String description) throws Exception {
        return id(spend(token, envelopeId, amount, currency, date, description).andExpect(status().isCreated()));
    }

    protected ResultActions editEntry(String token, String entryId, String envelopeId, String amount, String currency,
                                      String description) throws Exception {
        return mockMvc.perform(patch("/api/v1/ledger/entries/{id}", entryId).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(Map.of(
                        "envelopeId", envelopeId, "amount", money(amount, currency), "description", description))));
    }

    protected ResultActions setRules(String owner, String envelopeId, String splitMode, String threshold)
            throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("splitMode", splitMode);
        body.put("approvalThreshold", threshold);
        return putAs(owner, "/api/v1/envelopes/" + envelopeId + "/sharing-rules", body);
    }

    protected void share(String envelopeId, String ownerEmail, String participantEmail, String profile) {
        addParticipant(UUID.fromString(envelopeId), userId(participantEmail), userId(ownerEmail), profile);
    }

    protected int entryCount(String envelopeId) {
        return jdbc.queryForObject("SELECT count(*) FROM ledger_entry WHERE envelope_id = ?", Integer.class,
                UUID.fromString(envelopeId));
    }

    protected String id(ResultActions actions) throws Exception {
        return json(actions.andReturn()).get("id").asString();
    }
}
