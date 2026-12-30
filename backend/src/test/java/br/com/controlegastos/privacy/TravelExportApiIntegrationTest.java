package br.com.controlegastos.privacy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.support.AbstractTravelApiTest;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** Spec privacy/data-export: a cópia do titular inclui os dados da viagem e a moeda. */
class TravelExportApiIntegrationTest extends AbstractTravelApiTest {

    private JsonNode export(String token) throws Exception {
        return json(getAs(token, "/api/v1/privacy/export").andExpect(status().isOk()).andReturn());
    }

    @Test
    @DisplayName("dono exporta viagem com moeda, planejado e datas, e gasto, revisão e acerto em EUR")
    void proprietario() throws Exception {
        String owner = token("export-dono@example.com");
        token("export-par@example.com");
        Map<String, Object> body = travel("Europa");
        body.putAll(Map.of("currency", "EUR", "plannedAmount", money("1500.00", "EUR"), "startDate", "2027-01-20",
                "endDate", "2027-02-05"));
        String trip = id(create(owner, body).andExpect(status().isCreated()));
        share(trip, "export-dono@example.com", "export-par@example.com", "MEMBER");
        String entry = spent(owner, trip, "30.00", "EUR", FEBRUARY, "Museu");
        editEntry(owner, entry, trip, "40.00", "EUR", "Museu").andExpect(status().isOk());
        postAs(owner, "/api/v1/envelopes/" + trip + "/settlement/payments",
                Map.of("payerId", userId("export-par@example.com").toString(), "amount", "20.00"))
                .andExpect(status().isCreated());

        JsonNode copy = export(owner);

        JsonNode envelope = copy.at("/envelopes/0");
        assertThat(envelope.get("purpose").asString()).isEqualTo("TRAVEL");
        assertThat(envelope.get("currency").asString()).isEqualTo("EUR");
        assertThat(envelope.get("plannedAmount").asString()).isEqualTo("1500.00");
        assertThat(envelope.get("startDate").asString()).isEqualTo("2027-01-20");
        assertThat(envelope.get("endDate").asString()).isEqualTo("2027-02-05");
        assertThat(copy.at("/ledgerEntries/0/amount").asString()).isEqualTo("40.00");
        assertThat(copy.at("/ledgerEntries/0/currency").asString()).isEqualTo("EUR");
        assertThat(copy.at("/ledgerEntryRevisions/0/currency").asString()).isEqualTo("EUR");
        assertThat(copy.at("/settlements/0/currency").asString()).isEqualTo("EUR");
    }

    @Test
    @DisplayName("participante exporta o próprio gasto e a própria pendência em EUR, sem os dados da viagem")
    void participante() throws Exception {
        String owner = token("export-dono2@example.com");
        String member = token("export-membro@example.com");
        String trip = createTravel(owner, "Europa", "EUR", "1500.00");
        share(trip, "export-dono2@example.com", "export-membro@example.com", "MEMBER");
        setRules(owner, trip, "EQUAL", "50.00").andExpect(status().isOk());
        spent(member, trip, "40.00", "EUR", FEBRUARY, "Metrô");
        spend(member, trip, "90.00", "EUR", FEBRUARY, "Show").andExpect(status().isAccepted());

        JsonNode copy = export(member);

        assertThat(copy.at("/ledgerEntries/0/currency").asString()).isEqualTo("EUR");
        assertThat(copy.at("/pendingExpenses/0/currency").asString()).isEqualTo("EUR");
        assertThat(copy.get("envelopes").size()).isZero();
        assertThat(copy.toString()).doesNotContain("1500.00", "Europa");
    }

    @Test
    @DisplayName("verba comum continua exportada em BRL")
    void verbaComum() throws Exception {
        String owner = token("export-comum@example.com");
        spent(owner, createEnvelope(owner, "Mercado"), "10.00", "BRL", FEBRUARY, "Pão");

        JsonNode copy = export(owner);

        assertThat(copy.at("/envelopes/0/currency").asString()).isEqualTo("BRL");
        assertThat(copy.at("/ledgerEntries/0/currency").asString()).isEqualTo("BRL");
    }

    @Test
    @DisplayName("terceiro não recebe nada da viagem na própria cópia")
    void terceiro() throws Exception {
        String owner = token("export-dono3@example.com");
        String stranger = token("export-ter@example.com");
        String trip = createTravel(owner, "Segredo", "EUR", "1500.00");
        spent(owner, trip, "40.00", "EUR", FEBRUARY, "Museu");

        assertThat(export(stranger).toString()).doesNotContain(trip, "Segredo", "Museu", "1500.00");
    }
}
