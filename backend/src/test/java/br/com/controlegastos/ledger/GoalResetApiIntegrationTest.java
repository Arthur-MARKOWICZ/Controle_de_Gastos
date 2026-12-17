package br.com.controlegastos.ledger;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.identity.infrastructure.AuthAttemptRepository;
import br.com.controlegastos.support.FixedClockTestConfiguration;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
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
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.ObjectMapper;

/** O relógio fixo dos testes marca 2026-09-15; metas são criadas em 2026-08 para haver acúmulo pendente. */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Import(FixedClockTestConfiguration.class)
class GoalResetApiIntegrationTest {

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
    @DisplayName("reiniciar descarta o pendente, mantém lançamentos e retoma o acúmulo no mês seguinte")
    void resetDropsPendingAndKeepsEntries() throws Exception {
        String token = tokenFor("reset-meta@example.com");
        String id = createGoal(token, "GOAL", "100.00", true);
        register(token, id, "CONTRIBUTION", "20.00", "2026-08-10");

        summary(token, "2026-09")
                .andExpect(jsonPath("$.envelopes[0].goalProgress.plannedAmount.amount").value("200.00"))
                .andExpect(jsonPath("$.envelopes[0].goalProgress.remainingAmount.amount").value("180.00"));

        reset(token, id).andExpect(status().isNoContent());

        summary(token, "2026-09")
                .andExpect(jsonPath("$.envelopes[0].goalProgress.plannedAmount.amount").value("100.00"))
                .andExpect(jsonPath("$.envelopes[0].goalProgress.contributedAmount.amount").value("0.00"))
                .andExpect(jsonPath("$.envelopes[0].goalProgress.remainingAmount.amount").value("100.00"))
                .andExpect(jsonPath("$.envelopes[0].goalProgress.percent").value(0));
        summary(token, "2026-10")
                .andExpect(jsonPath("$.envelopes[0].goalProgress.plannedAmount.amount").value("200.00"))
                .andExpect(jsonPath("$.envelopes[0].goalProgress.contributedAmount.amount").value("0.00"));
        summary(token, "2026-08")
                .andExpect(jsonPath("$.envelopes[0].goalProgress.plannedAmount.amount").value("100.00"))
                .andExpect(jsonPath("$.envelopes[0].goalProgress.contributedAmount.amount").value("20.00"));
        mockMvc.perform(get("/api/v1/envelopes/{id}/entries", id).header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.items.length()").value(1));
    }

    @Test
    @DisplayName("aporte feito no mês do reinício continua contando")
    void contributionInResetMonthStillCounts() throws Exception {
        String token = tokenFor("reset-aporte-mes@example.com");
        String id = createGoal(token, "GOAL", "100.00", true);
        register(token, id, "CONTRIBUTION", "30.00", "2026-09-10");

        reset(token, id).andExpect(status().isNoContent());

        summary(token, "2026-09")
                .andExpect(jsonPath("$.envelopes[0].goalProgress.plannedAmount.amount").value("100.00"))
                .andExpect(jsonPath("$.envelopes[0].goalProgress.contributedAmount.amount").value("30.00"))
                .andExpect(jsonPath("$.envelopes[0].goalProgress.remainingAmount.amount").value("70.00"));
    }

    @Test
    @DisplayName("reiniciar no mês de criação não altera planejado nem aportado")
    void resetInCreationMonthChangesNothing() throws Exception {
        String token = tokenFor("reset-mes-criacao@example.com");
        String id = createGoal(token, "GOAL", "100.00", false);

        reset(token, id).andExpect(status().isNoContent());

        summary(token, "2026-09")
                .andExpect(jsonPath("$.envelopes[?(@.id=='" + id + "')].goalProgress.plannedAmount.amount").value("100.00"))
                .andExpect(jsonPath("$.envelopes[?(@.id=='" + id + "')].goalProgress.contributedAmount.amount").value("0.00"));
    }

    @Test
    @DisplayName("sem pendente, saldo negativo ou repetição no mesmo mês respondem 409 sem efeito")
    void rejectsWhenNothingPending() throws Exception {
        String token = tokenFor("reset-409@example.com");

        String full = createGoal(token, "GOAL", "100.00", false);
        register(token, full, "CONTRIBUTION", "100.00", "2026-09-10");
        reset(token, full).andExpect(status().isConflict());
        org.assertj.core.api.Assertions.assertThat(resetMonth(full)).isNull();

        String negative = createGoal(token, "GOAL", "100.00", true);
        register(token, negative, "EXPENSE", "400.00", "2026-09-10");
        reset(token, negative).andExpect(status().isConflict());
        org.assertj.core.api.Assertions.assertThat(resetMonth(negative)).isNull();

        String repeated = createGoal(token, "GOAL", "100.00", true);
        reset(token, repeated).andExpect(status().isNoContent());
        reset(token, repeated).andExpect(status().isConflict());
    }

    @Test
    @DisplayName("participante recebe 403, terceiro 404, outra finalidade 400 e arquivada 404")
    void authorizationAndEligibility() throws Exception {
        String owner = tokenFor("reset-dono@example.com");
        String participant = tokenFor("reset-part@example.com");
        String stranger = tokenFor("reset-estranho@example.com");
        jdbc.update("UPDATE user_account SET email_verified_at = now() WHERE email_normalized = ?", "reset-part@example.com");
        String id = createGoal(owner, "GOAL", "100.00", true);
        mockMvc.perform(post("/api/v1/envelopes/{id}/participants", id)
                        .header("Authorization", "Bearer " + owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", "reset-part@example.com"))))
                .andExpect(status().isCreated());

        reset(participant, id).andExpect(status().isForbidden());
        reset(stranger, id).andExpect(status().isNotFound());
        org.assertj.core.api.Assertions.assertThat(resetMonth(id)).isNull();

        reset(owner, createGoal(owner, "LIMIT", "100.00", false)).andExpect(status().isBadRequest());
        reset(owner, createGoal(owner, "FIXED", "100.00", false)).andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/envelopes/{id}/archive", id).header("Authorization", "Bearer " + owner))
                .andExpect(status().isNoContent());
        reset(owner, id).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/envelopes/{id}/reset-goal", id)).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("saldo acumulado do histórico respeita o reinício")
    void historyHonoursReset() throws Exception {
        String token = tokenFor("reset-historico@example.com");
        String id = createGoal(token, "GOAL", "100.00", true);

        mockMvc.perform(get("/api/v1/history/summary?from=2026-09-01&to=2026-10-31")
                        .header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.accumulatedBalance.amount").value("300.00"));
        reset(token, id).andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/history/summary?from=2026-09-01&to=2026-10-31")
                        .header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.accumulatedBalance.amount").value("200.00"));
    }

    private Object resetMonth(String id) {
        return jdbc.queryForObject("SELECT goal_reset_month FROM envelope WHERE id = ?", Object.class, UUID.fromString(id));
    }

    private ResultActions reset(String token, String id) throws Exception {
        return mockMvc.perform(post("/api/v1/envelopes/{id}/reset-goal", id).header("Authorization", "Bearer " + token));
    }

    private ResultActions summary(String token, String month) throws Exception {
        return mockMvc.perform(get("/api/v1/ledger/summary?month=" + month).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    private String createGoal(String token, String purpose, String base, boolean backdate) throws Exception {
        String body = objectMapper.writeValueAsString(Map.of(
                "name", "Meta " + UUID.randomUUID(), "purpose", purpose, "baseAmount", money(base)));
        MvcResult result = mockMvc.perform(post("/api/v1/envelopes")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn();
        String id = objectMapper.readTree(result.getResponse().getContentAsByteArray()).get("id").asString();
        if (backdate) {
            jdbc.update("UPDATE envelope SET created_at = ? WHERE id = ?",
                    Timestamp.from(Instant.parse("2026-08-05T12:00:00Z")), UUID.fromString(id));
        }
        return id;
    }

    private void register(String token, String envelopeId, String kind, String amount, String occurredAt) throws Exception {
        mockMvc.perform(post("/api/v1/envelopes/{id}/entries", envelopeId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "kind", kind, "amount", money(amount), "occurredAt", occurredAt))))
                .andExpect(status().isCreated());
    }

    private String tokenFor(String email) throws Exception {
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
