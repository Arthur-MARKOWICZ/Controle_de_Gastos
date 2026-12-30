package br.com.controlegastos.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.yaml.snakeyaml.Yaml;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * ADR-0037: o contrato gerado do código precisa ser idêntico ao snapshot
 * versionado. Para atualizar o snapshot: {@code make api-contract-regenerate}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class ApiContractIntegrationTest {

    private static final Path SNAPSHOT = Path.of("..", "docs", "api", "openapi.yaml");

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

    @Test
    @DisplayName("contrato gerado bate com docs/api/openapi.yaml")
    void generatedContractMatchesSnapshot() throws Exception {
        String generated = mockMvc.perform(get("/v3/api-docs.yaml")
                        .header("Authorization", "Bearer " + token()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        if (Boolean.getBoolean("openapi.regenerate")) {
            Files.writeString(SNAPSHOT, generated, StandardCharsets.UTF_8);
            return;
        }

        Object expected = new Yaml().load(Files.readString(SNAPSHOT, StandardCharsets.UTF_8));
        assertThat(new Yaml().<Object>load(generated))
                .as("docs/api/openapi.yaml está desatualizado; rode `make api-contract-regenerate`")
                .isEqualTo(expected);
    }

    @Test
    @DisplayName("contrato descreve dinheiro como string e não vaza dados pessoais")
    void contractIsSafeAndMoneyIsString() throws Exception {
        String json = mockMvc.perform(get("/v3/api-docs").header("Authorization", "Bearer " + token()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode amount = objectMapper.readTree(json).at("/components/schemas/MoneyDTO/properties/amount");

        assertThat(amount.path("type").asString()).isEqualTo("string");
        assertThat(json).doesNotContain("@example.com");
    }

    @Test
    @DisplayName("contrato descreve as rotas da permissão por agente")
    void contractDescribesAgentWritePermission() throws Exception {
        String json = mockMvc.perform(get("/v3/api-docs").header("Authorization", "Bearer " + token()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode paths = objectMapper.readTree(json).path("paths");

        assertThat(paths.path("/api/v1/auth/agent/sessions/{id}/unconfirmed-writes").has("put")).isTrue();
        assertThat(paths.path("/api/v1/auth/agent/sessions/current").has("get")).isTrue();
    }

    @Test
    @DisplayName("contrato lista as moedas aceitas na verba e documenta os dados da viagem")
    void contractDescribesTravelCurrency() throws Exception {
        String json = mockMvc.perform(get("/v3/api-docs").header("Authorization", "Bearer " + token()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode envelope = objectMapper.readTree(json).at("/components/schemas/EnvelopeResponse/properties");

        assertThat(envelope.at("/currency/enum").valueStream().map(JsonNode::asString)).containsExactlyInAnyOrder(
                "BRL", "USD", "EUR", "GBP", "ARS", "UYU", "PEN", "COP", "MXN", "BOB", "CAD", "AUD", "CHF");
        assertThat(envelope.has("travel")).isTrue();
    }

    private String token() throws Exception {
        String credentials = objectMapper.writeValueAsString(
                Map.of("email", "contract@example.com", "password", "frase segura de teste"));
        mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content(credentials))
                .andExpect(status().isAccepted());
        byte[] login = mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(credentials))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        return objectMapper.readTree(login).get("accessToken").asString();
    }
}
