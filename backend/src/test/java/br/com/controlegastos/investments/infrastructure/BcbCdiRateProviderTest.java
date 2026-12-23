package br.com.controlegastos.investments.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import br.com.controlegastos.investments.application.CdiDailyRate;
import br.com.controlegastos.investments.application.CdiSeriesResult;
import java.net.SocketTimeoutException;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** Mapeamento da resposta do SGS 12 (BCB) para {@link CdiSeriesResult} (ADR-0039). */
class BcbCdiRateProviderTest {

    private static final String URL =
            "https://bcb.example/dados/serie/bcdata.sgs.12/dados?formato=json&dataInicial=17/09/2026";
    private static final LocalDate FROM = LocalDate.parse("2026-09-17");

    private MockRestServiceServer server;
    private BcbCdiRateProvider provider;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        provider = new BcbCdiRateProvider(builder.build(), "https://bcb.example/");
    }

    @Test
    void readsDatesAndValuesAsBigDecimalFromText() {
        server.expect(once(), requestTo(URL)).andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(
                        "[{\"data\":\"17/09/2026\",\"valor\":\"0.050788\"},"
                                + "{\"data\":\"18/09/2026\",\"valor\":\"0.050790\"}]",
                        MediaType.APPLICATION_JSON));

        CdiSeriesResult result = provider.fetchSince(FROM);

        assertThat(result).isInstanceOf(CdiSeriesResult.Available.class);
        var rates = ((CdiSeriesResult.Available) result).rates();
        assertThat(rates).extracting(CdiDailyRate::date)
                .containsExactly(LocalDate.parse("2026-09-17"), LocalDate.parse("2026-09-18"));
        assertThat(rates.get(1).dailyPercent().toPlainString()).isEqualTo("0.050790");
        server.verify();
    }

    @Test
    void discardsNonPositiveAndNonNumericValues() {
        server.expect(once(), requestTo(URL)).andRespond(withSuccess(
                "[{\"data\":\"17/09/2026\",\"valor\":\"0\"},{\"data\":\"18/09/2026\",\"valor\":\"-0.05\"},"
                        + "{\"data\":\"19/09/2026\",\"valor\":\"abc\"},{\"data\":\"21/09/2026\",\"valor\":\"0.050788\"}]",
                MediaType.APPLICATION_JSON));

        var result = (CdiSeriesResult.Available) provider.fetchSince(FROM);

        assertThat(result.rates()).extracting(CdiDailyRate::date).containsExactly(LocalDate.parse("2026-09-21"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "not json", "", "[{\"data\":\"31/02/2026\",\"valor\":\"0.05\"}]",
            "[{\"valor\":\"0.05\"}]"})
    void invalidBodyIsAFailure(String body) {
        server.expect(once(), requestTo(URL)).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

        assertThat(provider.fetchSince(FROM)).isEqualTo(new CdiSeriesResult.Unavailable("bad_payload"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.0507881", "1000.000000", "0.1234567"})
    void valueThatDoesNotFitNumeric96IsAFailureNeverRounded(String value) {
        server.expect(once(), requestTo(URL)).andRespond(withSuccess(
                "[{\"data\":\"17/09/2026\",\"valor\":\"" + value + "\"}]", MediaType.APPLICATION_JSON));

        assertThat(provider.fetchSince(FROM)).isEqualTo(new CdiSeriesResult.Unavailable("bad_value"));
    }

    @Test
    void trailingZerosBeyondSixPlacesStillFit() {
        server.expect(once(), requestTo(URL)).andRespond(withSuccess(
                "[{\"data\":\"17/09/2026\",\"valor\":\"0.0507880000\"}]", MediaType.APPLICATION_JSON));

        assertThat(provider.fetchSince(FROM)).isInstanceOf(CdiSeriesResult.Available.class);
    }

    @Test
    void serviceUnavailableIsAFailureWithTheStatusCode() {
        server.expect(once(), requestTo(URL)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        assertThat(provider.fetchSince(FROM)).isEqualTo(new CdiSeriesResult.Unavailable("http_503"));
    }

    @Test
    void timeoutIsAFailure() {
        server.expect(once(), requestTo(URL)).andRespond(withException(new SocketTimeoutException("slow")));

        assertThat(provider.fetchSince(FROM)).isEqualTo(new CdiSeriesResult.Unavailable("io"));
    }

    private static final String SAVINGS_URL = "https://bcb.example/dados/serie/bcdata.sgs.195/dados"
            + "?formato=json&dataInicial=04/05/2012&dataFinal=03/05/2022";

    @Test
    void savingsReadsSeries195WithinTheWindow() {
        server.expect(once(), requestTo(SAVINGS_URL)).andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(
                        "[{\"data\":\"04/05/2012\",\"datafim\":\"04/06/2012\",\"valor\":\"0.5000\"}]",
                        MediaType.APPLICATION_JSON));

        var result = (CdiSeriesResult.Available) fetchSavings();

        assertThat(result.rates()).containsExactly(
                new CdiDailyRate(LocalDate.parse("2012-05-04"), new java.math.BigDecimal("0.5000")));
        server.verify();
    }

    @Test
    void savingsFailuresAreReportedByCode() {
        server.expect(once(), requestTo(SAVINGS_URL)).andRespond(withStatus(HttpStatus.NOT_FOUND));
        server.expect(once(), requestTo(SAVINGS_URL))
                .andRespond(withException(new SocketTimeoutException("slow")));
        server.expect(once(), requestTo(SAVINGS_URL))
                .andRespond(withSuccess("<html>", MediaType.APPLICATION_JSON));

        assertThat(fetchSavings()).isEqualTo(new CdiSeriesResult.Unavailable("http_404"));
        assertThat(fetchSavings()).isEqualTo(new CdiSeriesResult.Unavailable("io"));
        assertThat(fetchSavings()).isEqualTo(new CdiSeriesResult.Unavailable("bad_payload"));
        server.verify();
    }

    private CdiSeriesResult fetchSavings() {
        return provider.fetchSavings(LocalDate.parse("2012-05-04"), LocalDate.parse("2022-05-03"));
    }
}
