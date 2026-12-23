package br.com.controlegastos.business;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.support.AbstractSubscriptionsApiTest;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

/** Base dos testes do change add-mei-business-profile. Hoje: 2027-03-20. */
public abstract class AbstractBusinessApiTest extends AbstractSubscriptionsApiTest {

    protected static final String PROFILE = "/api/v1/business/profile";
    protected static final String REVENUES = "/api/v1/business/revenues";
    protected static final String SUMMARY = "/api/v1/business/revenues/summary?year={year}";
    protected static final String DAS = "/api/v1/business/das";

    @BeforeEach
    void businessToday() {
        clock.setDay("2027-03-20");
    }

    protected ResultActions putAs(String token, String url, Object body, Object... vars) throws Exception {
        return mockMvc.perform(put(url, vars).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body)));
    }

    protected ResultActions patchAs(String token, String url, Object body, Object... vars) throws Exception {
        return mockMvc.perform(patch(url, vars).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body)));
    }

    protected void mei(String token, String openingDate) throws Exception {
        putAs(token, PROFILE, Map.of("type", "MEI", "openingDate", openingDate)).andExpect(status().isOk());
    }

    protected ResultActions budgetMode(String token, String mode) throws Exception {
        return putAs(token, PROFILE, Map.of("type", "MEI", "openingDate", "2025-01-10", "budgetMode", mode));
    }

    protected void income(String token, String amount) throws Exception {
        putAs(token, "/api/v1/income", Map.of("amount", amount)).andExpect(status().isOk());
    }

    /** {@code context} nulo simula um cliente antigo. */
    protected ResultActions postEnvelope(String token, String name, String purpose, String base, String context)
            throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("name", name, "purpose", purpose, "baseAmount", money(base)));
        if (context != null) body.put("context", context);
        return postAs(token, "/api/v1/envelopes", body);
    }

    protected String envelope(String token, String name, String base, String context) throws Exception {
        return id(postEnvelope(token, name, "LIMIT", base, context));
    }

    protected ResultActions changeContext(String token, String envelopeId, long version, String context)
            throws Exception {
        return patchAs(token, "/api/v1/envelopes/{id}", Map.of("version", version, "context", context), envelopeId);
    }

    protected ResultActions postRevenue(String token, String amount, String description, String receivedOn)
            throws Exception {
        return postAs(token, REVENUES,
                Map.of("amount", money(amount), "description", description, "receivedOn", receivedOn));
    }

    protected String revenue(String token, String amount, String receivedOn) throws Exception {
        return id(postRevenue(token, amount, "Serviço", receivedOn));
    }

    protected String id(ResultActions created) throws Exception {
        return json(created.andExpect(status().isCreated()).andReturn()).get("id").asString();
    }

    protected JsonNode read(String token, String url, Object... vars) throws Exception {
        return json(getAs(token, url, vars).andExpect(status().isOk()).andReturn());
    }

    protected UUID userId(String email) {
        return jdbc.queryForObject("SELECT id FROM user_account WHERE email_normalized = ?", UUID.class, email);
    }
}
