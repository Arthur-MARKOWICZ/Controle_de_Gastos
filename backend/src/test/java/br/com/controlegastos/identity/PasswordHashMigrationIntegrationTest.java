package br.com.controlegastos.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.identity.application.PasswordResetMailSender;
import br.com.controlegastos.identity.application.SessionService;
import br.com.controlegastos.identity.infrastructure.AuthAttemptRepository;
import dev.samstevens.totp.code.CodeGenerator;
import dev.samstevens.totp.code.DefaultCodeGenerator;
import dev.samstevens.totp.code.HashingAlgorithm;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = "app.auth.password-reset.public-url=https://gastos.example.com")
@AutoConfigureMockMvc
@Testcontainers
@Import(PasswordHashMigrationIntegrationTest.MailConfiguration.class)
class PasswordHashMigrationIntegrationTest {

    private static final String PASSWORD = "frase segura de teste";
    private static final String NEW_PASSWORD = "nova frase segura de teste";
    private static final BCryptPasswordEncoder LEGACY_BCRYPT = new BCryptPasswordEncoder(12);
    private static final CodeGenerator CODE_GENERATOR = new DefaultCodeGenerator(HashingAlgorithm.SHA1, 6);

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
    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired SessionService sessions;
    @Autowired CapturingMailSender mail;

    @BeforeEach
    void resetState() {
        attempts.deleteAll();
        mail.clear();
    }

    @Test
    @DisplayName("cadastro grava hash Argon2id com os parâmetros do ADR-0005")
    void cadastroGravaArgon2id() throws Exception {
        register("argon-cadastro@example.com", PASSWORD);

        assertArgon2id(storedHash("argon-cadastro@example.com"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"$2a$", "$2b$", "$2y$"})
    @DisplayName("login com BCrypt legado autentica e regrava Argon2id")
    void loginComBcryptLegadoMigraHash(String prefix) throws Exception {
        String email = "legado-" + prefix.charAt(2) + "@example.com";
        register(email, PASSWORD);
        overwriteHash(email, withPrefix(LEGACY_BCRYPT.encode(PASSWORD), prefix));
        Instant changedAtBefore = passwordChangedAt(email);

        login(email, PASSWORD);

        assertArgon2id(storedHash(email));
        assertThat(passwordChangedAt(email)).isEqualTo(changedAtBefore);
        login(email, PASSWORD);
        String afterSecondLogin = storedHash(email);
        assertArgon2id(afterSecondLogin);
        login(email, PASSWORD);
        assertThat(storedHash(email)).isEqualTo(afterSecondLogin);
    }

    @Test
    @DisplayName("login seguinte com Argon2id não regrava o hash")
    void loginArgon2idNaoRegravaHash() throws Exception {
        String email = "argon-estavel@example.com";
        register(email, PASSWORD);
        login(email, PASSWORD);
        String current = storedHash(email);

        login(email, PASSWORD);

        assertThat(storedHash(email)).isEqualTo(current);
        assertArgon2id(current);
    }

    @Test
    @DisplayName("senha errada não migra hash BCrypt legado")
    void senhaErradaNaoMigraHash() throws Exception {
        String email = "legado-senha-errada@example.com";
        register(email, PASSWORD);
        String legacy = LEGACY_BCRYPT.encode(PASSWORD);
        overwriteHash(email, legacy);

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(credentials(email, "senha totalmente errada")))
                .andExpect(status().isUnauthorized());

        assertThat(storedHash(email)).isEqualTo(legacy);
    }

    @Test
    @DisplayName("login com MFA e hash legado regrava Argon2id já na etapa da senha")
    void loginComMfaMigraHashNaEtapaDaSenha() throws Exception {
        String email = "legado-mfa@example.com";
        register(email, PASSWORD);
        String accessToken = login(email, PASSWORD);
        String manualEntryKey = enroll(accessToken);
        confirmEnrollment(accessToken, manualEntryKey);
        overwriteHash(email, LEGACY_BCRYPT.encode(PASSWORD));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(credentials(email, PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mfaRequired").value(true))
                .andExpect(jsonPath("$.challengeId").isNotEmpty());

        assertArgon2id(storedHash(email));
    }

    @Test
    @DisplayName("redefinição de senha grava Argon2id")
    void redefinicaoGravaArgon2id() throws Exception {
        String email = "argon-reset@example.com";
        register(email, PASSWORD);
        mockMvc.perform(post("/api/v1/auth/password-reset-requests")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email))))
                .andExpect(status().isAccepted());

        mockMvc.perform(post("/api/v1/auth/password-resets")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "token", mail.rawToken(),
                                "newPassword", NEW_PASSWORD))))
                .andExpect(status().isNoContent());

        assertArgon2id(storedHash(email));
        login(email, NEW_PASSWORD);
    }

    @Test
    @DisplayName("definição de senha em conta social grava Argon2id")
    void definicaoDeSenhaGravaArgon2id() throws Exception {
        String email = "argon-social@example.com";
        String accessToken = createProviderOnlyAccountAndLogin(email);

        mockMvc.perform(post("/api/v1/auth/password")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("password", PASSWORD))))
                .andExpect(status().isNoContent());

        assertArgon2id(storedHash(email));
        login(email, PASSWORD);
    }

    @Test
    @DisplayName("início de MFA aceita senha com hash BCrypt legado")
    void mfaAceitaHashBcryptLegado() throws Exception {
        String email = "legado-mfa-enroll@example.com";
        register(email, PASSWORD);
        String accessToken = login(email, PASSWORD);
        overwriteHash(email, LEGACY_BCRYPT.encode(PASSWORD));

        mockMvc.perform(post("/api/v1/mfa/enroll")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("password", PASSWORD))))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("início de MFA aceita senha com hash Argon2id")
    void mfaAceitaHashArgon2id() throws Exception {
        String email = "argon-mfa-enroll@example.com";
        register(email, PASSWORD);
        String accessToken = login(email, PASSWORD);

        mockMvc.perform(post("/api/v1/mfa/enroll")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("password", PASSWORD))))
                .andExpect(status().isOk());
        assertArgon2id(storedHash(email));
    }

    @Test
    @DisplayName("encerramento de conta aceita senha com hash BCrypt legado")
    void encerramentoAceitaHashBcryptLegado() throws Exception {
        String email = "legado-encerrar@example.com";
        register(email, PASSWORD);
        String accessToken = login(email, PASSWORD);
        overwriteHash(email, LEGACY_BCRYPT.encode(PASSWORD));

        mockMvc.perform(delete("/api/v1/privacy/account")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("password", PASSWORD))))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("encerramento de conta aceita senha com hash Argon2id")
    void encerramentoAceitaHashArgon2id() throws Exception {
        String email = "argon-encerrar@example.com";
        register(email, PASSWORD);
        String accessToken = login(email, PASSWORD);

        mockMvc.perform(delete("/api/v1/privacy/account")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("password", PASSWORD))))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("após login com hash legado, definir senha de novo responde conflito e o hash já é Argon2id")
    void loginComHashLegadoMigraERecusaDefinirSenhaDuplicada() throws Exception {
        String email = "legado-sessao@example.com";
        register(email, PASSWORD);
        overwriteHash(email, withPrefix(LEGACY_BCRYPT.encode(PASSWORD), "$2b$"));
        String accessToken = login(email, PASSWORD);

        mockMvc.perform(post("/api/v1/auth/password")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("password", "outra frase segura"))))
                .andExpect(status().isConflict());
        assertArgon2id(storedHash(email));
    }

    private void register(String email, String password) throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(credentials(email, password)))
                .andExpect(status().isAccepted());
    }

    private String login(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(credentials(email, password)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsByteArray());
        return body.get("accessToken").asText();
    }

    private String enroll(String accessToken) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/mfa/enroll")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsByteArray())
                .get("manualEntryKey").asText();
    }

    private void confirmEnrollment(String accessToken, String manualEntryKey) throws Exception {
        long counter = Math.floorDiv(Instant.now().getEpochSecond(), 30);
        String code = CODE_GENERATOR.generate(manualEntryKey, counter);
        mockMvc.perform(post("/api/v1/mfa/enroll/confirm")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("code", code))))
                .andExpect(status().isOk());
    }

    private String createProviderOnlyAccountAndLogin(String email) {
        UUID userId = UUID.randomUUID();
        Timestamp now = Timestamp.from(Instant.now());
        jdbcTemplate.update(
                "INSERT INTO user_account (id, email_normalized, status, created_at, updated_at) "
                        + "VALUES (?, ?, 'ACTIVE', ?, ?)",
                userId, email, now, now);
        jdbcTemplate.update(
                "INSERT INTO totp_credential (user_id, status, created_at, updated_at) VALUES (?, 'DISABLED', ?, ?)",
                userId, now, now);
        jdbcTemplate.update(
                "INSERT INTO identity_provider_link (id, user_id, provider, provider_user_id, provider_email, linked_at) "
                        + "VALUES (?, ?, 'GOOGLE', ?, ?, ?)",
                UUID.randomUUID(), userId, "google-" + userId, email, now);
        return sessions.start(userId).accessToken();
    }

    private void overwriteHash(String email, String hash) {
        jdbcTemplate.update("UPDATE user_account SET password_hash = ? WHERE email_normalized = ?", hash, email);
    }

    private String storedHash(String email) {
        return jdbcTemplate.queryForObject(
                "SELECT password_hash FROM user_account WHERE email_normalized = ?", String.class, email);
    }

    private Instant passwordChangedAt(String email) {
        return jdbcTemplate.queryForObject(
                "SELECT password_changed_at FROM user_account WHERE email_normalized = ?",
                Instant.class,
                email);
    }

    private static void assertArgon2id(String hash) {
        assertThat(hash).startsWith("$argon2id$");
        assertThat(hash).contains("m=19456");
        assertThat(hash).contains("t=2");
        assertThat(hash).contains("p=1");
        assertThat(hash).doesNotContain(PASSWORD);
    }

    private static String withPrefix(String bcryptHash, String prefix) {
        return prefix + bcryptHash.substring(4);
    }

    private String credentials(String email, String password) throws Exception {
        return objectMapper.writeValueAsString(Map.of("email", email, "password", password));
    }

    @TestConfiguration
    static class MailConfiguration {
        @Bean
        @Primary
        CapturingMailSender capturingMailSender() {
            return new CapturingMailSender();
        }
    }

    static class CapturingMailSender implements PasswordResetMailSender {
        private final AtomicReference<String> resetUrl = new AtomicReference<>();

        @Override
        public void sendPasswordReset(String recipient, String url) {
            resetUrl.set(url);
        }

        @Override
        public void sendEmailVerification(String recipient, String url) {
        }

        @Override
        public void sendPasswordChanged(String recipient) {
        }

        String rawToken() {
            return resetUrl.get().substring(resetUrl.get().indexOf("token=") + 6);
        }

        void clear() {
            resetUrl.set(null);
        }
    }
}
