package br.com.controlegastos.investments.infrastructure;

import br.com.controlegastos.investments.application.CdiDailyRate;
import br.com.controlegastos.investments.application.CdiRateProvider;
import br.com.controlegastos.investments.application.CdiSeriesResult;
import br.com.controlegastos.investments.application.SavingsRateProvider;
import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Adaptador das séries SGS 12 (CDI diário) e 195 (poupança) da API pública do BCB (ADR-0039). Sem credencial; o
 * valor é lido como BigDecimal do texto. Não loga nem propaga o corpo da resposta.
 */
@Component
class BcbCdiRateProvider implements CdiRateProvider, SavingsRateProvider {

    static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    static final Duration READ_TIMEOUT = Duration.ofSeconds(10);

    private static final DateTimeFormatter BCB_DATE = DateTimeFormatter.ofPattern("dd/MM/uuuu")
            .withResolverStyle(java.time.format.ResolverStyle.STRICT);
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .build();

    private final RestClient restClient;
    private final String baseUrl;

    @Autowired
    BcbCdiRateProvider(@Value("${app.investments.cdi.bcb-base-url}") String baseUrl) {
        this(RestClient.builder().requestFactory(requestFactory()).build(), baseUrl);
    }

    BcbCdiRateProvider(RestClient restClient, String baseUrl) {
        this.restClient = restClient;
        this.baseUrl = baseUrl.replaceAll("/+$", "");
    }

    private static JdkClientHttpRequestFactory requestFactory() {
        var httpClient = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();
        var factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(READ_TIMEOUT);
        return factory;
    }

    @Override
    public CdiSeriesResult fetchSince(LocalDate from) {
        return fetch("12", "dataInicial=" + BCB_DATE.format(from));
    }

    @Override
    public CdiSeriesResult fetchSavings(LocalDate from, LocalDate to) {
        return fetch("195", "dataInicial=" + BCB_DATE.format(from) + "&dataFinal=" + BCB_DATE.format(to));
    }

    private CdiSeriesResult fetch(String series, String range) {
        try {
            return restClient.get()
                    // a "/" da data vai literal, como o BCB documenta (sem %2F)
                    .uri(java.net.URI.create(baseUrl + "/dados/serie/bcdata.sgs." + series
                            + "/dados?formato=json&" + range))
                    .exchange((request, response) -> {
                        int status = response.getStatusCode().value();
                        if (status != 200) return new CdiSeriesResult.Unavailable("http_" + status);
                        return parse(new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8));
                    });
        } catch (RestClientException exception) {
            return new CdiSeriesResult.Unavailable("io");
        }
    }

    private static CdiSeriesResult parse(String body) {
        JsonNode root;
        try {
            root = JSON.readTree(body);
        } catch (JacksonException exception) {
            return new CdiSeriesResult.Unavailable("bad_payload");
        }
        if (root == null || !root.isArray()) return new CdiSeriesResult.Unavailable("bad_payload");
        List<CdiDailyRate> rates = new ArrayList<>();
        for (JsonNode item : root) {
            if (!item.path("data").isString() || !item.path("valor").isString()) {
                return new CdiSeriesResult.Unavailable("bad_payload");
            }
            final LocalDate date;
            try {
                date = LocalDate.parse(item.get("data").asString(), BCB_DATE);
            } catch (DateTimeParseException exception) {
                return new CdiSeriesResult.Unavailable("bad_payload");
            }
            try {
                BigDecimal value = new BigDecimal(item.get("valor").asString());
                // não cabe em NUMERIC(9,6): nunca arredonda em silêncio, a série inteira é recusada
                BigDecimal trimmed = value.stripTrailingZeros();
                if (trimmed.scale() > 6 || trimmed.precision() - trimmed.scale() > 3) {
                    return new CdiSeriesResult.Unavailable("bad_value");
                }
                if (value.signum() > 0) rates.add(new CdiDailyRate(date, value));
            } catch (NumberFormatException exception) {
                // valor inválido é descartado: nunca vira período (ADR-0039)
            }
        }
        return new CdiSeriesResult.Available(rates);
    }
}
