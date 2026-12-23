package br.com.controlegastos.envelopes;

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

/** Prazo da meta de acumulação (spec envelopes/savings-deadline). Relógio fixo: 2026-09-15. */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Import(FixedClockTestConfiguration.class)
class SavingsDeadlineApiIntegrationTest {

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
    @DisplayName("proprietário define o prazo e a API devolve o aporte mensal necessário")
    void definePrazo() throws Exception {
        String owner = tokenFor("prazo-define@example.com");
        String id = savingsTarget(owner, "Viagem", "1000.00");

        patchEnvelope(owner, id, "2026-11")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deadline.targetMonth").value("2026-11"))
                .andExpect(jsonPath("$.deadline.status").value("OPEN"))
                .andExpect(jsonPath("$.deadline.monthsLeft").value(3))
                .andExpect(jsonPath("$.deadline.monthlyRequired.amount").value("333.34"));
        mockMvc.perform(get("/api/v1/ledger/summary?month=2026-09").header("Authorization", "Bearer " + owner))
                .andExpect(jsonPath("$.envelopes[0].deadline.monthlyRequired.amount").value("333.34"));
    }

    @Test
    @DisplayName("criação aceita o prazo do mês corrente; sem prazo não há deadline")
    void criaComEsemPrazo() throws Exception {
        String owner = tokenFor("prazo-cria@example.com");

        postEnvelope(owner, newTarget("2026-09"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.deadline.monthsLeft").value(1))
                .andExpect(jsonPath("$.deadline.monthlyRequired.amount").value("1000.00"));
        postEnvelope(owner, Map.of("name", "Sem prazo", "purpose", "SAVINGS_TARGET",
                        "baseAmount", money("0.00"), "targetAmount", money("1000.00")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.deadline").doesNotExist());
    }

    @Test
    @DisplayName("prazo passado ou mal formado responde 400 e o prazo não muda")
    void prazoInvalido() throws Exception {
        String owner = tokenFor("prazo-passado@example.com");
        String id = savingsTarget(owner, "Viagem", "1000.00");
        patchEnvelope(owner, id, "2026-11").andExpect(status().isOk());

        patchEnvelope(owner, id, "2026-08").andExpect(status().isBadRequest());
        patchEnvelope(owner, id, "2026-13").andExpect(status().isBadRequest());
        postEnvelope(owner, newTarget("2026-08")).andExpect(status().isBadRequest());

        assertThat(storedMonth(id)).isEqualTo("2026-11-01");
    }

    @Test
    @DisplayName("outro propósito rejeita targetMonth na criação e na edição")
    void outroProposito() throws Exception {
        String owner = tokenFor("prazo-limit@example.com");
        putIncome(owner, "5000.00");
        String limit = createEnvelope(owner, Map.of("name", "Mercado", "purpose", "LIMIT", "baseAmount", money("100.00")));

        patchEnvelope(owner, limit, "2027-05").andExpect(status().isBadRequest());
        postEnvelope(owner, Map.of("name", "Lazer", "purpose", "LIMIT", "baseAmount", money("10.00"),
                        "targetMonth", "2027-05"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("PATCH sem targetMonth mantém o prazo e vazio remove")
    void mantemERemove() throws Exception {
        String owner = tokenFor("prazo-remove@example.com");
        String id = savingsTarget(owner, "Viagem", "1000.00");
        patchEnvelope(owner, id, "2027-05").andExpect(status().isOk());

        patchBody(owner, id, Map.of("name", "Férias"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deadline.targetMonth").value("2027-05"));
        patchEnvelope(owner, id, "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deadline").doesNotExist());
        assertThat(storedMonth(id)).isNull();
    }

    @Test
    @DisplayName("meta vencida fica OVERDUE e ainda pode ser editada sem mexer no prazo")
    void vencida() throws Exception {
        String owner = tokenFor("prazo-vencido@example.com");
        String id = savingsTarget(owner, "Viagem", "1000.00");
        jdbc.update("UPDATE envelope SET target_month = DATE '2026-08-01' WHERE id = ?", UUID.fromString(id));

        mockMvc.perform(get("/api/v1/envelopes/{id}", id).header("Authorization", "Bearer " + owner))
                .andExpect(jsonPath("$.deadline.status").value("OVERDUE"))
                .andExpect(jsonPath("$.deadline.monthsLeft").value(0))
                .andExpect(jsonPath("$.deadline.monthlyRequired").value(org.hamcrest.Matchers.nullValue()));
        patchBody(owner, id, Map.of("name", "Férias")).andExpect(status().isOk());
    }

    @Test
    @DisplayName("trocar o propósito limpa o prazo, como o alvo")
    void trocaDeProposito() throws Exception {
        String owner = tokenFor("prazo-proposito@example.com");
        String id = savingsTarget(owner, "Viagem", "1000.00");
        patchEnvelope(owner, id, "2027-05").andExpect(status().isOk());

        patchBody(owner, id, Map.of("purpose", "GOAL")).andExpect(status().isOk())
                .andExpect(jsonPath("$.deadline").doesNotExist());

        assertThat(storedMonth(id)).isNull();
    }

    @Test
    @DisplayName("participante lê o mesmo deadline mas não altera; terceiro recebe 404")
    void participanteETerceiro() throws Exception {
        String owner = tokenFor("prazo-dono@example.com");
        String participant = tokenFor("prazo-participante@example.com");
        String stranger = tokenFor("prazo-terceiro@example.com");
        String id = savingsTarget(owner, "Viagem", "1000.00");
        patchEnvelope(owner, id, "2026-11").andExpect(status().isOk());
        share(owner, id, "prazo-participante@example.com");

        mockMvc.perform(get("/api/v1/envelopes/{id}", id).header("Authorization", "Bearer " + participant))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deadline.targetMonth").value("2026-11"))
                .andExpect(jsonPath("$.deadline.monthlyRequired.amount").value("333.34"));
        patchEnvelope(participant, id, "2027-05").andExpect(status().isForbidden());
        patchEnvelope(stranger, id, "2027-05").andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/envelopes/{id}", id).header("Authorization", "Bearer " + stranger))
                .andExpect(status().isNotFound());
        assertThat(storedMonth(id)).isEqualTo("2026-11-01");
    }

    @Test
    @DisplayName("participante DEPENDENT não recebe deadline em /envelopes nem no resumo")
    void dependenteSemDeadline() throws Exception {
        String owner = tokenFor("prazo-dep-dono@example.com");
        String dependent = tokenFor("prazo-dependente@example.com");
        String id = savingsTarget(owner, "Viagem", "1000.00");
        patchEnvelope(owner, id, "2026-11").andExpect(status().isOk());
        share(owner, id, "prazo-dependente@example.com");
        jdbc.update("UPDATE envelope_participant SET profile = 'DEPENDENT' WHERE envelope_id = ?", UUID.fromString(id));

        String hidden = "[?(@.id == '" + id + "' && @.participantProfile == 'DEPENDENT' && @.deadline == null)]";
        mockMvc.perform(get("/api/v1/envelopes").header("Authorization", "Bearer " + dependent))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$" + hidden).isNotEmpty());
        mockMvc.perform(get("/api/v1/ledger/summary?month=2026-09").header("Authorization", "Bearer " + dependent))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.envelopes" + hidden).isNotEmpty());
    }

    private Map<String, Object> newTarget(String month) {
        return Map.of("name", "Notebook", "purpose", "SAVINGS_TARGET", "baseAmount", money("0.00"),
                "targetAmount", money("1000.00"), "targetMonth", month);
    }

    private ResultActions patchEnvelope(String token, String id, String month) throws Exception {
        return patchBody(token, id, Map.of("targetMonth", month));
    }

    /** Envia a versão atual lida do banco, para o 403/404 não virar conflito. */
    private ResultActions patchBody(String token, String id, Map<String, Object> fields) throws Exception {
        Map<String, Object> body = new HashMap<>(fields);
        body.put("version", jdbc.queryForObject("SELECT version FROM envelope WHERE id = ?", Long.class,
                UUID.fromString(id)));
        return mockMvc.perform(patch("/api/v1/envelopes/{id}", id).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(json(body)));
    }

    private String storedMonth(String id) {
        return jdbc.queryForObject("SELECT target_month::text FROM envelope WHERE id = ?", String.class,
                UUID.fromString(id));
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
