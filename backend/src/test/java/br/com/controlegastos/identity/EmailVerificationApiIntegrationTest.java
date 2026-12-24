package br.com.controlegastos.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.identity.application.PasswordResetMailSender;
import br.com.controlegastos.identity.application.UserDirectory;
import br.com.controlegastos.identity.infrastructure.AuthAttemptRepository;
import br.com.controlegastos.identity.infrastructure.UserAccountRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.core.task.TaskDecorator;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = "app.auth.password-reset.public-url=https://gastos.example.com")
@AutoConfigureMockMvc
@Testcontainers
@Import(EmailVerificationApiIntegrationTest.MailConfiguration.class)
class EmailVerificationApiIntegrationTest {

    private static final String PASSWORD = "frase segura de teste";
    private static final AtomicInteger PENDING_TASKS = new AtomicInteger();
    private static volatile Thread testThread;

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
    @Autowired UserAccountRepository users;
    @Autowired UserDirectory directory;
    @Autowired AuthAttemptRepository attempts;
    @Autowired JdbcTemplate jdbc;
    @Autowired CapturingMailSender mail;

    @BeforeEach
    void resetState() {
        testThread = Thread.currentThread();
        attempts.deleteAll();
        mail.clear();
    }

    @Test
    @DisplayName("conta nova recebe um link de uso único, com hash no banco e validade de 24 horas")
    void cadastroEnviaLinkDeConfirmacao() throws Exception {
        String email = novoEmail();

        register(email);

        assertThat(mail.recipients).containsExactly(email);
        assertThat(mail.urls.getFirst()).startsWith("https://gastos.example.com/verificar-email#token=");
        assertThat(jdbc.queryForObject("select token_hash from email_verification_token where user_id = ?",
                String.class, userId(email))).isNotEqualTo(mail.lastToken());
        assertThat(jdbc.queryForObject(
                "select extract(epoch from (expires_at - created_at))::bigint from email_verification_token where user_id = ?",
                Long.class, userId(email))).isEqualTo(24 * 60 * 60);
    }

    @Test
    @DisplayName("o cadastro responde sem esperar o envio, para o tempo não revelar se o e-mail existe")
    void cadastroNaoEsperaOEnvio() throws Exception {
        String email = novoEmail();
        CountDownLatch gate = new CountDownLatch(1);
        mail.gate = gate;

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new Credentials(email, PASSWORD))))
                .andExpect(status().isAccepted());

        assertThat(mail.recipients).isEmpty();
        gate.countDown();
        awaitMail();
        assertThat(mail.recipients).containsExactly(email);
    }

    @Test
    @DisplayName("cadastro com e-mail existente responde igual e não envia link")
    void emailJaCadastradoNaoRecebeLink() throws Exception {
        String email = novoEmail();
        String first = register(email).andReturn().getResponse().getContentAsString();
        mail.clear();

        String second = register(email).andReturn().getResponse().getContentAsString();

        assertThat(second).isEqualTo(first);
        assertThat(mail.recipients).isEmpty();
    }

    @Test
    @DisplayName("falha de envio não desfaz o cadastro e a conta pede reenvio")
    void falhaDeEnvioMantemAConta() throws Exception {
        String email = novoEmail();
        mail.failNext = true;

        register(email);

        assertThat(users.findByEmailNormalized(email)).isPresent();
        resend(login(email)).andExpect(status().isAccepted());
        assertThat(mail.recipients).containsExactly(email);
    }

    @Test
    @DisplayName("o titular confirma com token válido e passa a poder ser convidado")
    void titularConfirma() throws Exception {
        String email = novoEmail();
        register(email);
        String session = login(email);
        assertThat(directory.findVerifiedByEmail(email)).isEmpty();

        confirm(session, mail.lastToken()).andExpect(status().isNoContent());

        assertThat(directory.findVerifiedByEmail(email)).isPresent();
        mockMvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + session))
                .andExpect(jsonPath("$.emailVerified").value(true));
    }

    @Test
    @DisplayName("sem sessão a confirmação e o reenvio respondem 401")
    void semSessaoRecusa() throws Exception {
        String email = novoEmail();
        register(email);
        String token = mail.lastToken();
        mail.clear();

        mockMvc.perform(post("/api/v1/auth/email-verification/confirm")
                        .contentType(MediaType.APPLICATION_JSON).content(json(new Confirmation(token))))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/auth/email-verification")).andExpect(status().isUnauthorized());

        assertThat(mail.recipients).isEmpty();
        assertThat(users.findByEmailNormalized(email).orElseThrow().emailVerifiedAt()).isNull();
    }

    @Test
    @DisplayName("sessão de outra conta é recusada e o token continua válido para o titular")
    void outraContaNaoConfirma() throws Exception {
        String email = novoEmail();
        register(email);
        String token = mail.lastToken();
        String other = novoEmail();
        register(other);

        assertInvalid(confirm(login(other), token));

        assertThat(users.findByEmailNormalized(email).orElseThrow().emailVerifiedAt()).isNull();
        assertThat(users.findByEmailNormalized(other).orElseThrow().emailVerifiedAt()).isNull();
        confirm(login(email), token).andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("token expirado é recusado")
    void tokenExpirado() throws Exception {
        String email = novoEmail();
        register(email);
        jdbc.update("update email_verification_token set created_at = now() - interval '25 hours', "
                + "expires_at = now() - interval '1 hour' where user_id = ?", userId(email));

        assertInvalid(confirm(login(email), mail.lastToken()));

        assertThat(users.findByEmailNormalized(email).orElseThrow().emailVerifiedAt()).isNull();
    }

    @Test
    @DisplayName("token já usado é recusado")
    void tokenUsado() throws Exception {
        String email = novoEmail();
        register(email);
        String session = login(email);
        confirm(session, mail.lastToken()).andExpect(status().isNoContent());

        assertInvalid(confirm(session, mail.lastToken()));
    }

    @Test
    @DisplayName("um novo link substitui o anterior")
    void tokenSubstituido() throws Exception {
        String email = novoEmail();
        register(email);
        String first = mail.lastToken();
        String session = login(email);
        resend(session).andExpect(status().isAccepted());

        assertInvalid(confirm(session, first));
        confirm(session, mail.lastToken()).andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("token desconhecido é recusado")
    void tokenDesconhecido() throws Exception {
        String email = novoEmail();
        register(email);

        assertInvalid(confirm(login(email), "token-que-nao-existe"));
    }

    @Test
    @DisplayName("conta anterior à mudança, sem token, recebe um link válido no próprio e-mail")
    void contaAntigaPedeLink() throws Exception {
        String email = novoEmail();
        register(email);
        jdbc.update("delete from email_verification_token where user_id = ?", userId(email));
        mail.clear();
        String session = login(email);

        resend(session).andExpect(status().isAccepted());

        assertThat(mail.recipients).containsExactly(email);
        confirm(session, mail.lastToken()).andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("conta já verificada não recebe novo link")
    void contaVerificadaNaoRecebeLink() throws Exception {
        String email = novoEmail();
        register(email);
        String session = login(email);
        confirm(session, mail.lastToken()).andExpect(status().isNoContent());
        mail.clear();

        resend(session);

        assertThat(mail.recipients).isEmpty();
    }

    @Test
    @DisplayName("pedidos são limitados por conta, mesmo mudando de origem")
    void limitePorConta() throws Exception {
        String email = novoEmail();
        register(email);
        String session = login(email);
        mail.clear();

        for (int i = 0; i < 12; i++) {
            resend(session, "10.0.1." + i);
        }

        assertThat(mail.recipients).hasSizeBetween(1, 5);
    }

    @Test
    @DisplayName("pedidos são limitados por origem, mesmo mudando de conta")
    void limitePorOrigem() throws Exception {
        List<String> sessions = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            attempts.deleteAll();
            String email = novoEmail();
            register(email);
            sessions.add(login(email));
        }
        attempts.deleteAll();
        mail.clear();

        for (String session : sessions) {
            resend(session, "10.0.2.1");
        }

        assertThat(mail.recipients).hasSizeBetween(1, 5);
    }

    @Test
    @DisplayName("conta não verificada continua entrando")
    void loginSemConfirmar() throws Exception {
        String email = novoEmail();
        register(email);

        assertThat(login(email)).isNotBlank();
    }

    private static String novoEmail() {
        return "verificacao-" + UUID.randomUUID() + "@example.com";
    }

    private UUID userId(String email) {
        return users.findByEmailNormalized(email).orElseThrow().id();
    }

    /** O envio sai da thread da requisição: espera as tarefas em andamento terminarem. */
    private static void awaitMail() throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        while (PENDING_TASKS.get() > 0) {
            assertThat(System.nanoTime()).as("envio não terminou").isLessThan(deadline);
            Thread.sleep(5);
        }
    }

    private ResultActions register(String email) throws Exception {
        ResultActions result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new Credentials(email, PASSWORD))))
                .andExpect(status().isAccepted());
        awaitMail();
        return result;
    }

    private String login(String email) throws Exception {
        byte[] body = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new Credentials(email, PASSWORD))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        return objectMapper.readTree(body).get("accessToken").asText();
    }

    private ResultActions resend(String session) throws Exception {
        ResultActions result = mockMvc.perform(
                post("/api/v1/auth/email-verification").header("Authorization", "Bearer " + session));
        awaitMail();
        return result;
    }

    private ResultActions resend(String session, String remoteAddress) throws Exception {
        ResultActions result = mockMvc.perform(post("/api/v1/auth/email-verification")
                .header("Authorization", "Bearer " + session)
                .with(request -> {
                    request.setRemoteAddr(remoteAddress);
                    return request;
                }));
        awaitMail();
        return result;
    }

    private ResultActions confirm(String session, String token) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/email-verification/confirm")
                .header("Authorization", "Bearer " + session)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(new Confirmation(token))));
    }

    private static void assertInvalid(ResultActions result) throws Exception {
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("EMAIL_VERIFICATION_INVALID"));
    }

    private String json(Object body) throws Exception {
        return objectMapper.writeValueAsString(body);
    }

    private record Credentials(String email, String password) { }
    private record Confirmation(String token) { }

    @TestConfiguration
    static class MailConfiguration {
        @Bean
        @Primary
        CapturingMailSender capturingMailSender() {
            return new CapturingMailSender();
        }

        /**
         * Conta, desde a submissão (sem corrida com o início da thread), só as tarefas pedidas pela thread do
         * teste: o Boot aplica o decorator também ao agendador, cujas tarefas não terminam.
         */
        @Bean
        TaskDecorator pendingTaskCounter() {
            return task -> {
                if (Thread.currentThread() != testThread) return task;
                PENDING_TASKS.incrementAndGet();
                return () -> {
                    try {
                        task.run();
                    } finally {
                        PENDING_TASKS.decrementAndGet();
                    }
                };
            };
        }
    }

    static class CapturingMailSender implements PasswordResetMailSender {
        final List<String> recipients = new ArrayList<>();
        final List<String> urls = new ArrayList<>();
        boolean failNext;
        volatile CountDownLatch gate;

        @Override
        public void sendEmailVerification(String recipient, String url) {
            CountDownLatch blocked = gate;
            if (blocked != null) {
                try {
                    // Com envio síncrono o cadastro ficaria preso aqui até o limite.
                    blocked.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                }
            }
            if (failNext) {
                failNext = false;
                throw new IllegalStateException("SMTP indisponível");
            }
            recipients.add(recipient);
            urls.add(url);
        }

        @Override
        public void sendPasswordReset(String recipient, String url) {
        }

        @Override
        public void sendPasswordChanged(String recipient) {
        }

        String lastToken() {
            String url = urls.getLast();
            return url.substring(url.indexOf("token=") + 6);
        }

        void clear() {
            recipients.clear();
            urls.clear();
            failNext = false;
            gate = null;
        }
    }
}
