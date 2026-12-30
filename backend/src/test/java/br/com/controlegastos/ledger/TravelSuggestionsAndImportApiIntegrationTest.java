package br.com.controlegastos.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.support.AbstractTravelApiTest;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import tools.jackson.databind.JsonNode;

/** Sugestões de gasto, sugestões de assinatura e importação de extrato com viagens. */
class TravelSuggestionsAndImportApiIntegrationTest extends AbstractTravelApiTest {

    private static Map<String, Object> line(char digit, String envelopeId, String amount) {
        return Map.of("fingerprint", String.valueOf(digit).repeat(64), "occurredAt", FEBRUARY, "amount", amount,
                "description", "Restaurante", "envelopeId", envelopeId);
    }

    private String suggestedEnvelope(String token, String description) throws Exception {
        return jdbc.queryForObject("SELECT name FROM envelope WHERE id = ?::uuid", String.class,
                previewLine(token, "04/02/2027", description, "77,00").get("envelopeId").asString());
    }

    private JsonNode previewLine(String token, String day, String description, String amount) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "extrato.csv", "text/csv",
                ("data;descrição;valor\n" + day + ";" + description + ";-" + amount + "\n").getBytes(StandardCharsets.UTF_8));
        JsonNode preview = json(mockMvc.perform(multipart("/api/v1/imports/preview").file(file)
                .param("source", "STATEMENT").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andReturn());
        return preview.at("/lines/0");
    }

    @Test
    @DisplayName("viagem em EUR nunca aparece nas sugestões de gasto, mesmo dominando o histórico; em BRL aparece")
    void sugestoesDeGasto() throws Exception {
        String owner = token("sug-viagem@example.com");
        String eur = createTravel(owner, "Europa", "EUR", null);
        String brl = createTravel(owner, "Bahia", "BRL", null);
        for (String day : List.of("2027-02-01", "2027-02-02", "2027-02-03", "2027-02-04")) {
            spent(owner, eur, "10.00", "EUR", day, "Metrô");
        }
        spent(owner, brl, "25.00", "BRL", "2027-02-01", "Praia");
        spent(owner, brl, "25.00", "BRL", "2027-02-02", "Praia");

        getAs(owner, "/api/v1/ledger/expense-suggestions").andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].envelopeId").value(brl))
                .andExpect(jsonPath("$.items[0].suggestedAmount.amount").value("25.00"))
                .andExpect(jsonPath("$.items[0].suggestedAmount.currency").value("BRL"));
    }

    @Test
    @DisplayName("gastos repetidos em viagem não viram sugestão de assinatura; os mesmos em verba comum viram")
    void sugestoesDeAssinatura() throws Exception {
        String owner = token("assin-viagem@example.com");
        String trip = createTravel(owner, "Bahia", "BRL", null);
        String limit = createEnvelope(owner, "Lazer");
        for (String day : List.of("2026-12-05", "2027-01-05", "2027-02-05")) {
            spent(owner, trip, "200.00", "BRL", day, "Hotel");
            spent(owner, limit, "30.00", "BRL", day, "Streaming");
        }

        getAs(owner, "/api/v1/subscriptions/suggestions").andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].description").value("Streaming"));
    }

    @Test
    @DisplayName("importação com uma linha em viagem em EUR responde CURRENCY_MISMATCH e desfaz o lote")
    void importarEmViagemEmEuro() throws Exception {
        String owner = token("imp-eur@example.com");
        String eur = createTravel(owner, "Europa", "EUR", null);
        String limit = createEnvelope(owner, "Mercado");

        postAs(owner, "/api/v1/imports", Map.of("lines", List.of(line('a', limit, "10.00"), line('b', eur, "20.00"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CURRENCY_MISMATCH"));

        assertThat(Stream.of(limit, eur).mapToInt(this::entryCount).sum()).isZero();
    }

    @Test
    @DisplayName("importação aceita viagem própria em BRL")
    void importarEmViagemEmReais() throws Exception {
        String owner = token("imp-brl@example.com");
        String brl = createTravel(owner, "Bahia", "BRL", null);

        postAs(owner, "/api/v1/imports", Map.of("lines", List.of(line('c', brl, "20.00"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.created").value(1));

        assertThat(envelope(owner, brl).at("/travel/spentAmount/amount").asString()).isEqualTo("20.00");
    }

    @Test
    @DisplayName("descrição usada só em viagem em EUR sugere Sem categoria; usada em viagem em BRL sugere a viagem")
    void sugestaoDaImportacao() throws Exception {
        String owner = token("imp-sug@example.com");
        spent(owner, createTravel(owner, "Europa", "EUR", null), "20.00", "EUR", FEBRUARY, "Restaurante");
        spent(owner, createTravel(owner, "Bahia", "BRL", null), "20.00", "BRL", FEBRUARY, "Barraca");

        assertThat(suggestedEnvelope(owner, "Restaurante")).isEqualTo("Sem categoria");
        assertThat(suggestedEnvelope(owner, "Barraca")).isEqualTo("Bahia");
    }

    @Test
    @DisplayName("gasto manual em EUR com a data e o número da linha não é possível duplicata; em BRL é")
    void duplicataSoEmReais() throws Exception {
        String owner = token("imp-dup@example.com");
        spent(owner, createTravel(owner, "Europa", "EUR", null), "30.00", "EUR", FEBRUARY, "Jantar");
        assertThat(previewLine(owner, "03/02/2027", "Jantar", "30,00").get("status").asString()).isEqualTo("NEW");

        spent(owner, createTravel(owner, "Bahia", "BRL", null), "30.00", "BRL", FEBRUARY, "Jantar");

        assertThat(previewLine(owner, "03/02/2027", "Jantar", "30,00").get("status").asString())
                .isEqualTo("POSSIBLE_DUPLICATE");
    }
}
