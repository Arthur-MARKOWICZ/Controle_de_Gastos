package br.com.controlegastos.investments.web;

import br.com.controlegastos.investments.application.Fundamentals;
import br.com.controlegastos.investments.application.IndicatorsService;
import br.com.controlegastos.investments.application.NetAccess;
import br.com.controlegastos.investments.domain.B3Ticker;
import br.com.controlegastos.investments.domain.PriceCeiling;
import br.com.controlegastos.investments.domain.PriceCeiling.Asset;
import br.com.controlegastos.investments.domain.PriceCeiling.Setting;
import br.com.controlegastos.shared.money.Money;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/v1/investments")
class IndicatorsController {

    private static final String YIELD = "\\d{1,3}\\.\\d{2}";
    private static final String PER_SHARE = "-?\\d{1,12}(\\.\\d{1,8})?";

    private final IndicatorsService service;
    private final NetAccess access;

    IndicatorsController(IndicatorsService service, NetAccess access) {
        this.service = service;
        this.access = access;
    }

    @GetMapping("/indicators")
    List<IndicatorResponse> indicators() {
        return service.list().stream().map(IndicatorResponse::from).toList();
    }

    @GetMapping("/price-ceiling/settings")
    PriceCeilingSettingsResponse settings() {
        return PriceCeilingSettingsResponse.from(service.setting());
    }

    /** Troca as preferências inteiras; {@code bazinYield} ausente vale 6.00. */
    @PutMapping("/price-ceiling/settings")
    PriceCeilingSettingsResponse saveSettings(@RequestBody JsonNode body) {
        access.require(); // antes de validar: sem premium é 403 mesmo com corpo inválido
        requireObject(body);
        BigDecimal chosen = bazinYield(body);
        var setting = new Setting(method(body, "defaultMethod"), chosen == null ? new BigDecimal("6.00") : chosen);
        service.save(setting);
        return PriceCeilingSettingsResponse.from(setting);
    }

    /** Troca o ajuste do ticker inteiro; campo ausente volta ao padrão ou ao provedor. */
    @PutMapping("/price-ceiling/{ticker}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void saveAsset(@PathVariable String ticker, @RequestBody JsonNode body) {
        access.require();
        requireObject(body); // senão todo campo pareceria ausente e apagaria o ajuste
        service.save(B3Ticker.of(ticker).value(), new Asset(method(body, "method"), positive(body, "manualPrice"),
                positive(body, "annualDividendPerShare"), bazinYield(body), perShare(body, "lpa"),
                perShare(body, "vpa")));
    }

    private static void requireObject(JsonNode body) {
        if (!body.isObject()) throw new IllegalArgumentException("O corpo deve ser um objeto");
    }

    private static boolean absent(JsonNode body, String field) {
        return !body.has(field) || body.get(field).isNull();
    }

    private static PriceCeiling.Method method(JsonNode body, String field) {
        return absent(body, field) ? null : JsonFields.required(body, field, PriceCeiling.Method.class);
    }

    private static Money positive(JsonNode body, String field) {
        if (absent(body, field)) return null;
        Money value = MoneyJson.required(body, field);
        if (value.compareTo(Money.zero()) <= 0) {
            throw new IllegalArgumentException("O campo " + field + " deve ser maior que zero");
        }
        return value;
    }

    private static BigDecimal bazinYield(JsonNode body) {
        if (absent(body, "bazinYield")) return null;
        String text = JsonFields.string(body, "bazinYield");
        if (!text.matches(YIELD) || new BigDecimal(text).signum() <= 0) {
            throw new IllegalArgumentException("O campo bazinYield deve ser um percentual positivo com duas casas");
        }
        return new BigDecimal(text);
    }

    private static BigDecimal perShare(JsonNode body, String field) {
        if (absent(body, field)) return null;
        String text = JsonFields.string(body, field);
        if (!text.matches(PER_SHARE)) throw new IllegalArgumentException("O campo " + field + " deve ser um decimal");
        return new BigDecimal(text);
    }

    private static String decimal(BigDecimal value) {
        return value == null ? null : value.toPlainString();
    }

    record PriceCeilingSettingsResponse(String defaultMethod, String bazinYield) {

        static PriceCeilingSettingsResponse from(Setting setting) {
            return new PriceCeilingSettingsResponse(
                    setting.defaultMethod() == null ? null : setting.defaultMethod().name(),
                    setting.bazinYield().toPlainString());
        }
    }

    record CeilingResponse(String method, MoneyJson.Dto price, String reason, String marginPct, String status) {

        static CeilingResponse from(IndicatorsService.Ceiling ceiling) {
            if (ceiling == null) return null;
            var result = ceiling.result();
            var margin = ceiling.margin();
            return new CeilingResponse(ceiling.method().name(), JsonFields.moneyOrNull(result.price()),
                    result.reason() == null ? null : result.reason().name(),
                    margin == null ? null : margin.percent().toPlainString(),
                    margin == null ? null : margin.status().name());
        }
    }

    record IndicatorResponse(String ticker, String referenceDate, String lpa, String vpa, String dividendYield,
                             String roe, String roic, String grossMargin, String ebitdaMargin, String netMargin,
                             String netDebtEbitda, String debtEquity, String evEbitda, String vacancy,
                             String priceToEarnings, String priceToBook, CeilingResponse ceiling) {

        static IndicatorResponse from(IndicatorsService.Indicator item) {
            Fundamentals f = item.fundamentals() != null ? item.fundamentals() : new Fundamentals(
                    null, null, null, null, null, null, null, null, null, null, null, null, null, null);
            return new IndicatorResponse(item.ticker(),
                    f.referenceDate() == null ? null : f.referenceDate().toString(),
                    decimal(f.lpa()), decimal(f.vpa()), decimal(f.dividendYield()), decimal(f.roe()),
                    decimal(f.roic()), decimal(f.grossMargin()), decimal(f.ebitdaMargin()), decimal(f.netMargin()),
                    decimal(f.netDebtEbitda()), decimal(f.debtEquity()), decimal(f.evEbitda()), decimal(f.vacancy()),
                    decimal(item.priceToEarnings()), decimal(item.priceToBook()),
                    CeilingResponse.from(item.ceiling()));
        }
    }
}
