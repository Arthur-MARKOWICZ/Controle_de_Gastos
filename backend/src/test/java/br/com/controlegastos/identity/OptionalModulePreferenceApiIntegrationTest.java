package br.com.controlegastos.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.identity.infrastructure.AuthAttemptRepository;
import br.com.controlegastos.identity.infrastructure.OptionalModulePreferenceRepository;
import br.com.controlegastos.support.FixedClockTestConfiguration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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

/** Preferências de módulos opcionais (spec identity/optional-modules). */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Import(FixedClockTestConfiguration.class)
class OptionalModulePreferenceApiIntegrationTest {

    private static final String PASSWORD = "frase segura de teste";
    private static final String PREFERENCES = "/api/v1/users/me/preferences";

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
    @Autowired OptionalModulePreferenceRepository preferences;

    @BeforeEach
    void resetRateLimits() {
        authAttempts.deleteAll();
    }

    @Test
    @DisplayName("sem linha a leitura devolve os três módulos desligados e não cria linha")
    void readWithoutRow() throws Exception {
        String token = token("modulos-vazios@example.com");

        mockMvc.perform(get(PREFERENCES).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.carteira").value(false))
                .andExpect(jsonPath("$.business").value(false))
                .andExpect(jsonPath("$.agents").value(false));

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM optional_module_preference p JOIN user_account u ON u.id = p.user_id WHERE u.email_normalized = ?",
                Integer.class, "modulos-vazios@example.com")).isZero();
    }

    @Test
    @DisplayName("grava e substitui as três flags")
    void saveAndReplace() throws Exception {
        String token = token("modulos-grava@example.com");

        save(token, true, false, true).andExpect(status().isOk())
                .andExpect(jsonPath("$.carteira").value(true))
                .andExpect(jsonPath("$.business").value(false))
                .andExpect(jsonPath("$.agents").value(true));
        save(token, false, true, false).andExpect(status().isOk());
        mockMvc.perform(get(PREFERENCES).header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.carteira").value(false))
                .andExpect(jsonPath("$.business").value(true))
                .andExpect(jsonPath("$.agents").value(false));
    }

    @Test
    @DisplayName("exige sessão")
    void requiresSession() throws Exception {
        mockMvc.perform(get(PREFERENCES)).andExpect(status().isUnauthorized());
        mockMvc.perform(put(PREFERENCES).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"carteira\":false,\"business\":false,\"agents\":false}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("cada conta só enxerga e altera a própria preferência")
    void privateToTheOwner() throws Exception {
        String ana = token("modulos-ana@example.com");
        String bruno = token("modulos-bruno@example.com");
        shareAnEnvelope(ana, "modulos-bruno@example.com");
        save(ana, false, true, false).andExpect(status().isOk());

        mockMvc.perform(get(PREFERENCES).header("Authorization", "Bearer " + bruno))
                .andExpect(jsonPath("$.business").value(false));
        save(bruno, true, false, false).andExpect(status().isOk());
        mockMvc.perform(get(PREFERENCES).header("Authorization", "Bearer " + ana))
                .andExpect(jsonPath("$.business").value(true))
                .andExpect(jsonPath("$.carteira").value(false));
    }

    @Test
    @DisplayName("corpo incompleto é recusado e não altera a preferência")
    void rejectsIncompleteBody() throws Exception {
        String token = token("modulos-incompleto@example.com");
        save(token, true, true, true).andExpect(status().isOk());

        mockMvc.perform(put(PREFERENCES).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"carteira\":false}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put(PREFERENCES).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get(PREFERENCES).header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.carteira").value(true))
                .andExpect(jsonPath("$.business").value(true))
                .andExpect(jsonPath("$.agents").value(true));
    }

    @Test
    @DisplayName("nulo em qualquer flag é recusado")
    void rejectsNullFlags() throws Exception {
        String token = token("modulos-nulo@example.com");

        mockMvc.perform(put(PREFERENCES).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"carteira\":null,\"business\":false,\"agents\":false}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("PUT repetido permanece idempotente e mantém uma única linha")
    void repeatedPutIsIdempotent() throws Exception {
        String token = token("modulos-repete@example.com");

        save(token, true, false, true).andExpect(status().isOk());
        save(token, true, false, true).andExpect(status().isOk())
                .andExpect(jsonPath("$.carteira").value(true))
                .andExpect(jsonPath("$.agents").value(true));

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM optional_module_preference p JOIN user_account u ON u.id = p.user_id WHERE u.email_normalized = ?",
                Integer.class, "modulos-repete@example.com")).isEqualTo(1);
        mockMvc.perform(get(PREFERENCES).header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.carteira").value(true))
                .andExpect(jsonPath("$.business").value(false))
                .andExpect(jsonPath("$.agents").value(true));
    }

    @Test
    @DisplayName("PUTs concorrentes não duplicam a linha e deixam as três flags consistentes")
    void concurrentPutsKeepASingleConsistentRow() throws Exception {
        String token = token("modulos-concorre@example.com");
        UUID userId = jdbc.queryForObject(
                "SELECT id FROM user_account WHERE email_normalized = ?", UUID.class, "modulos-concorre@example.com");
        ExecutorService pool = Executors.newFixedThreadPool(6);
        try {
            List<Callable<Void>> tasks = new ArrayList<>();
            for (int i = 0; i < 6; i++) {
                boolean carteira = i % 2 == 0;
                tasks.add(() -> {
                    preferences.upsert(userId, carteira, !carteira, carteira, java.time.Instant.parse("2026-12-25T12:00:00Z"));
                    return null;
                });
            }
            for (Future<Void> future : pool.invokeAll(tasks)) {
                future.get();
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM optional_module_preference p JOIN user_account u ON u.id = p.user_id WHERE u.email_normalized = ?",
                Integer.class, "modulos-concorre@example.com")).isEqualTo(1);
        MvcResult result = mockMvc.perform(get(PREFERENCES).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        boolean carteira = objectMapper.readTree(result.getResponse().getContentAsByteArray()).get("carteira").asBoolean();
        boolean business = objectMapper.readTree(result.getResponse().getContentAsByteArray()).get("business").asBoolean();
        boolean agents = objectMapper.readTree(result.getResponse().getContentAsByteArray()).get("agents").asBoolean();
        assertThat(business).isEqualTo(!carteira);
        assertThat(agents).isEqualTo(carteira);
    }

    @Test
    @DisplayName("terceiro autenticado não lê preferência de outra conta pelo próprio recurso")
    void thirdPartyReadsOnlyOwn() throws Exception {
        String owner = token("modulos-dono@example.com");
        String stranger = token("modulos-terceiro@example.com");
        save(owner, true, true, true).andExpect(status().isOk());

        mockMvc.perform(get(PREFERENCES).header("Authorization", "Bearer " + stranger))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.carteira").value(false))
                .andExpect(jsonPath("$.business").value(false))
                .andExpect(jsonPath("$.agents").value(false));
    }

    private void shareAnEnvelope(String ownerToken, String participantEmail) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/envelopes")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Mercado", "purpose", "LIMIT",
                                "baseAmount", Map.of("amount", "500.00", "currency", "BRL")))))
                .andExpect(status().isCreated()).andReturn();
        String envelopeId = objectMapper.readTree(result.getResponse().getContentAsByteArray()).get("id").asString();
        UUID owner = jdbc.queryForObject("SELECT owner_id FROM envelope WHERE id = ?", UUID.class,
                UUID.fromString(envelopeId));
        UUID participant = jdbc.queryForObject(
                "SELECT id FROM user_account WHERE email_normalized = ?", UUID.class, participantEmail);
        jdbc.update("INSERT INTO envelope_participant(envelope_id, user_id, added_at, added_by) VALUES (?, ?, now(), ?)",
                UUID.fromString(envelopeId), participant, owner);
    }

    private ResultActions save(String token, boolean carteira, boolean business, boolean agents) throws Exception {
        return mockMvc.perform(put(PREFERENCES).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                        "carteira", carteira, "business", business, "agents", agents))));
    }

    private String token(String email) throws Exception {
        String credentials = objectMapper.writeValueAsString(Map.of("email", email, "password", PASSWORD));
        mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content(credentials))
                .andExpect(status().isAccepted());
        MvcResult login = mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(credentials))
                .andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(login.getResponse().getContentAsByteArray()).get("accessToken").asString();
    }
}
