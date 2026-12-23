package br.com.controlegastos.investments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.investments.application.PortfolioSnapshotJob;
import br.com.controlegastos.investments.application.TreasuryPriceProvider;
import br.com.controlegastos.investments.application.TreasuryPriceRefresher;
import br.com.controlegastos.investments.application.TreasuryPriceResult;
import br.com.controlegastos.investments.domain.TreasuryPrice;
import br.com.controlegastos.investments.domain.TreasuryType;
import br.com.controlegastos.shared.money.Money;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.JsonNode;

/** Contrato HTTP da change add-expanded-portfolio. Hoje = 2026-11-26 em America/Sao_Paulo. */
@Import(ExpandedPortfolioApiIntegrationTest.MutableClockConfiguration.class)
class ExpandedPortfolioApiIntegrationTest extends AbstractInvestmentsApiTest {

    private static final Instant NOVEMBER = Instant.parse("2026-11-27T02:00:00Z");
    private static final String STOCKS = API + "/stocks";
    private static final String CDBS = API + "/cdbs";
    private static final String SAVINGS = API + "/savings-deposits";
    private static final String BONDS = API + "/treasury-bonds";
    private static final String TREASURY = API + "/treasury-positions";
    private static final String INCOMES = API + "/incomes";
    private static final String SUMMARY = API + "/summary";
    private static final String COMPARISONS = API + "/comparisons";
    private static final String EVOLUTION = API + "/evolution";

    static final class MutableClock extends Clock {
        volatile Instant now = NOVEMBER;

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            MutableClock source = this;
            return new Clock() {
                @Override
                public Instant instant() {
                    return source.now;
                }

                @Override
                public ZoneId getZone() {
                    return zone;
                }

                @Override
                public Clock withZone(ZoneId other) {
                    return source.withZone(other);
                }
            };
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class MutableClockConfiguration {
        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock();
        }
    }

    @MockitoBean TreasuryPriceProvider treasuryProvider;
    @Autowired TreasuryPriceRefresher treasuryRefresher;
    @Autowired PortfolioSnapshotJob snapshotJob;
    @Autowired MutableClock clock;

    @BeforeEach
    void resetSharedData() {
        clock.now = NOVEMBER;
        jdbc.update("DELETE FROM treasury_position");
        jdbc.update("DELETE FROM treasury_price");
        jdbc.update("DELETE FROM savings_rate");
        jdbc.update("INSERT INTO savings_rate (start_date, monthly_percent) VALUES "
                + "('2026-09-26', 0.5000), ('2026-10-26', 0.5000)");
        publishSelic("10500.00", "2026-11-25");
    }

    // ---- LCI / LCA e FII ----

    @ParameterizedTest
    @CsvSource({"LCI", "LCA"})
    void registersLciAndLca(String product) throws Exception {
        String titular = token(product.toLowerCase() + "@example.com");

        postAs(titular, CDBS, Map.of("product", product, "principal", money("10000.00"), "indexer", "CDI",
                "cdiPercent", "95.00", "startDate", "2026-09-17", "maturityDate", "2027-09-17"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.product").value(product));

        getAs(titular, CDBS).andExpect(jsonPath("$[0].product").value(product));
        getAs(token(product.toLowerCase() + "-outro@example.com"), CDBS).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void omittedProductIsCdbAndUnknownProductIsRejected() throws Exception {
        String titular = token("produto-default@example.com");

        postAs(titular, CDBS, cdb("10000.00", "0.1250", "2025-11-26", "2027-11-26"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.product").value("CDB"));
        postAs(titular, CDBS, Map.of("product", "CRI", "principal", money("10.00"), "annualRate", "0.1000",
                "startDate", "2026-01-01", "maturityDate", "2027-01-01"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void lotCarriesTheAssetType() throws Exception {
        String titular = token("tipo-lote@example.com");

        postAs(titular, STOCKS, lot("PETR4", 1, "10.00")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.assetType").value("STOCK"));
        postAs(titular, STOCKS, fii("MXRF11", 1, "10.00")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.assetType").value("FII"));
        getAs(titular, STOCKS).andExpect(jsonPath("$[?(@.ticker=='MXRF11')].assetType").value("FII"));
        postAs(titular, STOCKS, Map.of("ticker", "BOVA11", "quantity", 1, "unitPrice", money("10.00"),
                "purchaseDate", "2026-11-03", "assetType", "ETF"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void fiiAppearsApartFromStocksAndWithoutQuoteMakesTheSummaryIncomplete() throws Exception {
        String titular = token("fii@example.com");
        create(titular, STOCKS, fii("HGLG11", 10, "100.00"));

        getAs(titular, SUMMARY)
                .andExpect(jsonPath("$.stocks.length()").value(0))
                .andExpect(jsonPath("$.fiis[0].ticker").value("HGLG11"))
                .andExpect(jsonPath("$.fiis[0].currentValue").value(nullValue()))
                .andExpect(jsonPath("$.complete").value(false))
                .andExpect(jsonPath("$.totalCost.amount").value("0.00"))
                .andExpect(jsonPath("$.totalCurrent.amount").value("0.00"));
        getAs(token("fii-outro@example.com"), SUMMARY).andExpect(jsonPath("$.fiis.length()").value(0));
    }

    // ---- poupança ----

    @Test
    void savingsDepositShowsCreditedBalanceAndIsExempt() throws Exception {
        String titular = token("poupanca@example.com");

        postAs(titular, SAVINGS, deposit("1000.00", "2026-09-26"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.amount.amount").value("1000.00"))
                .andExpect(jsonPath("$.depositDate").value("2026-09-26"));

        getAs(titular, SAVINGS)
                .andExpect(jsonPath("$[0].balance.amount").value("1010.02"))
                .andExpect(jsonPath("$[0].iof.amount").value("0.00"))
                .andExpect(jsonPath("$[0].incomeTax.amount").value("0.00"))
                .andExpect(jsonPath("$[0].netValue.amount").value("1010.02"));
    }

    @ParameterizedTest
    @CsvSource({"1000.00,2012-05-03", "1000.00,2026-11-27", "0.00,2026-01-10", "-1.00,2026-01-10",
            "10.001,2026-01-10"})
    void invalidDepositIsRejected(String amount, String date) throws Exception {
        String titular = token("poupanca-invalida-" + date + amount + "@example.com");

        postAs(titular, SAVINGS, deposit(amount, date)).andExpect(status().isBadRequest());
    }

    @Test
    void savingsDepositBelongsOnlyToTheTitular() throws Exception {
        String titular = token("poupanca-dono@example.com");
        String other = token("poupanca-outro@example.com");
        String id = create(titular, SAVINGS, deposit("50.00", "2012-05-04")).get("id").asString();

        getAs(other, SAVINGS).andExpect(jsonPath("$.length()").value(0));
        deleteAs(other, SAVINGS + "/" + id).andExpect(status().isNotFound());
        mockMvc.perform(get(SAVINGS)).andExpect(status().isUnauthorized());
        deleteAs(titular, SAVINGS + "/" + id).andExpect(status().isNoContent());
        getAs(titular, SAVINGS).andExpect(jsonPath("$.length()").value(0));
    }

    // ---- Tesouro ----

    @Test
    void catalogListsTitlesWithPriceAndDate() throws Exception {
        getAs(token("catalogo@example.com"), BONDS)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].type").value("SELIC"))
                .andExpect(jsonPath("$[0].maturityDate").value("2031-03-01"))
                .andExpect(jsonPath("$[0].unitPrice.amount").value("10500.00"))
                .andExpect(jsonPath("$[0].priceDate").value("2026-11-25"));
    }

    @Test
    void treasuryPositionIsValuedAtTheRedemptionPrice() throws Exception {
        String titular = token("tesouro@example.com");

        postAs(titular, TREASURY, selic("2.00", "10000.00", "2025-11-26"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.cost.amount").value("20000.00"));

        getAs(titular, TREASURY)
                .andExpect(jsonPath("$[0].type").value("SELIC"))
                .andExpect(jsonPath("$[0].quantity").value("2.00"))
                .andExpect(jsonPath("$[0].currentValue.amount").value("21000.00"))
                .andExpect(jsonPath("$[0].priceDate").value("2026-11-25"))
                .andExpect(jsonPath("$[0].pnl.amount").value("1000.00"))
                .andExpect(jsonPath("$[0].iof.amount").value("0.00"))
                .andExpect(jsonPath("$[0].incomeTax.amount").value("175.00"))
                .andExpect(jsonPath("$[0].netValue.amount").value("20825.00"));
    }

    @Test
    void treasuryValueRoundsHalfEven() throws Exception {
        String titular = token("tesouro-arredonda@example.com");
        publishSelic("10000.50", "2026-11-26");
        create(titular, TREASURY, selic("0.01", "10000.00", "2026-01-05"));

        getAs(titular, TREASURY).andExpect(jsonPath("$[0].currentValue.amount").value("100.00"));
    }

    @Test
    void treasuryBelowCostPaysNoTax() throws Exception {
        String titular = token("tesouro-negativo@example.com");
        publishSelic("9500.00", "2026-11-26");
        create(titular, TREASURY, selic("2.00", "10000.00", "2026-11-20"));

        getAs(titular, TREASURY)
                .andExpect(jsonPath("$[0].iof.amount").value("0.00"))
                .andExpect(jsonPath("$[0].incomeTax.amount").value("0.00"))
                .andExpect(jsonPath("$[0].netValue.amount").value("19000.00"));
    }

    @Test
    void sourceFailureKeepsThePreviousPriceAndDate() throws Exception {
        String titular = token("tesouro-falha@example.com");
        create(titular, TREASURY, selic("2.00", "10000.00", "2026-01-05"));
        when(treasuryProvider.fetchLatest()).thenReturn(new TreasuryPriceResult.Unavailable("io"));

        treasuryRefresher.refresh();

        getAs(titular, TREASURY)
                .andExpect(jsonPath("$[0].currentValue.amount").value("21000.00"))
                .andExpect(jsonPath("$[0].priceDate").value("2026-11-25"));
    }

    @ParameterizedTest
    @CsvSource({"SELIC,2099-01-01,2.00,10000.00,2026-01-05", "SELIC,2031-03-01,0.00,10000.00,2026-01-05",
            "SELIC,2031-03-01,1.001,10000.00,2026-01-05", "SELIC,2031-03-01,1.00,0.00,2026-01-05",
            "SELIC,2031-03-01,1.00,10000.00,2026-11-27", "IGPM,2031-03-01,1.00,10000.00,2026-01-05"})
    void invalidTreasuryPositionIsRejected(String type, String maturity, String quantity, String price,
                                           String date) throws Exception {
        String titular = token("tesouro-invalido-" + type + maturity + quantity + price + date + "@example.com");

        postAs(titular, TREASURY, treasury(type, maturity, quantity, price, date)).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("terceiro e participante de verba não veem nem excluem a posição")
    void treasuryBelongsOnlyToTheTitular() throws Exception {
        String titular = token("tesouro-dono@example.com");
        String participant = token("tesouro-part@example.com");
        jdbc.update("UPDATE user_account SET email_verified_at = now() WHERE email_normalized IN (?, ?)",
                "tesouro-dono@example.com", "tesouro-part@example.com");
        String envelope = create(titular, "/api/v1/envelopes",
                Map.of("name", "Casa", "purpose", "LIMIT", "baseAmount", money("100.00"))).get("id").asString();
        create(titular, "/api/v1/envelopes/" + envelope + "/participants",
                Map.of("email", "tesouro-part@example.com"));
        String id = create(titular, TREASURY, selic("1.00", "10000.00", "2026-01-05")).get("id").asString();

        getAs(participant, TREASURY).andExpect(jsonPath("$.length()").value(0));
        deleteAs(participant, TREASURY + "/" + id).andExpect(status().isNotFound());
        mockMvc.perform(get(TREASURY)).andExpect(status().isUnauthorized());
        getAs(titular, TREASURY).andExpect(jsonPath("$.length()").value(1));
        deleteAs(titular, TREASURY + "/" + id).andExpect(status().isNoContent());
    }

    // ---- proventos ----

    @Test
    void jcpIsTaxedByPaymentDate() throws Exception {
        String titular = token("jcp@example.com");
        create(titular, INCOMES, income("ITUB4", "JCP", "2025-12-31", "100.00"));
        create(titular, INCOMES, income("ITUB4", "JCP", "2026-01-01", "100.00"));

        getAs(titular, INCOMES)
                .andExpect(jsonPath("$[?(@.paymentDate=='2025-12-31')].incomeTax.amount").value("15.00"))
                .andExpect(jsonPath("$[?(@.paymentDate=='2026-01-01')].incomeTax.amount").value("17.50"))
                .andExpect(jsonPath("$[?(@.paymentDate=='2026-01-01')].netAmount.amount").value("82.50"));
    }

    @Test
    void dividendThresholdSumsTheCompanyMonth() throws Exception {
        String titular = token("dividendo@example.com");
        create(titular, INCOMES, income("PETR3", "DIVIDEND", "2026-03-05", "30000.00"));
        create(titular, INCOMES, income("PETR4", "DIVIDEND", "2026-03-20", "30000.00"));
        create(titular, INCOMES, income("VALE3", "DIVIDEND", "2026-03-20", "50000.00"));
        create(titular, INCOMES, income("PETR4", "DIVIDEND", "2026-04-01", "20000.00"));

        getAs(titular, INCOMES)
                .andExpect(jsonPath("$[?(@.ticker=='PETR3')].incomeTax.amount").value("3000.00"))
                .andExpect(jsonPath("$[?(@.paymentDate=='2026-03-20' && @.ticker=='PETR4')].netAmount.amount")
                        .value("27000.00"))
                .andExpect(jsonPath("$[?(@.ticker=='VALE3')].incomeTax.amount").value("0.00"))
                .andExpect(jsonPath("$[?(@.paymentDate=='2026-04-01')].incomeTax.amount").value("0.00"));
    }

    @Test
    void fiiIncomeAndAmortizationHaveNoTax() throws Exception {
        String titular = token("provento-isento@example.com");
        create(titular, INCOMES, income("MXRF11", "FII_INCOME", "2026-03-05", "80000.00"));
        create(titular, INCOMES, income("MXRF11", "AMORTIZATION", "2026-03-06", "10.00"));

        getAs(titular, INCOMES)
                .andExpect(jsonPath("$[?(@.type=='FII_INCOME')].incomeTax.amount").value("0.00"))
                .andExpect(jsonPath("$[?(@.type=='AMORTIZATION')].netAmount.amount").value("10.00"));
    }

    @ParameterizedTest
    @CsvSource({"ITUB4,DIVIDEND,2026-11-27,10.00", "ITUB4,DIVIDEND,2026-01-05,0.00",
            "ITUB4,BONUS,2026-01-05,10.00", "X,DIVIDEND,2026-01-05,10.00"})
    void invalidIncomeIsRejected(String ticker, String type, String date, String amount) throws Exception {
        String titular = token("provento-invalido-" + ticker + type + date + amount + "@example.com");

        postAs(titular, INCOMES, income(ticker, type, date, amount)).andExpect(status().isBadRequest());
    }

    @Test
    void incomeDoesNotTouchTheBudgetAndOnlyTheTitularDeletesIt() throws Exception {
        String titular = token("provento-dono@example.com");
        String id = create(titular, INCOMES, income("ITUB4", "DIVIDEND", "2026-03-05", "10.00")).get("id").asString();

        assertThat(jdbc.queryForObject("SELECT count(*) FROM ledger_entry e JOIN user_account u ON u.id = e.owner_id "
                + "WHERE u.email_normalized = 'provento-dono@example.com'", Integer.class)).isZero();
        deleteAs(token("provento-outro@example.com"), INCOMES + "/" + id).andExpect(status().isNotFound());
        mockMvc.perform(get(INCOMES)).andExpect(status().isUnauthorized());
        deleteAs(titular, INCOMES + "/" + id).andExpect(status().isNoContent());
    }

    // ---- líquido e resumo ----

    @Test
    void cdbShowsNetEstimateAndDaysStopAtMaturity() throws Exception {
        String titular = token("liquido-cdb@example.com");
        create(titular, CDBS, cdb("10000.00", "0.1250", "2025-11-26", "2027-11-26"));
        create(titular, CDBS, cdb("10000.00", "0.1250", "2025-11-26", "2026-05-25"));

        JsonNode list = json(getAs(titular, CDBS).andReturn());

        for (JsonNode position : list) {
            boolean matured = position.get("maturityDate").asString().equals("2026-05-25");
            BigDecimal gross = amount(position, "estimatedValue");
            BigDecimal tax = gross.subtract(new BigDecimal("10000.00"))
                    .multiply(new BigDecimal(matured ? "0.225" : "0.175")).setScale(2, RoundingMode.HALF_EVEN);
            assertThat(amount(position, "iof")).isEqualByComparingTo("0");
            assertThat(amount(position, "incomeTax")).isEqualByComparingTo(tax);
            assertThat(amount(position, "netValue")).isEqualByComparingTo(gross.subtract(tax));
        }
    }

    @Test
    void summaryCoversEveryProductWithNetTotal() throws Exception {
        String titular = token("resumo-misto@example.com");
        create(titular, CDBS, cdb("10000.00", "0.1250", "2025-11-26", "2027-11-26"));
        create(titular, CDBS, Map.of("product", "LCA", "principal", money("10000.00"), "annualRate", "0.1000",
                "startDate", "2025-11-26", "maturityDate", "2027-11-26"));
        create(titular, SAVINGS, deposit("1000.00", "2026-09-26"));
        create(titular, TREASURY, selic("2.00", "10000.00", "2025-11-26"));
        create(titular, STOCKS, fii("KNRI11", 100, "10.00"));
        quote("KNRI11", "11.00");
        create(titular, INCOMES, income("KNRI11", "FII_INCOME", "2026-03-05", "50.00"));

        getAs(titular, SUMMARY)
                .andExpect(jsonPath("$.complete").value(true))
                .andExpect(jsonPath("$.cdbs.length()").value(2))
                .andExpect(jsonPath("$.cdbs[?(@.product=='LCA')].incomeTax.amount").value("0.00"))
                .andExpect(jsonPath("$.savings[0].balance.amount").value("1010.02"))
                .andExpect(jsonPath("$.treasuries[0].currentValue.amount").value("21000.00"))
                .andExpect(jsonPath("$.fiis[0].pnl.amount").value("100.00"))
                .andExpect(jsonPath("$.totalIncome.amount").value("50.00"))
                .andExpect(jsonPath("$.totalCost.amount").value("42000.00"))
                .andExpect(jsonPath("$.totalCurrent.amount").value("45360.02"))
                .andExpect(jsonPath("$.totalPnl.amount").value("3360.02"))
                .andExpect(jsonPath("$.totalNet.amount").value("44966.27"));

        getAs(token("resumo-misto-outro@example.com"), SUMMARY)
                .andExpect(jsonPath("$.savings.length()").value(0))
                .andExpect(jsonPath("$.treasuries.length()").value(0))
                .andExpect(jsonPath("$.totalIncome.amount").value("0.00"))
                .andExpect(jsonPath("$.totalNet.amount").value("0.00"));
    }

    // ---- comparação ----

    @Test
    void comparisonKeepsRequestOrderAndAppliesEachTaxRule() throws Exception {
        String titular = token("compara@example.com");
        Map<String, Object> cdbItem = Map.of("product", "CDB", "indexer", "PREFIXED", "annualRate", "0.1250");
        Map<String, Object> lciItem = Map.of("product", "LCI", "indexer", "PREFIXED", "annualRate", "0.1000");

        postAs(titular, COMPARISONS, comparison("10000.00", 365,
                List.of(lciItem, cdbItem, Map.of("product", "SAVINGS"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.items[0].product").value("LCI"))
                .andExpect(jsonPath("$.items[0].grossValue.amount").value("11000.00"))
                .andExpect(jsonPath("$.items[0].incomeTax.amount").value("0.00"))
                .andExpect(jsonPath("$.items[0].netValue.amount").value("11000.00"))
                .andExpect(jsonPath("$.items[1].product").value("CDB"))
                .andExpect(jsonPath("$.items[1].grossValue.amount").value("11250.00"))
                .andExpect(jsonPath("$.items[1].iof.amount").value("0.00"))
                .andExpect(jsonPath("$.items[1].incomeTax.amount").value("218.75"))
                .andExpect(jsonPath("$.items[1].netValue.amount").value("11031.25"))
                .andExpect(jsonPath("$.items[2].product").value("SAVINGS"))
                .andExpect(jsonPath("$.items[2].incomeTax.amount").value("0.00"));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM cdb_position p JOIN user_account u ON u.id = p.owner_id "
                + "WHERE u.email_normalized = 'compara@example.com'", Integer.class)).isZero();
    }

    @Test
    void comparisonRejectsInvalidInputAndAnonymous() throws Exception {
        String titular = token("compara-invalida@example.com");
        Map<String, Object> savings = Map.of("product", "SAVINGS");

        for (Object body : List.of(
                comparison("0.00", 30, List.of(savings)),
                comparison("10.00", 0, List.of(savings)),
                comparison("10.00", 3601, List.of(savings)),
                comparison("10.00", 30, List.of()),
                comparison("10.00", 30, java.util.Collections.nCopies(7, savings)),
                comparison("10.00", 30, List.of(Map.of("product", "TESOURO"))))) {
            postAs(titular, COMPARISONS, body).andExpect(status().isBadRequest());
        }
        mockMvc.perform(post(COMPARISONS).contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(comparison("10.00", 30, List.of(savings)))))
                .andExpect(status().isUnauthorized());
    }

    // ---- evolução ----

    @Test
    void sameMonthIsUpdatedAndMissingPriceMarksItIncomplete() throws Exception {
        String titular = token("evolucao@example.com");
        create(titular, SAVINGS, deposit("1000.00", "2026-09-26"));
        snapshotJob.run();
        create(titular, STOCKS, lot("WEGE3", 1, "10.00"));
        snapshotJob.run();

        getAs(titular, EVOLUTION)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].month").value("2026-11"))
                .andExpect(jsonPath("$[0].complete").value(false))
                .andExpect(jsonPath("$[0].savings.cost.amount").value("1000.00"))
                .andExpect(jsonPath("$[0].savings.current.amount").value("1010.02"))
                .andExpect(jsonPath("$[0].stocks.current.amount").value("0.00"))
                .andExpect(jsonPath("$[0].fixedIncome.current.amount").value("0.00"))
                .andExpect(jsonPath("$[0].treasury.current.amount").value("0.00"))
                .andExpect(jsonPath("$[0].fiis.current.amount").value("0.00"));
    }

    @Test
    void historyIsAscendingAndOnlyTheTitulars() throws Exception {
        String titular = token("evolucao-ordem@example.com");
        create(titular, SAVINGS, deposit("10.00", "2026-01-05"));
        snapshotJob.run();
        clock.now = Instant.parse("2026-12-15T15:00:00Z");
        snapshotJob.run();

        getAs(login("evolucao-ordem@example.com"), EVOLUTION)
                .andExpect(jsonPath("$[0].month").value("2026-11"))
                .andExpect(jsonPath("$[1].month").value("2026-12"))
                .andExpect(jsonPath("$.length()").value(2));
        getAs(token("evolucao-outro@example.com"), EVOLUTION).andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(get(EVOLUTION)).andExpect(status().isUnauthorized());
    }

    // ---- direitos do titular ----

    @Test
    void newDataIsExportedAndErased() throws Exception {
        String titular = token("direitos@example.com");
        create(titular, CDBS, Map.of("product", "LCI", "principal", money("10.00"), "annualRate", "0.1000",
                "startDate", "2026-01-05", "maturityDate", "2027-01-05"));
        create(titular, STOCKS, fii("XPML11", 1, "10.00"));
        create(titular, SAVINGS, deposit("10.00", "2026-01-05"));
        create(titular, TREASURY, selic("1.00", "10000.00", "2026-01-05"));
        create(titular, INCOMES, income("XPML11", "FII_INCOME", "2026-03-05", "1.00"));
        snapshotJob.run();
        String ownerId = jdbc.queryForObject("SELECT id::text FROM user_account WHERE email_normalized = ?",
                String.class, "direitos@example.com");

        getAs(titular, "/api/v1/privacy/export")
                .andExpect(jsonPath("$.cdbPositions[0].product").value("LCI"))
                .andExpect(jsonPath("$.stockLots[0].assetType").value("FII"))
                .andExpect(jsonPath("$.savingsDeposits[0].amount").value("10.00"))
                .andExpect(jsonPath("$.treasuryPositions[0].quantity").value("1.00"))
                .andExpect(jsonPath("$.investmentIncomes[0].grossAmount").value("1.00"))
                .andExpect(jsonPath("$.portfolioSnapshots.length()").value(1));

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .delete("/api/v1/privacy/account").header("Authorization", "Bearer " + titular)
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("password", PASSWORD))))
                .andExpect(status().isNoContent());

        for (String table : List.of("savings_deposit", "treasury_position", "investment_income",
                "portfolio_snapshot")) {
            assertThat(jdbc.queryForObject("SELECT count(*) FROM " + table + " WHERE owner_id = ?::uuid",
                    Integer.class, ownerId)).as(table).isZero();
        }
    }

    // ---- helpers ----

    private void publishSelic(String price, String priceDate) {
        when(treasuryProvider.fetchLatest()).thenReturn(new TreasuryPriceResult.Available(List.of(
                new TreasuryPrice(TreasuryType.SELIC, LocalDate.parse("2031-03-01"), LocalDate.parse(priceDate),
                        Money.brl(price)))));
        treasuryRefresher.refresh();
    }

    private static BigDecimal amount(JsonNode node, String field) {
        return new BigDecimal(node.get(field).get("amount").asString());
    }

    private static Map<String, Object> cdb(String principal, String rate, String start, String maturity) {
        return Map.of("principal", money(principal), "annualRate", rate, "startDate", start,
                "maturityDate", maturity);
    }

    private static Map<String, Object> lot(String ticker, long quantity, String unitPrice) {
        return Map.of("ticker", ticker, "quantity", quantity, "unitPrice", money(unitPrice),
                "purchaseDate", "2026-11-03");
    }

    private static Map<String, Object> fii(String ticker, long quantity, String unitPrice) {
        return Map.of("ticker", ticker, "quantity", quantity, "unitPrice", money(unitPrice),
                "purchaseDate", "2026-11-03", "assetType", "FII");
    }

    private static Map<String, Object> deposit(String amount, String date) {
        return Map.of("amount", money(amount), "depositDate", date);
    }

    private static Map<String, Object> selic(String quantity, String price, String date) {
        return treasury("SELIC", "2031-03-01", quantity, price, date);
    }

    private static Map<String, Object> treasury(String type, String maturity, String quantity, String price,
                                                String date) {
        return Map.of("type", type, "maturityDate", maturity, "quantity", quantity, "unitPrice", money(price),
                "purchaseDate", date);
    }

    private static Map<String, Object> income(String ticker, String type, String date, String amount) {
        return Map.of("ticker", ticker, "type", type, "paymentDate", date, "grossAmount", money(amount));
    }

    private static Map<String, Object> comparison(String amount, int days, List<Map<String, Object>> items) {
        return Map.of("amount", money(amount), "days", days, "items", items);
    }
}
