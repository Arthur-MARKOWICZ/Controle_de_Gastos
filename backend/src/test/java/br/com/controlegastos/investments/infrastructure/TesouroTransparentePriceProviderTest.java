package br.com.controlegastos.investments.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import br.com.controlegastos.investments.application.TreasuryPriceResult;
import br.com.controlegastos.investments.domain.TreasuryPrice;
import br.com.controlegastos.investments.domain.TreasuryType;
import br.com.controlegastos.shared.money.Money;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** Resposta do Tesouro Transparente para {@link TreasuryPriceResult} (ADR-0044). */
class TesouroTransparentePriceProviderTest {

    private static final String URL = "https://tesouro.example/precotaxatesourodireto.csv";
    private static final String HEADER = "Tipo Titulo;Data Vencimento;Data Base;Taxa Compra Manha;"
            + "Taxa Venda Manha;PU Compra Manha;PU Venda Manha;PU Base Manha";
    private static final MediaType CSV = MediaType.parseMediaType("text/csv");

    private MockRestServiceServer server;
    private TesouroTransparentePriceProvider provider;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        provider = new TesouroTransparentePriceProvider(builder.build(), URL);
    }

    @Test
    void readsTheCsvEvenWithByteOrderMarkAndCrlf() {
        String body = "\uFEFF" + HEADER + "\r\n"
                + "Tesouro Selic;01/03/2031;25/11/2026;0,10;0,11;10510,00;10500,00;10500,00\r\n";
        server.expect(once(), requestTo(URL)).andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(body.getBytes(StandardCharsets.UTF_8), CSV));

        var result = (TreasuryPriceResult.Available) provider.fetchLatest();

        assertThat(result.prices()).containsExactly(new TreasuryPrice(TreasuryType.SELIC,
                LocalDate.parse("2031-03-01"), LocalDate.parse("2026-11-25"), Money.brl("10500.00")));
        server.verify();
    }

    @ParameterizedTest
    @CsvSource({"<html></html>,bad_payload", "'',bad_payload", "HEADER_ONLY,empty"})
    void unusableBodyIsAFailure(String body, String code) {
        server.expect(once(), requestTo(URL))
                .andRespond(withSuccess(body.replace("HEADER_ONLY", HEADER), CSV));

        assertThat(provider.fetchLatest()).isEqualTo(new TreasuryPriceResult.Unavailable(code));
    }

    @Test
    void httpErrorAndTimeoutAreFailures() {
        server.expect(once(), requestTo(URL)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        server.expect(once(), requestTo(URL)).andRespond(withException(new SocketTimeoutException("slow")));

        assertThat(provider.fetchLatest()).isEqualTo(new TreasuryPriceResult.Unavailable("http_503"));
        assertThat(provider.fetchLatest()).isEqualTo(new TreasuryPriceResult.Unavailable("io"));
    }
}
