package br.com.controlegastos.investments.infrastructure;

import br.com.controlegastos.investments.application.Fundamentals;
import br.com.controlegastos.investments.application.FundamentalsProvider;
import br.com.controlegastos.investments.application.FundamentalsResult;
import br.com.controlegastos.investments.domain.AssetType;
import br.com.controlegastos.investments.domain.B3Ticker;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.LocalDate;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Fundamentos da bolsai (ADR-0054): {@code /fundamentals} para ações e {@code /fiis} para FIIs e
 * Fiagros. A chave vai só no header X-API-Key; não loga nem propaga o corpo da resposta.
 */
class BolsaiFundamentalsProvider implements FundamentalsProvider {

    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .build();
    private static final int MAX_INTEGER_DIGITS = 17;
    private static final int MAX_SCALE = 8;

    private final RestClient restClient;
    private final String baseUrl;
    private final String key;

    BolsaiFundamentalsProvider(RestClient restClient, String baseUrl, String key) {
        this.restClient = restClient;
        this.baseUrl = baseUrl.replaceAll("/+$", "");
        this.key = key.strip();
    }

    @Override
    public boolean isConfigured() {
        return !key.isEmpty();
    }

    @Override
    public FundamentalsResult fetch(B3Ticker ticker, AssetType assetType) {
        boolean fund = assetType != AssetType.STOCK;
        try {
            return restClient.get()
                    .uri(baseUrl + (fund ? "/api/v1/fiis/{ticker}" : "/api/v1/fundamentals/{ticker}"), ticker.value())
                    .header("X-API-Key", key)
                    .exchange((request, response) -> {
                        int status = response.getStatusCode().value();
                        if (status == 200) {
                            return parse(new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8), fund);
                        }
                        return switch (status) {
                            case 404 -> new FundamentalsResult.NotFound();
                            case 429 -> new FundamentalsResult.RateLimited();
                            case 401, 403 -> new FundamentalsResult.Rejected(status);
                            default -> new FundamentalsResult.Unavailable("http_" + status);
                        };
                    });
        } catch (RestClientException exception) {
            return new FundamentalsResult.Unavailable("io");
        }
    }

    private static FundamentalsResult parse(String body, boolean fund) {
        try {
            JsonNode node = JSON.readTree(body);
            if (!node.isObject()) return new FundamentalsResult.Unavailable("bad_payload");
            JsonNode date = node.path("reference_date");
            LocalDate referenceDate = date.isString() ? LocalDate.parse(date.asString()) : null;
            BigDecimal price = number(node, "close_price");
            return new FundamentalsResult.Found(fund
                    ? new Fundamentals(referenceDate, price, null, number(node, "book_value_per_share"),
                            number(node, "dividend_yield_ttm"), null, null, null, null, null, null, null, null,
                            number(node, "vacancy_pct"))
                    : new Fundamentals(referenceDate, price, number(node, "lpa"), number(node, "vpa"),
                            number(node, "dividend_yield"), number(node, "roe"), number(node, "roic"),
                            number(node, "gross_margin"), number(node, "ebitda_margin"), number(node, "net_margin"),
                            number(node, "net_debt_ebitda"), number(node, "debt_equity"), number(node, "ev_ebitda"),
                            null));
        } catch (JacksonException | DateTimeException exception) {
            return new FundamentalsResult.Unavailable("bad_payload");
        }
    }

    /** Valor de fora: o que não é número ou é absurdo vira nulo. */
    private static BigDecimal number(JsonNode node, String field) {
        JsonNode value = node.path(field);
        if (!value.isNumber()) return null;
        BigDecimal decimal = value.decimalValue();
        if ((long) decimal.precision() - decimal.scale() > MAX_INTEGER_DIGITS) return null;
        return decimal.scale() > MAX_SCALE ? decimal.setScale(MAX_SCALE, RoundingMode.HALF_EVEN) : decimal;
    }
}
