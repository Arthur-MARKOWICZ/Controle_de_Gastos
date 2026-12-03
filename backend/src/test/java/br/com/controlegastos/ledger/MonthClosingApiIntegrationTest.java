package br.com.controlegastos.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.identity.infrastructure.AuthAttemptRepository;
import br.com.controlegastos.support.FixedClockTestConfiguration;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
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
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Import(FixedClockTestConfiguration.class)
class MonthClosingApiIntegrationTest {

    private static final String PASSWORD = "frase segura de teste";
    private static final String CLOSED = "2026-08";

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
    @DisplayName("2.7 GET fechamento com Cache-Control no-store e Money string")
    void getClosingReturnsStringsAndNoStore() throws Exception {
        String token = tokenFor("closing-get@example.com");
        UUID owner = userId("closing-get@example.com");
        insertIncome(owner, CLOSED, "5000.00");
        UUID lazer = insertEnvelope(owner, "Lazer", "LIMIT", "300.00");
        UUID meta = insertEnvelope(owner, "Investimentos", "GOAL", "200.00");
        insertEntry(lazer, owner, "EXPENSE", "200.00", LocalDate.of(2026, 8, 10));
        insertEntry(meta, owner, "CONTRIBUTION", "50.00", LocalDate.of(2026, 8, 12));

        mockMvc.perform(get("/api/v1/month-closing")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.month").value(CLOSED))
                .andExpect(jsonPath("$.pending").value(true))
                .andExpect(jsonPath("$.summary.income").value("5000.00"))
                .andExpect(jsonPath("$.summary.expenses").value("200.00"))
                .andExpect(jsonPath("$.signals[?(@.kind=='UNALLOCATED_INCOME')].amount").value("4500.00"))
                .andExpect(jsonPath("$.signals[?(@.kind=='LIMIT_UNUSED' && @.name=='Lazer')].amount").value("100.00"))
                .andExpect(jsonPath("$.signals[?(@.kind=='GOAL_UNDERFUNDED' && @.name=='Investimentos')].amount").value("150.00"));
    }

    @Test
    @DisplayName("2.7 default month é o anterior; mês malformado 400")
    void defaultMonthAndInvalidMonth() throws Exception {
        String token = tokenFor("closing-default@example.com");
        UUID owner = userId("closing-default@example.com");
        insertEnvelope(owner, "Mercado", "LIMIT", "100.00");

        mockMvc.perform(get("/api/v1/month-closing").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.month").value(CLOSED));

        mockMvc.perform(get("/api/v1/month-closing?month=2026-13").header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    @DisplayName("2.3/2.7 ack idempotente sem CONTRIBUTION")
    void ackWithoutMutation() throws Exception {
        String token = tokenFor("closing-ack@example.com");
        UUID owner = userId("closing-ack@example.com");
        UUID envelope = insertEnvelope(owner, "Lazer", "LIMIT", "300.00");
        long contributionsBefore = countContributions(envelope);

        mockMvc.perform(post("/api/v1/month-closing/{month}/ack", CLOSED)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent())
                .andExpect(header().string("Cache-Control", "no-store"));

        mockMvc.perform(get("/api/v1/month-closing?month=" + CLOSED)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pending").value(false));

        mockMvc.perform(post("/api/v1/month-closing/{month}/ack", CLOSED)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        assertThat(countContributions(envelope)).isEqualTo(contributionsBefore);
        assertThat(jdbc.queryForObject("SELECT base_amount FROM envelope WHERE id = ?", BigDecimal.class, envelope))
                .isEqualByComparingTo("300.00");
    }

    @Test
    @DisplayName("2.4 aporte em GOAL no mês novo; LIMIT 400; ack implícito")
    void contributionActionAndLimitRejected() throws Exception {
        String token = tokenFor("closing-aporte@example.com");
        UUID owner = userId("closing-aporte@example.com");
        UUID meta = insertEnvelope(owner, "Investimentos", "GOAL", "200.00");
        UUID lazer = insertEnvelope(owner, "Lazer", "LIMIT", "300.00");

        mockMvc.perform(post("/api/v1/month-closing/{month}/actions", CLOSED)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contributions", List.of(Map.of(
                                        "envelopeId", lazer.toString(),
                                        "amount", "50.00"))))))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        assertThat(countContributions(lazer)).isZero();

        mockMvc.perform(post("/api/v1/month-closing/{month}/actions", CLOSED)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contributions", List.of(Map.of(
                                        "envelopeId", meta.toString(),
                                        "amount", "100.00"))))))
                .andExpect(status().isNoContent())
                .andExpect(header().string("Cache-Control", "no-store"));

        assertThat(jdbc.queryForObject("""
                SELECT amount FROM ledger_entry
                WHERE envelope_id = ? AND kind = 'CONTRIBUTION' AND occurred_at = ?
                """, BigDecimal.class, meta, LocalDate.of(2026, 9, 15)))
                .isEqualByComparingTo("100.00");
        mockMvc.perform(get("/api/v1/month-closing?month=" + CLOSED)
                        .header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.pending").value(false));
    }

    @Test
    @DisplayName("2.5 ajuste de base e rejeição quando soma excede renda")
    void baseAdjustmentWithinAndAboveIncome() throws Exception {
        String token = tokenFor("closing-base@example.com");
        UUID owner = userId("closing-base@example.com");
        insertIncome(owner, "2026-09", "5000.00");
        UUID meta = insertEnvelope(owner, "Investimentos", "GOAL", "200.00");
        insertEnvelope(owner, "Mercado", "LIMIT", "4700.00");

        mockMvc.perform(post("/api/v1/month-closing/{month}/actions", CLOSED)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "baseAdjustments", List.of(Map.of(
                                        "envelopeId", meta.toString(),
                                        "newBaseAmount", "300.00",
                                        "version", 0))))))
                .andExpect(status().isNoContent());

        assertThat(jdbc.queryForObject("SELECT base_amount FROM envelope WHERE id = ?", BigDecimal.class, meta))
                .isEqualByComparingTo("300.00");

        jdbc.update("DELETE FROM month_closing_ack WHERE owner_id = ?", owner);
        mockMvc.perform(post("/api/v1/month-closing/{month}/actions", CLOSED)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "baseAdjustments", List.of(Map.of(
                                        "envelopeId", meta.toString(),
                                        "newBaseAmount", "500.00",
                                        "version", 1))))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("allocation.exceeds_income"));

        assertThat(jdbc.queryForObject("SELECT base_amount FROM envelope WHERE id = ?", BigDecimal.class, meta))
                .isEqualByComparingTo("300.00");
    }

    @Test
    @DisplayName("2.6 participante GET vazio; mutações 403")
    void participantEmptyGetAndForbiddenMutations() throws Exception {
        String ownerToken = tokenFor("closing-owner@example.com");
        UUID owner = userId("closing-owner@example.com");
        String participantToken = tokenFor("closing-part@example.com");
        UUID participant = userId("closing-part@example.com");
        insertIncome(owner, CLOSED, "5000.00");
        UUID shared = insertEnvelope(owner, "Mercado", "LIMIT", "200.00");
        jdbc.update("INSERT INTO envelope_participant(envelope_id, user_id, added_at, added_by) VALUES (?, ?, ?, ?)",
                shared, participant, Timestamp.from(Instant.now()), owner);

        mockMvc.perform(get("/api/v1/month-closing").header("Authorization", "Bearer " + participantToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pending").value(false))
                .andExpect(jsonPath("$.signals").isEmpty())
                .andExpect(jsonPath("$.overruns").isEmpty())
                .andExpect(jsonPath("$.summary.income").value("0.00"));

        mockMvc.perform(post("/api/v1/month-closing/{month}/ack", CLOSED)
                        .header("Authorization", "Bearer " + participantToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/month-closing").header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pending").value(true))
                .andExpect(jsonPath("$.signals[?(@.kind=='UNALLOCATED_INCOME')].amount").value("4800.00"));
    }

    @Test
    @DisplayName("2.2 overrun LIMIT negativo; GOAL ausente")
    void overrunListExcludesGoal() throws Exception {
        String token = tokenFor("closing-overrun@example.com");
        UUID owner = userId("closing-overrun@example.com");
        UUID combustivel = insertEnvelope(owner, "Combustível", "LIMIT", "100.00");
        UUID meta = insertEnvelope(owner, "Investimentos", "GOAL", "50.00");
        insertEntry(combustivel, owner, "EXPENSE", "135.10", LocalDate.of(2026, 8, 20));
        insertEntry(meta, owner, "EXPENSE", "80.00", LocalDate.of(2026, 8, 21));

        mockMvc.perform(get("/api/v1/month-closing?month=" + CLOSED)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.overruns[0].name").value("Combustível"))
                .andExpect(jsonPath("$.overruns[0].amount").value("-35.10"))
                .andExpect(jsonPath("$.overruns[?(@.name=='Investimentos')]").isEmpty());
    }

    @Test
    void requiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/month-closing"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    private UUID insertEnvelope(UUID owner, String name, String purpose, String amount) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO envelope(id, owner_id, name, purpose, base_amount, created_at, version, wealth_allocation)
                VALUES (?, ?, ?, ?, ?, ?, 0, false)
                """,
                id, owner, name, purpose, new BigDecimal(amount),
                Timestamp.from(Instant.parse("2026-01-02T12:00:00Z")));
        return id;
    }

    private void insertEntry(UUID envelope, UUID owner, String kind, String amount, LocalDate occurredAt) {
        jdbc.update("""
                INSERT INTO ledger_entry(id, envelope_id, owner_id, author_id, amount, kind, occurred_at, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """,
                UUID.randomUUID(), envelope, owner, owner, new BigDecimal(amount), kind, occurredAt,
                Timestamp.from(Instant.now()));
    }

    private void insertIncome(UUID owner, String month, String amount) {
        jdbc.update("""
                INSERT INTO monthly_income(owner_id, effective_month, amount, updated_at, version)
                VALUES (?, ?::date, ?, ?, 0)
                """,
                owner, month + "-01", new BigDecimal(amount), Timestamp.from(Instant.now()));
    }

    private long countContributions(UUID envelope) {
        Long count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM ledger_entry WHERE envelope_id = ? AND kind = 'CONTRIBUTION' AND deleted_at IS NULL",
                Long.class, envelope);
        return count == null ? 0L : count;
    }

    private UUID userId(String email) {
        return jdbc.queryForObject("SELECT id FROM user_account WHERE email_normalized = ?", UUID.class, email);
    }

    private String tokenFor(String email) throws Exception {
        String credentials = objectMapper.writeValueAsString(new Credentials(email, PASSWORD));
        mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content(credentials))
                .andExpect(status().isAccepted());
        MvcResult login = mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(credentials))
                .andExpect(status().isOk()).andReturn();
        JsonNode response = objectMapper.readTree(login.getResponse().getContentAsByteArray());
        return response.get("accessToken").asString();
    }

    private record Credentials(String email, String password) {
    }
}
