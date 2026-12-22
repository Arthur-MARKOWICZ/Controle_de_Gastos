package br.com.controlegastos.ledger;

import org.junit.jupiter.api.DisplayName;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;

import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.identity.infrastructure.AuthAttemptRepository;
import br.com.controlegastos.support.FixedClockTestConfiguration;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.ObjectMapper;

/** Contrato de POST /api/v1/projections (spec ledger/balance-projection). Relógio fixo: 2026-09-15. */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Import(FixedClockTestConfiguration.class)
class BalanceProjectionApiIntegrationTest {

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

    private static final String PROJECTIONS = "/api/v1/projections";

    private record Scenario(String token, String market, String housing, String goal) {
    }

    @Test
    @DisplayName("cenário base: maior entre base e recorrência, anual em 1/12, sem GOAL nem renda extra")
    void cenarioBase() throws Exception {
        Scenario s = baseScenario("proj-base@example.com");
        createEnvelope(s.token(), Map.of("name", "Aporte", "purpose", "GOAL", "baseAmount", money("300.00")));
        mockMvc.perform(post("/api/v1/income/extra").header("Authorization", "Bearer " + s.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("amount", "900.00", "description", "Bônus", "date", "2026-09-10"))))
                .andExpect(status().isCreated());

        project(s.token(), Map.of())
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(jsonPath("$.savedAmount").value("3000.00"))
                .andExpect(jsonPath("$.baseline.monthlySurplus").value("1416.66"))
                .andExpect(jsonPath("$.baseline.balance12").value("19999.92"))
                .andExpect(jsonPath("$.baseline.balance24").value("36999.84"))
                .andExpect(jsonPath("$.scenario.balance12").value("19999.92"))
                .andExpect(jsonPath("$.baseline.goals.length()").value(1))
                .andExpect(jsonPath("$.baseline.goals[0].envelopeId").value(s.goal()))
                .andExpect(jsonPath("$.baseline.goals[0].name").value("Viagem"))
                .andExpect(jsonPath("$.baseline.goals[0].monthlyContribution").value("0.00"))
                .andExpect(jsonPath("$.baseline.goals[0].reachMonth").value(org.hamcrest.Matchers.nullValue()));
    }

    @Test
    @DisplayName("corte e aporte adicional aparecem só no cenário simulado e nada é gravado")
    void simulaCorteEAporte() throws Exception {
        Scenario s = baseScenario("proj-simula@example.com");
        recurring(s.token(), s.goal(), "CONTRIBUTION", "250.00");
        String before = snapshot();

        project(s.token(), Map.of("cuts", List.of(adjust(s.market(), "200.00")),
                        "extraContributions", List.of(adjust(s.goal(), "250.00"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.baseline.monthlySurplus").value("1416.66"))
                .andExpect(jsonPath("$.scenario.monthlySurplus").value("1616.66"))
                .andExpect(jsonPath("$.scenario.balance12").value("22399.92"))
                .andExpect(jsonPath("$.baseline.freeAfterContributions").value("1166.66"))
                .andExpect(jsonPath("$.scenario.freeAfterContributions").value("1116.66"))
                .andExpect(jsonPath("$.baseline.goals[0].reachMonth").value("2027-08"))
                .andExpect(jsonPath("$.scenario.goals[0].reachMonth").value("2027-02"))
                .andExpect(jsonPath("$.scenario.goals[0].monthlyContribution").value("500.00"))
                .andExpect(jsonPath("$.scenario.goals[0].balance12").value("9000.00"));

        assertThat(snapshot()).isEqualTo(before);
    }

    @Test
    @DisplayName("recorrência pausada não entra e sobra negativa gera saldo negativo")
    void recorrenciaPausadaESobraNegativa() throws Exception {
        String token = tokenFor("proj-negativa@example.com");
        putIncome(token, "1000.00");
        String id = createEnvelope(token, Map.of("name", "Casa", "purpose", "FIXED", "baseAmount", money("1000.00")));
        recurring(token, id, "EXPENSE", "1200.00");
        String paused = recurring(token, id, "EXPENSE", "700.00");
        mockMvc.perform(put("/api/v1/envelopes/{id}/recurring-entries/{rid}", id, paused)
                        .header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("kind", "EXPENSE", "amount", money("700.00"), "dayOfMonth", 15,
                                "active", false))))
                .andExpect(status().isOk());

        project(token, Map.of())
                .andExpect(jsonPath("$.savedAmount").value("0.00"))
                .andExpect(jsonPath("$.baseline.monthlySurplus").value("-200.00"))
                .andExpect(jsonPath("$.baseline.balance12").value("-2400.00"));
    }

    @Test
    @DisplayName("sem renda vigente responde 409 sem valores")
    void semRenda() throws Exception {
        String token = tokenFor("proj-sem-renda@example.com");
        savingsTarget(token, "Viagem", "6000.00");

        project(token, Map.of())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.savedAmount").doesNotExist())
                .andExpect(jsonPath("$.baseline").doesNotExist());
    }

    @Test
    @DisplayName("verbas de outra pessoa não entram na projeção do participante")
    void participanteNaoSomaVerbaAlheia() throws Exception {
        Scenario s = baseScenario("proj-dono@example.com");
        String participant = tokenFor("proj-participante@example.com");
        putIncome(participant, "1000.00");
        share(s.token(), s.market(), "proj-participante@example.com");
        share(s.token(), s.goal(), "proj-participante@example.com");

        project(participant, Map.of())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.savedAmount").value("0.00"))
                .andExpect(jsonPath("$.baseline.monthlySurplus").value("1000.00"))
                .andExpect(jsonPath("$.baseline.goals.length()").value(0));
    }

    @Test
    @DisplayName("ajuste inválido rejeita a requisição inteira com 400")
    void ajustesInvalidos() throws Exception {
        Scenario s = baseScenario("proj-invalido@example.com");

        for (Map<String, Object> body : List.<Map<String, Object>>of(
                Map.of("cuts", List.of(adjust(s.market(), "1500.01"))),
                Map.of("cuts", List.of(adjust(s.market(), "0.00"))),
                Map.of("cuts", List.of(adjust(s.market(), "-1.00"))),
                Map.of("cuts", List.of(adjust(s.market(), "1.001"))),
                Map.of("cuts", List.of(adjust(s.market(), "1.00"), adjust(s.market(), "1.00"))),
                Map.of("cuts", List.of(adjust(s.goal(), "1.00"))),
                Map.of("extraContributions", List.of(adjust(s.market(), "1.00"))),
                Map.of("extraContributions", List.of(adjust(s.goal(), "0.00"))),
                Map.of("extraContributions", List.of(adjust(s.goal(), "1.00"), adjust(s.goal(), "1.00"))),
                Map.of("cuts", List.of(adjust(s.market(), "100.00")),
                        "extraContributions", List.of(adjust(s.goal(), "-5.00"))))) {
            project(s.token(), body).andExpect(status().isBadRequest());
        }
        project(s.token(), Map.of("cuts", List.of(adjust(s.market(), "1500.00")))).andExpect(status().isOk());
    }

    @Test
    @DisplayName("verba só compartilhada é 403; alheia, inexistente ou arquivada é 404")
    void autorizacaoDosAjustes() throws Exception {
        Scenario s = baseScenario("proj-auth-dono@example.com");
        String participant = tokenFor("proj-auth-participante@example.com");
        String stranger = tokenFor("proj-auth-terceiro@example.com");
        putIncome(participant, "1000.00");
        putIncome(stranger, "1000.00");
        share(s.token(), s.market(), "proj-auth-participante@example.com");
        Map<String, Object> cut = Map.of("cuts", List.of(adjust(s.market(), "1.00")));

        project(participant, cut).andExpect(status().isForbidden());
        project(stranger, cut).andExpect(status().isNotFound());
        project(s.token(), Map.of("cuts", List.of(adjust(UUID.randomUUID().toString(), "1.00"))))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/envelopes/{id}/archive", s.market()).header("Authorization", "Bearer " + s.token()))
                .andExpect(status().isNoContent());
        project(s.token(), cut).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("sem sessão responde 401")
    void semSessao() throws Exception {
        mockMvc.perform(post(PROJECTIONS).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }

    /** Renda 5000; Mercado 1500; Moradia 1800 com recorrência 2000; anual 1000; meta 6000 com 3000 guardados. */
    private Scenario baseScenario(String email) throws Exception {
        String token = tokenFor(email);
        putIncome(token, "5000.00");
        String market = createEnvelope(token, Map.of("name", "Mercado", "purpose", "LIMIT", "baseAmount", money("1500.00")));
        String housing = createEnvelope(token, Map.of("name", "Moradia", "purpose", "FIXED", "baseAmount", money("1800.00")));
        recurring(token, housing, "EXPENSE", "2000.00");
        createEnvelope(token, Map.of("name", "IPVA", "purpose", "ANNUAL_EXPENSE", "annualAmount", money("1000.00"),
                "dueMonth", 1, "dueDay", 10, "fundingMode", "MONTHLY"));
        String goal = savingsTarget(token, "Viagem", "6000.00");
        contribute(token, goal, "3000.00");
        return new Scenario(token, market, housing, goal);
    }

    private String recurring(String token, String envelopeId, String kind, String amount) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/envelopes/{id}/recurring-entries", envelopeId)
                        .header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("kind", kind, "amount", money(amount), "dayOfMonth", 15))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsByteArray()).get("id").asString();
    }

    private ResultActions project(String token, Object body) throws Exception {
        return mockMvc.perform(post(PROJECTIONS).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(json(body)));
    }

    private Map<String, String> adjust(String envelopeId, String amount) {
        return Map.of("envelopeId", envelopeId, "amount", amount);
    }

    private String snapshot() {
        return jdbc.queryForObject("""
                SELECT (SELECT COUNT(*) FROM ledger_entry) || '/' || (SELECT COUNT(*) FROM recurring_entry)
                    || '/' || (SELECT COUNT(*) FROM recurring_occurrence)
                    || '/' || (SELECT string_agg(id::text || ':' || version || ':' || base_amount, ',' ORDER BY id) FROM envelope)
                """, String.class);
    }

    private void putIncome(String token, String amount) throws Exception {
        mockMvc.perform(put("/api/v1/income").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("amount", amount))))
                .andExpect(status().isOk());
    }

    private ResultActions postEnvelope(String token, Object body) throws Exception {
        return mockMvc.perform(post("/api/v1/envelopes").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(json(body)));
    }

    private String createEnvelope(String token, Object body) throws Exception {
        MvcResult result = postEnvelope(token, body).andExpect(status().isCreated()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsByteArray()).get("id").asString();
    }

    private String savingsTarget(String token, String name, String target) throws Exception {
        return createEnvelope(token, Map.of("name", name, "purpose", "SAVINGS_TARGET",
                "baseAmount", money("0.00"), "targetAmount", money(target)));
    }

    private void contribute(String token, String envelopeId, String amount) throws Exception {
        mockMvc.perform(post("/api/v1/envelopes/{id}/entries", envelopeId).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("kind", "CONTRIBUTION", "amount", money(amount), "occurredAt", "2026-09-01"))))
                .andExpect(status().isCreated());
    }

    private void share(String ownerToken, String envelopeId, String participantEmail) {
        jdbc.update("""
                INSERT INTO envelope_participant(envelope_id, user_id, added_at, added_by)
                SELECT e.id, u.id, now(), e.owner_id FROM envelope e, user_account u
                WHERE e.id = ? AND u.email_normalized = ?
                """, UUID.fromString(envelopeId), participantEmail);
    }

    private String json(Object value) {
        return objectMapper.writeValueAsString(value);
    }

    private String tokenFor(String email) throws Exception {
        String credentials = json(Map.of("email", email, "password", PASSWORD));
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
