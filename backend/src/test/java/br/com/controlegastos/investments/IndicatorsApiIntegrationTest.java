package br.com.controlegastos.investments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

/** investments/asset-fundamentals (leitura) e investments/price-ceiling. */
class IndicatorsApiIntegrationTest extends AbstractInvestmentsApiTest {

    private static final String INDICATORS = API + "/indicators";
    private static final String CEILING = API + "/price-ceiling";
    private static final String SETTINGS = CEILING + "/settings";

    @Test
    @DisplayName("indicadores do provedor com P/L e P/VP da cotação do dia")
    void stockIndicators() throws Exception {
        String titular = token("ind-acao@example.com");
        lot(titular, "INDA3", "STOCK");
        quote("INDA3", "20.00");
        fundamentals("INDA3", "40.00", "8.00", "10.00", "12.00");

        JsonNode item = json(getAs(titular, INDICATORS).andExpect(status().isOk()).andReturn()).get(0);

        assertThat(item.get("ticker").asString()).isEqualTo("INDA3");
        assertThat(item.get("referenceDate").asString()).isEqualTo("2026-06-30");
        assertThat(new BigDecimal(item.get("lpa").asString())).isEqualByComparingTo("8");
        assertThat(new BigDecimal(item.get("vpa").asString())).isEqualByComparingTo("10");
        assertThat(new BigDecimal(item.get("dividendYield").asString())).isEqualByComparingTo("12");
        assertThat(new BigDecimal(item.get("roe").asString())).isEqualByComparingTo("26.6");
        assertThat(item.get("priceToEarnings").asString()).isEqualTo("2.50");
        assertThat(item.get("priceToBook").asString()).isEqualTo("2.00");
        assertThat(item.get("roic").isNull()).isTrue();
    }

    @Test
    @DisplayName("LPA negativo anula o P/L; sem cotação anula os dois múltiplos")
    void multiplesNotAvailable() throws Exception {
        String titular = token("ind-multiplos@example.com");
        lot(titular, "INDB3", "STOCK");
        lot(titular, "INDC3", "STOCK");
        quote("INDB3", "20.00");
        fundamentals("INDB3", "40.00", "-1.50", "10.00", null);
        fundamentals("INDC3", "40.00", "8.00", "10.00", null);

        getAs(titular, INDICATORS)
                .andExpect(jsonPath("$[0].priceToEarnings").value(nullValue()))
                .andExpect(jsonPath("$[0].priceToBook").value("2.00"))
                .andExpect(jsonPath("$[1].priceToEarnings").value(nullValue()))
                .andExpect(jsonPath("$[1].priceToBook").value(nullValue()));
    }

    @Test
    @DisplayName("ticker sem cobertura aparece com indicadores null; só os do titular")
    void withoutCoverage() throws Exception {
        String titular = token("ind-etf@example.com");
        lot(titular, "INDD11", "STOCK");

        getAs(titular, INDICATORS)
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].ticker").value("INDD11"))
                .andExpect(jsonPath("$[0].referenceDate").value(nullValue()))
                .andExpect(jsonPath("$[0].lpa").value(nullValue()))
                .andExpect(jsonPath("$[0].dividendYield").value(nullValue()))
                .andExpect(jsonPath("$[0].ceiling").value(nullValue()));
        getAs(token("ind-ninguem@example.com"), INDICATORS).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    @DisplayName("yield padrão 6.00, sem método")
    void defaultSettings() throws Exception {
        getAs(token("teto-padrao@example.com"), SETTINGS)
                .andExpect(jsonPath("$.defaultMethod").value(nullValue()))
                .andExpect(jsonPath("$.bazinYield").value("6.00"));
    }

    @Test
    @DisplayName("ajuste por ativo vence o padrão, com margem e situação")
    void perAssetOverride() throws Exception {
        String titular = token("teto-ajuste@example.com");
        lot(titular, "TETA3", "STOCK");
        quote("TETA3", "32.00");
        fundamentals("TETA3", "30.00", "8.00", "20.00", "12.00");
        putAs(titular, SETTINGS, Map.of("defaultMethod", "BAZIN", "bazinYield", "6.00"))
                .andExpect(status().is2xxSuccessful());

        // provento = 12% de 30.00 = 3.60; teto = 3.60 / 6% = 60.00
        getAs(titular, INDICATORS)
                .andExpect(jsonPath("$[0].ceiling.method").value("BAZIN"))
                .andExpect(jsonPath("$[0].ceiling.price.amount").value("60.00"));

        putAs(titular, CEILING + "/TETA3", Map.of("method", "MANUAL", "manualPrice", money("40.00")))
                .andExpect(status().is2xxSuccessful());

        getAs(titular, INDICATORS)
                .andExpect(jsonPath("$[0].ceiling.method").value("MANUAL"))
                .andExpect(jsonPath("$[0].ceiling.price.amount").value("40.00"))
                .andExpect(jsonPath("$[0].ceiling.reason").value(nullValue()))
                .andExpect(jsonPath("$[0].ceiling.marginPct").value("25.00"))
                .andExpect(jsonPath("$[0].ceiling.status").value("BELOW_CEILING"));
    }

    @Test
    @DisplayName("valor digitado vence o do provedor")
    void typedValuesWin() throws Exception {
        String titular = token("teto-digitado@example.com");
        lot(titular, "TETB3", "STOCK");
        fundamentals("TETB3", "30.00", "1.00", "1.00", "12.00");

        putAs(titular, CEILING + "/TETB3", Map.of("method", "BAZIN",
                "annualDividendPerShare", money("2.40"), "bazinYield", "6.00"))
                .andExpect(status().is2xxSuccessful());
        getAs(titular, INDICATORS)
                .andExpect(jsonPath("$[0].ceiling.price.amount").value("40.00"))
                .andExpect(jsonPath("$[0].ceiling.marginPct").value(nullValue()))
                .andExpect(jsonPath("$[0].ceiling.status").value(nullValue()));

        putAs(titular, CEILING + "/TETB3", Map.of("method", "GRAHAM", "lpa", "8.00", "vpa", "20.00"))
                .andExpect(status().is2xxSuccessful());
        getAs(titular, INDICATORS).andExpect(jsonPath("$[0].ceiling.price.amount").value("60.00"));
    }

    @Test
    @DisplayName("Graham sem dado é MISSING_DATA e em fundo é NOT_APPLICABLE")
    void grahamReasons() throws Exception {
        String titular = token("teto-graham@example.com");
        lot(titular, "TETC3", "STOCK");
        lot(titular, "TETD11", "FII");
        putAs(titular, SETTINGS, Map.of("defaultMethod", "GRAHAM", "bazinYield", "6.00"))
                .andExpect(status().is2xxSuccessful());

        getAs(titular, INDICATORS)
                .andExpect(jsonPath("$[0].ceiling.price").value(nullValue()))
                .andExpect(jsonPath("$[0].ceiling.reason").value("MISSING_DATA"))
                .andExpect(jsonPath("$[1].ceiling.reason").value("NOT_APPLICABLE"));
    }

    @Test
    @DisplayName("yield ou preço manual não positivo responde 400")
    void invalidInputs() throws Exception {
        String titular = token("teto-invalido@example.com");

        for (String yield : new String[] {"0.00", "-1.00"}) {
            putAs(titular, SETTINGS, Map.of("defaultMethod", "BAZIN", "bazinYield", yield))
                    .andExpect(status().isBadRequest());
            putAs(titular, CEILING + "/TETE3", Map.of("method", "BAZIN", "bazinYield", yield))
                    .andExpect(status().isBadRequest());
        }
        putAs(titular, CEILING + "/TETE3", Map.of("method", "MANUAL", "manualPrice", money("0.00")))
                .andExpect(status().isBadRequest());
        putAs(titular, SETTINGS, Map.of("defaultMethod", "DCF", "bazinYield", "6.00"))
                .andExpect(status().isBadRequest());
        getAs(titular, SETTINGS).andExpect(jsonPath("$.defaultMethod").value(nullValue()));
    }

    @Test
    @DisplayName("preferências são só do titular, exportadas e apagadas com a conta")
    void privacy() throws Exception {
        String titular = token("teto-lgpd@example.com");
        UUID owner = jdbc.queryForObject("SELECT id FROM user_account WHERE email_normalized = "
                + "'teto-lgpd@example.com'", UUID.class);
        putAs(titular, SETTINGS, Map.of("defaultMethod", "BAZIN", "bazinYield", "7.00"))
                .andExpect(status().is2xxSuccessful());
        putAs(titular, CEILING + "/TETF3", Map.of("method", "MANUAL", "manualPrice", money("40.00")))
                .andExpect(status().is2xxSuccessful());

        getAs(token("teto-lgpd-outro@example.com"), SETTINGS).andExpect(jsonPath("$.defaultMethod").value(nullValue()));
        getAs(titular, "/api/v1/privacy/export")
                .andExpect(jsonPath("$.priceCeilingSettings[0].defaultMethod").value("BAZIN"))
                .andExpect(jsonPath("$.priceCeilingSettings[0].bazinYield").value("7.00"))
                .andExpect(jsonPath("$.priceCeilingAssets[0].ticker").value("TETF3"))
                .andExpect(jsonPath("$.priceCeilingAssets[0].method").value("MANUAL"))
                .andExpect(jsonPath("$.priceCeilingAssets[0].manualPrice").value("40.00"));

        mockMvc.perform(delete("/api/v1/privacy/account").header("Authorization", "Bearer " + titular)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("password", PASSWORD))))
                .andExpect(status().isNoContent());

        for (String table : new String[] {"price_ceiling_setting", "price_ceiling_asset"}) {
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE owner_id = ?", Integer.class,
                    owner)).isZero();
        }
    }

    @Test
    @DisplayName("ticker com lotes de classes diferentes aparece uma vez, como fundo")
    void mixedClassesAreListedOnce() throws Exception {
        String titular = token("ind-misto@example.com");
        lot(titular, "INDE11", "STOCK");
        lot(titular, "INDE11", "FII");
        putAs(titular, SETTINGS, Map.of("defaultMethod", "GRAHAM")).andExpect(status().isOk());

        getAs(titular, INDICATORS)
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].ceiling.reason").value("NOT_APPLICABLE"));
    }

    @Test
    @DisplayName("corpo que não é objeto responde 400 sem apagar as preferências")
    void nonObjectBody() throws Exception {
        String titular = token("teto-corpo@example.com");
        lot(titular, "TETH3", "STOCK");
        putAs(titular, SETTINGS, Map.of("defaultMethod", "BAZIN", "bazinYield", "7.00")).andExpect(status().isOk());
        putAs(titular, CEILING + "/TETH3", Map.of("method", "MANUAL", "manualPrice", money("40.00")))
                .andExpect(status().is2xxSuccessful());

        for (Object body : new Object[] {java.util.List.of(), "texto", 1}) {
            putAs(titular, SETTINGS, body).andExpect(status().isBadRequest());
            putAs(titular, CEILING + "/TETH3", body).andExpect(status().isBadRequest());
        }

        getAs(titular, SETTINGS).andExpect(jsonPath("$.bazinYield").value("7.00"));
        getAs(titular, INDICATORS).andExpect(jsonPath("$[0].ceiling.price.amount").value("40.00"));
    }

    @Test
    void requiresAuthentication() throws Exception {
        mockMvc.perform(get(INDICATORS)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(SETTINGS)).andExpect(status().isUnauthorized());
        mockMvc.perform(put(SETTINGS).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(put(CEILING + "/TETG3").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }

    private ResultActions putAs(String token, String path, Object body) throws Exception {
        return mockMvc.perform(put(path).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)));
    }

    private void lot(String token, String ticker, String type) throws Exception {
        create(token, API + "/stocks", Map.of("ticker", ticker, "quantity", 10, "unitPrice", money("10.00"),
                "purchaseDate", "2026-01-05", "assetType", type));
    }

    private void fundamentals(String ticker, String referencePrice, String lpa, String vpa, String dividendYield) {
        jdbc.update("INSERT INTO asset_fundamentals (ticker, reference_date, reference_price, lpa, vpa, "
                + "dividend_yield, roe, fetched_at) VALUES (?, '2026-06-30', ?::numeric, ?::numeric, ?::numeric, "
                + "?::numeric, 26.6, now())", ticker, referencePrice, lpa, vpa, dividendYield);
    }
}
