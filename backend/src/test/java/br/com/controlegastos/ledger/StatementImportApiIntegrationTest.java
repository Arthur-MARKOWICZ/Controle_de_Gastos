package br.com.controlegastos.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.identity.infrastructure.AuthAttemptRepository;
import br.com.controlegastos.support.FixedClockTestConfiguration;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.util.unit.DataSize;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Import(FixedClockTestConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class StatementImportApiIntegrationTest {

    private static final String PASSWORD = "frase segura de teste";
    private static final String HEADER = "data;descrição;valor\n";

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
    @Autowired Environment environment;

    @BeforeEach
    void resetRateLimits() {
        authAttempts.deleteAll();
    }

    @Test
    void semSessaoResponde401() throws Exception {
        mockMvc.perform(multipart("/api/v1/imports/preview")
                        .file(file(HEADER + "01/09/2026;Mercado;-1,00\n"))
                        .param("source", "STATEMENT"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/imports").contentType(MediaType.APPLICATION_JSON).content("{\"lines\":[]}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void previewDevolveLinhasComSituacaoENaoGravaLancamento() throws Exception {
        User user = newUser("imp-preview");

        JsonNode lines = preview(user, HEADER
                + "01/09/2026;Padaria;-12,50\n"
                + "02/09/2026;Salário;3.000,00\n"
                + "03/09/2026;Quebrada;-1,234\n", "STATEMENT");

        assertThat(lines.size()).isEqualTo(3);
        JsonNode first = lines.get(0);
        assertThat(first.get("status").asString()).isEqualTo("NEW");
        assertThat(first.get("occurredAt").asString()).isEqualTo("2026-09-01");
        assertThat(first.get("amount").asString()).isEqualTo("12.50");
        assertThat(first.get("description").asString()).isEqualTo("Padaria");
        assertThat(first.get("fingerprint").asString()).isNotBlank();
        assertThat(envelopeName(first.get("envelopeId").asString())).isEqualTo("Sem categoria");
        assertThat(lines.get(1).get("status").asString()).isEqualTo("IGNORED");
        assertThat(lines.get(2).get("status").asString()).isEqualTo("REJECTED");
        assertThat(lines.get(2).get("reason").asString()).isNotBlank();
        assertThat(entryCount(user)).isZero();
    }

    @Test
    void limitesDeMultipartMantemOArquivoEmMemoria() {
        assertThat(size("spring.servlet.multipart.max-file-size")).isEqualTo(DataSize.ofKilobytes(512));
        assertThat(size("spring.servlet.multipart.max-request-size")).isEqualTo(DataSize.ofKilobytes(600));
        assertThat(size("spring.servlet.multipart.file-size-threshold")).isEqualTo(DataSize.ofKilobytes(600));
    }

    @Test
    void recusaArquivoAcimaDe512KbInformandoOLimite() throws Exception {
        User user = newUser("imp-big");
        String content = HEADER + "01/09/2026;" + "x".repeat(520 * 1024) + ";-1,00\n";

        MvcResult result = mockMvc.perform(multipart("/api/v1/imports/preview")
                        .file(file(content)).param("source", "STATEMENT")
                        .header("Authorization", "Bearer " + user.token()))
                .andExpect(status().is(413))
                .andReturn();

        assertThat(result.getResponse().getContentAsString()).contains("512").doesNotContain("xxxxxxxxxx");
    }

    @Test
    void recusaMaisDe1000TransacoesEFormatoDesconhecidoSemExporConteudo() throws Exception {
        User user = newUser("imp-invalid");

        for (String content : List.of(
                HEADER + "01/09/2026;SEGREDO;-1,00\n".repeat(1001),
                "isto não é um extrato SEGREDO",
                HEADER)) {
            MvcResult result = mockMvc.perform(multipart("/api/v1/imports/preview")
                            .file(file(content)).param("source", "STATEMENT")
                            .header("Authorization", "Bearer " + user.token()))
                    .andExpect(status().isBadRequest())
                    .andReturn();
            assertThat(result.getResponse().getContentAsString()).doesNotContain("SEGREDO");
        }
        assertThat(entryCount(user)).isZero();
    }

    @Test
    void logsNaoTemNomeDoArquivoDescricaoNemValor(CapturedOutput output) throws Exception {
        User user = newUser("imp-log");
        int start = output.getAll().length();

        JsonNode lines = preview(user, HEADER + "01/09/2026;Descricao Sigilosa;-987,65\n", "STATEMENT");
        confirm(user, List.of(toConfirm(lines.get(0)))).andExpect(status().isOk());

        assertThat(output.getAll().substring(start))
                .doesNotContain("extrato-sigiloso.csv")
                .doesNotContain("Descricao Sigilosa")
                .doesNotContain("987.65")
                .doesNotContain("987,65");
    }

    @Test
    void sugereAVerbaMaisUsadaPelaDescricaoSemContarHistoricoAlheio() throws Exception {
        User user = newUser("imp-suggest");
        User other = newUser("imp-suggest-other");
        String food = createEnvelope(user, "Alimentação");
        String misc = createEnvelope(user, "Diversos");
        registerExpense(user, food, "10.00", "2026-08-01", "MERCADO X 0412");
        registerExpense(user, food, "11.00", "2026-08-02", "Mercado X 0413");
        registerExpense(user, misc, "12.00", "2026-08-03", "mercado x");
        registerExpense(other, createEnvelope(other, "Alheia"), "10.00", "2026-08-01", "Posto Y");

        JsonNode lines = preview(user, HEADER
                + "01/09/2026;Mercado X 0599;-1,00\n"
                + "01/09/2026;Posto Y;-2,00\n", "STATEMENT");

        assertThat(lines.get(0).get("envelopeId").asString()).isEqualTo(food);
        assertThat(envelopeName(lines.get(1).get("envelopeId").asString())).isEqualTo("Sem categoria");
    }

    @Test
    void confirmaSomenteAsLinhasEscolhidasNaVerbaEscolhidaCortandoADescricao() throws Exception {
        User user = newUser("imp-confirm");
        String chosen = createEnvelope(user, "Escolhida");
        JsonNode lines = preview(user, HEADER
                + "01/09/2026;" + "a".repeat(200) + ";-10,00\n"
                + "02/09/2026;Padaria;-20,00\n"
                + "03/09/2026;Fora;-30,00\n", "STATEMENT");
        Map<String, String> moved = toConfirm(lines.get(0));
        moved.put("envelopeId", chosen);

        JsonNode response = body(confirm(user, List.of(moved, toConfirm(lines.get(1))))
                .andExpect(status().isOk()).andReturn());

        assertThat(response.get("created").asInt()).isEqualTo(2);
        assertThat(response.get("skipped").asInt()).isZero();
        assertThat(entryCount(user)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM ledger_entry WHERE envelope_id = ? "
                        + "AND kind = 'EXPENSE' AND amount = 10.00 AND char_length(description) = 140",
                Integer.class, UUID.fromString(chosen))).isOne();
    }

    @Test
    void umaLinhaInvalidaNaoGravaNenhuma() throws Exception {
        User user = newUser("imp-atomic");
        JsonNode lines = preview(user, HEADER
                + "01/09/2026;Primeira;-10,00\n"
                + "02/09/2026;Segunda;-20,00\n", "STATEMENT");

        for (var invalid : List.of(
                Map.entry("amount", "0.00"),
                Map.entry("amount", "1.234"),
                Map.entry("occurredAt", "2026-09-20"),
                Map.entry("envelopeId", UUID.randomUUID().toString()))) {
            Map<String, String> bad = toConfirm(lines.get(1));
            bad.put(invalid.getKey(), invalid.getValue());

            confirm(user, List.of(toConfirm(lines.get(0)), bad)).andExpect(status().is4xxClientError());

            assertThat(entryCount(user)).as("linha com %s", invalid).isZero();
        }
    }

    @Test
    void participanteETerceiroNaoImportamEmVerbaAlheia() throws Exception {
        User owner = newUser("imp-owner");
        User participant = newUser("imp-participant");
        User stranger = newUser("imp-stranger");
        String shared = createEnvelope(owner, "Compartilhada");
        jdbc.update("INSERT INTO envelope_participant(envelope_id, user_id, added_at, added_by) VALUES (?, ?, ?, ?)",
                UUID.fromString(shared), userId(participant), Timestamp.from(Instant.now()), userId(owner));

        for (var attempt : List.of(Map.entry(participant, 403), Map.entry(stranger, 404))) {
            User user = attempt.getKey();
            Map<String, String> line = toConfirm(
                    preview(user, HEADER + "01/09/2026;Mercado;-10,00\n", "STATEMENT").get(0));
            line.put("envelopeId", shared);

            confirm(user, List.of(line)).andExpect(status().is(attempt.getValue()));

            assertThat(entryCount(user)).isZero();
        }
    }

    @Test
    void reimportarOMesmoArquivoNaoDuplicaMesmoComGastoExcluido() throws Exception {
        User user = newUser("imp-again");
        String content = HEADER + "01/09/2026;Café;-5,00\n01/09/2026;Café;-5,00\n";
        JsonNode lines = preview(user, content, "STATEMENT");
        List<Map<String, String>> request = List.of(toConfirm(lines.get(0)), toConfirm(lines.get(1)));
        confirm(user, request).andExpect(status().isOk());
        assertThat(entryCount(user)).isEqualTo(2);
        UUID deleted = jdbc.queryForList("SELECT id FROM ledger_entry WHERE owner_id = ?", UUID.class, userId(user))
                .getFirst();
        mockMvc.perform(delete("/api/v1/ledger/entries/{id}", deleted)
                        .header("Authorization", "Bearer " + user.token()))
                .andExpect(status().is2xxSuccessful());

        JsonNode again = preview(user, content, "STATEMENT");
        JsonNode response = body(confirm(user, request).andExpect(status().isOk()).andReturn());

        assertThat(again.get(0).get("status").asString()).isEqualTo("ALREADY_IMPORTED");
        assertThat(again.get(1).get("status").asString()).isEqualTo("ALREADY_IMPORTED");
        assertThat(response.get("created").asInt()).isZero();
        assertThat(response.get("skipped").asInt()).isEqualTo(2);
        assertThat(entryCount(user)).isEqualTo(2);
    }

    @Test
    void confirmacoesSimultaneasGravamCadaTransacaoNoMaximoUmaVez() throws Exception {
        User user = newUser("imp-race");
        JsonNode lines = preview(user, HEADER
                + "01/09/2026;Um;-1,00\n02/09/2026;Dois;-2,00\n03/09/2026;Três;-3,00\n", "STATEMENT");
        List<Map<String, String>> request =
                List.of(toConfirm(lines.get(0)), toConfirm(lines.get(1)), toConfirm(lines.get(2)));
        CyclicBarrier barrier = new CyclicBarrier(2);

        List<CompletableFuture<Integer>> calls = java.util.stream.IntStream.range(0, 2)
                .mapToObj(i -> CompletableFuture.supplyAsync(() -> {
                    try {
                        barrier.await();
                        return confirm(user, request).andReturn().getResponse().getStatus();
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                }))
                .toList();

        assertThat(calls.stream().map(CompletableFuture::join).toList()).allMatch(s -> s == 200 || s == 409);
        assertThat(entryCount(user)).isEqualTo(3);
    }

    @Test
    void pessoasDiferentesImportamTransacoesIdenticas() throws Exception {
        for (User user : List.of(newUser("imp-twin-a"), newUser("imp-twin-b"))) {
            JsonNode line = preview(user, HEADER + "01/09/2026;Mercado;-10,00\n", "STATEMENT").get(0);
            assertThat(line.get("status").asString()).isEqualTo("NEW");

            confirm(user, List.of(toConfirm(line))).andExpect(status().isOk());

            assertThat(entryCount(user)).isOne();
        }
    }

    @Test
    void gastoManualComMesmaDataEValorMarcaPossivelDuplicataMasPermiteConfirmar() throws Exception {
        User user = newUser("imp-manual");
        registerExpense(user, createEnvelope(user, "Manual"), "30.00", "2026-09-01", "Outra descrição");

        JsonNode line = preview(user, HEADER + "01/09/2026;Mercado;-30,00\n", "STATEMENT").get(0);
        assertThat(line.get("status").asString()).isEqualTo("POSSIBLE_DUPLICATE");

        confirm(user, List.of(toConfirm(line))).andExpect(status().isOk());
        assertThat(entryCount(user)).isEqualTo(2);
    }

    @Test
    void gastoImportadoEMovidoNaoERecriado() throws Exception {
        User user = newUser("imp-moved");
        String content = HEADER + "01/09/2026;Mercado;-10,00\n";
        JsonNode line = preview(user, content, "STATEMENT").get(0);
        confirm(user, List.of(toConfirm(line))).andExpect(status().isOk());
        UUID entry = jdbc.queryForObject("SELECT id FROM ledger_entry WHERE owner_id = ?", UUID.class, userId(user));
        mockMvc.perform(patch("/api/v1/ledger/entries/{id}", entry)
                        .header("Authorization", "Bearer " + user.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "envelopeId", createEnvelope(user, "Destino"),
                                "amount", Map.of("amount", "10.00", "currency", "BRL"),
                                "description", "Outra"))))
                .andExpect(status().isOk());

        assertThat(preview(user, content, "STATEMENT").get(0).get("status").asString())
                .isEqualTo("ALREADY_IMPORTED");
        confirm(user, List.of(toConfirm(line))).andExpect(status().isOk());
        assertThat(entryCount(user)).isOne();
    }

    @Test
    void verbaArquivadaERecusada() throws Exception {
        User user = newUser("imp-archived");
        String archived = createEnvelope(user, "Arquivada");
        mockMvc.perform(post("/api/v1/envelopes/{id}/archive", archived)
                        .header("Authorization", "Bearer " + user.token()))
                .andExpect(status().is2xxSuccessful());
        Map<String, String> line = toConfirm(preview(user, HEADER + "01/09/2026;Mercado;-10,00\n", "STATEMENT").get(0));
        line.put("envelopeId", archived);

        confirm(user, List.of(line)).andExpect(status().isNotFound());
        assertThat(entryCount(user)).isZero();
    }

    @Test
    void logsNoCaminhoDeErroNaoTemConteudoDoArquivo(CapturedOutput output) throws Exception {
        User user = newUser("imp-log-error");
        Map<String, String> line = toConfirm(
                preview(user, HEADER + "01/09/2026;Descricao Sigilosa;-987,65\n", "STATEMENT").get(0));
        int start = output.getAll().length();

        for (String content : List.of(
                "Descricao Sigilosa 987,65",
                HEADER + "01/09/2026;Descricao Sigilosa;-987,65\n".repeat(1001),
                HEADER + "Descricao Sigilosa".repeat(30_000))) {
            mockMvc.perform(multipart("/api/v1/imports/preview")
                            .file(file(content)).param("source", "STATEMENT")
                            .header("Authorization", "Bearer " + user.token()))
                    .andExpect(status().is4xxClientError());
        }
        line.put("occurredAt", "987,65 Descricao Sigilosa");
        confirm(user, List.of(line)).andExpect(status().isBadRequest());
        line.put("occurredAt", "2026-09-01");
        line.put("amount", "987,65");
        confirm(user, List.of(line)).andExpect(status().isBadRequest());

        assertThat(output.getAll().substring(start))
                .doesNotContain("extrato-sigiloso.csv")
                .doesNotContain("Descricao Sigilosa")
                .doesNotContain("987.65")
                .doesNotContain("987,65");
    }

    @Test
    void confirmaLoteDe1000LinhasDentroDoLimiteDeCorpoDoNginx() throws Exception {
        User user = newUser("imp-batch");
        StringBuilder content = new StringBuilder(HEADER);
        for (int i = 0; i < 1000; i++) {
            content.append("01/09/2026;Compra de teste ").append(i).append(" ").append("x".repeat(100))
                    .append(";-1,00\n");
        }
        List<Map<String, String>> request = new ArrayList<>();
        preview(user, content.toString(), "STATEMENT").forEach(line -> request.add(toConfirm(line)));
        assertThat(objectMapper.writeValueAsBytes(Map.of("lines", request)).length).isLessThan(1024 * 1024);

        long started = System.nanoTime();
        JsonNode response = body(confirm(user, request).andExpect(status().isOk()).andReturn());
        System.out.println("Confirmação de 1.000 linhas: " + Duration.ofNanos(System.nanoTime() - started).toMillis()
                + " ms");

        assertThat(response.get("created").asInt()).isEqualTo(1000);
        assertThat(entryCount(user)).isEqualTo(1000);
    }

    // ---- apoio

    private record User(String email, String token) {}

    private User newUser(String prefix) throws Exception {
        String email = prefix + "@example.com";
        String credentials = objectMapper.writeValueAsString(Map.of("email", email, "password", PASSWORD));
        mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content(credentials))
                .andExpect(status().isAccepted());
        MvcResult login = mockMvc
                .perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(credentials))
                .andExpect(status().isOk())
                .andReturn();
        User user = new User(email, body(login).get("accessToken").asString());
        mockMvc.perform(put("/api/v1/income")
                        .header("Authorization", "Bearer " + user.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":\"5000.00\"}"))
                .andExpect(status().isOk());
        return user;
    }

    private String createEnvelope(User user, String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/envelopes")
                        .header("Authorization", "Bearer " + user.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", name, "purpose", "LIMIT",
                                "baseAmount", Map.of("amount", "100.00", "currency", "BRL")))))
                .andExpect(status().isCreated())
                .andReturn();
        return body(result).get("id").asString();
    }

    private void registerExpense(User user, String envelopeId, String amount, String date, String description)
            throws Exception {
        mockMvc.perform(post("/api/v1/envelopes/{id}/entries", envelopeId)
                        .header("Authorization", "Bearer " + user.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "kind", "EXPENSE", "amount", Map.of("amount", amount, "currency", "BRL"),
                                "occurredAt", date, "description", description))))
                .andExpect(status().isCreated());
    }

    private static MockMultipartFile file(String content) {
        return new MockMultipartFile("file", "extrato-sigiloso.csv", "text/csv",
                content.getBytes(StandardCharsets.UTF_8));
    }

    private JsonNode preview(User user, String content, String source) throws Exception {
        MvcResult result = mockMvc.perform(multipart("/api/v1/imports/preview")
                        .file(file(content)).param("source", source)
                        .header("Authorization", "Bearer " + user.token()))
                .andExpect(status().isOk())
                .andReturn();
        return body(result).get("lines");
    }

    private Map<String, String> toConfirm(JsonNode line) {
        Map<String, String> request = new LinkedHashMap<>();
        for (String field : List.of("fingerprint", "occurredAt", "amount", "description", "envelopeId")) {
            request.put(field, line.get(field).asString());
        }
        return request;
    }

    private org.springframework.test.web.servlet.ResultActions confirm(User user, List<Map<String, String>> lines)
            throws Exception {
        return mockMvc.perform(post("/api/v1/imports")
                .header("Authorization", "Bearer " + user.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("lines", lines))));
    }

    private JsonNode body(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsByteArray());
    }

    private DataSize size(String property) {
        return DataSize.parse(environment.getRequiredProperty(property));
    }

    private UUID userId(User user) {
        return jdbc.queryForObject("SELECT id FROM user_account WHERE email_normalized = ?", UUID.class, user.email());
    }

    private int entryCount(User user) {
        return jdbc.queryForObject("SELECT count(*) FROM ledger_entry WHERE owner_id = ?",
                Integer.class, userId(user));
    }

    private String envelopeName(String id) {
        return jdbc.queryForObject("SELECT name FROM envelope WHERE id = ?", String.class, UUID.fromString(id));
    }
}
