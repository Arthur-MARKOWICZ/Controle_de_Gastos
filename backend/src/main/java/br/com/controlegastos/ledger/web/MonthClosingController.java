package br.com.controlegastos.ledger.web;

import br.com.controlegastos.ledger.application.MonthClosing;
import br.com.controlegastos.ledger.application.MonthClosingBaseAdjustment;
import br.com.controlegastos.ledger.application.MonthClosingContribution;
import br.com.controlegastos.ledger.application.MonthClosingService;
import br.com.controlegastos.shared.money.Money;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/v1/month-closing")
public class MonthClosingController {

    private final MonthClosingService closings;

    MonthClosingController(MonthClosingService closings) {
        this.closings = closings;
    }

    @GetMapping
    ResponseEntity<MonthClosingResponse> get(@RequestParam(required = false) String month) {
        MonthClosing closing = closings.getClosing(parseOptionalMonth(month));
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(MonthClosingResponse.from(closing));
    }

    @PostMapping("/{month}/ack")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    ResponseEntity<Void> acknowledge(@PathVariable String month) {
        closings.acknowledge(parseMonth(month));
        return ResponseEntity.noContent()
                .cacheControl(CacheControl.noStore())
                .build();
    }

    @PostMapping("/{month}/actions")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    ResponseEntity<Void> actions(@PathVariable String month, @RequestBody JsonNode body) {
        closings.applyActions(parseMonth(month), parseContributions(body), parseBaseAdjustments(body));
        return ResponseEntity.noContent()
                .cacheControl(CacheControl.noStore())
                .build();
    }

    private YearMonth parseOptionalMonth(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return parseMonth(value);
    }

    private YearMonth parseMonth(String value) {
        try {
            return YearMonth.parse(value);
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException("Mês inválido, use YYYY-MM");
        }
    }

    private List<MonthClosingContribution> parseContributions(JsonNode body) {
        if (body == null || !body.has("contributions") || body.get("contributions").isNull()) {
            return List.of();
        }
        if (!body.get("contributions").isArray()) {
            throw new IllegalArgumentException("contributions deve ser uma lista");
        }
        List<MonthClosingContribution> items = new ArrayList<>();
        for (JsonNode node : body.get("contributions")) {
            items.add(new MonthClosingContribution(uuidField(node, "envelopeId"), moneyString(node, "amount")));
        }
        return items;
    }

    private List<MonthClosingBaseAdjustment> parseBaseAdjustments(JsonNode body) {
        if (body == null || !body.has("baseAdjustments") || body.get("baseAdjustments").isNull()) {
            return List.of();
        }
        if (!body.get("baseAdjustments").isArray()) {
            throw new IllegalArgumentException("baseAdjustments deve ser uma lista");
        }
        List<MonthClosingBaseAdjustment> items = new ArrayList<>();
        for (JsonNode node : body.get("baseAdjustments")) {
            items.add(new MonthClosingBaseAdjustment(
                    uuidField(node, "envelopeId"),
                    moneyString(node, "newBaseAmount"),
                    versionField(node)));
        }
        return items;
    }

    private UUID uuidField(JsonNode node, String field) {
        if (!node.has(field) || !node.get(field).isString()) {
            throw new IllegalArgumentException("O campo " + field + " é obrigatório");
        }
        try {
            return UUID.fromString(node.get(field).asString());
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException(field + " inválido");
        }
    }

    private Money moneyString(JsonNode node, String field) {
        if (!node.has(field) || !node.get(field).isString()) {
            throw new IllegalArgumentException("O campo " + field + " é obrigatório");
        }
        String amount = node.get(field).asString();
        if (!amount.matches("^\\d{1,17}\\.\\d{2}$")) {
            throw new IllegalArgumentException(field + " deve ter exatamente duas casas decimais");
        }
        return Money.brl(amount);
    }

    private long versionField(JsonNode node) {
        if (!node.has("version") || !node.get("version").isNumber()) {
            throw new IllegalArgumentException("O campo version é obrigatório");
        }
        return node.get("version").asLong();
    }

    record MonthClosingResponse(
            String month,
            boolean pending,
            SummaryResponse summary,
            List<SignalResponse> signals,
            List<OverrunResponse> overruns) {

        static MonthClosingResponse from(MonthClosing closing) {
            return new MonthClosingResponse(
                    closing.month().toString(),
                    closing.pending(),
                    SummaryResponse.from(closing.summary()),
                    closing.signals().stream().map(SignalResponse::from).toList(),
                    closing.overruns().stream().map(OverrunResponse::from).toList());
        }
    }

    record SummaryResponse(String income, String expenses, String applied, String netBalance) {
        static SummaryResponse from(MonthClosing.Summary summary) {
            return new SummaryResponse(
                    summary.income().toPlainString(),
                    summary.expenses().toPlainString(),
                    summary.applied().toPlainString(),
                    summary.netBalance().toPlainString());
        }
    }

    record SignalResponse(String kind, UUID envelopeId, String name, String amount) {
        static SignalResponse from(MonthClosing.Signal signal) {
            return new SignalResponse(
                    signal.kind().name(),
                    signal.envelopeId(),
                    signal.name(),
                    signal.amount().toPlainString());
        }
    }

    record OverrunResponse(UUID envelopeId, String name, String purpose, String amount) {
        static OverrunResponse from(MonthClosing.Overrun overrun) {
            return new OverrunResponse(
                    overrun.envelopeId(),
                    overrun.name(),
                    overrun.purpose().name(),
                    overrun.amount().toPlainString());
        }
    }
}
