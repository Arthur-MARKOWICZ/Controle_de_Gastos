package br.com.controlegastos.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.identity.infrastructure.AuthAttemptRepository;
import br.com.controlegastos.support.FixedClockTestConfiguration;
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

/** Nota pessoal da home (spec identity/home-note). */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Import(FixedClockTestConfiguration.class)
class UserNoteApiIntegrationTest {

    private static final String PASSWORD = "frase segura de teste";
    private static final String NOTE = "/api/v1/users/me/note";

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
    @DisplayName("sem nota a leitura devolve vazio e não cria linha")
    void readWithoutNote() throws Exception {
        String token = token("nota-vazia@example.com");

        mockMvc.perform(get(NOTE).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.text").value(""))
                .andExpect(jsonPath("$.updatedAt").doesNotExist());

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM user_note n JOIN user_account u ON u.id = n.user_id WHERE u.email_normalized = ?",
                Integer.class, "nota-vazia@example.com")).isZero();
    }

    @Test
    @DisplayName("grava, substitui e limpa a nota; 2.000 passa, 2.001 e nulo são recusados sem alterar a nota")
    void saveReplaceClearAndLimits() throws Exception {
        String token = token("nota-grava@example.com");

        save(token, "Revisar fatura do cartão").andExpect(status().isOk())
                .andExpect(jsonPath("$.text").value("Revisar fatura do cartão"))
                .andExpect(jsonPath("$.updatedAt").isNotEmpty());
        save(token, "B").andExpect(status().isOk());
        mockMvc.perform(get(NOTE).header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.text").value("B"));

        save(token, "a".repeat(2000)).andExpect(status().isOk());
        save(token, "a".repeat(2001)).andExpect(status().isBadRequest());
        mockMvc.perform(put(NOTE).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get(NOTE).header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.text").value("a".repeat(2000)));

        save(token, "").andExpect(status().isOk());
        mockMvc.perform(get(NOTE).header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.text").value(""));
    }

    @Test
    @DisplayName("exige sessão e cada conta só enxerga e altera a própria nota")
    void privateToTheOwner() throws Exception {
        mockMvc.perform(get(NOTE)).andExpect(status().isUnauthorized());
        mockMvc.perform(put(NOTE).contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"x\"}"))
                .andExpect(status().isUnauthorized());

        String ana = token("nota-ana@example.com");
        String bruno = token("nota-bruno@example.com");
        shareAnEnvelope(ana, "nota-bruno@example.com");
        save(ana, "A").andExpect(status().isOk());

        mockMvc.perform(get(NOTE).header("Authorization", "Bearer " + bruno))
                .andExpect(jsonPath("$.text").value(""));
        save(bruno, "C").andExpect(status().isOk());
        mockMvc.perform(get(NOTE).header("Authorization", "Bearer " + ana))
                .andExpect(jsonPath("$.text").value("A"));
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

    private ResultActions save(String token, String text) throws Exception {
        return mockMvc.perform(put(NOTE).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("text", text))));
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
