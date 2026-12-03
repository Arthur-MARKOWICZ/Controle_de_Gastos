package br.com.controlegastos.income;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.identity.infrastructure.AuthAttemptRepository;
import br.com.controlegastos.income.application.IncomeService;
import java.time.YearMonth;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class IncomeExtraApiIntegrationTest {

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
    @Autowired JdbcTemplate jdbc;
    @Autowired AuthAttemptRepository authAttempts;

    private final YearMonth month = YearMonth.now(IncomeService.BUSINESS_ZONE);

    @BeforeEach
    void resetRateLimits() {
        authAttempts.deleteAll();
    }

    @Test
    void requiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/income/extra"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_FAILED"));
    }

    @Test
    void registersListsRemovesAndIsolatesByOwner() throws Exception {
        String token = tokenFor("extra-titular@example.com");
        String other = tokenFor("extra-terceiro@example.com");

        String id = register(token, "5000.00", "13º salário", month.atDay(1).toString())
                .andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.amount").value("5000.00"))
                .andExpect(jsonPath("$.competence").value(month.toString()))
                .andReturn().getResponse().getContentAsString();
        String entryId = objectMapper.readTree(id).get("id").asString();
        register(token, "800.50", "Freela", month.atDay(1).toString()).andExpect(status().isCreated());
        register(token, "300.00", "Mês passado", month.minusMonths(1).atDay(1).toString()).andExpect(status().isCreated());

        list(token, month).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.entries.length()").value(2))
                .andExpect(jsonPath("$.total").value("5800.50"));
        list(other, month).andExpect(jsonPath("$.entries.length()").value(0)).andExpect(jsonPath("$.total").value("0.00"));
        mockMvc.perform(delete("/api/v1/income/extra/" + entryId).header("Authorization", "Bearer " + other))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/v1/income/extra/" + entryId).header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/v1/income/extra/" + entryId).header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("INCOME_ENTRY_NOT_FOUND"));
        list(token, month).andExpect(jsonPath("$.total").value("800.50"));
    }

    @Test
    void rejectsInvalidPayloads() throws Exception {
        String token = tokenFor("extra-invalido@example.com");
        register(token, "0.00", "PLR", "2026-12-20").andExpect(status().isBadRequest());
        register(token, "-1.00", "PLR", "2026-12-20").andExpect(status().isBadRequest());
        register(token, "10.00", "   ", "2026-12-20").andExpect(status().isBadRequest());
        register(token, "10.00", "PLR", "20/12/2026").andExpect(status().isBadRequest());
    }

    @Test
    void extraIncomeFeedsUnallocatedAndHistoryButNotTheBaseCapNorOtherMonths() throws Exception {
        String token = tokenFor("extra-resumo@example.com");
        putIncome(token, "5000.00");
        createEnvelope(token, "4900.00").andExpect(status().isCreated());
        register(token, "800.00", "PLR", month.atDay(1).toString()).andExpect(status().isCreated());

        mockMvc.perform(get("/api/v1/ledger/summary?month=" + month).header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.unallocated.amount").value("900.00"))
                .andExpect(jsonPath("$.income.amount").value("5000.00"));
        mockMvc.perform(get("/api/v1/ledger/summary?month=" + month.plusMonths(1)).header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.unallocated.amount").value("100.00"));
        mockMvc.perform(get("/api/v1/history/summary?from=" + month.atDay(1) + "&to=" + month.atEndOfMonth())
                        .header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.income.amount").value("5800.00"));
        // soma-base continua limitada pela renda fixa: 4900 + 200 = 5100 > 5000
        createEnvelope(token, "200.00").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("allocation.exceeds_income"));
    }

    @Test
    void monthWithoutFixedIncomeUsesExtrasAsUnallocated() throws Exception {
        String token = tokenFor("extra-sem-renda@example.com");
        register(token, "700.00", "Restituição", month.atDay(1).toString()).andExpect(status().isCreated());

        mockMvc.perform(get("/api/v1/ledger/summary?month=" + month).header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.unallocated.amount").value("700.00"));
    }

    private ResultActions register(String token, String amount, String description, String date) throws Exception {
        return mockMvc.perform(post("/api/v1/income/extra")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("amount", amount, "description", description, "date", date))));
    }

    private ResultActions list(String token, YearMonth month) throws Exception {
        return mockMvc.perform(get("/api/v1/income/extra?month=" + month).header("Authorization", "Bearer " + token));
    }

    private void putIncome(String token, String amount) throws Exception {
        mockMvc.perform(put("/api/v1/income").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"amount\":\"" + amount + "\"}"))
                .andExpect(status().isOk());
    }

    private ResultActions createEnvelope(String token, String base) throws Exception {
        return mockMvc.perform(post("/api/v1/envelopes").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                        "name", "Verba " + base, "purpose", "LIMIT",
                        "baseAmount", Map.of("amount", base, "currency", "BRL")))));
    }

    private String tokenFor(String email) throws Exception {
        String credentials = objectMapper.writeValueAsString(Map.of("email", email, "password", PASSWORD));
        mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content(credentials))
                .andExpect(status().isAccepted());
        MvcResult login = mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(credentials))
                .andExpect(status().isOk()).andReturn();
        JsonNode response = objectMapper.readTree(login.getResponse().getContentAsByteArray());
        return response.get("accessToken").asString();
    }
}
