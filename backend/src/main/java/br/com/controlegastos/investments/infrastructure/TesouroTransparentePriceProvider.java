package br.com.controlegastos.investments.infrastructure;

import br.com.controlegastos.investments.application.TreasuryPriceProvider;
import br.com.controlegastos.investments.application.TreasuryPriceResult;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** CSV de preços do Tesouro Transparente (ODbL), cerca de 15 MB, lido em fluxo (ADR-0047). */
@Component
class TesouroTransparentePriceProvider implements TreasuryPriceProvider {

    private final RestClient restClient;
    private final String csvUrl;

    @Autowired
    TesouroTransparentePriceProvider(@Value("${app.investments.treasury.csv-url}") String csvUrl) {
        this(RestClient.builder().requestFactory(requestFactory()).build(), csvUrl);
    }

    TesouroTransparentePriceProvider(RestClient restClient, String csvUrl) {
        this.restClient = restClient;
        this.csvUrl = csvUrl;
    }

    private static JdkClientHttpRequestFactory requestFactory() {
        var httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3))
                .followRedirects(HttpClient.Redirect.NORMAL).build();
        var factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(Duration.ofSeconds(60));
        return factory;
    }

    @Override
    public TreasuryPriceResult fetchLatest() {
        try {
            return restClient.get().uri(URI.create(csvUrl)).exchange((request, response) -> {
                int status = response.getStatusCode().value();
                if (status != 200) return new TreasuryPriceResult.Unavailable("http_" + status);
                // só os títulos (ASCII) e números importam: ISO-8859-1 nunca falha na leitura
                var prices = TreasuryCsvParser.latestPrices(
                        new InputStreamReader(response.getBody(), StandardCharsets.ISO_8859_1));
                return prices.isEmpty() ? new TreasuryPriceResult.Unavailable("empty")
                        : new TreasuryPriceResult.Available(prices);
            });
        } catch (RestClientException | UncheckedIOException failure) {
            return new TreasuryPriceResult.Unavailable("io");
        } catch (IllegalArgumentException unexpectedFormat) {
            return new TreasuryPriceResult.Unavailable("bad_payload");
        }
    }
}
