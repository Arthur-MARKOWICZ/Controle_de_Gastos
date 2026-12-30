package br.com.controlegastos.envelopes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.business.AbstractBusinessApiTest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

/** Spec envelopes/budget-split. Hoje: 2027-03-20 (base de negócio, para a verba separada). */
class BudgetSplitApiIntegrationTest extends AbstractBusinessApiTest {

    private static final String SPLIT = "/api/v1/envelopes/budget-split";

    // ------------------------------------------------------------------ consulta

    @Test
    @DisplayName("sem verbas, o disponível é a renda inteira e não há divisão salva")
    void ownerWithoutEnvelopes() throws Exception {
        String owner = token("split-vazio@example.com");
        income(owner, "5000.00");

        getAs(owner, SPLIT).andExpect(status().isOk())
                .andExpect(jsonPath("$.income.amount").value("5000.00"))
                .andExpect(jsonPath("$.income.currency").value("BRL"))
                .andExpect(jsonPath("$.available.amount").value("5000.00"))
                .andExpect(jsonPath("$.split").value(nullValue()));
    }

    @Test
    @DisplayName("verbas-base e parcela do gasto anual mensal reduzem o disponível; renda extra não entra")
    void ownerWithCommittedEnvelopes() throws Exception {
        String owner = token("split-comprometido@example.com");
        income(owner, "5000.00");
        envelope(owner, "Mercado", "1800.00", null);
        // Mar..Jul/2027: cinco parcelas de 240.00
        postAs(owner, "/api/v1/envelopes", Map.of("name", "IPVA", "purpose", "ANNUAL_EXPENSE",
                "annualAmount", money("1200.00"), "dueMonth", 7, "dueDay", 10, "fundingMode", "MONTHLY"))
                .andExpect(status().isCreated());
        postAs(owner, "/api/v1/income/extra",
                Map.of("amount", "900.00", "description", "Freela", "date", "2027-03-10"))
                .andExpect(status().isCreated());

        getAs(owner, SPLIT).andExpect(status().isOk())
                .andExpect(jsonPath("$.income.amount").value("5000.00"))
                .andExpect(jsonPath("$.available.amount").value("2960.00"));
    }

    @Test
    @DisplayName("o disponível nunca fica negativo")
    void availableNeverNegative() throws Exception {
        String owner = token("split-negativo@example.com");
        // sem renda ainda: a verba é aceita acima da renda informada depois pelo banco
        envelope(owner, "Aluguel", "1500.00", null);
        jdbc.update("INSERT INTO monthly_income(owner_id, effective_month, amount, updated_at)"
                + " VALUES (?, DATE '2027-03-01', 1000.00, now())", userId("split-negativo@example.com"));

        getAs(owner, SPLIT).andExpect(status().isOk()).andExpect(jsonPath("$.available.amount").value("0.00"));
    }

    @Test
    @DisplayName("sem renda cadastrada, renda e disponível vêm nulos")
    void incomeNotConfigured() throws Exception {
        String owner = token("split-sem-renda@example.com");

        getAs(owner, SPLIT).andExpect(status().isOk())
                .andExpect(jsonPath("$.income").value(nullValue()))
                .andExpect(jsonPath("$.available").value(nullValue()))
                .andExpect(jsonPath("$.split").value(nullValue()));
    }

    @Test
    @DisplayName("verba de outro proprietário em que a pessoa participa não reduz o disponível dela")
    void sharedEnvelopeOfAnotherOwner() throws Exception {
        String owner = verifiedToken("split-dono-compart@example.com");
        String participant = verifiedToken("split-part-compart@example.com");
        income(participant, "3000.00");
        String id = envelope(owner, "Casa", "1000.00", null);
        invite(owner, id, "split-part-compart@example.com");

        getAs(participant, SPLIT).andExpect(jsonPath("$.available.amount").value("3000.00"));
    }

    @Test
    @DisplayName("verba de negócio separada não reduz o disponível")
    void separatedBusinessEnvelope() throws Exception {
        String owner = token("split-negocio@example.com");
        income(owner, "3000.00");
        mei(owner, "2025-01-10");
        envelope(owner, "Estoque", "2000.00", "BUSINESS");

        getAs(owner, SPLIT).andExpect(jsonPath("$.available.amount").value("3000.00"));
    }

    @Test
    @DisplayName("consultar ou confirmar sem sessão responde 401")
    void unauthenticated() throws Exception {
        mockMvc.perform(get(SPLIT)).andExpect(status().isUnauthorized());
        mockMvc.perform(post(SPLIT).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(sixtyTwenty("5000.00"))))
                .andExpect(status().isUnauthorized());
    }

    // ------------------------------------------------------------------ confirmação

    @Test
    @DisplayName("60/20/10/10 cria as quatro verbas pessoais em BRL e zera o não alocado")
    void confirmsSixtyTwenty() throws Exception {
        String owner = token("split-modelo@example.com");
        income(owner, "5000.00");

        confirm(owner, sixtyTwenty("5000.00")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[0].name").value("Gastos fixos"))
                .andExpect(jsonPath("$[0].purpose").value("FIXED"))
                .andExpect(jsonPath("$[0].baseAmount.amount").value("3000.00"))
                .andExpect(jsonPath("$[0].baseAmount.currency").value("BRL"))
                .andExpect(jsonPath("$[0].context").value("PERSONAL"))
                .andExpect(jsonPath("$[1].purpose").value("GOAL"))
                .andExpect(jsonPath("$[1].wealthAllocation").value(true))
                .andExpect(jsonPath("$[2].wealthAllocation").value(false))
                .andExpect(jsonPath("$[3].purpose").value("LIMIT"));

        assertThat(envelopeCount("split-modelo@example.com")).isEqualTo(4);
        getAs(owner, "/api/v1/ledger/summary").andExpect(jsonPath("$.unallocated.amount").value("0.00"));
        getAs(owner, SPLIT).andExpect(jsonPath("$.available.amount").value("0.00"));
    }

    @Test
    @DisplayName("divisão parcial deixa o restante não alocado e não altera verbas existentes")
    void partialSplitKeepsExistingEnvelopes() throws Exception {
        String owner = token("split-parcial@example.com");
        income(owner, "5200.00");
        String existing = envelope(owner, "Antiga", "200.00", null);
        JsonNode before = read(owner, "/api/v1/envelopes/{id}", existing);

        confirm(owner, body("CUSTOM", "5000.00",
                List.of(part("Casa", "FIXED", false, 50), part("Lazer", "LIMIT", false, 30)),
                List.of(item("Casa", "FIXED", false, "2500.00"), item("Lazer", "LIMIT", false, "1500.00"))))
                .andExpect(status().isCreated());

        getAs(owner, "/api/v1/ledger/summary").andExpect(jsonPath("$.unallocated.amount").value("1000.00"));
        assertThat(read(owner, "/api/v1/envelopes/{id}", existing)).isEqualTo(before);
    }

    @Test
    @DisplayName("percentuais somando 101 são recusados sem gravar nada")
    void percentagesAboveHundred() throws Exception {
        String owner = token("split-101@example.com");
        income(owner, "5000.00");

        confirm(owner, body("CUSTOM", "5000.00",
                List.of(part("Casa", "FIXED", false, 61), part("Lazer", "LIMIT", false, 40)),
                List.of(item("Casa", "FIXED", false, "100.00"))))
                .andExpect(status().isBadRequest());

        assertNothingSaved("split-101@example.com", 0);
    }

    @Test
    @DisplayName("um centavo acima do disponível responde o erro de alocação com o excesso")
    void amountsAboveAvailable() throws Exception {
        String owner = token("split-excesso@example.com");
        income(owner, "5000.00");
        envelope(owner, "Antiga", "1800.00", null);

        confirm(owner, body("CUSTOM", "3200.00",
                List.of(part("Casa", "FIXED", false, 100)),
                List.of(item("Casa", "FIXED", false, "3000.00"), item("Luz", "FIXED", false, "200.01"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("allocation.exceeds_income"))
                .andExpect(jsonPath("$.excess").value("0.01"));

        assertNothingSaved("split-excesso@example.com", 1);
    }

    @ParameterizedTest(name = "verba [{0}] {1} {2} é recusada")
    @CsvSource({
            "'', LIMIT, 100.00",
            "Lazer, LIMIT, 0.00",
            "Lazer, LIMIT, -1.00",
            "Lazer, LIMIT, 10.001",
            "Lazer, SAVINGS_TARGET, 100.00",
            "Lazer, ANNUAL_EXPENSE, 100.00",
            "Lazer, TRAVEL, 100.00",
            "Lazer, OUTRO, 100.00",
    })
    void invalidEnvelopeInBatch(String name, String purpose, String amount) throws Exception {
        String email = "split-invalida-" + UUID.randomUUID() + "@example.com";
        String owner = token(email);
        income(owner, "5000.00");

        confirm(owner, body("CUSTOM", "5000.00",
                List.of(part("Casa", "FIXED", false, 100)),
                List.of(item("Casa", "FIXED", false, "100.00"), item(name, purpose, false, amount))))
                .andExpect(status().isBadRequest());

        assertNothingSaved(email, 0);
    }

    @ParameterizedTest(name = "parte [{0}] {1} {2}% é recusada")
    @CsvSource({"'', LIMIT, 10", "Lazer, LIMIT, 0", "Lazer, LIMIT, 101", "Lazer, LIMIT, 10.5",
            "Lazer, SAVINGS_TARGET, 10", "Lazer, TRAVEL, 10"})
    void invalidPart(String name, String purpose, String percentage) throws Exception {
        String email = "split-parte-" + UUID.randomUUID() + "@example.com";
        String owner = token(email);
        income(owner, "5000.00");
        Map<String, Object> invalid = part(name, purpose, false, 1);
        invalid.put("percentage", new java.math.BigDecimal(percentage));

        confirm(owner, body("CUSTOM", "5000.00", List.of(invalid),
                List.of(item("Casa", "FIXED", false, "100.00"))))
                .andExpect(status().isBadRequest());

        assertNothingSaved(email, 0);
    }

    @Test
    @DisplayName("moeda diferente de BRL ou modelo desconhecido são recusados")
    void invalidCurrencyOrTemplate() throws Exception {
        String owner = token("split-moeda@example.com");
        income(owner, "5000.00");
        Map<String, Object> usd = item("Casa", "FIXED", false, "100.00");
        usd.put("amount", Map.of("amount", "100.00", "currency", "USD"));

        confirm(owner, body("CUSTOM", "5000.00", List.of(part("Casa", "FIXED", false, 10)), List.of(usd)))
                .andExpect(status().isBadRequest());
        confirm(owner, body("SEVENTY_THIRTY", "5000.00", List.of(part("Casa", "FIXED", false, 10)),
                List.of(item("Casa", "FIXED", false, "100.00"))))
                .andExpect(status().isBadRequest());

        assertNothingSaved("split-moeda@example.com", 0);
    }

    @Test
    @DisplayName("sem renda, confirmar é recusado e nada é gravado")
    void confirmWithoutIncome() throws Exception {
        String owner = token("split-confirma-sem-renda@example.com");

        confirm(owner, sixtyTwenty("5000.00")).andExpect(status().is4xxClientError())
                .andExpect(jsonPath("$.code").value("INCOME_NOT_CONFIGURED"));

        assertNothingSaved("split-confirma-sem-renda@example.com", 0);
    }

    @Test
    @DisplayName("disponível mudou desde a consulta: 409 BUDGET_SPLIT_STALE")
    void staleAvailable() throws Exception {
        String owner = token("split-stale@example.com");
        income(owner, "5000.00");
        envelope(owner, "Nova", "200.00", null);

        confirm(owner, sixtyTwenty("5000.00")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BUDGET_SPLIT_STALE"));

        assertNothingSaved("split-stale@example.com", 1);
    }

    @Test
    @DisplayName("repetir a mesma confirmação não duplica as verbas")
    void repeatedConfirmation() throws Exception {
        String owner = token("split-repete@example.com");
        income(owner, "5000.00");

        confirm(owner, sixtyTwenty("5000.00")).andExpect(status().isCreated());
        confirm(owner, sixtyTwenty("5000.00")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BUDGET_SPLIT_STALE"));

        assertThat(envelopeCount("split-repete@example.com")).isEqualTo(4);
    }

    @Test
    @DisplayName("duas confirmações simultâneas criam as verbas uma única vez")
    void concurrentConfirmations() throws Exception {
        String owner = token("split-concorrente@example.com");
        income(owner, "5000.00");
        CountDownLatch start = new CountDownLatch(1);

        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> statusAfter(start, owner));
            var second = pool.submit(() -> statusAfter(start, owner));
            start.countDown();

            assertThat(List.of(first.get(), second.get())).containsExactlyInAnyOrder(201, 409);
        }
        assertThat(envelopeCount("split-concorrente@example.com")).isEqualTo(4);
    }

    // ------------------------------------------------------------------ divisão salva

    @Test
    @DisplayName("reabre com o modelo e os percentuais confirmados, substituídos na confirmação seguinte")
    void savedSplitIsReplaced() throws Exception {
        String owner = token("split-salva@example.com");
        income(owner, "5000.00");

        confirm(owner, body("FIFTY_THIRTY_TWENTY", "5000.00",
                List.of(part("Necessidades", "FIXED", false, 55), part("Desejos", "LIMIT", false, 25),
                        part("Poupança e investimentos", "GOAL", true, 20)),
                List.of(item("Necessidades", "FIXED", false, "1000.00"))))
                .andExpect(status().isCreated());

        getAs(owner, SPLIT).andExpect(jsonPath("$.split.template").value("FIFTY_THIRTY_TWENTY"))
                .andExpect(jsonPath("$.split.parts.length()").value(3))
                .andExpect(jsonPath("$.split.parts[0].name").value("Necessidades"))
                .andExpect(jsonPath("$.split.parts[0].purpose").value("FIXED"))
                .andExpect(jsonPath("$.split.parts[0].percentage").value(55))
                .andExpect(jsonPath("$.split.parts[1].percentage").value(25))
                .andExpect(jsonPath("$.split.parts[2].percentage").value(20))
                .andExpect(jsonPath("$.split.parts[2].wealthAllocation").value(true));

        confirm(owner, body("CUSTOM", "4000.00", List.of(part("Tudo", "LIMIT", false, 1)),
                List.of(item("Tudo", "LIMIT", false, "1.00"))))
                .andExpect(status().isCreated());

        getAs(owner, SPLIT).andExpect(jsonPath("$.split.template").value("CUSTOM"))
                .andExpect(jsonPath("$.split.parts.length()").value(1))
                .andExpect(jsonPath("$.split.parts[0].name").value("Tudo"));
    }

    @Test
    @DisplayName("editar e arquivar verbas não altera a divisão salva")
    void envelopeChangesDoNotTouchSplit() throws Exception {
        String owner = token("split-independente@example.com");
        income(owner, "5000.00");
        JsonNode created = json(confirm(owner, sixtyTwenty("5000.00")).andExpect(status().isCreated()).andReturn());
        String savedBefore = read(owner, SPLIT).get("split").toString();

        patchAs(owner, "/api/v1/envelopes/{id}", Map.of("version", created.get(0).get("version").asLong(),
                "name", "Outro nome", "baseAmount", money("10.00")), created.get(0).get("id").asString())
                .andExpect(status().isOk());
        postAs(owner, "/api/v1/envelopes/{id}/archive", Map.of(), created.get(1).get("id").asString())
                .andExpect(status().is2xxSuccessful());

        assertThat(read(owner, SPLIT).get("split").toString()).isEqualTo(savedBefore);
    }

    @Test
    @DisplayName("participante e terceiro não recebem a divisão do proprietário")
    void participantAndThirdPartyDoNotSeeSplit() throws Exception {
        String owner = verifiedToken("split-priv-dono@example.com");
        String participant = verifiedToken("split-priv-part@example.com");
        String stranger = token("split-priv-terceiro@example.com");
        income(owner, "5000.00");
        JsonNode created = json(confirm(owner, sixtyTwenty("5000.00")).andExpect(status().isCreated()).andReturn());
        invite(owner, created.get(0).get("id").asString(), "split-priv-part@example.com");

        getAs(participant, SPLIT).andExpect(status().isOk()).andExpect(jsonPath("$.split").value(nullValue()));
        getAs(stranger, SPLIT).andExpect(status().isOk()).andExpect(jsonPath("$.split").value(nullValue()));
    }

    // ------------------------------------------------------------------ V56

    @Test
    @DisplayName("V56 limita o percentual a 1..100 e apaga as partes junto com a divisão")
    void migrationConstraints() throws Exception {
        token("split-v56@example.com");
        UUID owner = userId("split-v56@example.com");
        jdbc.update("INSERT INTO budget_split(owner_id, template, updated_at) VALUES (?, 'CUSTOM', now())", owner);
        insertPart(owner, 0, 1);
        insertPart(owner, 1, 100);

        assertThatThrownBy(() -> insertPart(owner, 2, 0)).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> insertPart(owner, 3, 101)).isInstanceOf(DataIntegrityViolationException.class);

        jdbc.update("DELETE FROM budget_split WHERE owner_id = ?", owner);

        assertThat(partCount(owner)).isZero();
    }

    // ------------------------------------------------------------------ apoio

    private void insertPart(UUID owner, int position, int percentage) {
        jdbc.update("INSERT INTO budget_split_part(owner_id, position, name, purpose, wealth_allocation, percentage)"
                + " VALUES (?, ?, 'Parte', 'LIMIT', false, ?)", owner, position, percentage);
    }

    private int statusAfter(CountDownLatch start, String token) throws Exception {
        start.await();
        return confirm(token, sixtyTwenty("5000.00")).andReturn().getResponse().getStatus();
    }

    private ResultActions confirm(String token, Object body) throws Exception {
        return postAs(token, SPLIT, body);
    }

    private int envelopeCount(String email) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM envelope WHERE owner_id = ?", Integer.class, userId(email));
    }

    private int partCount(UUID owner) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM budget_split_part WHERE owner_id = ?", Integer.class, owner);
    }

    private void assertNothingSaved(String email, int envelopesBefore) {
        assertThat(envelopeCount(email)).isEqualTo(envelopesBefore);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM budget_split WHERE owner_id = ?", Integer.class,
                userId(email))).isZero();
        assertThat(partCount(userId(email))).isZero();
    }

    private static Map<String, Object> sixtyTwenty(String expectedAvailable) {
        return body("SIXTY_TWENTY", expectedAvailable,
                List.of(part("Gastos fixos", "FIXED", false, 60), part("Investimento", "GOAL", true, 20),
                        part("Reserva de emergência", "GOAL", false, 10), part("Lazer", "LIMIT", false, 10)),
                List.of(item("Gastos fixos", "FIXED", false, "3000.00"), item("Investimento", "GOAL", true, "1000.00"),
                        item("Reserva de emergência", "GOAL", false, "500.00"), item("Lazer", "LIMIT", false, "500.00")));
    }

    private static Map<String, Object> body(String template, String expectedAvailable,
                                            List<Map<String, Object>> parts, List<Map<String, Object>> envelopes) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("template", template);
        body.put("parts", new ArrayList<>(parts));
        body.put("envelopes", new ArrayList<>(envelopes));
        body.put("expectedAvailable", money(expectedAvailable));
        return body;
    }

    private static Map<String, Object> part(String name, String purpose, boolean wealth, int percentage) {
        Map<String, Object> part = new LinkedHashMap<>();
        part.put("name", name);
        part.put("purpose", purpose);
        part.put("wealthAllocation", wealth);
        part.put("percentage", percentage);
        return part;
    }

    private static Map<String, Object> item(String name, String purpose, boolean wealth, String amount) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("name", name);
        item.put("purpose", purpose);
        item.put("wealthAllocation", wealth);
        item.put("amount", money(amount));
        return item;
    }
}
