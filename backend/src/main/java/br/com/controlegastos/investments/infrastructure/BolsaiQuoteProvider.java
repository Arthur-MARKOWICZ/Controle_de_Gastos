package br.com.controlegastos.investments.infrastructure;

import br.com.controlegastos.investments.application.QuoteProvider;
import br.com.controlegastos.investments.application.QuoteResult;
import br.com.controlegastos.investments.domain.B3Ticker;
import br.com.controlegastos.shared.money.Money;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Adaptador da bolsai (ADR-0051): fechamento do último pregão. A chave vai só no header
 * X-API-Key. O preço é lido como BigDecimal e arredondado a 2 casas com HALF_EVEN, a mesma
 * exceção de fronteira do ADR-0035. Não loga e não propaga o corpo da resposta.
 */
class BolsaiQuoteProvider implements QuoteProvider {

    private static final ZoneId B3_ZONE = ZoneId.of("America/Sao_Paulo");
    /** A resposta só traz a data do pregão; o instante gravado é o fechamento. */
    private static final LocalTime MARKET_CLOSE = LocalTime.of(18, 0);
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .build();

    private final RestClient restClient;
    private final String baseUrl;
    private final String key;

    BolsaiQuoteProvider(String baseUrl, String key) {
        this(RestClient.builder().requestFactory(BrapiQuoteProvider.requestFactory()).build(), baseUrl, key);
    }

    BolsaiQuoteProvider(RestClient restClient, String baseUrl, String key) {
        this.restClient = restClient;
        this.baseUrl = baseUrl.replaceAll("/+$", "");
        this.key = key.strip();
    }

    @Override
    public boolean isConfigured() {
        return !key.isEmpty();
    }

    /** 200 requisições por dia, com folga para repetições manuais. */
    @Override
    public int dailyTickerLimit() {
        return 150;
    }

    @Override
    public QuoteResult fetch(B3Ticker ticker) {
        try {
            return restClient.get()
                    .uri(baseUrl + "/api/v1/stocks/{ticker}/quote", ticker.value())
                    .header("X-API-Key", key)
                    .exchange((request, response) -> {
                        int status = response.getStatusCode().value();
                        if (status == 200) {
                            return parse(new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8));
                        }
                        return switch (status) {
                            case 404 -> new QuoteResult.NotFound();
                            case 429 -> new QuoteResult.RateLimited();
                            case 401, 403 -> new QuoteResult.Rejected(status);
                            default -> new QuoteResult.Unavailable("http_" + status);
                        };
                    });
        } catch (RestClientException exception) {
            return new QuoteResult.Unavailable("io");
        }
    }

    private static QuoteResult parse(String body) {
        JsonNode result;
        try {
            result = JSON.readTree(body);
        } catch (JacksonException exception) {
            return new QuoteResult.Unavailable("bad_payload");
        }
        JsonNode close = result.path("close");
        if (!close.isNumber()) return new QuoteResult.NotFound();
        BigDecimal price = close.decimalValue().setScale(Money.SCALE, RoundingMode.HALF_EVEN);
        if (price.signum() <= 0) return new QuoteResult.NotFound();
        JsonNode date = result.path("trade_date");
        if (!date.isString()) return new QuoteResult.Unavailable("bad_payload");
        try {
            Instant quotedAt = LocalDate.parse(date.asString()).atTime(MARKET_CLOSE).atZone(B3_ZONE).toInstant();
            return new QuoteResult.Quoted(Money.brl(price), quotedAt);
        } catch (DateTimeException exception) {
            return new QuoteResult.Unavailable("bad_payload");
        }
    }
}
