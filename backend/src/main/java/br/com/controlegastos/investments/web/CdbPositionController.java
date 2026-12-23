package br.com.controlegastos.investments.web;

import br.com.controlegastos.investments.application.CdbPositionService;
import br.com.controlegastos.investments.application.CdbPositionView;
import br.com.controlegastos.investments.application.NetAccess;
import br.com.controlegastos.investments.domain.AnnualRate;
import br.com.controlegastos.investments.domain.CdbPosition;
import br.com.controlegastos.investments.domain.CdiPercent;
import br.com.controlegastos.investments.domain.FixedIncomeProduct;
import br.com.controlegastos.investments.domain.Indexer;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/v1/investments/cdbs")
class CdbPositionController {

    private final CdbPositionService service;

    private final NetAccess access;

    CdbPositionController(CdbPositionService service, NetAccess access) {
        this.service = service;
        this.access = access;
    }

    @GetMapping
    List<CdbPositionResponse> list() {
        boolean net = access.allowed();
        return service.list().stream().map(view -> response(view, net)).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    CdbPositionResponse create(@RequestBody JsonNode body) {
        return response(service.register(command(body)), access.allowed());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable UUID id) {
        service.delete(id);
    }

    private CdbPositionResponse response(CdbPositionView view, boolean net) {
        return CdbPositionResponse.from(view, NetResponse.of(view.estimatedValue(), view.taxes(access.today()), net));
    }

    private static CdbPositionService.Command command(JsonNode body) {
        Indexer indexer = indexer(body);
        boolean hasRate = hasValue(body, "annualRate");
        boolean hasPercent = hasValue(body, "cdiPercent");
        if (indexer == Indexer.CDI && hasRate) {
            throw new IllegalArgumentException("O campo annualRate não vale para CDB CDI");
        }
        if (indexer == Indexer.PREFIXED && hasPercent) {
            throw new IllegalArgumentException("O campo cdiPercent não vale para CDB prefixado");
        }
        AnnualRate annualRate = null;
        CdiPercent cdiPercent = null;
        if (indexer == Indexer.CDI) {
            cdiPercent = CdiPercent.of(requiredString(body, "cdiPercent"));
        } else {
            annualRate = AnnualRate.of(requiredString(body, "annualRate"));
        }
        LocalDate startDate = parseDate(requiredString(body, "startDate"), "startDate");
        LocalDate maturityDate = parseDate(requiredString(body, "maturityDate"), "maturityDate");
        return new CdbPositionService.Command(
                MoneyJson.required(body, "principal"), indexer, annualRate, cdiPercent, startDate, maturityDate,
                JsonFields.choice(body, "product", FixedIncomeProduct.CDB));
    }

    private static Indexer indexer(JsonNode body) {
        if (!hasValue(body, "indexer")) return Indexer.PREFIXED;
        JsonNode node = body.get("indexer");
        if (node.isString()) {
            for (Indexer candidate : Indexer.values()) {
                if (candidate.name().equals(node.asString())) return candidate;
            }
        }
        throw new IllegalArgumentException("O campo indexer deve ser PREFIXED ou CDI");
    }

    private static boolean hasValue(JsonNode body, String field) {
        return body.has(field) && !body.get(field).isNull();
    }

    private static String requiredString(JsonNode body, String field) {
        if (!hasValue(body, field) || !body.get(field).isString()) {
            throw new IllegalArgumentException("O campo " + field + " é obrigatório");
        }
        return body.get(field).asString();
    }

    private static LocalDate parseDate(String raw, String field) {
        try {
            return LocalDate.parse(raw);
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException("O campo " + field + " deve ser uma data ISO", exception);
        }
    }

    record CdbPositionResponse(
            UUID id,
            MoneyJson.Dto principal,
            String indexer,
            String annualRate,
            String cdiPercent,
            String startDate,
            String maturityDate,
            MoneyJson.Dto estimatedValue,
            String createdAt,
            String product,
            MoneyJson.Dto iof,
            MoneyJson.Dto incomeTax,
            MoneyJson.Dto netValue) {

        static CdbPositionResponse from(CdbPositionView view, NetResponse net) {
            CdbPosition position = view.position();
            return new CdbPositionResponse(
                    position.id(),
                    MoneyJson.Dto.of(position.principal()),
                    position.indexer().name(),
                    position.annualRate() == null ? null : position.annualRate().toPlainString(),
                    position.cdiPercent() == null ? null : position.cdiPercent().toPlainString(),
                    position.startDate().toString(),
                    position.maturityDate().toString(),
                    MoneyJson.Dto.of(view.estimatedValue()),
                    position.createdAt().toString(),
                    position.product().name(), net.iof(), net.incomeTax(), net.netValue());
        }
    }
}
