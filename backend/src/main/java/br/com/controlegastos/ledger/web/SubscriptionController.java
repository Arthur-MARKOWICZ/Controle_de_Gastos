package br.com.controlegastos.ledger.web;

import br.com.controlegastos.ledger.application.SubscriptionService;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/v1/subscriptions")
class SubscriptionController {

    private final SubscriptionService service;

    SubscriptionController(SubscriptionService service) {
        this.service = service;
    }

    @GetMapping
    SubscriptionListResponse subscriptions() {
        SubscriptionService.Subscriptions subscriptions = service.list();
        return new SubscriptionListResponse(MoneyJson.Dto.of(subscriptions.monthlyTotal()),
                subscriptions.items().stream().map(SubscriptionItem::from).toList());
    }

    @GetMapping("/suggestions")
    SubscriptionSuggestionListResponse subscriptionSuggestions() {
        return new SubscriptionSuggestionListResponse(
                service.suggestions().stream().map(SubscriptionSuggestion::from).toList());
    }

    /** A descrição vai no corpo, nunca na URL: não deve aparecer em log de acesso. */
    @PostMapping("/suggestions/accept")
    @ResponseStatus(HttpStatus.CREATED)
    RecurringEntryController.RecurringEntryResponse acceptSuggestion(@RequestBody JsonNode body) {
        if (!body.has("dayOfMonth") || !body.get("dayOfMonth").isIntegralNumber()) {
            throw new IllegalArgumentException("O campo dayOfMonth é obrigatório");
        }
        return RecurringEntryController.RecurringEntryResponse.from(service.accept(envelopeId(body), description(body),
                MoneyJson.required(body, "amount"), body.get("dayOfMonth").asInt()));
    }

    @PostMapping("/suggestions/dismiss")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void dismissSuggestion(@RequestBody JsonNode body) {
        service.dismiss(envelopeId(body), description(body));
    }

    @GetMapping("/calendar")
    BillCalendarResponse billCalendar(@RequestParam String month) {
        YearMonth parsed;
        try { parsed = YearMonth.parse(month); }
        catch (DateTimeParseException e) { throw new IllegalArgumentException("Mês inválido, use AAAA-MM"); }
        return new BillCalendarResponse(parsed.toString(),
                service.calendar(parsed).stream().map(BillItem::from).toList());
    }

    private static UUID envelopeId(JsonNode body) {
        return UUID.fromString(text(body, "envelopeId"));
    }

    private static String description(JsonNode body) {
        return text(body, "description");
    }

    private static String text(JsonNode body, String field) {
        if (!body.has(field) || !body.get(field).isString()) {
            throw new IllegalArgumentException("O campo " + field + " é obrigatório");
        }
        return body.get(field).asString();
    }

    record SubscriptionListResponse(MoneyJson.Dto monthlyTotal, List<SubscriptionItem> items) {}

    record SubscriptionPriceIncrease(MoneyJson.Dto previousAmount, MoneyJson.Dto newAmount) {}

    record SubscriptionItem(UUID id, UUID envelopeId, String envelopeName, String description, MoneyJson.Dto amount,
                            int dayOfMonth, boolean active, String nextDueDate,
                            SubscriptionPriceIncrease priceIncrease) {
        static SubscriptionItem from(SubscriptionService.Subscription s) {
            var entry = s.entry();
            var increase = s.priceIncrease();
            return new SubscriptionItem(entry.id(), entry.envelopeId(), s.envelopeName(), entry.description(),
                    MoneyJson.Dto.of(entry.amount()), entry.dayOfMonth(), entry.active(),
                    s.nextDueDate() == null ? null : s.nextDueDate().toString(),
                    increase == null ? null : new SubscriptionPriceIncrease(
                            MoneyJson.Dto.of(increase.previousAmount()), MoneyJson.Dto.of(increase.newAmount())));
        }
    }

    record SubscriptionSuggestionListResponse(List<SubscriptionSuggestion> items) {}

    record SubscriptionSuggestion(UUID envelopeId, String envelopeName, String description, MoneyJson.Dto amount,
                                  int dayOfMonth) {
        static SubscriptionSuggestion from(SubscriptionService.Suggestion s) {
            var c = s.candidate();
            return new SubscriptionSuggestion(c.envelopeId(), s.envelopeName(), c.description(),
                    MoneyJson.Dto.of(c.amount()), c.dayOfMonth());
        }
    }

    record BillCalendarResponse(String month, List<BillItem> items) {}

    record BillItem(String date, String title, UUID envelopeId, String envelopeName, MoneyJson.Dto amount,
                    String status) {
        static BillItem from(SubscriptionService.Bill b) {
            return new BillItem(b.date().toString(), b.title(), b.envelopeId(), b.envelopeName(),
                    MoneyJson.Dto.of(b.amount()), b.status().name());
        }
    }
}
