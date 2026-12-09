package br.com.controlegastos.envelopes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.identity.infrastructure.AuthAttemptRepository;
import br.com.controlegastos.support.FixedClockTestConfiguration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Verba de sistema "Sem categoria" (spec envelopes/uncategorized-envelope). */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Import(FixedClockTestConfiguration.class)
class UncategorizedEnvelopeApiIntegrationTest {

    private static final String PASSWORD = "frase segura de teste";

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:18-alpine");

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

    @Test
    void putIsIdempotentAndPerUser() throws Exception {
        String a = token("sem-cat-a@example.com");
        String b = token("sem-cat-b@example.com");

        JsonNode first = uncategorized(a);
        JsonNode second = uncategorized(a);

        assertThat(second.get("id").asString()).isEqualTo(first.get("id").asString());
        assertThat(first.get("name").asString()).isEqualTo("Sem categoria");
        assertThat(first.get("purpose").asString()).isEqualTo("LIMIT");
        assertThat(first.get("baseAmount").get("amount").asString()).isEqualTo("0.00");
        assertThat(first.get("role").asString()).isEqualTo("OWNER");
        assertThat(first.get("system").asBoolean()).isTrue();
        assertThat(uncategorized(b).get("id").asString()).isNotEqualTo(first.get("id").asString());
    }

    @Test
    void putRequiresAuthentication() throws Exception {
        mockMvc.perform(put("/api/v1/envelopes/uncategorized")).andExpect(status().isUnauthorized());
    }

    @Test
    void refusesArchiveAndEditAndNothingChanges() throws Exception {
        String token = token("sem-cat-imutavel@example.com");
        JsonNode envelope = uncategorized(token);
        String id = envelope.get("id").asString();

        mockMvc.perform(post("/api/v1/envelopes/{id}/archive", id).header("Authorization", "Bearer " + token))
                .andExpect(status().isConflict());
        mockMvc.perform(patch("/api/v1/envelopes/{id}", id).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "version", envelope.get("version").asLong(), "name", "Outro"))))
                .andExpect(status().isConflict());

        JsonNode after = uncategorized(token);
        assertThat(after.get("name").asString()).isEqualTo("Sem categoria");
        assertThat(after.get("archivedAt").isNull()).isTrue();
    }

    @Test
    void expenseShowsInHistoryWithNegativeBalanceAndCanBeMoved() throws Exception {
        String token = token("sem-cat-gasto@example.com");
        String stranger = token("sem-cat-terceiro@example.com");
        String id = uncategorized(token).get("id").asString();
        String market = createLimit(token, "Mercado", "100.00");

        String entry = expense(token, id, "12.50");

        summary(token).andExpect(jsonPath("$.envelopes[?(@.id=='" + id + "')].available.amount").value("-12.50"));
        MvcResult history = mockMvc.perform(get("/api/v1/history").header("Authorization", "Bearer " + token)
                        .param("from", "2026-09-01").param("to", "2026-09-30")).andExpect(status().isOk()).andReturn();
        assertThat(history.getResponse().getContentAsString()).contains(entry);

        mockMvc.perform(post("/api/v1/envelopes/{id}/entries", id).header("Authorization", "Bearer " + stranger)
                        .contentType(MediaType.APPLICATION_JSON).content(expenseBody("1.00")))
                .andExpect(status().isNotFound());

        mockMvc.perform(patch("/api/v1/ledger/entries/{id}", entry).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("envelopeId", market, "amount", money("12.50")))))
                .andExpect(status().isOk());
        summary(token).andExpect(jsonPath("$.envelopes[?(@.id=='" + id + "')].available.amount").value("0.00"))
                .andExpect(jsonPath("$.envelopes[?(@.id=='" + market + "')].available.amount").value("87.50"));
    }

    @Test
    void expenseDoesNotRaiseNegativeBalanceAlert() throws Exception {
        String token = token("sem-cat-alerta@example.com");
        String id = uncategorized(token).get("id").asString();

        expense(token, id, "12.50");
        Thread.sleep(1500);

        JsonNode alerts = objectMapper.readTree(mockMvc.perform(get("/api/v1/alerts")
                .header("Authorization", "Bearer " + token)).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString());
        assertThat(alerts.get("items")).isEmpty();
    }

    @Test
    void concurrentPutsCreateASingleEnvelope() throws Exception {
        String email = "sem-cat-corrida@example.com";
        String token = token(email);
        int calls = 6;
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(calls);
        try {
            List<Future<String>> results = new ArrayList<>();
            for (int i = 0; i < calls; i++) {
                results.add(pool.submit(() -> {
                    start.await();
                    return uncategorized(token).get("id").asString();
                }));
            }
            start.countDown();
            List<String> ids = new ArrayList<>();
            for (Future<String> f : results) ids.add(f.get());
            assertThat(ids).hasSize(calls).containsOnly(ids.get(0));
            Integer rows = jdbc.queryForObject(
                    "SELECT count(*) FROM envelope e JOIN user_account u ON u.id = e.owner_id"
                            + " WHERE u.email_normalized = ? AND e.system_kind = 'UNCATEGORIZED'", Integer.class, email);
            assertThat(rows).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void inviteToSystemEnvelopeIsRefusedAndNoParticipantCreated() throws Exception {
        String owner = token("sem-cat-conv-dono@example.com");
        token("sem-cat-conv-alvo@example.com");
        jdbc.update("UPDATE user_account SET email_verified_at = now() WHERE email_normalized = ?",
                "sem-cat-conv-alvo@example.com");
        String id = uncategorized(owner).get("id").asString();

        mockMvc.perform(post("/api/v1/envelopes/{id}/participants", id).header("Authorization", "Bearer " + owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", "sem-cat-conv-alvo@example.com"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SYSTEM_ENVELOPE_IMMUTABLE"));

        Integer count = jdbc.queryForObject("SELECT count(*) FROM envelope_participant WHERE envelope_id = ?",
                Integer.class, UUID.fromString(id));
        assertThat(count).isZero();
    }

    private org.springframework.test.web.servlet.ResultActions summary(String token) throws Exception {
        return mockMvc.perform(get("/api/v1/ledger/summary?month=2026-09").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    private JsonNode uncategorized(String token) throws Exception {
        MvcResult result = mockMvc.perform(put("/api/v1/envelopes/uncategorized")
                .header("Authorization", "Bearer " + token)).andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsByteArray());
    }

    private String createLimit(String token, String name, String base) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/envelopes").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", name, "purpose", "LIMIT", "baseAmount", money(base)))))
                .andExpect(status().isCreated()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsByteArray()).get("id").asString();
    }

    private String expenseBody(String amount) throws Exception {
        return objectMapper.writeValueAsString(Map.of("kind", "EXPENSE", "amount", money(amount), "occurredAt", "2026-09-10"));
    }

    private String expense(String token, String envelopeId, String amount) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/envelopes/{id}/entries", envelopeId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content(expenseBody(amount)))
                .andExpect(status().isCreated()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsByteArray()).get("id").asString();
    }

    private String token(String email) throws Exception {
        String credentials = objectMapper.writeValueAsString(Map.of("email", email, "password", PASSWORD));
        mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content(credentials))
                .andExpect(status().isAccepted());
        MvcResult login = mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(credentials))
                .andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(login.getResponse().getContentAsByteArray()).get("accessToken").asString();
    }

    private Map<String, String> money(String amount) {
        return Map.of("amount", amount, "currency", "BRL");
    }
}
