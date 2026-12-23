package br.com.controlegastos.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.identity.application.IdentityRetentionService;
import br.com.controlegastos.identity.infrastructure.AuthAttemptRepository;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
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
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Pareamento de agentes MCP, listagem e revogação (spec identity/mcp-pairing). */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class AgentPairingApiIntegrationTest {

    private static final String PASSWORD = "frase segura de teste";
    private static final String BASE = "/api/v1/auth/agent";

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
    @Autowired AuthAttemptRepository attempts;
    @Autowired IdentityRetentionService retention;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void resetState() {
        attempts.deleteAll();
        jdbc.update("DELETE FROM agent_pairing");
        jdbc.update("DELETE FROM auth_session WHERE client_kind = 'MCP'");
    }

    @Test
    @DisplayName("cria pareamento com código ABCD-1234, segredo, 10 min e intervalo, guardando só hashes")
    void criaPareamento() throws Exception {
        JsonNode body = startPairing("Cursor em notebook");

        assertThat(body.get("userCode").asText()).matches("[A-Z2-9]{4}-[A-Z2-9]{4}");
        assertThat(body.get("deviceSecret").asText()).isNotBlank();
        assertThat(body.get("expiresIn").asLong()).isEqualTo(600);
        assertThat(body.get("interval").asLong()).isPositive();
        assertThat(body.has("accessToken")).isFalse();
        String stored = jdbc.queryForObject("SELECT user_code_hash || device_secret_hash FROM agent_pairing "
                + "WHERE label = 'Cursor em notebook'", String.class);
        assertThat(stored).doesNotContain(body.get("deviceSecret").asText())
                .doesNotContain(body.get("userCode").asText().replace("-", ""));
    }

    @Test
    @DisplayName("rótulo ausente ou em branco responde 400 INVALID_REQUEST")
    void rotuloInvalido() throws Exception {
        for (String json : new String[] {"{}", "{\"label\":\"  \"}"}) {
            mockMvc.perform(post(BASE + "/pairings").contentType(MediaType.APPLICATION_JSON).content(json))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }
    }

    @Test
    @DisplayName("limita a criação de pareamentos por IP com 429")
    void limitaCriacaoPorIp() throws Exception {
        for (int i = 0; i < 5; i++) {
            startPairing("Agente " + i);
        }

        mockMvc.perform(post(BASE + "/pairings").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"label\":\"Agente demais\"}"))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    @DisplayName("aprova com sessão (204), exige sessão (401) e usa a mesma mensagem para código inválido, expirado ou usado")
    void aprova() throws Exception {
        String token = loginNewUser("aprova@example.com");
        String code = startPairing("Cursor").get("userCode").asText();

        approveRequest(null, code).andExpect(status().isUnauthorized());
        approveRequest(token, code).andExpect(status().isNoContent());

        String expired = startPairing("Expirado").get("userCode").asText();
        jdbc.update("UPDATE agent_pairing SET expires_at = now() - interval '1 minute' WHERE label = 'Expirado'");
        String used = approveBody(approveRequest(token, code).andExpect(status().isBadRequest()).andReturn());
        String unknown = approveBody(approveRequest(token, "ZZZZ-ZZZZ").andExpect(status().isBadRequest()).andReturn());
        String expiredBody = approveBody(approveRequest(token, expired).andExpect(status().isBadRequest()).andReturn());

        assertThat(used).isEqualTo(unknown).isEqualTo(expiredBody);
    }

    @Test
    @DisplayName("tentativas inválidas de aprovação excedem o limite e respondem 429")
    void limitaTentativasDeAprovacao() throws Exception {
        String token = loginNewUser("limite@example.com");

        for (int i = 0; i < 5; i++) {
            approveRequest(token, "AAAA-000" + i).andExpect(status().isBadRequest());
        }
        String code = startPairing("Cursor").get("userCode").asText();

        approveRequest(token, code).andExpect(status().isTooManyRequests());
    }

    @Test
    @DisplayName("resgate: pendente, SLOW_DOWN, sessão MCP do aprovador, reuso e expirado")
    void resgate() throws Exception {
        String token = loginNewUser("resgate@example.com");
        JsonNode pairing = startPairing("Cursor em notebook");
        String secret = pairing.get("deviceSecret").asText();

        redeem(secret).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AUTHORIZATION_PENDING"));
        redeem(secret).andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.code").value("SLOW_DOWN"));

        approveRequest(token, pairing.get("userCode").asText()).andExpect(status().isNoContent());
        allowPolling();
        MvcResult result = redeem(secret).andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(3600))
                .andExpect(jsonPath("$.refreshCookieName").value("refresh_token"))
                .andExpect(jsonPath("$.refreshToken").isNotEmpty())
                .andReturn();
        String agentToken = json(result).get("accessToken").asText();
        mockMvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + agentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("resgate@example.com"));
        assertThat(jdbc.queryForObject("SELECT client_kind || ':' || client_label FROM auth_session "
                + "WHERE client_kind = 'MCP'", String.class)).isEqualTo("MCP:Cursor em notebook");

        allowPolling();
        redeem(secret).andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM auth_session WHERE client_kind = 'MCP'", Long.class))
                .isEqualTo(1);

        JsonNode second = startPairing("Outro");
        jdbc.update("UPDATE agent_pairing SET expires_at = now() - interval '1 minute' WHERE label = 'Outro'");
        redeem(second.get("deviceSecret").asText()).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PAIRING_EXPIRED"));
    }

    @Test
    @DisplayName("consulta devolve rótulo e prazos sem segredos; código inválido responde 404 idêntico")
    void consulta() throws Exception {
        String token = loginNewUser("consulta@example.com");
        String code = startPairing("Cursor em notebook").get("userCode").asText();

        mockMvc.perform(get(BASE + "/pairings/" + code).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.label").value("Cursor em notebook"))
                .andExpect(jsonPath("$.requestedAt").isNotEmpty())
                .andExpect(jsonPath("$.expiresAt").isNotEmpty())
                .andExpect(jsonPath("$.deviceSecret").doesNotExist());
        mockMvc.perform(get(BASE + "/pairings/" + code)).andExpect(status().isUnauthorized());

        String expired = startPairing("Expirado").get("userCode").asText();
        jdbc.update("UPDATE agent_pairing SET expires_at = now() - interval '1 minute' WHERE label = 'Expirado'");
        String used = startPairing("Usado").get("userCode").asText();
        approveRequest(token, used).andExpect(status().isNoContent());
        String denied = startPairing("Negado").get("userCode").asText();
        denyRequest(token, denied).andExpect(status().isNoContent());

        String first = null;
        for (String candidate : new String[] {"ZZZZ-ZZZZ", expired, used, denied}) {
            MvcResult result = mockMvc.perform(get(BASE + "/pairings/" + candidate)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isNotFound()).andReturn();
            String body = json(result).get("detail").asText() + json(result).get("code").asText();
            assertThat(first == null ? (first = body) : body).isEqualTo(first);
        }
    }

    @Test
    @DisplayName("recusar invalida o código e o resgate seguinte responde ACCESS_DENIED sem sessão")
    void recusa() throws Exception {
        String token = loginNewUser("recusa@example.com");
        JsonNode pairing = startPairing("Cursor");

        denyRequest(null, pairing.get("userCode").asText()).andExpect(status().isUnauthorized());
        denyRequest(token, pairing.get("userCode").asText()).andExpect(status().isNoContent());
        approveRequest(token, pairing.get("userCode").asText()).andExpect(status().isBadRequest());

        redeem(pairing.get("deviceSecret").asText()).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM auth_session WHERE client_kind = 'MCP'", Long.class))
                .isZero();
    }

    @Test
    @DisplayName("consulta e recusa de códigos inválidos compartilham o limite de tentativas")
    void limiteCompartilhado() throws Exception {
        String token = loginNewUser("compartilhado@example.com");
        for (int i = 0; i < 3; i++) {
            mockMvc.perform(get(BASE + "/pairings/AAAA-000" + i).header("Authorization", "Bearer " + token))
                    .andExpect(status().isNotFound());
        }
        denyRequest(token, "BBBB-0001").andExpect(status().isNotFound());
        approveRequest(token, "BBBB-0002").andExpect(status().isBadRequest());

        mockMvc.perform(get(BASE + "/pairings/CCCC-0000").header("Authorization", "Bearer " + token))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    @DisplayName("limpeza remove pareamentos expirados e mantém os pendentes válidos")
    void limpeza() throws Exception {
        startPairing("Pendente");
        startPairing("Antigo");
        jdbc.update("UPDATE agent_pairing SET expires_at = now() - interval '2 days' WHERE label = 'Antigo'");

        retention.discardExpiredTechnicalData();

        assertThat(jdbc.queryForList("SELECT label FROM agent_pairing", String.class)).containsExactly("Pendente");
    }

    @Test
    @DisplayName("lista só sessões MCP ativas do titular, sem segredos")
    void listaSessoes() throws Exception {
        String tokenA = loginNewUser("lista-a@example.com");
        String tokenB = loginNewUser("lista-b@example.com");
        pairAndRedeem(tokenA, "Agente de A");
        pairAndRedeem(tokenB, "Agente de B");

        MvcResult result = mockMvc.perform(get(BASE + "/sessions").header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].label").value("Agente de A"))
                .andExpect(jsonPath("$[0].createdAt").isNotEmpty())
                .andExpect(jsonPath("$[0].lastUsedAt").isNotEmpty())
                .andReturn();
        assertThat(result.getResponse().getContentAsString())
                .doesNotContain("refresh").doesNotContain("accessToken").doesNotContain("Secret");
        mockMvc.perform(get(BASE + "/sessions")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("revoga com 204, o access revogado responde 401 e terceiro recebe 404")
    void revoga() throws Exception {
        String tokenA = loginNewUser("revoga-a@example.com");
        String tokenB = loginNewUser("revoga-b@example.com");
        String agentToken = pairAndRedeem(tokenA, "Agente de A");
        String sessionId = json(mockMvc.perform(get(BASE + "/sessions").header("Authorization", "Bearer " + tokenA))
                .andReturn()).get(0).get("id").asText();

        mockMvc.perform(delete(BASE + "/sessions/" + sessionId).header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete(BASE + "/sessions/" + sessionId).header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + agentToken))
                .andExpect(status().isUnauthorized());
        assertThat(jdbc.queryForObject("SELECT revocation_reason FROM auth_session WHERE id = ?::uuid",
                String.class, sessionId)).isEqualTo("AGENT_REVOKED");
        mockMvc.perform(get(BASE + "/sessions").header("Authorization", "Bearer " + tokenA))
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    @DisplayName("sessão MCP não aprova, consulta nem recusa (403) e o pareamento segue pendente")
    void sessaoMcpNaoGerenciaPareamento() throws Exception {
        String web = loginNewUser("mcp403@example.com");
        String mcp = pairAndRedeem(web, "Agente ativo");
        JsonNode pending = startPairing("Pendente");
        String code = pending.get("userCode").asText();

        approveRequest(mcp, code).andExpect(status().isForbidden());
        denyRequest(mcp, code).andExpect(status().isForbidden());
        mockMvc.perform(get(BASE + "/pairings/" + code).header("Authorization", "Bearer " + mcp))
                .andExpect(status().isForbidden());

        mockMvc.perform(get(BASE + "/pairings/" + code).header("Authorization", "Bearer " + web))
                .andExpect(status().isOk()).andExpect(jsonPath("$.label").value("Pendente"));
        approveRequest(web, code).andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("permissão nasce desligada, o titular liga e desliga (204) e a lista informa o valor")
    void titularLigaEDesliga() throws Exception {
        String web = loginNewUser("permissao@example.com");
        String mcp = pairAndRedeem(web, "Agente");
        String id = onlySessionId(web);
        expectPermission(web, mcp, false);

        setUnconfirmedWrites(web, id, true).andExpect(status().isNoContent());
        expectPermission(web, mcp, true);

        setUnconfirmedWrites(web, id, false).andExpect(status().isNoContent());
        expectPermission(web, mcp, false);
    }

    @Test
    @DisplayName("sessão MCP não altera a permissão (403) e ela segue desligada")
    void agenteNaoSeLibera() throws Exception {
        String web = loginNewUser("autolibera@example.com");
        String mcp = pairAndRedeem(web, "Agente");

        setUnconfirmedWrites(mcp, onlySessionId(web), true).andExpect(status().isForbidden());

        expectPermission(web, mcp, false);
    }

    @Test
    @DisplayName("sessão de outra pessoa, inexistente ou revogada responde 404")
    void permissaoDeSessaoAlheia() throws Exception {
        String owner = loginNewUser("dono-perm@example.com");
        String other = loginNewUser("outro-perm@example.com");
        String mcp = pairAndRedeem(owner, "Agente");
        String id = onlySessionId(owner);

        setUnconfirmedWrites(other, id, true).andExpect(status().isNotFound());
        setUnconfirmedWrites(owner, UUID.randomUUID().toString(), true).andExpect(status().isNotFound());
        expectPermission(owner, mcp, false);
        mockMvc.perform(delete(BASE + "/sessions/" + id).header("Authorization", "Bearer " + owner))
                .andExpect(status().isNoContent());
        setUnconfirmedWrites(owner, id, true).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("parear de novo começa com a permissão desligada")
    void novoPareamentoComecaDesligado() throws Exception {
        String web = loginNewUser("repareia@example.com");
        pairAndRedeem(web, "Agente");
        String id = onlySessionId(web);
        setUnconfirmedWrites(web, id, true).andExpect(status().isNoContent());
        mockMvc.perform(delete(BASE + "/sessions/" + id).header("Authorization", "Bearer " + web))
                .andExpect(status().isNoContent());

        String again = pairAndRedeem(web, "Agente");

        expectPermission(web, again, false);
    }

    @Test
    @DisplayName("sessão WEB recebe a própria permissão desligada e sem sessão responde 401")
    void permissaoDeSessaoWeb() throws Exception {
        String web = loginNewUser("web-current@example.com");

        mockMvc.perform(get(BASE + "/sessions/current").header("Authorization", "Bearer " + web))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unconfirmedWrites").value(false));
        mockMvc.perform(get(BASE + "/sessions/current")).andExpect(status().isUnauthorized());
    }

    private String onlySessionId(String webToken) throws Exception {
        return json(mockMvc.perform(get(BASE + "/sessions").header("Authorization", "Bearer " + webToken))
                .andReturn()).get(0).get("id").asText();
    }

    private org.springframework.test.web.servlet.ResultActions setUnconfirmedWrites(
            String token, String sessionId, boolean allowed) throws Exception {
        return mockMvc.perform(put(BASE + "/sessions/" + sessionId + "/unconfirmed-writes")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("allowed", allowed))));
    }

    /** O valor visto pelo titular na lista e pelo próprio agente precisa ser o mesmo. */
    private void expectPermission(String webToken, String agentToken, boolean allowed) throws Exception {
        mockMvc.perform(get(BASE + "/sessions").header("Authorization", "Bearer " + webToken))
                .andExpect(jsonPath("$[0].unconfirmedWrites").value(allowed));
        mockMvc.perform(get(BASE + "/sessions/current").header("Authorization", "Bearer " + agentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unconfirmedWrites").value(allowed));
    }

    private String pairAndRedeem(String approverToken, String label) throws Exception {
        JsonNode pairing = startPairing(label);
        approveRequest(approverToken, pairing.get("userCode").asText()).andExpect(status().isNoContent());
        allowPolling();
        return json(redeem(pairing.get("deviceSecret").asText()).andExpect(status().isOk()).andReturn())
                .get("accessToken").asText();
    }

    private JsonNode startPairing(String label) throws Exception {
        return json(mockMvc.perform(post(BASE + "/pairings").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("label", label))))
                .andExpect(status().isCreated()).andReturn());
    }

    private org.springframework.test.web.servlet.ResultActions approveRequest(String token, String code)
            throws Exception {
        return codeRequest("/pairings/approve", token, code);
    }

    private org.springframework.test.web.servlet.ResultActions denyRequest(String token, String code)
            throws Exception {
        return codeRequest("/pairings/deny", token, code);
    }

    private org.springframework.test.web.servlet.ResultActions codeRequest(String path, String token, String code)
            throws Exception {
        var request = post(BASE + path).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("userCode", code)));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return mockMvc.perform(request);
    }

    private org.springframework.test.web.servlet.ResultActions redeem(String secret) throws Exception {
        return mockMvc.perform(post(BASE + "/pairings/token").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("deviceSecret", secret))));
    }

    /** Zera o último polling para o teste não esperar o intervalo real. */
    private void allowPolling() {
        jdbc.update("UPDATE agent_pairing SET last_polled_at = ?", Timestamp.from(Instant.now().minus(Duration.ofMinutes(1))));
    }

    private String approveBody(MvcResult result) throws Exception {
        return json(result).get("detail").asText();
    }

    private String loginNewUser(String email) throws Exception {
        mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isAccepted());
        MvcResult login = mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isOk()).andReturn();
        attempts.deleteAll();
        return json(login).get("accessToken").asText();
    }

    private JsonNode json(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsByteArray());
    }
}
