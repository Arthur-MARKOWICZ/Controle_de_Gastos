package br.com.controlegastos.privacy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.identity.application.OAuthProviderClient;
import br.com.controlegastos.identity.domain.OAuthProvider;
import br.com.controlegastos.identity.infrastructure.AuthAttemptRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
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
class AccountErasureReauthApiIntegrationTest {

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
        registry.add("app.oauth.web-base-url", () -> "https://app.example.com");
    }

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired AuthAttemptRepository authAttempts;
    @Autowired JdbcTemplate jdbc;

    @MockitoBean OAuthProviderClient googleOAuthClient;
    @MockitoBean OAuthProviderClient githubOAuthClient;

    @BeforeEach
    void reset() {
        authAttempts.deleteAll();
        jdbc.update("DELETE FROM oauth_reauth_proof");
        when(googleOAuthClient.provider()).thenReturn(OAuthProvider.GOOGLE);
        when(githubOAuthClient.provider()).thenReturn(OAuthProvider.GITHUB);
        when(googleOAuthClient.authorizationUrl(any()))
                .thenAnswer(invocation -> "https://accounts.google.com/authorize?state=" + invocation.getArgument(0));
        when(githubOAuthClient.authorizationUrl(any()))
                .thenAnswer(invocation -> "https://github.com/login/oauth/authorize?state=" + invocation.getArgument(0));
    }

    @Test
    @DisplayName("exclusão sem sessão responde 401")
    void exclusaoSemSessao() throws Exception {
        mockMvc.perform(delete("/api/v1/privacy/account")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"x\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("reauth-url sem sessão responde 401")
    void reauthUrlSemSessao() throws Exception {
        mockMvc.perform(post("/api/v1/auth/oauth/google/reauth-url")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("conta social exclui com reauthToken Google da sessão atual")
    void exclusaoSocialGoogle() throws Exception {
        SocialSession session = socialSession("social-google@example.com", OAuthProvider.GOOGLE, "google-social-1");
        String token = completeWebReauth(session, "google", "google-social-1", "social-google@example.com");

        erase(session.accessToken(), Map.of("reauthToken", token)).andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("SELECT status FROM user_account WHERE id = ?", String.class, session.userId()))
                .isEqualTo("DELETED");
    }

    @Test
    @DisplayName("conta social exclui com reauthToken GitHub da sessão atual")
    void exclusaoSocialGithub() throws Exception {
        SocialSession session = socialSession("social-github@example.com", OAuthProvider.GITHUB, "github-social-1");
        String token = completeWebReauth(session, "github", "github-social-1", "social-github@example.com");

        erase(session.accessToken(), Map.of("reauthToken", token)).andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("reauthToken inválido responde 401 e preserva a conta")
    void reauthInvalido() throws Exception {
        SocialSession session = socialSession("social-invalido@example.com", OAuthProvider.GOOGLE, "google-social-inv");

        erase(session.accessToken(), Map.of("reauthToken", "nao-existe")).andExpect(status().isUnauthorized());
        assertThat(jdbc.queryForObject("SELECT status FROM user_account WHERE id = ?", String.class, session.userId()))
                .isEqualTo("ACTIVE");
    }

    @Test
    @DisplayName("reauthToken expirado responde 401")
    void reauthExpirado() throws Exception {
        SocialSession session = socialSession("social-exp@example.com", OAuthProvider.GOOGLE, "google-social-exp");
        String raw = "token-expirado";
        jdbc.update("""
                INSERT INTO oauth_reauth_proof(id, user_id, session_id, token_hash, created_at, expires_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), session.userId(), session.sessionId(), sha256(raw),
                Timestamp.from(Instant.now().minusSeconds(600)), Timestamp.from(Instant.now().minusSeconds(10)));

        erase(session.accessToken(), Map.of("reauthToken", raw)).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("reauthToken reutilizado responde 401")
    void reauthReplay() throws Exception {
        SocialSession session = socialSession("social-replay@example.com", OAuthProvider.GOOGLE, "google-social-replay");
        String token = completeWebReauth(session, "google", "google-social-replay", "social-replay@example.com");
        erase(session.accessToken(), Map.of("reauthToken", token)).andExpect(status().isNoContent());

        erase(session.accessToken(), Map.of("reauthToken", token)).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("reauthToken de outro usuário responde 401")
    void reauthOutroUsuario() throws Exception {
        SocialSession owner = socialSession("social-dono@example.com", OAuthProvider.GOOGLE, "google-social-dono");
        SocialSession other = socialSession("social-outro@example.com", OAuthProvider.GOOGLE, "google-social-outro");
        String token = completeWebReauth(owner, "google", "google-social-dono", "social-dono@example.com");

        erase(other.accessToken(), Map.of("reauthToken", token)).andExpect(status().isUnauthorized());
        assertThat(jdbc.queryForObject("SELECT status FROM user_account WHERE id = ?", String.class, other.userId()))
                .isEqualTo("ACTIVE");
    }

    @Test
    @DisplayName("reauthToken de outra sessão responde 401")
    void reauthOutraSessao() throws Exception {
        SocialSession first = socialSession("social-sessao@example.com", OAuthProvider.GOOGLE, "google-social-sessao");
        String token = completeWebReauth(first, "google", "google-social-sessao", "social-sessao@example.com");
        String secondAccess = oauthLogin("google", "google-social-sessao", "social-sessao@example.com");

        erase(secondAccess, Map.of("reauthToken", token)).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("conta com senha continua exigindo senha")
    void contaComSenhaUsaSenha() throws Exception {
        String access = registerAndLogin("com-senha@example.com");
        erase(access, Map.of("password", PASSWORD)).andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("conta com senha recusa exclusão só com reauthToken")
    void contaComSenhaRecusaReauth() throws Exception {
        String access = registerAndLogin("com-senha-reauth@example.com");
        erase(access, Map.of("reauthToken", "qualquer")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("callback REAUTH com state inválido não emite prova")
    void csrfStateInvalido() throws Exception {
        mockMvc.perform(get("/api/v1/auth/oauth/google/callback")
                        .param("code", "x")
                        .param("state", "state-invalido"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", "https://app.example.com/oauth/callback?error=oauth_failed"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM oauth_reauth_proof", Integer.class)).isZero();
    }

    @Test
    @DisplayName("handoff mobile de reauth devolve reauthToken sem nova sessão")
    void handoffMobileReauth() throws Exception {
        SocialSession session = socialSession("social-mobile@example.com", OAuthProvider.GOOGLE, "google-social-mobile");
        when(googleOAuthClient.exchangeCode("reauth-mobile")).thenReturn("access-mobile");
        when(googleOAuthClient.fetchProfile("access-mobile"))
                .thenReturn(new OAuthProviderClient.ProviderProfile("google-social-mobile", "social-mobile@example.com", true));

        String authorize = mockMvc.perform(post("/api/v1/auth/oauth/google/reauth-url")
                        .header("Authorization", "Bearer " + session.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"client\":\"mobile\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String state = extractState(objectMapper.readTree(authorize).get("authorizationUrl").asText());
        MvcResult callback = mockMvc.perform(get("/api/v1/auth/oauth/google/callback")
                        .param("code", "reauth-mobile")
                        .param("state", state))
                .andExpect(status().is3xxRedirection())
                .andReturn();
        String location = callback.getResponse().getHeader("Location");
        assertThat(location).contains("reauthCode=");
        String reauthCode = location.substring(location.indexOf("reauthCode=") + "reauthCode=".length());

        mockMvc.perform(post("/api/v1/auth/oauth/mobile-reauth-handoff")
                        .header("Authorization", "Bearer " + session.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("code", reauthCode))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reauthToken").isNotEmpty())
                .andExpect(jsonPath("$.accessToken").doesNotExist());
    }

    @Test
    @DisplayName("handoff mobile de reauth sem sessão responde 401")
    void handoffMobileSemSessao() throws Exception {
        mockMvc.perform(post("/api/v1/auth/oauth/mobile-reauth-handoff")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"abc\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("callback REAUTH web com identidade divergente volta para Configurações")
    void reauthWebIdentidadeDivergente() throws Exception {
        SocialSession session = socialSession("social-mismatch@example.com", OAuthProvider.GOOGLE, "google-social-mismatch");
        when(googleOAuthClient.exchangeCode("reauth-mismatch")).thenReturn("access-mismatch");
        when(googleOAuthClient.fetchProfile("access-mismatch"))
                .thenReturn(new OAuthProviderClient.ProviderProfile("google-outra-conta", "outra@example.com", true));
        String authorize = mockMvc.perform(post("/api/v1/auth/oauth/google/reauth-url")
                        .header("Authorization", "Bearer " + session.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String state = extractState(objectMapper.readTree(authorize).get("authorizationUrl").asText());

        mockMvc.perform(get("/api/v1/auth/oauth/google/callback")
                        .param("code", "reauth-mismatch")
                        .param("state", state))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", "https://app.example.com/configuracoes?reauthError=oauth_failed"));
    }

    @Test
    @DisplayName("callback REAUTH mobile com identidade divergente volta pelo App Link")
    void reauthMobileIdentidadeDivergente() throws Exception {
        SocialSession session = socialSession("social-mismatch-m@example.com", OAuthProvider.GOOGLE, "google-social-mismatch-m");
        when(googleOAuthClient.exchangeCode("reauth-mismatch-m")).thenReturn("access-mismatch-m");
        when(googleOAuthClient.fetchProfile("access-mismatch-m"))
                .thenReturn(new OAuthProviderClient.ProviderProfile("google-outra-mobile", "outra-m@example.com", true));
        String authorize = mockMvc.perform(post("/api/v1/auth/oauth/google/reauth-url")
                        .header("Authorization", "Bearer " + session.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"client\":\"mobile\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String state = extractState(objectMapper.readTree(authorize).get("authorizationUrl").asText());

        MvcResult callback = mockMvc.perform(get("/api/v1/auth/oauth/google/callback")
                        .param("code", "reauth-mismatch-m")
                        .param("state", state))
                .andExpect(status().is3xxRedirection())
                .andReturn();
        assertThat(callback.getResponse().getHeader("Location"))
                .isEqualTo("http://localhost:8080/app/oauth/callback?error=oauth_failed");
    }

    @Test
    @DisplayName("cinco falhas no handoff mobile de reauth bloqueiam com 429")
    void rateLimitHandoffReauth() throws Exception {
        SocialSession session = socialSession("social-rl-handoff@example.com", OAuthProvider.GOOGLE, "google-social-rl");
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(post("/api/v1/auth/oauth/mobile-reauth-handoff")
                            .header("Authorization", "Bearer " + session.accessToken())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"code\":\"codigo-ruim-" + i + "\"}"))
                    .andExpect(status().isUnauthorized());
        }
        mockMvc.perform(post("/api/v1/auth/oauth/mobile-reauth-handoff")
                        .header("Authorization", "Bearer " + session.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"codigo-ruim-final\"}"))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    @DisplayName("rate limit do callback OAuth bloqueia reauth após falhas")
    void rateLimitCallback() throws Exception {
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(get("/api/v1/auth/oauth/google/callback")
                            .param("code", "x")
                            .param("state", "ruim-" + i))
                    .andExpect(status().is3xxRedirection());
        }
        mockMvc.perform(get("/api/v1/auth/oauth/google/callback")
                        .param("code", "x")
                        .param("state", "ruim-final"))
                .andExpect(status().isTooManyRequests());
    }

    private String completeWebReauth(SocialSession session, String provider, String providerUserId, String email)
            throws Exception {
        OAuthProviderClient client = "github".equals(provider) ? githubOAuthClient : googleOAuthClient;
        when(client.exchangeCode("reauth-code")).thenReturn("access-" + provider);
        when(client.fetchProfile("access-" + provider))
                .thenReturn(new OAuthProviderClient.ProviderProfile(providerUserId, email, true));
        String authorize = mockMvc.perform(post("/api/v1/auth/oauth/" + provider + "/reauth-url")
                        .header("Authorization", "Bearer " + session.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String state = extractState(objectMapper.readTree(authorize).get("authorizationUrl").asText());
        MvcResult callback = mockMvc.perform(get("/api/v1/auth/oauth/" + provider + "/callback")
                        .param("code", "reauth-code")
                        .param("state", state))
                .andExpect(status().is3xxRedirection())
                .andReturn();
        String location = callback.getResponse().getHeader("Location");
        assertThat(location).startsWith("https://app.example.com/configuracoes?reauthToken=");
        return location.substring(location.indexOf("reauthToken=") + "reauthToken=".length());
    }

    private SocialSession socialSession(String email, OAuthProvider provider, String providerUserId) throws Exception {
        String access = oauthLogin(provider.name().toLowerCase(), providerUserId, email);
        UUID userId = jdbc.queryForObject("SELECT id FROM user_account WHERE email_normalized = ?", UUID.class, email);
        UUID sessionId = jdbc.queryForObject(
                "SELECT id FROM auth_session WHERE user_id = ? ORDER BY created_at DESC LIMIT 1", UUID.class, userId);
        return new SocialSession(access, userId, sessionId);
    }

    private String oauthLogin(String provider, String providerUserId, String email) throws Exception {
        OAuthProviderClient client = "github".equals(provider) ? githubOAuthClient : googleOAuthClient;
        when(client.exchangeCode("login-" + providerUserId)).thenReturn("tok-" + providerUserId);
        when(client.fetchProfile("tok-" + providerUserId))
                .thenReturn(new OAuthProviderClient.ProviderProfile(providerUserId, email, true));
        String authorize = mockMvc.perform(post("/api/v1/auth/oauth/" + provider + "/authorize-url"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String state = extractState(objectMapper.readTree(authorize).get("authorizationUrl").asText());
        MvcResult callback = mockMvc.perform(get("/api/v1/auth/oauth/" + provider + "/callback")
                        .param("code", "login-" + providerUserId)
                        .param("state", state))
                .andExpect(status().is3xxRedirection())
                .andReturn();
        String cookie = callback.getResponse().getCookie("refresh_token").getValue();
        MvcResult refresh = mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(callback.getResponse().getCookie("refresh_token")))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode body = objectMapper.readTree(refresh.getResponse().getContentAsByteArray());
        return body.get("accessToken").asText();
    }

    private String registerAndLogin(String email) throws Exception {
        String credentials = objectMapper.writeValueAsString(Map.of("email", email, "password", PASSWORD));
        mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content(credentials))
                .andExpect(status().isAccepted());
        MvcResult login = mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(credentials))
                .andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(login.getResponse().getContentAsByteArray()).get("accessToken").asText();
    }

    private org.springframework.test.web.servlet.ResultActions erase(String token, Object body) throws Exception {
        return mockMvc.perform(delete("/api/v1/privacy/account")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)));
    }

    private static String extractState(String url) {
        Matcher matcher = Pattern.compile("state=([^&]+)").matcher(url);
        if (!matcher.find()) {
            throw new IllegalStateException("state ausente");
        }
        return matcher.group(1);
    }

    private static String sha256(String raw) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private record SocialSession(String accessToken, UUID userId, UUID sessionId) {
    }
}
