package br.com.controlegastos.ledger;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.business.AbstractBusinessApiTest;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Deltas de ledger/balance-projection e ledger/month-closing. */
class BusinessLedgerApiIntegrationTest extends AbstractBusinessApiTest {

    @Test
    @DisplayName("SEPARATE: verbas do negócio não saem da sobra nem entram no guardado; COMBINED conta")
    void projection() throws Exception {
        String owner = token("proj-pj@example.com");
        income(owner, "5000.00");
        mei(owner, "2025-01-10");
        envelope(owner, "Mercado", "1000.00", null);
        envelope(owner, "Estoque", "500.00", "BUSINESS");
        contribute(owner, target(owner, "Viagem", "PERSONAL"), "300.00");
        contribute(owner, target(owner, "Máquina", "BUSINESS"), "700.00");

        postAs(owner, "/api/v1/projections", Map.of()).andExpect(status().isOk())
                .andExpect(jsonPath("$.baseline.monthlySurplus").value("4000.00"))
                .andExpect(jsonPath("$.savedAmount").value("300.00"))
                .andExpect(jsonPath("$.baseline.goals.length()").value(1));

        budgetMode(owner, "COMBINED").andExpect(status().isOk());
        postAs(owner, "/api/v1/projections", Map.of())
                .andExpect(jsonPath("$.baseline.monthlySurplus").value("3500.00"))
                .andExpect(jsonPath("$.savedAmount").value("1000.00"));
    }

    @Test
    @DisplayName("SEPARATE: fechamento ignora gastos, bases e sinais das verbas do negócio")
    void monthClosing() throws Exception {
        clock.setDay("2027-02-05");
        String owner = token("fecha-pj@example.com");
        income(owner, "5000.00");
        mei(owner, "2025-01-10");
        String personal = envelope(owner, "Mercado", "4900.00", null);
        String business = envelope(owner, "Estoque", "700.00", "BUSINESS");
        id(postEnvelope(owner, "Reserva PJ", "GOAL", "300.00", "BUSINESS"));
        expense(owner, personal, "1200.00", "2027-02-03", "Compras");
        expense(owner, business, "400.00", "2027-02-04", "Caixas");
        clock.setDay("2027-03-05");
        owner = login("fecha-pj@example.com");

        getAs(owner, "/api/v1/month-closing?month=2027-02").andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.expenses").value("1200.00"))
                .andExpect(jsonPath("$.signals[?(@.kind=='UNALLOCATED_INCOME')].amount").value("100.00"))
                .andExpect(jsonPath("$.signals[?(@.name=='Estoque')]").isEmpty())
                .andExpect(jsonPath("$.signals[?(@.name=='Reserva PJ')]").isEmpty());
    }

    private String target(String token, String name, String context) throws Exception {
        return id(postAs(token, "/api/v1/envelopes", Map.of("name", name, "purpose", "SAVINGS_TARGET",
                "baseAmount", money("0.00"), "targetAmount", money("9000.00"), "context", context)));
    }

    private void contribute(String token, String envelopeId, String amount) throws Exception {
        postAs(token, "/api/v1/envelopes/{id}/entries",
                Map.of("kind", "CONTRIBUTION", "amount", money(amount), "occurredAt", "2027-03-01"), envelopeId)
                .andExpect(status().isCreated());
    }
}
