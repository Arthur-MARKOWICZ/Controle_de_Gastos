package br.com.controlegastos.business;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Spec business/business-revenue: registro e limite anual. */
class BusinessRevenueApiIntegrationTest extends AbstractBusinessApiTest {

    @Test
    @DisplayName("receita soma no faturamento do ano e não altera a renda pessoal")
    void registered() throws Exception {
        String owner = token("rec-registra@example.com");
        income(owner, "3000.00");
        mei(owner, "2025-01-10");

        postRevenue(owner, "1500.00", "Consultoria", "2027-02-10").andExpect(status().isCreated())
                .andExpect(jsonPath("$.amount.amount").value("1500.00"))
                .andExpect(jsonPath("$.amount.currency").value("BRL"));
        revenue(owner, "200.00", "2026-12-31");

        getAs(owner, REVENUES + "?year=2027").andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].description").value("Consultoria"))
                .andExpect(jsonPath("$.items[0].receivedOn").value("2027-02-10"));
        getAs(owner, SUMMARY, 2027).andExpect(jsonPath("$.revenue.amount").value("1500.00"));
        getAs(owner, "/api/v1/ledger/summary").andExpect(jsonPath("$.income.amount").value("3000.00"))
                .andExpect(jsonPath("$.unallocated.amount").value("3000.00"));
    }

    @Test
    @DisplayName("valor zero, negativo, com três casas ou descrição fora de 1..120 é 400")
    void invalid() throws Exception {
        String owner = token("rec-invalida@example.com");
        mei(owner, "2025-01-10");

        for (String amount : new String[] {"0.00", "-1.00", "1.001"}) {
            postRevenue(owner, amount, "Serviço", "2027-02-10").andExpect(status().isBadRequest());
        }
        postRevenue(owner, "1.00", "", "2027-02-10").andExpect(status().isBadRequest());
        postRevenue(owner, "1.00", "x".repeat(121), "2027-02-10").andExpect(status().isBadRequest());
        postRevenue(owner, "1.00", "x".repeat(120), "2027-02-10").andExpect(status().isCreated());
    }

    @Test
    @DisplayName("receita alheia é 404 até para participante; a própria é removida do faturamento")
    void removal() throws Exception {
        String owner = verifiedToken("rec-dono@example.com");
        String participant = verifiedToken("rec-part@example.com");
        mei(owner, "2025-01-10");
        mei(participant, "2025-01-10");
        invite(owner, envelope(owner, "Casa", "100.00", null), "rec-part@example.com");
        String id = revenue(owner, "1500.00", "2027-02-10");

        deleteAs(participant, REVENUES + "/{id}", id).andExpect(status().isNotFound());
        assertThat(read(participant, REVENUES + "?year=2027").get("items").size()).isZero();

        deleteAs(owner, REVENUES + "/{id}", id).andExpect(status().isNoContent());
        assertThat(read(owner, REVENUES + "?year=2027").get("items").size()).isZero();
        getAs(owner, SUMMARY, 2027).andExpect(jsonPath("$.revenue.amount").value("0.00"));
    }

    @Test
    @DisplayName("ano cheio: limite, restante, percentual, lei e data de conferência")
    void fullYear() throws Exception {
        String owner = token("rec-limite@example.com");
        mei(owner, "2025-01-10");
        revenue(owner, "55000.00", "2027-02-10");

        getAs(owner, SUMMARY, 2027).andExpect(status().isOk())
                .andExpect(jsonPath("$.limit.amount").value("110000.00"))
                .andExpect(jsonPath("$.remaining.amount").value("55000.00"))
                .andExpect(jsonPath("$.percent").value(50.0))
                .andExpect(jsonPath("$.law").value(org.hamcrest.Matchers.containsString("LC 238/2026")))
                .andExpect(jsonPath("$.checkedOn").value("2026-12-23"));
    }

    @Test
    @DisplayName("no ano de abertura o limite é proporcional")
    void openingYear() throws Exception {
        String owner = token("rec-proporcional@example.com");
        mei(owner, "2027-03-15");

        getAs(owner, SUMMARY, 2027).andExpect(jsonPath("$.limit.amount").value("91666.70"));
    }

    @Test
    @DisplayName("autônomo recebe o faturamento sem limite")
    void autonomous() throws Exception {
        String owner = token("rec-autonomo@example.com");
        putAs(owner, PROFILE, Map.of("type", "AUTONOMOUS")).andExpect(status().isOk());
        revenue(owner, "900000.00", "2027-02-10");

        getAs(owner, SUMMARY, 2027).andExpect(status().isOk())
                .andExpect(jsonPath("$.revenue.amount").value("900000.00"))
                .andExpect(jsonPath("$.limit").doesNotExist())
                .andExpect(jsonPath("$.remaining").doesNotExist())
                .andExpect(jsonPath("$.percent").doesNotExist());
    }
}
