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

    @Test
    void envelopeChangeFollowedByAnotherEditOnlyFlagsTheEditThatMovedTheExpense() throws Exception {
        String email = "tl-move@example.com";
        String token = tokenFor(email);
        UUID owner = userId(email);
        String casa = createEnvelope(token, "Casa");
        String lazer = createEnvelope(token, "Lazer");
        // Nasceu em Casa, foi para Lazer (10,00) e depois só mudou de valor em Lazer (12,00 atual).
        UUID gasto = insertExpenseRow(lazer, owner, "12.00", "2026-11-20", "Pizza", false);
        insertRevision(gasto, owner, "EDIT", casa, "10.00", "Pizza", "2026-12-09T10:00:00Z");
        insertRevision(gasto, owner, "EDIT", lazer, "10.00", "Pizza", "2026-12-09T11:00:00Z");

        List<String> summaries = new ArrayList<>();
        timeline(token, Map.of("from", "2026-12-09", "to", "2026-12-09")).get("items")
                .forEach(i -> summaries.add(i.get("summary").asString()));
        assertThat(summaries).containsExactly("Valor: R$ 10,00 → R$ 12,00", "Verba alterada");
    }

    @Test
    void editedAndDeletedEventsDeriveAfterStateFromNextRevisionOrCurrentEntry() throws Exception {
        String email = "tl-rev@example.com";
        String token = tokenFor(email);
        UUID owner = userId(email);
        String casa = createEnvelope(token, "Casa");
        String lazer = createEnvelope(token, "Lazer");
        // Mercado: 86,40 -> 90,00 (renomeado) -> 95,00 (estado atual).
        UUID mercado = insertExpenseRow(casa, owner, "95.00", "2026-11-20", "Supermercado", false);
        insertRevision(mercado, owner, "EDIT", casa, "86.40", "Mercado", "2026-12-09T21:15:00Z");
        insertRevision(mercado, owner, "EDIT", casa, "90.00", "Supermercado", "2026-12-09T22:00:00Z");
        // Cinema: editado e depois excluído (23:30 local do dia 09).
        UUID cinema = insertExpenseRow(casa, owner, "52.00", "2026-11-21", "Cinema", true);
        insertRevision(cinema, owner, "EDIT", casa, "50.00", "Cinema", "2026-12-09T23:00:00Z");
        insertRevision(cinema, owner, "DELETE", casa, "52.00", "Cinema", "2026-12-10T02:30:00Z");
        // Uber: só mudou de verba.
        UUID uber = insertExpenseRow(lazer, owner, "34.50", "2026-11-22", "Uber", false);
        insertRevision(uber, owner, "EDIT", casa, "34.50", "Uber", "2026-12-09T20:00:00Z");

        JsonNode day9 = timeline(token, Map.of("from", "2026-12-09", "to", "2026-12-09"));
        List<String> lines = new ArrayList<>();
        day9.get("items").forEach(i -> lines.add(i.get("type").asString() + "|" + i.get("description").asString() + "|"
                + i.get("amount").get("amount").asString() + "|" + (i.get("summary").isNull() ? "-" : i.get("summary").asString())));
        assertThat(lines).containsExactly(
                "EXPENSE_DELETED|Cinema|52.00|-",
                "EXPENSE_EDITED|Cinema|52.00|Valor: R$ 50,00 → R$ 52,00",
                "EXPENSE_EDITED|Supermercado|95.00|Valor: R$ 90,00 → R$ 95,00",
                "EXPENSE_EDITED|Supermercado|90.00|Valor: R$ 86,40 → R$ 90,00; Descrição: Mercado → Supermercado",
                "EXPENSE_EDITED|Uber|34.50|Verba alterada");
        assertThat(day9.get("items").get(0).get("entryId").asString()).isEqualTo(cinema.toString());
        assertThat(day9.get("items").get(0).get("occurredAt").asString()).isEqualTo("2026-12-09");
        assertThat(descriptions(timeline(token, Map.of("from", "2026-12-10", "to", "2026-12-10")))).isEmpty();
        // Gasto excluído não volta como EXPENSE; os ativos continuam.
        assertThat(descriptions(timeline(token, Map.of("types", "EXPENSE", "from", "2026-11-01")))).containsExactly("Uber", "Supermercado");
        assertThat(descriptions(timeline(token, Map.of("types", "EXPENSE_DELETED", "q", "CINE")))).containsExactly("Cinema");
        assertThat(descriptions(timeline(token, Map.of("types", "EXPENSE_EDITED", "q", "uber")))).containsExactly("Uber");
    }

    @Test
    void revisionCursorBreaksInstantTiesAndMixesWithExpensesByDay() throws Exception {
        String email = "tl-rev-cursor@example.com";
        String token = tokenFor(email);
        UUID owner = userId(email);
        String casa = createEnvelope(token, "Casa");
        UUID entry = insertExpenseRow(casa, owner, "10.00", "2026-12-09", "Gasto", true);
        String same = "2026-12-09T15:00:00.123456Z";
        insertRevisionWithId("ff000000-0000-0000-0000-000000000001", entry, owner, "EDIT", casa, "1.00", "a", same);
        insertRevisionWithId("7f000000-0000-0000-0000-000000000001", entry, owner, "EDIT", casa, "2.00", "b", same);
        insertRevisionWithId("00000000-0000-0000-0000-000000000001", entry, owner, "EDIT", casa, "3.00", "c", same);
        insertExpense(casa, owner, owner, "1.00", "2026-12-09", "2026-12-01T09:00:00Z", "criado antes", false);
        insertExpense(casa, owner, owner, "1.00", "2026-12-08", "2026-12-08T09:00:00Z", "ontem", false);

        List<String> seen = new ArrayList<>();
        String cursor = null;
        do {
            Map<String, String> params = new HashMap<>(Map.of("size", "2"));
            if (cursor != null) params.put("cursor", cursor);
            JsonNode page = timeline(token, params);
            page.get("items").forEach(i -> seen.add(i.get("type").asString() + ":" + i.get("description").asString()));
            cursor = page.get("nextCursor").isNull() ? null : page.get("nextCursor").asString();
        } while (cursor != null);

        // Mesmo instante: desempate por id sem sinal (ff, 7f, 00); o "depois" de cada um vem da revisão seguinte.
        // Os três vêm antes do gasto do dia 09 criado em 12-01.
        assertThat(seen).containsExactly("EXPENSE_EDITED:Gasto", "EXPENSE_EDITED:a", "EXPENSE_EDITED:b",
                "EXPENSE:criado antes", "EXPENSE:ontem");
    }

    @Test
    void recurringConfirmationAndMonthClosingEvents() throws Exception {
        String email = "tl-sys@example.com";
        String token = tokenFor(email);
        UUID owner = userId(email);
        String casa = createEnvelope(token, "Casa");
        UUID generated = insertExpenseRow(casa, owner, "125.00", "2026-12-05", "Internet", false);
        UUID internet = insertRecurring(casa, "Internet");
        UUID occurrence = insertOccurrence(internet, casa, "2026-12-01", "119.90", "CONFIRMED", generated, "2026-12-09T14:00:00Z");
        UUID semDescricao = insertRecurring(casa, null);
        UUID generated2 = insertExpenseRow(casa, owner, "10.00", "2026-12-05", null, false);
        insertOccurrence(semDescricao, casa, "2026-12-01", "10.00", "CONFIRMED", generated2, "2026-12-09T13:00:00Z");
        insertOccurrence(insertRecurring(casa, "Pendente"), casa, "2026-12-01", "9.00", "PENDING", null, null);
        insertOccurrence(insertRecurring(casa, "Descartada"), casa, "2026-12-01", "9.00", "DISCARDED", null, "2026-12-09T12:00:00Z");
        jdbc.update("INSERT INTO month_closing_ack(owner_id, month, seen_at) VALUES (?, '2026-11', ?)", owner,
                Timestamp.from(Instant.parse("2026-12-09T11:00:00Z")));
        jdbc.update("INSERT INTO month_closing_ack(owner_id, month, seen_at) VALUES (?, '2026-10', ?)", owner,
                Timestamp.from(Instant.parse("2026-11-03T11:00:00Z")));

        JsonNode recurring = timeline(token, Map.of("types", "RECURRING_CONFIRMED"));
        assertThat(descriptions(recurring)).containsExactly("Internet", "Casa");
        JsonNode first = recurring.get("items").get(0);
        assertThat(first.get("id").asString()).isEqualTo(occurrence.toString());
        assertThat(first.get("entryId").asString()).isEqualTo(generated.toString());
        assertThat(first.get("amount").get("amount").asString()).isEqualTo("125.00");
        assertThat(descriptions(timeline(token, Map.of("types", "RECURRING_CONFIRMED", "q", "inter")))).containsExactly("Internet");

        JsonNode closing = timeline(token, Map.of("types", "MONTH_CLOSING"));
        assertThat(descriptions(closing)).containsExactly("2026-11");
        assertThat(closing.get("items").get(0).has("amount")).isFalse();
        assertThat(closing.get("items").get(0).get("summary").isNull()).isTrue();
        String id = closing.get("items").get(0).get("id").asString();
        assertThat(timeline(token, Map.of("types", "MONTH_CLOSING")).get("items").get(0).get("id").asString()).isEqualTo(id);
        assertThat(descriptions(timeline(token, Map.of("types", "MONTH_CLOSING", "from", "2026-11-01", "to", "2026-11-30")))).containsExactly("2026-10");
        assertThat(descriptions(timeline(token, Map.of("types", "MONTH_CLOSING", "q", "2026-10")))).isEmpty();
        assertThat(descriptions(timeline(token, Map.of("types", "MONTH_CLOSING", "author", "OTHERS")))).isEmpty();
        // Sem filtro: gasto do dia 05, e eventos de 09 (recorrências + fechamento) à frente dele.
        assertThat(timeline(token, Map.of()).get("items")).hasSize(5);
    }

    @Test
    void systemEventsAreOwnerOnly() throws Exception {
        String ownerEmail = "tl-sysauth-owner@example.com";
        String ownerToken = tokenFor(ownerEmail);
        UUID owner = userId(ownerEmail);
        String guestEmail = "tl-sysauth-guest@example.com";
        String guestToken = tokenFor(guestEmail);
        UUID guest = userId(guestEmail);
        String strangerToken = tokenFor("tl-sysauth-stranger@example.com");
        String casa = createEnvelope(ownerToken, "Casa");
        share(casa, owner, guest);
        UUID entry = insertExpenseRow(casa, owner, "20.00", "2026-12-09", "Luz", false);
        insertRevision(entry, owner, "EDIT", casa, "10.00", "Luz", "2026-12-09T15:00:00Z");
        insertOccurrence(insertRecurring(casa, "Internet"), casa, "2026-12-01", "20.00", "CONFIRMED", entry, "2026-12-09T14:00:00Z");
        jdbc.update("INSERT INTO month_closing_ack(owner_id, month, seen_at) VALUES (?, '2026-11', ?)", owner,
                Timestamp.from(Instant.parse("2026-12-09T11:00:00Z")));

        assertThat(timeline(ownerToken, Map.of()).get("items")).hasSize(4);
        JsonNode guestPage = timeline(guestToken, Map.of());
        assertThat(guestPage.get("items")).hasSize(1);
        assertThat(guestPage.get("items").get(0).get("type").asString()).isEqualTo("EXPENSE");
        assertThat(timeline(strangerToken, Map.of()).get("items")).isEmpty();
        mockMvc.perform(request(ownerToken, Map.of("types", "EXPENSE_EDITED,FOO"))).andExpect(status().isBadRequest());
    }

    @Test
    void totalsCoverTheWholePeriodFollowFiltersAndOnlyComeWithoutCursor() throws Exception {
        String ownerEmail = "tl-totals-owner@example.com";
        String token = tokenFor(ownerEmail);
        UUID owner = userId(ownerEmail);
        String guestEmail = "tl-totals-guest@example.com";
        String guestToken = tokenFor(guestEmail);
        UUID guest = userId(guestEmail);
        String casa = createEnvelope(token, "Casa");
        share(casa, owner, guest);
        insertExpense(casa, owner, owner, "86.40", "2026-12-09", "2026-12-09T10:00:00Z", "Mercado", false);
        insertExpense(casa, owner, owner, "34.50", "2026-12-08", "2026-12-08T12:00:00Z", "Uber", false);
        insertExpense(casa, owner, guest, "20.00", "2026-12-07", "2026-12-07T12:00:00Z", "Pão", false);
        insertExpense(casa, owner, owner, "50.00", "2026-12-08", "2026-12-08T13:00:00Z", "Apagado", true);
        insertExpense(casa, owner, owner, "9.00", "2027-01-02", "2027-01-02T10:00:00Z", "Fora", false);
        insertIncome(owner, "1200.00", "2026-12-08", "2026-12-08T09:00:00Z", "13º salário", false);
        insertIncome(owner, "100.00", "2026-12-08", "2026-12-08T09:30:00Z", "Renda apagada", true);

        JsonNode first = timeline(token, Map.of("size", "1"));
        assertThat(totals(first)).containsExactly("1200.00", "140.90", "1059.10");
        assertThat(first.get("totals").get("income").get("currency").asString()).isEqualTo("BRL");
        assertThat(totals(timeline(token, Map.of("types", "EXPENSE", "q", "uber")))).containsExactly("0.00", "34.50", "-34.50");
        assertThat(totals(timeline(token, Map.of("author", "OTHERS")))).containsExactly("0.00", "20.00", "-20.00");
        assertThat(totals(timeline(guestToken, Map.of()))).containsExactly("0.00", "140.90", "-140.90");
        assertThat(totals(timeline(token, Map.of("from", "2025-01-01", "to", "2025-01-31")))).containsExactly("0.00", "0.00", "0.00");
        JsonNode next = timeline(token, Map.of("size", "1", "cursor", first.get("nextCursor").asString()));
        assertThat(next.get("totals").isNull()).isTrue();
    }

    private List<String> totals(JsonNode page) {
        JsonNode t = page.get("totals");
        return List.of(t.get("income").get("amount").asString(), t.get("expenses").get("amount").asString(),
                t.get("balance").get("amount").asString());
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

    private UUID insertExpenseRow(String envelope, UUID owner, String amount, String date, String description, boolean deleted) {
        UUID id = UUID.randomUUID();
        insertExpenseRow(id, envelope, owner, owner, amount, date, "2026-11-01T10:00:00Z", description, deleted);
        return id;
    }

    private void insertRevision(UUID entry, UUID owner, String action, String envelope, String amount, String description, String changedAt) {
        insertRevisionWithId(UUID.randomUUID().toString(), entry, owner, action, envelope, amount, description, changedAt);
    }

    private void insertRevisionWithId(String id, UUID entry, UUID owner, String action, String envelope, String amount,
                                      String description, String changedAt) {
        jdbc.update("INSERT INTO ledger_entry_revision(id, ledger_entry_id, owner_id, actor_user_id, action, previous_envelope_id,"
                        + " previous_amount, previous_description, changed_at) VALUES (?, ?, ?, ?, ?, ?, ?::numeric, ?, ?)",
                UUID.fromString(id), entry, owner, owner, action, UUID.fromString(envelope), amount, description,
                Timestamp.from(Instant.parse(changedAt)));
    }

    private UUID insertRecurring(String envelope, String description) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO recurring_entry(id, envelope_id, kind, amount, day_of_month, description, active, first_competence, created_at)"
                        + " VALUES (?, ?, 'EXPENSE', 10, 5, ?, true, '2026-01-01', now())", id, UUID.fromString(envelope), description);
        return id;
    }

    private UUID insertOccurrence(UUID recurring, String envelope, String competence, String suggested, String status,
                                  UUID entry, String resolvedAt) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO recurring_occurrence(id, recurring_entry_id, envelope_id, competence, due_date, suggested_amount,"
                        + " status, ledger_entry_id, resolved_at, created_at) VALUES (?, ?, ?, ?::date, ?::date, ?::numeric, ?, ?, ?, now())",
                id, recurring, UUID.fromString(envelope), competence, competence, suggested, status, entry,
                resolvedAt == null ? null : Timestamp.from(Instant.parse(resolvedAt)));
        return id;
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
