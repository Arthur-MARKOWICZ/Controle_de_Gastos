package br.com.controlegastos.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.ledger.application.RecurringOccurrenceGenerator;
import br.com.controlegastos.support.AbstractSubscriptionsApiTest;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

/** Specs ledger/subscriptions e ledger/bill-calendar. Relógio padrão: 2026-12-22 (America/Sao_Paulo). */
@ExtendWith(OutputCaptureExtension.class)
class SubscriptionsApiIntegrationTest extends AbstractSubscriptionsApiTest {

    private static final String SUBSCRIPTIONS = "/api/v1/subscriptions";
    private static final String SUGGESTIONS = SUBSCRIPTIONS + "/suggestions";
    private static final String ACCEPT = SUGGESTIONS + "/accept";
    private static final String DISMISS = SUGGESTIONS + "/dismiss";
    private static final String CALENDAR = SUBSCRIPTIONS + "/calendar?month={month}";

    @Autowired RecurringOccurrenceGenerator generator;

    // --- Lista ---

    @Test
    @DisplayName("total soma só as despesas ativas; pausada aparece marcada e aporte fica fora")
    void listAndMonthlyTotal() throws Exception {
        String owner = token("sub-total@example.com");
        String envelope = createEnvelope(owner, "Lazer");
        createRecurring(owner, envelope, "EXPENSE", "39.90", 25, "Netflix");
        createRecurring(owner, envelope, "EXPENSE", "21.90", 5, "Spotify");
        String paused = createRecurring(owner, envelope, "EXPENSE", "50.00", 10, "Revista");
        createRecurring(owner, envelope, "CONTRIBUTION", "500.00", 10, "Reserva");
        jdbc.update("UPDATE recurring_entry SET active = false WHERE id = ?::uuid", paused);

        getAs(owner, SUBSCRIPTIONS)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.monthlyTotal.amount").value("61.80"))
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.items[?(@.description == 'Netflix')].envelopeName").value("Lazer"))
                .andExpect(jsonPath("$.items[?(@.description == 'Netflix')].envelopeId").value(envelope))
                .andExpect(jsonPath("$.items[?(@.description == 'Netflix')].amount.amount").value("39.90"))
                .andExpect(jsonPath("$.items[?(@.description == 'Netflix')].dayOfMonth").value(25))
                .andExpect(jsonPath("$.items[?(@.description == 'Netflix')].active").value(true))
                .andExpect(jsonPath("$.items[?(@.description == 'Netflix')].nextDueDate").value("2026-12-25"))
                .andExpect(jsonPath("$.items[?(@.description == 'Spotify')].nextDueDate").value("2027-01-05"))
                .andExpect(jsonPath("$.items[?(@.description == 'Revista')].active").value(false))
                .andExpect(jsonPath("$.items[?(@.description == 'Reserva')]").isEmpty());
    }

    @Test
    @DisplayName("excluídas e de verba arquivada ficam fora")
    void deletedAndArchivedAreNotListed() throws Exception {
        String owner = token("sub-arquivada@example.com");
        String kept = createEnvelope(owner, "Casa");
        String archived = createEnvelope(owner, "Antiga");
        String deleted = createRecurring(owner, kept, "EXPENSE", "10.00", 5, "Excluída");
        createRecurring(owner, archived, "EXPENSE", "20.00", 5, "Arquivada");
        deleteAs(owner, "/api/v1/envelopes/{id}/recurring-entries/{rid}", kept, deleted)
                .andExpect(status().isNoContent());
        postAs(owner, "/api/v1/envelopes/{id}/archive", Map.of(), archived).andExpect(status().is2xxSuccessful());

        getAs(owner, SUBSCRIPTIONS)
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.monthlyTotal.amount").value("0.00"));
    }

    @Test
    @DisplayName("participante e terceiro não veem assinaturas nem contas da dona")
    void onlyTheOwnerSeesSubscriptionsAndCalendar() throws Exception {
        String owner = verifiedToken("sub-dona@example.com");
        String participant = verifiedToken("sub-part@example.com");
        String stranger = token("sub-estranho@example.com");
        String envelope = createEnvelope(owner, "Casa");
        invite(owner, envelope, "sub-part@example.com");
        createRecurring(owner, envelope, "EXPENSE", "39.90", 28, "Netflix");

        for (String other : List.of(participant, stranger)) {
            getAs(other, SUBSCRIPTIONS)
                    .andExpect(jsonPath("$.items.length()").value(0))
                    .andExpect(jsonPath("$.monthlyTotal.amount").value("0.00"));
            getAs(other, CALENDAR, "2026-12").andExpect(jsonPath("$.items.length()").value(0));
        }
    }

    @Test
    @DisplayName("sem sessão todos os endpoints respondem 401")
    void requiresSession() throws Exception {
        for (String url : List.of(SUBSCRIPTIONS, SUGGESTIONS, SUBSCRIPTIONS + "/calendar?month=2026-12")) {
            mockMvc.perform(get(url)).andExpect(status().isUnauthorized());
        }
        for (String url : List.of(ACCEPT, DISMISS)) {
            mockMvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isUnauthorized());
        }
    }

    // --- Sugestões ---

    @Test
    @DisplayName("três meses seguidos geram sugestão, ignorando caixa, acentos e espaços")
    void threeMonthsGenerateASuggestion() throws Exception {
        String owner = token("sug-tres@example.com");
        String envelope = createEnvelope(owner, "Lazer");
        expense(owner, envelope, "39.90", "2026-10-10", "nétflix  premium");
        expense(owner, envelope, "39.90", "2026-11-11", " NETFLIX PREMIUM ");
        expense(owner, envelope, "39.90", "2026-12-10", "Netflix Premium");

        getAs(owner, SUGGESTIONS)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].envelopeId").value(envelope))
                .andExpect(jsonPath("$.items[0].envelopeName").value("Lazer"))
                .andExpect(jsonPath("$.items[0].description").value("Netflix Premium"))
                .andExpect(jsonPath("$.items[0].amount.amount").value("39.90"))
                .andExpect(jsonPath("$.items[0].dayOfMonth").value(10));
    }

    @Test
    @DisplayName("cobrança já cadastrada como recorrência não é sugerida")
    void registeredChargeIsNotSuggested() throws Exception {
        String owner = token("sug-cadastrada@example.com");
        String envelope = createEnvelope(owner, "Lazer");
        history(owner, envelope, "Netflix");
        createRecurring(owner, envelope, "EXPENSE", "39.90", 10, "NETFLIX");

        getAs(owner, SUGGESTIONS).andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    @DisplayName("gasto excluído não conta")
    void deletedExpenseDoesNotCount() throws Exception {
        String owner = token("sug-excluido@example.com");
        String envelope = createEnvelope(owner, "Lazer");
        expense(owner, envelope, "39.90", "2026-10-10", "Netflix");
        String middle = expense(owner, envelope, "39.90", "2026-11-10", "Netflix");
        expense(owner, envelope, "39.90", "2026-12-10", "Netflix");
        deleteAs(owner, "/api/v1/ledger/entries/{id}", middle).andExpect(status().is2xxSuccessful());

        getAs(owner, SUGGESTIONS).andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    @DisplayName("gastos lançados por participante não geram sugestão para ninguém")
    void participantExpensesDoNotCount() throws Exception {
        String owner = verifiedToken("sug-dona@example.com");
        String participant = verifiedToken("sug-part@example.com");
        String envelope = createEnvelope(owner, "Casa");
        invite(owner, envelope, "sug-part@example.com");
        history(participant, envelope, "Netflix");

        getAs(owner, SUGGESTIONS).andExpect(jsonPath("$.items.length()").value(0));
        getAs(participant, SUGGESTIONS).andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    @DisplayName("aceitar cria a recorrência a partir do mês seguinte ao último gasto, sem duplicar")
    void acceptStartsAfterTheLastCharge(CapturedOutput output) throws Exception {
        clock.setDay("2026-12-10");
        String owner = token("sug-aceita@example.com");
        String envelope = createEnvelope(owner, "Lazer");
        history(owner, envelope, "Netflix Segredo");

        accept(owner, envelope, "Netflix Segredo", "44.90", 10)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.kind").value("EXPENSE"))
                .andExpect(jsonPath("$.amount.amount").value("44.90"))
                .andExpect(jsonPath("$.dayOfMonth").value(10))
                .andExpect(jsonPath("$.firstCompetence").value("2027-01"));
        generator.generateDue();

        getAs(owner, "/api/v1/recurring-occurrences/pending").andExpect(jsonPath("$.current.length()").value(0));
        getAs(owner, SUGGESTIONS).andExpect(jsonPath("$.items.length()").value(0));
        getAs(owner, SUBSCRIPTIONS).andExpect(jsonPath("$.items[0].description").value("Netflix Segredo"));
        assertThat(output.getAll()).doesNotContain("Netflix Segredo");
    }

    @Test
    @DisplayName("aceitar: participante recebe 403 e terceiro 404")
    void acceptAuthorization() throws Exception {
        String owner = verifiedToken("sug-aut-dona@example.com");
        String participant = verifiedToken("sug-aut-part@example.com");
        String stranger = token("sug-aut-estranho@example.com");
        String envelope = createEnvelope(owner, "Casa");
        invite(owner, envelope, "sug-aut-part@example.com");
        history(owner, envelope, "Netflix");

        accept(participant, envelope, "Netflix", "39.90", 10).andExpect(status().isForbidden());
        accept(stranger, envelope, "Netflix", "39.90", 10).andExpect(status().isNotFound());
        postAs(stranger, DISMISS, Map.of("envelopeId", envelope, "description", "Netflix"))
                .andExpect(status().isNotFound());
        getAs(owner, SUGGESTIONS).andExpect(jsonPath("$.items.length()").value(1));
    }

    @Test
    @DisplayName("ignorada não volta, mesmo com novo gasto, e ignorar de novo dá o mesmo resultado")
    void dismissedSuggestionNeverComesBack(CapturedOutput output) throws Exception {
        String owner = token("sug-ignora@example.com");
        String envelope = createEnvelope(owner, "Saúde");
        history(owner, envelope, "Academia Segredo");
        Map<String, String> body = Map.of("envelopeId", envelope, "description", "Academia Segredo");

        postAs(owner, DISMISS, body).andExpect(status().isNoContent());
        postAs(owner, DISMISS, body).andExpect(status().isNoContent());
        clock.setDay("2027-01-15");
        owner = login("sug-ignora@example.com");
        expense(owner, envelope, "39.90", "2027-01-10", "academia segredo");

        getAs(owner, SUGGESTIONS).andExpect(jsonPath("$.items.length()").value(0));
        assertThat(output.getAll()).doesNotContainIgnoringCase("Academia Segredo");
    }

    // --- Reajuste ---

    @Test
    @DisplayName("confirmar por valor maior marca reajuste; igual ou menor limpa a marca")
    void priceIncreaseFollowsTheLastTwoConfirmations() throws Exception {
        clock.setDay("2026-10-05");
        String owner = token("sub-reajuste@example.com");
        String envelope = createEnvelope(owner, "Lazer");
        createRecurring(owner, envelope, "EXPENSE", "39.90", 5, "Netflix");

        owner = generateAndConfirm("sub-reajuste@example.com", "2026-10-05", "39.90");
        getAs(owner, SUBSCRIPTIONS).andExpect(jsonPath("$.items[0].priceIncrease").doesNotExist());

        owner = generateAndConfirm("sub-reajuste@example.com", "2026-11-05", "44.90");
        getAs(owner, SUBSCRIPTIONS)
                .andExpect(jsonPath("$.items[0].priceIncrease.previousAmount.amount").value("39.90"))
                .andExpect(jsonPath("$.items[0].priceIncrease.newAmount.amount").value("44.90"))
                .andExpect(jsonPath("$.items[0].amount.amount").value("39.90"));

        owner = generateAndConfirm("sub-reajuste@example.com", "2026-12-05", "44.90");
        getAs(owner, SUBSCRIPTIONS).andExpect(jsonPath("$.items[0].priceIncrease").doesNotExist());

        owner = generateAndConfirm("sub-reajuste@example.com", "2027-01-05", "29.90");
        getAs(owner, SUBSCRIPTIONS).andExpect(jsonPath("$.items[0].priceIncrease").doesNotExist());
    }

    @Test
    @DisplayName("na primeira confirmação a comparação é com o valor sugerido")
    void firstConfirmationComparesWithTheSuggestedAmount() throws Exception {
        clock.setDay("2026-10-05");
        String owner = token("sub-reajuste1@example.com");
        String envelope = createEnvelope(owner, "Lazer");
        createRecurring(owner, envelope, "EXPENSE", "39.90", 5, "Netflix");

        owner = generateAndConfirm("sub-reajuste1@example.com", "2026-10-05", "44.90");

        getAs(owner, SUBSCRIPTIONS)
                .andExpect(jsonPath("$.items[0].priceIncrease.previousAmount.amount").value("39.90"))
                .andExpect(jsonPath("$.items[0].priceIncrease.newAmount.amount").value("44.90"));
    }

    // --- Calendário ---

    @Test
    @DisplayName("mês atual mostra pagas, pendentes, puladas e previstas em ordem de vencimento")
    void calendarStatuses() throws Exception {
        clock.setDay("2026-12-05");
        String owner = token("cal-status@example.com");
        String envelope = createEnvelope(owner, "Casa");
        createRecurring(owner, envelope, "EXPENSE", "10.00", 5, "Paga");
        createRecurring(owner, envelope, "EXPENSE", "20.00", 6, "Pendente");
        createRecurring(owner, envelope, "EXPENSE", "30.00", 7, "Pulada");
        createRecurring(owner, envelope, "EXPENSE", "40.00", 28, "Prevista");
        createRecurring(owner, envelope, "CONTRIBUTION", "50.00", 8, "Aporte");
        clock.setDay("2026-12-07");
        owner = login("cal-status@example.com");
        generator.generateDue();
        confirm(owner, "Paga", null);
        postAs(owner, "/api/v1/recurring-occurrences/{id}/discard", Map.of(), pendingId(owner, "Pulada"))
                .andExpect(status().isNoContent());

        ResultActions calendar = getAs(owner, CALENDAR, "2026-12")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(4))
                .andExpect(jsonPath("$.items[0].title").value("Paga"))
                .andExpect(jsonPath("$.items[0].date").value("2026-12-05"))
                .andExpect(jsonPath("$.items[0].envelopeName").value("Casa"))
                .andExpect(jsonPath("$.items[0].amount.amount").value("10.00"));
        JsonNode items = json(calendar.andReturn()).get("items");
        assertThat(items.findValuesAsString("status"))
                .containsExactly("PAID", "PENDING", "SKIPPED", "SCHEDULED");
    }

    @Test
    @DisplayName("confirmada com o lançamento excluído vira pulada, com o valor sugerido e sem reajuste")
    void deletedPaymentIsNotPaid() throws Exception {
        clock.setDay("2026-12-05");
        String owner = token("cal-excluida@example.com");
        String envelope = createEnvelope(owner, "Casa");
        createRecurring(owner, envelope, "EXPENSE", "10.00", 5, "Internet");
        generator.generateDue();
        confirm(owner, "Internet", "15.00");
        String entry = jdbc.queryForObject(
                "SELECT ledger_entry_id::text FROM recurring_occurrence WHERE envelope_id = ?::uuid",
                String.class, envelope);

        deleteAs(owner, "/api/v1/ledger/entries/{id}", entry).andExpect(status().is2xxSuccessful());

        getAs(owner, CALENDAR, "2026-12")
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].status").value("SKIPPED"))
                .andExpect(jsonPath("$.items[0].amount.amount").value("10.00"));
        getAs(owner, SUBSCRIPTIONS)
                .andExpect(jsonPath("$.monthlyTotal.amount").value("10.00"))
                .andExpect(jsonPath("$.items[0].priceIncrease").doesNotExist());
    }

    @Test
    @DisplayName("mês futuro: dia 31 vira o último dia e o gasto anual aparece como previsto")
    void futureMonthWithDay31AndAnnualExpense() throws Exception {
        String owner = token("cal-futuro@example.com");
        String envelope = createEnvelope(owner, "Casa");
        createRecurring(owner, envelope, "EXPENSE", "100.00", 31, "Aluguel");
        createAnnual(owner, "IPVA", "1200.00", 2, 10);

        getAs(owner, CALENDAR, "2027-02")
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].title").value("IPVA"))
                .andExpect(jsonPath("$.items[0].date").value("2027-02-10"))
                .andExpect(jsonPath("$.items[0].amount.amount").value("1200.00"))
                .andExpect(jsonPath("$.items[0].status").value("SCHEDULED"))
                .andExpect(jsonPath("$.items[1].date").value("2027-02-28"))
                .andExpect(jsonPath("$.items[1].status").value("SCHEDULED"));
        getAs(owner, CALENDAR, "2027-03").andExpect(jsonPath("$.items[?(@.title == 'IPVA')]").isEmpty());
    }

    @Test
    @DisplayName("pausada ou ainda não iniciada, sem ocorrência no mês, não aparece")
    void pausedOrNotStartedIsAbsent() throws Exception {
        String owner = token("cal-pausada@example.com");
        String envelope = createEnvelope(owner, "Casa");
        String paused = createRecurring(owner, envelope, "EXPENSE", "10.00", 28, "Pausada");
        jdbc.update("UPDATE recurring_entry SET active = false WHERE id = ?::uuid", paused);
        createRecurring(owner, envelope, "EXPENSE", "20.00", 5, "Começa em janeiro");

        getAs(owner, CALENDAR, "2026-12").andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    @DisplayName("mês inválido responde 400")
    void invalidMonth() throws Exception {
        String owner = token("cal-invalido@example.com");

        getAs(owner, CALENDAR, "2027-13").andExpect(status().isBadRequest());
        getAs(owner, CALENDAR, "dezembro").andExpect(status().isBadRequest());
    }

    // --- Direitos do titular ---

    @Test
    @DisplayName("descartes entram na exportação e somem na exclusão do titular")
    void dismissalsAreExportedAndErased() throws Exception {
        String owner = token("sug-titular@example.com");
        String envelope = createEnvelope(owner, "Saúde");
        postAs(owner, DISMISS, Map.of("envelopeId", envelope, "description", "Academia"))
                .andExpect(status().isNoContent());

        getAs(owner, "/api/v1/privacy/export")
                .andExpect(jsonPath("$.subscriptionSuggestionDismissals.length()").value(1))
                .andExpect(jsonPath("$.subscriptionSuggestionDismissals[0].envelopeId").value(envelope))
                .andExpect(jsonPath("$.subscriptionSuggestionDismissals[0].descriptionKey").value("academia"))
                .andExpect(jsonPath("$.subscriptionSuggestionDismissals[0].createdAt").isNotEmpty());

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .delete("/api/v1/privacy/account").header("Authorization", "Bearer " + owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("password", PASSWORD))))
                .andExpect(status().isNoContent());

        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM subscription_suggestion_dismissal WHERE envelope_id = ?::uuid",
                Integer.class, envelope)).isZero();
    }

    private void history(String token, String envelope, String description) throws Exception {
        for (String date : List.of("2026-10-10", "2026-11-10", "2026-12-10")) {
            expense(token, envelope, "39.90", date, description);
        }
    }

    private ResultActions accept(String token, String envelope, String description, String amount, int day)
            throws Exception {
        return postAs(token, ACCEPT, Map.of("envelopeId", envelope, "description", description,
                "amount", money(amount), "dayOfMonth", day));
    }

    private String generateAndConfirm(String email, String day, String amount) throws Exception {
        clock.setDay(day);
        String token = login(email);
        generator.generateDue();
        confirm(token, "Netflix", amount);
        return token;
    }
}
