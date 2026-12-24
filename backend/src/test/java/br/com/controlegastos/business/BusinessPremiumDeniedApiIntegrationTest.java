package br.com.controlegastos.business;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.identity.application.PremiumAccess;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

class BusinessPremiumDeniedApiIntegrationTest extends AbstractBusinessApiTest {

    @MockitoBean PremiumAccess premium;

    @Test
    @DisplayName("premium negado responde 403 PREMIUM_REQUIRED em todos os endpoints de negócio")
    void forbidden() throws Exception {
        when(premium.isAllowed(any())).thenReturn(false);
        String owner = token("biz-premium@example.com");

        for (ResultActions result : List.of(
                getAs(owner, PROFILE),
                putAs(owner, PROFILE, Map.of("type", "AUTONOMOUS")),
                deleteAs(owner, PROFILE),
                getAs(owner, REVENUES + "?year=2027"),
                postRevenue(owner, "10.00", "Serviço", "2027-03-01"),
                deleteAs(owner, REVENUES + "/{id}", java.util.UUID.randomUUID()),
                getAs(owner, SUMMARY, 2027),
                getAs(owner, DAS),
                putAs(owner, DAS + "/{competence}", Map.of(), "2027-01"),
                deleteAs(owner, DAS + "/{competence}", "2027-01"))) {
            result.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("PREMIUM_REQUIRED"));
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM business_profile WHERE owner_id = ?", Integer.class,
                userId("biz-premium@example.com"))).isZero();
    }
}
