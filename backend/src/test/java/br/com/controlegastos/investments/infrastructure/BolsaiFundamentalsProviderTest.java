package br.com.controlegastos.investments.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import br.com.controlegastos.investments.application.Fundamentals;
import br.com.controlegastos.investments.application.FundamentalsResult;
import br.com.controlegastos.investments.domain.AssetType;
import br.com.controlegastos.investments.domain.B3Ticker;
import java.io.IOException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/**
 * Fundamentos da bolsai (ADR-0051). As fixtures vêm dos exemplos da documentação pública,
 * não de respostas reais obtidas com chave.
 */
class BolsaiFundamentalsProviderTest {

    private static final String STOCK_URL = "https://bolsai.example/api/v1/fundamentals/PETR4";
    private static final String FUND_URL = "https://bolsai.example/api/v1/fiis/HGLG11";
    private static final B3Ticker PETR4 = B3Ticker.of("PETR4");

    private MockRestServiceServer server;
    private BolsaiFundamentalsProvider provider;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        provider = new BolsaiFundamentalsProvider(builder.build(), "https://bolsai.example/", "segredo-da-chave");
    }

    @Test
    @DisplayName("ação: lê /fundamentals com a chave só no header")
    void stock() throws IOException {
        server.expect(requestTo(STOCK_URL))
                .andExpect(header("X-API-Key", "segredo-da-chave"))
                .andRespond(withSuccess(fixture("fundamentals-petr4"), MediaType.APPLICATION_JSON));

        Fundamentals f = ((FundamentalsResult.Found) provider.fetch(PETR4, AssetType.STOCK)).fundamentals();

        assertThat(f.referenceDate()).isEqualTo(LocalDate.parse("2025-12-31"));
        assertThat(f.referencePrice()).isEqualByComparingTo("45.67");
        assertThat(f.lpa()).isEqualByComparingTo("8.54");
        assertThat(f.vpa()).isEqualByComparingTo("32.26");
        assertThat(f.dividendYield()).isEqualByComparingTo("12.3");
        assertThat(f.roe()).isEqualByComparingTo("26.6");
        assertThat(f.roic()).isEqualByComparingTo("17.4");
        assertThat(f.grossMargin()).isEqualByComparingTo("47.6");
        assertThat(f.ebitdaMargin()).isEqualByComparingTo("39.6");
        assertThat(f.netMargin()).isEqualByComparingTo("22.23");
        assertThat(f.netDebtEbitda()).isEqualByComparingTo("1.18");
        assertThat(f.debtEquity()).isEqualByComparingTo("0.92");
        assertThat(f.evEbitda()).isEqualByComparingTo("3.27");
        assertThat(f.vacancy()).isNull();
        server.verify();
    }

    @ParameterizedTest
    @CsvSource({"FII", "FIAGRO"})
    @DisplayName("FII e Fiagro: lê /fiis com VPA, DY 12m e vacância")
    void fund(AssetType type) throws IOException {
        server.expect(requestTo(FUND_URL))
                .andRespond(withSuccess(fixture("fiis-hglg11"), MediaType.APPLICATION_JSON));

        Fundamentals f = ((FundamentalsResult.Found) provider.fetch(B3Ticker.of("HGLG11"), type)).fundamentals();

        assertThat(f.referenceDate()).isEqualTo(LocalDate.parse("2026-02-28"));
        assertThat(f.referencePrice()).isEqualByComparingTo("162.45");
        assertThat(f.vpa()).isEqualByComparingTo("148.32");
        assertThat(f.dividendYield()).isEqualByComparingTo("8.74");
        assertThat(f.vacancy()).isEqualByComparingTo("2.91");
        assertThat(f.lpa()).isNull();
        server.verify();
    }

    @Test
    @DisplayName("campo ausente ou nulo vira null")
    void missingFields() {
        server.expect(requestTo(STOCK_URL)).andRespond(withSuccess(
                "{\"ticker\":\"PETR4\",\"reference_date\":\"2025-12-31\",\"lpa\":null}", MediaType.APPLICATION_JSON));

        Fundamentals f = ((FundamentalsResult.Found) provider.fetch(PETR4, AssetType.STOCK)).fundamentals();

        assertThat(f.lpa()).isNull();
        assertThat(f.vpa()).isNull();
        assertThat(f.referencePrice()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"<html>", "[]", "{\"reference_date\":\"ontem\"}"})
    @DisplayName("corpo inválido vira Unavailable bad_payload")
    void badPayload(String body) {
        server.expect(requestTo(STOCK_URL)).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

        assertThat(provider.fetch(PETR4, AssetType.STOCK))
                .isEqualTo(new FundamentalsResult.Unavailable("bad_payload"));
    }

    @Test
    @DisplayName("404, 429, 401, 403, 5xx e timeout")
    void statuses() {
        for (HttpStatus status : new HttpStatus[] {HttpStatus.NOT_FOUND, HttpStatus.TOO_MANY_REQUESTS,
                HttpStatus.UNAUTHORIZED, HttpStatus.FORBIDDEN, HttpStatus.SERVICE_UNAVAILABLE}) {
            server.expect(requestTo(STOCK_URL)).andRespond(withStatus(status));
        }
        server.expect(requestTo(STOCK_URL)).andRespond(withException(new SocketTimeoutException("lento")));

        assertThat(provider.fetch(PETR4, AssetType.STOCK)).isEqualTo(new FundamentalsResult.NotFound());
        assertThat(provider.fetch(PETR4, AssetType.STOCK)).isEqualTo(new FundamentalsResult.RateLimited());
        assertThat(provider.fetch(PETR4, AssetType.STOCK)).isEqualTo(new FundamentalsResult.Rejected(401));
        assertThat(provider.fetch(PETR4, AssetType.STOCK)).isEqualTo(new FundamentalsResult.Rejected(403));
        assertThat(provider.fetch(PETR4, AssetType.STOCK)).isEqualTo(new FundamentalsResult.Unavailable("http_503"));
        assertThat(provider.fetch(PETR4, AssetType.STOCK)).isEqualTo(new FundamentalsResult.Unavailable("io"));
    }

    @Test
    @DisplayName("sem chave fica desligado")
    void notConfigured() {
        assertThat(new BolsaiFundamentalsProvider(RestClient.create(), "https://b", " ").isConfigured()).isFalse();
        assertThat(provider.isConfigured()).isTrue();
    }

    private String fixture(String name) throws IOException {
        try (var stream = getClass().getResourceAsStream("/bolsai/" + name + ".json")) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
