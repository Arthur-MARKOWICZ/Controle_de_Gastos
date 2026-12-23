package br.com.controlegastos.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.identity.infrastructure.AuthAttemptRepository;
import br.com.controlegastos.support.MutableClockTestConfiguration.MutableClock;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.containers.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@Import(MutableClockTestConfiguration.class)
public abstract class AbstractSubscriptionsApiTest {

    protected static final String PASSWORD = "frase segura de teste";

    // Um único container para as subclasses; o Ryuk encerra no fim da JVM.
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:18-alpine");

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("app.auth.cookie-secure", () -> false);
        registry.add("app.auth.cookie-name", () -> "refresh_token");
    }

    @Autowired protected MockMvc mockMvc;
    @Autowired protected ObjectMapper objectMapper;
    @Autowired protected AuthAttemptRepository authAttempts;
    @Autowired protected JdbcTemplate jdbc;
    @Autowired protected MutableClock clock;

    @BeforeEach
    void resetClockAndRateLimits() {
        authAttempts.deleteAll();
        clock.setDay("2026-12-22");
    }

    /** Registra e autentica; o token vale para o relógio atual, então chame login() após avançar o dia. */
    protected String token(String email) throws Exception {
        mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content(credentials(email))).andExpect(status().isAccepted());
        return login(email);
    }

    protected String verifiedToken(String email) throws Exception {
        String token = token(email);
        jdbc.update("UPDATE user_account SET email_verified_at = now() WHERE email_normalized = ?", email);
        return token;
    }

    protected String login(String email) throws Exception {
        authAttempts.deleteAll();
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(credentials(email))).andExpect(status().isOk()).andReturn();
        return json(result).get("accessToken").asString();
    }

    protected ResultActions getAs(String token, String url, Object... vars) throws Exception {
        return mockMvc.perform(get(url, vars).header("Authorization", "Bearer " + token));
    }

    protected ResultActions postAs(String token, String url, Object body, Object... vars) throws Exception {
        return mockMvc.perform(post(url, vars).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body)));
    }

    protected ResultActions deleteAs(String token, String url, Object... vars) throws Exception {
        return mockMvc.perform(delete(url, vars).header("Authorization", "Bearer " + token));
    }

    protected JsonNode json(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsByteArray());
    }

    protected String createEnvelope(String token, String name) throws Exception {
        return idOf(postAs(token, "/api/v1/envelopes",
                Map.of("name", name, "purpose", "LIMIT", "baseAmount", money("5000.00"))));
    }

    protected String createAnnual(String token, String name, String amount, int month, int day) throws Exception {
        return idOf(postAs(token, "/api/v1/envelopes", Map.of("name", name, "purpose", "ANNUAL_EXPENSE",
                "annualAmount", money(amount), "dueMonth", month, "dueDay", day, "fundingMode", "ONE_TIME")));
    }

    protected String createRecurring(String token, String envelopeId, String kind, String amount, int day,
                                     String description) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("kind", kind, "amount", money(amount), "dayOfMonth", day));
        if (description != null) body.put("description", description);
        return idOf(postAs(token, "/api/v1/envelopes/{id}/recurring-entries", body, envelopeId));
    }

    protected String expense(String token, String envelopeId, String amount, String date, String description)
            throws Exception {
        Map<String, Object> body = new HashMap<>(
                Map.of("kind", "EXPENSE", "amount", money(amount), "occurredAt", date));
        if (description != null) body.put("description", description);
        return idOf(postAs(token, "/api/v1/envelopes/{id}/entries", body, envelopeId));
    }

    protected void invite(String owner, String envelopeId, String email) throws Exception {
        postAs(owner, "/api/v1/envelopes/{id}/participants", Map.of("email", email), envelopeId)
                .andExpect(status().isCreated());
    }

    /** Id da pendência (mês atual ou atrasada) com a descrição informada. */
    protected String pendingId(String token, String description) throws Exception {
        JsonNode pending = json(getAs(token, "/api/v1/recurring-occurrences/pending").andReturn());
        for (String group : new String[] {"current", "overdue"}) {
            for (JsonNode item : pending.get(group)) {
                if (description.equals(item.get("description").asString())) return item.get("id").asString();
            }
        }
        throw new AssertionError("Sem pendência para " + description);
    }

    protected void confirm(String token, String description, String amount) throws Exception {
        postAs(token, "/api/v1/recurring-occurrences/{id}/confirm",
                amount == null ? Map.of() : Map.of("amount", money(amount)), pendingId(token, description))
                .andExpect(status().isOk());
    }

    protected static Map<String, String> money(String amount) {
        return Map.of("amount", amount, "currency", "BRL");
    }

    private String idOf(ResultActions created) throws Exception {
        return json(created.andExpect(status().isCreated()).andReturn()).get("id").asString();
    }

    private String credentials(String email) throws Exception {
        return objectMapper.writeValueAsString(Map.of("email", email, "password", PASSWORD));
    }
}
