package br.com.controlegastos.business;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/** Spec business/business-profile. */
class BusinessProfileApiIntegrationTest extends AbstractBusinessApiTest {

    @Test
    @DisplayName("perfil MEI nasce com orçamento SEPARATE e pode ser consultado")
    void meiProfile() throws Exception {
        String owner = token("biz-perfil@example.com");

        putAs(owner, PROFILE, Map.of("type", "MEI", "openingDate", "2027-03-15"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.budgetMode").value("SEPARATE"));

        getAs(owner, PROFILE).andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("MEI"))
                .andExpect(jsonPath("$.openingDate").value("2027-03-15"));
    }

    @Test
    @DisplayName("MEI sem data de abertura ou com data futura é 400; autônomo dispensa a data")
    void openingDateValidation() throws Exception {
        String owner = token("biz-abertura@example.com");

        putAs(owner, PROFILE, Map.of("type", "MEI")).andExpect(status().isBadRequest());
        putAs(owner, PROFILE, Map.of("type", "MEI", "openingDate", "2027-03-21")).andExpect(status().isBadRequest());
        getAs(owner, PROFILE).andExpect(status().isNotFound());

        putAs(owner, PROFILE, Map.of("type", "AUTONOMOUS")).andExpect(status().isOk());
    }

    @Test
    @DisplayName("o perfil é privado: participante e terceiro não o veem; sem sessão é 401")
    void privateToTheOwner() throws Exception {
        String owner = verifiedToken("biz-dono@example.com");
        String participant = verifiedToken("biz-part@example.com");
        String stranger = token("biz-terceiro@example.com");
        mei(owner, "2025-01-10");
        invite(owner, envelope(owner, "Casa", "100.00", null), "biz-part@example.com");

        getAs(participant, PROFILE).andExpect(status().isNotFound());
        getAs(stranger, PROFILE).andExpect(status().isNotFound());
        mockMvc.perform(get(PROFILE)).andExpect(status().isUnauthorized());
        mockMvc.perform(delete(PROFILE)).andExpect(status().isUnauthorized());
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(PROFILE)
                .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"AUTONOMOUS\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("COMBINED que não cabe na renda é 409 e o modo continua SEPARATE")
    void combinedDoesNotFit() throws Exception {
        String owner = token("biz-nao-cabe@example.com");
        income(owner, "3000.00");
        mei(owner, "2025-01-10");
        envelope(owner, "Pessoal", "2500.00", null);
        envelope(owner, "Negócio", "1000.00", "BUSINESS");

        budgetMode(owner, "COMBINED").andExpect(status().isConflict());

        getAs(owner, PROFILE).andExpect(jsonPath("$.budgetMode").value("SEPARATE"));
    }

    @Test
    @DisplayName("voltar para SEPARATE libera a renda consumida pelas verbas do negócio")
    void backToSeparate() throws Exception {
        String owner = token("biz-volta@example.com");
        income(owner, "3000.00");
        mei(owner, "2025-01-10");
        envelope(owner, "Pessoal", "2000.00", null);
        envelope(owner, "Negócio", "1000.00", "BUSINESS");
        budgetMode(owner, "COMBINED").andExpect(status().isOk());
        postEnvelope(owner, "Lazer", "LIMIT", "1000.00", null).andExpect(status().isBadRequest());

        budgetMode(owner, "SEPARATE").andExpect(status().isOk());

        postEnvelope(owner, "Lazer", "LIMIT", "1000.00", null).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("desativar com verba ativa do negócio é 409; arquivada, desativa e mantém receitas e DAS")
    void deactivate() throws Exception {
        String owner = token("biz-desativa@example.com");
        mei(owner, "2025-01-10");
        String business = envelope(owner, "Estoque", "100.00", "BUSINESS");
        revenue(owner, "1500.00", "2027-02-10");
        putAs(owner, DAS + "/{competence}", Map.of(), "2027-01").andExpect(status().is2xxSuccessful());

        deleteAs(owner, PROFILE).andExpect(status().isConflict());
        getAs(owner, PROFILE).andExpect(status().isOk());

        postAs(owner, "/api/v1/envelopes/{id}/archive", Map.of(), business).andExpect(status().isNoContent());
        deleteAs(owner, PROFILE).andExpect(status().isNoContent());
        getAs(owner, PROFILE).andExpect(status().isNotFound());

        mei(owner, "2025-01-10");
        assertThat(read(owner, REVENUES + "?year=2027").get("items").size()).isEqualTo(1);
        assertThat(read(owner, DAS).get("items").toString()).contains("\"paid\":true");
    }

    @Test
    @DisplayName("perfil, receitas e DAS entram na exportação e somem com a conta")
    void exportAndErasure() throws Exception {
        String owner = token("biz-titular@example.com");
        var ownerId = userId("biz-titular@example.com");
        mei(owner, "2025-01-10");
        revenue(owner, "1500.00", "2027-02-10");
        putAs(owner, DAS + "/{competence}", Map.of(), "2027-01").andExpect(status().is2xxSuccessful());

        getAs(owner, "/api/v1/privacy/export").andExpect(status().isOk())
                .andExpect(jsonPath("$.businessProfile[0].type").value("MEI"))
                .andExpect(jsonPath("$.businessRevenues[0].amount").value("1500.00"))
                .andExpect(jsonPath("$.dasPayments.length()").value(1));

        mockMvc.perform(delete("/api/v1/privacy/account").header("Authorization", "Bearer " + owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("password", PASSWORD))))
                .andExpect(status().isNoContent());

        for (String table : new String[] {"business_profile", "business_revenue", "das_payment"}) {
            assertThat(jdbc.queryForObject("SELECT count(*) FROM " + table + " WHERE owner_id = ?",
                    Integer.class, ownerId)).as(table).isZero();
        }
    }
}
