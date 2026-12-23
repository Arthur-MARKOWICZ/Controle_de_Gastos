package br.com.controlegastos.investments.web;

import br.com.controlegastos.investments.application.ComparisonService;
import br.com.controlegastos.investments.domain.AnnualRate;
import br.com.controlegastos.investments.domain.CdiPercent;
import br.com.controlegastos.investments.domain.FixedIncomeProduct;
import br.com.controlegastos.investments.domain.Indexer;
import java.util.ArrayList;
import java.util.List;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/v1/investments/comparisons")
class ComparisonController {

    private static final String SAVINGS = "SAVINGS";

    private final ComparisonService service;

    ComparisonController(ComparisonService service) {
        this.service = service;
    }

    @PostMapping
    ComparisonResponse compare(@RequestBody JsonNode body) {
        JsonNode days = body.path("days");
        JsonNode list = body.path("items");
        if (!days.isIntegralNumber() || !days.canConvertToInt() || !list.isArray()) {
            throw new IllegalArgumentException("Informe days e items");
        }
        List<ComparisonService.Item> items = new ArrayList<>();
        for (JsonNode item : list) {
            items.add(item(item));
        }
        return new ComparisonResponse(service.compare(MoneyJson.required(body, "amount"), days.asInt(), items)
                .stream()
                .map(r -> new ComparisonItemResponse(r.product() == null ? SAVINGS : r.product().name(),
                        MoneyJson.Dto.of(r.grossValue()), MoneyJson.Dto.of(r.taxes().iof()),
                        MoneyJson.Dto.of(r.taxes().incomeTax()), MoneyJson.Dto.of(r.netValue())))
                .toList());
    }

    private static ComparisonService.Item item(JsonNode item) {
        if (SAVINGS.equals(JsonFields.string(item, "product"))) {
            return new ComparisonService.Item(null, null, null, null);
        }
        FixedIncomeProduct product = JsonFields.required(item, "product", FixedIncomeProduct.class);
        Indexer indexer = JsonFields.choice(item, "indexer", Indexer.PREFIXED);
        return indexer == Indexer.CDI
                ? new ComparisonService.Item(product, indexer, null,
                        CdiPercent.of(JsonFields.string(item, "cdiPercent")))
                : new ComparisonService.Item(product, indexer,
                        AnnualRate.of(JsonFields.string(item, "annualRate")), null);
    }

    record ComparisonResponse(List<ComparisonItemResponse> items) {
    }

    record ComparisonItemResponse(String product, MoneyJson.Dto grossValue, MoneyJson.Dto iof,
                                  MoneyJson.Dto incomeTax, MoneyJson.Dto netValue) {
    }
}
