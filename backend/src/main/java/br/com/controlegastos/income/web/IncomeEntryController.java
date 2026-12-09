package br.com.controlegastos.income.web;

import br.com.controlegastos.income.application.IncomeEntryService;
import br.com.controlegastos.income.domain.IncomeEntry;
import br.com.controlegastos.shared.money.Money;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/v1/income/extra")
class IncomeEntryController {

    private final IncomeEntryService service;

    IncomeEntryController(IncomeEntryService service) {
        this.service = service;
    }

    @PostMapping
    @ApiResponse(responseCode = "201")
    ResponseEntity<EntryResponse> register(@RequestBody JsonNode body) {
        if (body == null || !body.isObject() || !Set.of("amount", "description", "date").equals(Set.copyOf(body.propertyNames()))) {
            throw new IllegalArgumentException("Informe amount, description e date");
        }
        IncomeEntry entry = service.register(
                money(body.get("amount")), text(body.get("description")), date(body.get("date")));
        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(EntryResponse.from(entry));
    }

    @GetMapping
    ResponseEntity<ListResponse> list(@RequestParam(required = false) String month) {
        var listing = service.list(month == null ? null : parseMonth(month));
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new ListResponse(
                        listing.entries().stream().map(EntryResponse::from).toList(),
                        listing.total().toPlainString(),
                        listing.total().currency()));
    }

    @DeleteMapping("/{id}")
    @ApiResponse(responseCode = "204")
    ResponseEntity<Void> remove(@PathVariable UUID id) {
        service.remove(id);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    private static YearMonth parseMonth(String month) {
        try {
            return YearMonth.parse(month);
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException("O mês deve usar o formato YYYY-MM", exception);
        }
    }

    private static LocalDate date(JsonNode node) {
        try {
            return LocalDate.parse(text(node));
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException("A data deve usar o formato YYYY-MM-DD", exception);
        }
    }

    private static String text(JsonNode node) {
        if (node == null || !node.isString()) {
            throw new IllegalArgumentException("Os campos description e date devem ser texto");
        }
        return node.asString();
    }

    private static Money money(JsonNode node) {
        String decimal = text(node);
        if (!decimal.matches("^\\d+(?:\\.\\d{1,2})?$")) {
            throw new IllegalArgumentException("O valor deve ser um decimal positivo com até duas casas");
        }
        return Money.brl(decimal);
    }

    record EntryResponse(UUID id, String amount, String currency, String description, String date, String competence) {
        static EntryResponse from(IncomeEntry entry) {
            return new EntryResponse(entry.id(), entry.amount().toPlainString(), entry.amount().currency(),
                    entry.description(), entry.occurredOn().toString(), entry.competence().toString());
        }
    }

    record ListResponse(List<EntryResponse> entries, String total, String currency) {
    }
}
