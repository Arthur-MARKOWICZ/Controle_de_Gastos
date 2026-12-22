package br.com.controlegastos.sharing;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.identity.infrastructure.AuthAttemptRepository;
import br.com.controlegastos.support.FixedClockTestConfiguration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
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

/**
 * Base dos testes de API das verbas compartilhadas avançadas (change add-advanced-shared-envelopes, ADR-0041).
 * Relógio fixo em 2026-09-15: a renda de {@code PUT /api/v1/income} vale para o mês {@code 2026-09}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(FixedClockTestConfiguration.class)
abstract class AbstractSharedEnvelopeApiTest {

    static final String PASSWORD = "frase segura de teste";
    static final String MONTH = "2026-09";
    static final String DAY = "2026-09-10";

    // Singleton: o contexto Spring é reaproveitado entre as subclasses, então o contêiner não pode parar entre elas.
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

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired AuthAttemptRepository authAttempts;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void resetRateLimits() {
        authAttempts.deleteAll();
    }

    String envelopePath(String envelopeId, String suffix) {
        return "/api/v1/envelopes/" + envelopeId + suffix;
    }

    ResultActions getAs(String token, String path) throws Exception {
        return mockMvc.perform(get(path).header("Authorization", "Bearer " + token));
    }

    ResultActions putAs(String token, String path, Object body) throws Exception {
        return mockMvc.perform(put(path)
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)));
    }

    ResultActions postAs(String token, String path, Object body) throws Exception {
        return mockMvc.perform(post(path)
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)));
    }

    /** Verba LIMIT com meta (baseAmount) informada. */
    String createEnvelope(String token, String name, String baseAmount) throws Exception {
        MvcResult result = postAs(token, "/api/v1/envelopes", Map.of(
                "name", name, "purpose", "LIMIT",
                "baseAmount", Map.of("amount", baseAmount, "currency", "BRL")))
                .andExpect(status().isCreated()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsByteArray()).get("id").asString();
    }

    void invite(String owner, String envelopeId, String email) throws Exception {
        postAs(owner, envelopePath(envelopeId, "/participants"), Map.of("email", email))
                .andExpect(status().isCreated());
    }

    ResultActions setProfile(String owner, String envelopeId, UUID userId, String profile,
                             String approvalLimit, String monthlyAllowance) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("profile", profile);
        body.put("approvalLimit", approvalLimit);
        body.put("monthlyAllowance", monthlyAllowance);
        return putAs(owner, envelopePath(envelopeId, "/participants/" + userId + "/profile"), body);
    }

    ResultActions setRules(String owner, String envelopeId, String splitMode, String approvalThreshold)
            throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("splitMode", splitMode);
        body.put("approvalThreshold", approvalThreshold);
        return putAs(owner, envelopePath(envelopeId, "/sharing-rules"), body);
    }

    ResultActions consent(String token, String envelopeId, boolean useInSplit, boolean showAmount) throws Exception {
        return putAs(token, envelopePath(envelopeId, "/participants/me/income-consent"),
                Map.of("useInSplit", useInSplit, "showAmount", showAmount));
    }

    void setIncome(String token, String amount) throws Exception {
        putAs(token, "/api/v1/income", Map.of("amount", amount)).andExpect(status().isOk());
    }

    ResultActions expense(String token, String envelopeId, String amount) throws Exception {
        return postAs(token, envelopePath(envelopeId, "/entries"), Map.of(
                "kind", "EXPENSE",
                "amount", Map.of("amount", amount, "currency", "BRL"),
                "occurredAt", DAY,
                "description", "Compra"));
    }

    JsonNode json(ResultActions actions) throws Exception {
        return objectMapper.readTree(actions.andReturn().getResponse().getContentAsByteArray());
    }

    String verifiedToken(String email) throws Exception {
        String credentials = objectMapper.writeValueAsString(Map.of("email", email, "password", PASSWORD));
        mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content(credentials))
                .andExpect(status().isAccepted());
        MvcResult login = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON).content(credentials))
                .andExpect(status().isOk()).andReturn();
        jdbc.update("UPDATE user_account SET email_verified_at = now() WHERE email_normalized = ?", email);
        return objectMapper.readTree(login.getResponse().getContentAsByteArray()).get("accessToken").asString();
    }

    UUID userId(String email) {
        return jdbc.queryForObject("SELECT id FROM user_account WHERE email_normalized = ?", UUID.class, email);
    }

    int ledgerCount(String envelopeId) {
        Integer count = jdbc.queryForObject("SELECT count(*) FROM ledger_entry WHERE envelope_id = ?",
                Integer.class, UUID.fromString(envelopeId));
        return count == null ? 0 : count;
    }
}
