package br.com.controlegastos.investments.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import br.com.controlegastos.investments.application.QuoteProvider;
import br.com.controlegastos.investments.application.QuoteResult;
import br.com.controlegastos.investments.domain.B3Ticker;
import java.net.SocketTimeoutException;
import java.time.Instant;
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

/** Mapeamento da resposta da bolsai para {@link QuoteResult} (ADR-0051). */
class BolsaiQuoteProviderTest {

    private static final String URL = "https://bolsai.example/api/v1/stocks/PETR4/quote";
    private static final B3Ticker PETR4 = B3Ticker.of("PETR4");

    private MockRestServiceServer server;
    private BolsaiQuoteProvider provider;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        provider = new BolsaiQuoteProvider(builder.build(), "https://bolsai.example/", "segredo-da-chave");
    }

    @Test
    @DisplayName("envia a chave só no header X-API-Key; o instante é o fechamento do pregão em São Paulo")
    void readsCloseAndTradeDate() {
        server.expect(requestTo(URL))
                .andExpect(header("X-API-Key", "segredo-da-chave"))
                .andRespond(withSuccess(body("41.04", "\"2026-12-23\""), MediaType.APPLICATION_JSON));

        QuoteResult.Quoted quoted = (QuoteResult.Quoted) provider.fetch(PETR4);

        assertThat(quoted.price().toPlainString()).isEqualTo("41.04");
        assertThat(quoted.quotedAt()).isEqualTo(Instant.parse("2026-12-23T21:00:00Z"));
        server.verify();
    }

    @ParameterizedTest(name = "{0} vira {1}")
    @CsvSource({"10.125, 10.12", "10.135, 10.14", "41, 41.00"})
    @DisplayName("preço é arredondado a 2 casas com HALF_EVEN")
    void roundsHalfEven(String raw, String expected) {
        server.expect(requestTo(URL))
                .andRespond(withSuccess(body(raw, "\"2026-12-23\""), MediaType.APPLICATION_JSON));

        assertThat(((QuoteResult.Quoted) provider.fetch(PETR4)).price().toPlainString()).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "0", "-1.5", "0.004"})
    @DisplayName("fechamento ausente, zero ou negativo vira NotFound")
    void nonPositiveCloseIsNotFound(String close) {
        server.expect(requestTo(URL))
                .andRespond(withSuccess(body(close, "\"2026-12-23\""), MediaType.APPLICATION_JSON));

        assertThat(provider.fetch(PETR4)).isEqualTo(new QuoteResult.NotFound());
    }

    @ParameterizedTest
    @ValueSource(strings = {"<html>", "{\"close\":41.04}", "{\"close\":41.04,\"trade_date\":\"ontem\"}"})
    @DisplayName("corpo sem JSON ou sem data de pregão válida vira Unavailable bad_payload")
    void badPayload(String body) {
        server.expect(requestTo(URL)).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

        assertThat(provider.fetch(PETR4)).isEqualTo(new QuoteResult.Unavailable("bad_payload"));
    }

    @Test
    @DisplayName("404 vira NotFound, 429 RateLimited, 401 e 403 Rejected, 5xx e timeout Unavailable")
    void statuses() {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.NOT_FOUND));
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.FORBIDDEN));
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        server.expect(requestTo(URL)).andRespond(withException(new SocketTimeoutException("lento")));

        assertThat(provider.fetch(PETR4)).isEqualTo(new QuoteResult.NotFound());
        assertThat(provider.fetch(PETR4)).isEqualTo(new QuoteResult.RateLimited());
        assertThat(provider.fetch(PETR4)).isEqualTo(new QuoteResult.Rejected(401));
        assertThat(provider.fetch(PETR4)).isEqualTo(new QuoteResult.Rejected(403));
        assertThat(provider.fetch(PETR4)).isEqualTo(new QuoteResult.Unavailable("http_503"));
        assertThat(provider.fetch(PETR4)).isEqualTo(new QuoteResult.Unavailable("io"));
    }

    @Test
    @DisplayName("com chave usa a bolsai; sem chave fica na brapi, cada uma com seu limite de tickers")
    void selectsProviderByKey() {
        QuoteProviderConfiguration configuration = new QuoteProviderConfiguration();

        QuoteProvider bolsai = configuration.quoteProvider("https://b", "chave", "https://r", "token");
        QuoteProvider brapi = configuration.quoteProvider("https://b", " ", "https://r", "token");

        assertThat(bolsai).isInstanceOf(BolsaiQuoteProvider.class);
        assertThat(bolsai.dailyTickerLimit()).isEqualTo(150);
        assertThat(brapi).isInstanceOf(BrapiQuoteProvider.class);
        assertThat(brapi.dailyTickerLimit()).isEqualTo(45);
        assertThat(brapi.isConfigured()).isTrue();
    }

    private static String body(String close, String tradeDate) {
        return "{\"ticker\":\"PETR4\",\"trade_date\":" + tradeDate + ",\"open\":40.26,\"close\":" + close
                + ",\"volume\":60495300}";
    }
}
