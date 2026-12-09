package br.com.controlegastos.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.identity.infrastructure.AuthAttemptRepository;
import br.com.controlegastos.support.FixedClockTestConfiguration;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Import(FixedClockTestConfiguration.class)
class TimelineApiIntegrationTest {

    private static final String PASSWORD = "frase segura de teste";
    private static final String FROM = "2026-12-01";
    private static final String TO = "2026-12-31";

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
    void mixesExpensesAndExtraIncomesInFeedOrderAndSkipsDeleted() throws Exception {
        String email = "tl-mix@example.com";
        String token = tokenFor(email);
        UUID owner = userId(email);
        String envelope = createEnvelope(token, "Casa");
        insertExpense(envelope, owner, owner, "86.40", "2026-12-09", "2026-12-09T10:00:00Z", "Mercado", false);
        insertExpense(envelope, owner, owner, "34.50", "2026-12-08", "2026-12-08T12:00:00Z", "Uber", false);
        insertExpense(envelope, owner, owner, "9.00", "2026-12-08", "2026-12-08T13:00:00Z", "Apagado", true);
        insertIncome(owner, "1200.00", "2026-12-08", "2026-12-08T09:00:00Z", "13º salário", false);
        insertIncome(owner, "50.00", "2026-12-08", "2026-12-08T09:30:00Z", "Renda apagada", true);
        insertExpense(envelope, owner, owner, "1.00", "2027-01-02", "2027-01-02T10:00:00Z", "Fora do período", false);

        JsonNode page = timeline(token, Map.of());

        assertThat(descriptions(page)).containsExactly("Mercado", "Uber", "13º salário");
        JsonNode first = page.get("items").get(0);
        assertThat(first.get("type").asString()).isEqualTo("EXPENSE");
        assertThat(first.get("amount").get("amount").asString()).isEqualTo("86.40");
        assertThat(first.get("envelopeId").asString()).isEqualTo(envelope);
        assertThat(first.get("authorId").asString()).isEqualTo(owner.toString());
        assertThat(page.get("items").get(2).get("type").asString()).isEqualTo("INCOME");
        assertThat(page.get("nextCursor").isNull()).isTrue();
        assertThat(page.has("page")).isFalse();
    }

    @Test
    void filtersByTypesTextAndAuthor() throws Exception {
        String ownerEmail = "tl-filter-owner@example.com";
        String token = tokenFor(ownerEmail);
        UUID owner = userId(ownerEmail);
        String guestEmail = "tl-filter-guest@example.com";
        tokenFor(guestEmail);
        UUID guest = userId(guestEmail);
        String envelope = createEnvelope(token, "Casa");
        share(envelope, owner, guest);
        insertExpense(envelope, owner, owner, "35.90", "2026-12-05", "2026-12-05T10:00:00Z", "Farmácia São João", false);
        insertExpense(envelope, owner, guest, "20.00", "2026-12-05", "2026-12-05T11:00:00Z", "Pão 100%", false);
        insertIncome(owner, "300.00", "2026-12-05", "2026-12-05T12:00:00Z", "Freela", false);

        assertThat(descriptions(timeline(token, Map.of("types", "INCOME")))).containsExactly("Freela");
        assertThat(descriptions(timeline(token, Map.of("types", "EXPENSE")))).containsExactly("Pão 100%", "Farmácia São João");
        assertThat(descriptions(timeline(token, Map.of("q", " FARMÁCIA ")))).containsExactly("Farmácia São João");
        assertThat(descriptions(timeline(token, Map.of("q", "100%")))).containsExactly("Pão 100%");
        assertThat(descriptions(timeline(token, Map.of("q", "free")))).containsExactly("Freela");
        assertThat(descriptions(timeline(token, Map.of("author", "OTHERS")))).containsExactly("Pão 100%");
        assertThat(descriptions(timeline(token, Map.of("author", "ME")))).containsExactly("Freela", "Farmácia São João");
    }

    @Test
    void cursorBreaksTiesByUnsignedIdAndWalksWithoutDuplicates() throws Exception {
        String email = "tl-tie@example.com";
        String token = tokenFor(email);
        UUID owner = userId(email);
        String envelope = createEnvelope(token, "Casa");
        String same = "2026-12-09T10:00:00.123456Z";
        insertExpenseWithId("ff000000-0000-0000-0000-000000000001", envelope, owner, "a", same);
        insertExpenseWithId("7f000000-0000-0000-0000-000000000001", envelope, owner, "b", same);
        insertExpenseWithId("00000000-0000-0000-0000-000000000001", envelope, owner, "c", same);
        insertExpense(envelope, owner, owner, "1.00", "2026-12-09", "2026-12-09T09:00:00Z", "d", false);
        insertIncome(owner, "5.00", "2026-12-01", "2026-12-01T09:00:00Z", "e", false);

        List<String> seen = new ArrayList<>();
        String cursor = null;
        do {
            Map<String, String> params = new HashMap<>(Map.of("size", "2"));
            if (cursor != null) params.put("cursor", cursor);
            JsonNode page = timeline(token, params);
            seen.addAll(descriptions(page));
            cursor = page.get("nextCursor").isNull() ? null : page.get("nextCursor").asString();
        } while (cursor != null);

        assertThat(seen).containsExactly("a", "b", "c", "d", "e");
    }

    @Test
    void participantSeesSharedExpensesButNotOwnerIncomeAndStrangerSeesNothing() throws Exception {
        String ownerEmail = "tl-auth-owner@example.com";
        String ownerToken = tokenFor(ownerEmail);
        UUID owner = userId(ownerEmail);
        String guestEmail = "tl-auth-guest@example.com";
        String guestToken = tokenFor(guestEmail);
        UUID guest = userId(guestEmail);
        String strangerToken = tokenFor("tl-auth-stranger@example.com");
        String envelope = createEnvelope(ownerToken, "Casa");
        share(envelope, owner, guest);
        insertExpense(envelope, owner, owner, "10.00", "2026-12-05", "2026-12-05T10:00:00Z", "Luz", false);
        insertIncome(owner, "1200.00", "2026-12-05", "2026-12-05T11:00:00Z", "13º salário", false);

        assertThat(descriptions(timeline(guestToken, Map.of()))).containsExactly("Luz");
        JsonNode stranger = timeline(strangerToken, Map.of());
        assertThat(stranger.get("items")).isEmpty();
        assertThat(stranger.get("nextCursor").isNull()).isTrue();
        mockMvc.perform(get("/api/v1/timeline").param("from", FROM).param("to", TO)).andExpect(status().isUnauthorized());
    }

    @Test
    void invalidParametersAreRejected() throws Exception {
        String token = tokenFor("tl-400@example.com");
        for (Map<String, String> bad : List.of(
                Map.of("from", TO, "to", FROM),
                Map.of("from", "01/12/2026"),
                Map.of("cursor", "abc"),
                Map.of("size", "0"),
                Map.of("size", "101"),
                Map.of("types", "FOO"),
                Map.of("author", "TODOS"),
                Map.of("q", "a".repeat(141)))) {
            mockMvc.perform(request(token, bad)).andExpect(status().isBadRequest());
        }
        mockMvc.perform(request(token, Map.of("page", "3"))).andExpect(status().isOk());
    }

    private JsonNode timeline(String token, Map<String, String> params) throws Exception {
        MvcResult result = mockMvc.perform(request(token, params)).andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsByteArray());
    }

    private MockHttpServletRequestBuilder request(String token, Map<String, String> params) {
        Map<String, String> all = new HashMap<>(Map.of("from", FROM, "to", TO));
        all.putAll(params);
        MockHttpServletRequestBuilder request = get("/api/v1/timeline").header("Authorization", "Bearer " + token);
        all.forEach(request::param);
        return request;
    }

    private List<String> descriptions(JsonNode page) {
        List<String> values = new ArrayList<>();
        page.get("items").forEach(item -> values.add(item.get("description").asString()));
        return values;
    }

    private void insertExpense(String envelope, UUID owner, UUID author, String amount, String date, String createdAt,
                               String description, boolean deleted) {
        insertExpenseRow(UUID.randomUUID(), envelope, owner, author, amount, date, createdAt, description, deleted);
    }

    private void insertExpenseWithId(String id, String envelope, UUID owner, String description, String createdAt) {
        insertExpenseRow(UUID.fromString(id), envelope, owner, owner, "1.00", "2026-12-09", createdAt, description, false);
    }

    private void insertExpenseRow(UUID id, String envelope, UUID owner, UUID author, String amount, String date,
                                  String createdAt, String description, boolean deleted) {
        jdbc.update("INSERT INTO ledger_entry(id, envelope_id, owner_id, author_id, amount, kind, occurred_at, description, created_at, deleted_at)"
                        + " VALUES (?, ?, ?, ?, ?::numeric, 'EXPENSE', ?::date, ?, ?, ?)",
                id, UUID.fromString(envelope), owner, author, amount, date, description,
                Timestamp.from(Instant.parse(createdAt)), deleted ? Timestamp.from(Instant.parse(createdAt)) : null);
    }

    private void insertIncome(UUID owner, String amount, String date, String createdAt, String description, boolean deleted) {
        jdbc.update("INSERT INTO income_entry(id, owner_id, amount, description, occurred_on, competence, created_at, deleted_at)"
                        + " VALUES (?, ?, ?::numeric, ?, ?::date, date_trunc('month', ?::date), ?, ?)",
                UUID.randomUUID(), owner, amount, description, date, date,
                Timestamp.from(Instant.parse(createdAt)), deleted ? Timestamp.from(Instant.parse(createdAt)) : null);
    }

    private void share(String envelopeId, UUID ownerId, UUID participantId) {
        jdbc.update(
                "INSERT INTO envelope_participant(envelope_id, user_id, added_at, added_by) VALUES (?, ?, ?, ?)",
                UUID.fromString(envelopeId), participantId, Timestamp.from(Instant.now()), ownerId);
    }

    private String createEnvelope(String token, String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/envelopes")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", name, "purpose", "LIMIT",
                                "baseAmount", Map.of("amount", "500.00", "currency", "BRL")))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsByteArray()).get("id").asString();
    }

    private String tokenFor(String email) throws Exception {
        String credentials = objectMapper.writeValueAsString(new Credentials(email, PASSWORD));
        mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content(credentials))
                .andExpect(status().isAccepted());
        MvcResult login = mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(credentials))
                .andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(login.getResponse().getContentAsByteArray()).get("accessToken").asString();
    }

    private UUID userId(String email) {
        return jdbc.queryForObject("SELECT id FROM user_account WHERE email_normalized = ?", UUID.class, email);
    }

    private record Credentials(String email, String password) {}
}
