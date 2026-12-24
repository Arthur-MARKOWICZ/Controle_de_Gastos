package br.com.controlegastos.envelopes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.business.AbstractBusinessApiTest;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** Spec envelopes/business-context. */
class BusinessContextApiIntegrationTest extends AbstractBusinessApiTest {

    @Test
    @DisplayName("sem contexto a verba é PERSONAL; BUSINESS sem perfil é 409")
    void defaultAndNoProfile() throws Exception {
        String owner = token("ctx-antigo@example.com");

        postEnvelope(owner, "Mercado", "LIMIT", "100.00", null).andExpect(status().isCreated())
                .andExpect(jsonPath("$.context").value("PERSONAL"));
        postEnvelope(owner, "Estoque", "LIMIT", "100.00", "BUSINESS").andExpect(status().isConflict());

        getAs(owner, "/api/v1/envelopes").andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].context").value("PERSONAL"));
    }

    @Test
    @DisplayName("participante não troca o contexto (403), terceiro não vê (404)")
    void authorization() throws Exception {
        String owner = verifiedToken("ctx-dono@example.com");
        String participant = verifiedToken("ctx-part@example.com");
        String stranger = token("ctx-terceiro@example.com");
        mei(owner, "2025-01-10");
        mei(participant, "2025-01-10");
        String id = envelope(owner, "Casa", "100.00", null);
        invite(owner, id, "ctx-part@example.com");

        changeContext(participant, id, 0, "BUSINESS").andExpect(status().isForbidden());
        changeContext(stranger, id, 0, "BUSINESS").andExpect(status().isNotFound());

        getAs(owner, "/api/v1/envelopes/{id}", id).andExpect(jsonPath("$.context").value("PERSONAL"));
    }

    @Test
    @DisplayName("\"Sem categoria\" é sempre PERSONAL")
    void uncategorized() throws Exception {
        String owner = token("ctx-sem-categoria@example.com");
        mei(owner, "2025-01-10");
        JsonNode system = json(putAs(owner, "/api/v1/envelopes/uncategorized", Map.of())
                .andExpect(status().isOk()).andReturn());

        changeContext(owner, system.get("id").asString(), system.get("version").asLong(), "BUSINESS")
                .andExpect(status().is4xxClientError());

        getAs(owner, "/api/v1/envelopes/{id}", system.get("id").asString())
                .andExpect(jsonPath("$.context").value("PERSONAL"));
    }

    @Test
    @DisplayName("SEPARATE: verba do negócio passa da renda e fica fora dos totais; voltar a pessoal é recusado")
    void separate() throws Exception {
        String owner = verifiedToken("ctx-separado@example.com");
        String participant = verifiedToken("ctx-separado-part@example.com");
        income(owner, "3000.00");
        mei(owner, "2025-01-10");
        envelope(owner, "Pessoal", "3000.00", null);

        String business = envelope(owner, "Estoque", "2000.00", "BUSINESS");

        JsonNode summary = read(owner, "/api/v1/ledger/summary");
        assertThat(summary.get("allocated").get("amount").asString()).isEqualTo("3000.00");
        assertThat(summary.get("unallocated").get("amount").asString()).isEqualTo("0.00");
        assertThat(summary.get("usagePct").asDouble()).isEqualTo(100.0);
        assertThat(summary.get("envelopes").size()).isEqualTo(2);
        assertThat(summary.get("envelopes").findValuesAsString("context"))
                .containsExactlyInAnyOrder("PERSONAL", "BUSINESS");

        invite(owner, business, "ctx-separado-part@example.com");
        getAs(participant, "/api/v1/ledger/summary")
                .andExpect(jsonPath("$.envelopes[0].context").value("BUSINESS"))
                .andExpect(jsonPath("$.allocated.amount").value("0.00"));

        long version = read(owner, "/api/v1/envelopes/{id}", business).get("version").asLong();
        changeContext(owner, business, version, "PERSONAL").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("allocation.exceeds_income"));
        getAs(owner, "/api/v1/envelopes/{id}", business).andExpect(jsonPath("$.context").value("BUSINESS"));
    }

    @Test
    @DisplayName("SEPARATE: reduzir a renda só considera as verbas pessoais")
    void separateIncomeChange() throws Exception {
        String owner = token("ctx-renda@example.com");
        income(owner, "3000.00");
        mei(owner, "2025-01-10");
        envelope(owner, "Pessoal", "1000.00", null);
        envelope(owner, "Estoque", "2000.00", "BUSINESS");

        putAs(owner, "/api/v1/income", Map.of("amount", "1000.00")).andExpect(status().isOk());
    }

    @Test
    @DisplayName("os gastos seguem o contexto atual da verba e a troca de contexto é permitida ao dono")
    void ownerChangesContext() throws Exception {
        String owner = token("ctx-troca@example.com");
        income(owner, "3000.00");
        mei(owner, "2025-01-10");
        String id = envelope(owner, "Estoque", "500.00", null);
        expense(owner, id, "100.00", "2027-03-10", "Caixas");

        long version = read(owner, "/api/v1/envelopes/{id}", id).get("version").asLong();

        changeContext(owner, id, version, "BUSINESS").andExpect(status().isOk())
                .andExpect(jsonPath("$.context").value("BUSINESS"));

        getAs(owner, "/api/v1/ledger/summary").andExpect(jsonPath("$.allocated.amount").value("0.00"))
                .andExpect(jsonPath("$.envelopes[0].available.amount").value("400.00"));
    }

    @Test
    @DisplayName("COMBINED: verba do negócio consome a renda e receita não soma à renda")
    void combined() throws Exception {
        String owner = token("ctx-junto@example.com");
        income(owner, "3000.00");
        mei(owner, "2025-01-10");
        budgetMode(owner, "COMBINED").andExpect(status().isOk());
        envelope(owner, "Pessoal", "3000.00", null);
        revenue(owner, "5000.00", "2027-03-01");

        postEnvelope(owner, "Estoque", "LIMIT", "1.00", "BUSINESS").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("allocation.exceeds_income"));
    }

    @Test
    @DisplayName("countsInPersonalBudget segue o modo do dono, mesmo para participante sem perfil")
    void countsInPersonalBudget() throws Exception {
        String owner = verifiedToken("ctx-conta-dono@example.com");
        String participant = verifiedToken("ctx-conta-part@example.com");
        mei(owner, "2025-01-10");
        String personal = envelope(owner, "Casa", "100.00", null);
        String business = envelope(owner, "Estoque", "100.00", "BUSINESS");
        invite(owner, business, "ctx-conta-part@example.com");

        getAs(owner, "/api/v1/envelopes/{id}", personal)
                .andExpect(jsonPath("$.countsInPersonalBudget").value(true));
        getAs(participant, "/api/v1/envelopes/{id}", business)
                .andExpect(jsonPath("$.countsInPersonalBudget").value(false));
        getAs(participant, "/api/v1/ledger/summary")
                .andExpect(jsonPath("$.envelopes[0].countsInPersonalBudget").value(false));

        budgetMode(owner, "COMBINED").andExpect(status().isOk());
        getAs(participant, "/api/v1/ledger/summary")
                .andExpect(jsonPath("$.envelopes[0].countsInPersonalBudget").value(true));
    }

    @Test
    @DisplayName("gasto anual existente troca de contexto; desativar passa a ser possível depois")
    void annualMovesBack() throws Exception {
        String owner = token("ctx-anual@example.com");
        mei(owner, "2025-01-10");
        String id = createAnnual(owner, "IPVA", "1200.00", 6, 10);

        long version = read(owner, "/api/v1/envelopes/{id}", id).get("version").asLong();
        changeContext(owner, id, version, "BUSINESS").andExpect(status().isOk());
        deleteAs(owner, PROFILE).andExpect(status().isConflict());
        version = read(owner, "/api/v1/envelopes/{id}", id).get("version").asLong();
        changeContext(owner, id, version, "PERSONAL").andExpect(status().isOk());
        deleteAs(owner, PROFILE).andExpect(status().isNoContent());
    }
}
