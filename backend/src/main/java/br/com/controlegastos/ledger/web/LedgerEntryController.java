package br.com.controlegastos.ledger.web;

import br.com.controlegastos.envelopes.application.EnvelopeService;
import br.com.controlegastos.envelopes.domain.EnvelopeCurrency;
import br.com.controlegastos.ledger.application.LedgerService;
import br.com.controlegastos.ledger.domain.LedgerEntry;
import br.com.controlegastos.ledger.domain.LedgerKind;
import br.com.controlegastos.shared.money.Money;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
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
@RequestMapping("/api/v1/envelopes/{id}/entries")
public class LedgerEntryController {

    private final LedgerService ledger;
    private final EnvelopeService envelopes;

    LedgerEntryController(LedgerService ledger, EnvelopeService envelopes) {
        this.envelopes = envelopes;
        this.ledger = ledger;
    }

    @GetMapping
    EntryPageResponse list(@PathVariable UUID id,
                           @RequestParam(required = false) String month,
                           @RequestParam(required = false) String kind,
                           @RequestParam(defaultValue = "0") int page,
                           @RequestParam(defaultValue = "20") int size) {
        if (page < 0 || size < 1 || size > 100) throw new IllegalArgumentException("Paginação inválida");
        YearMonth ym = month == null ? null : parseMonth(month);
        LedgerKind lk = null;
        if (kind != null) {
            try { lk = LedgerKind.valueOf(kind); } catch (IllegalArgumentException e) { throw new IllegalArgumentException("Kind inválido"); }
        }
        Page<LedgerEntry> result = ledger.list(id, lk, ym, page, size);
        return EntryPageResponse.from(result, envelopes.currencyOf(id));
    }

    @PostMapping
    @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(schema = @Schema(implementation = RegisterEntryBody.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "Lançamento criado",
            content = @Content(schema = @Schema(implementation = EntryResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "202",
            description = "Gasto de participante pendente de aprovação do proprietário (ADR-0041)",
            content = @Content(schema = @Schema(implementation = PendingExpenseResponse.class)))
    ResponseEntity<Object> create(@PathVariable UUID id, @RequestBody JsonNode body) {
        LedgerKind kind = kindField(body, "kind");
        MoneyJson.EnvelopeMoney amount = MoneyJson.requiredInEnvelopeCurrency(body, "amount");
        LocalDate occurredAt = dateField(body, "occurredAt");
        String description = body.has("description") && !body.get("description").isNull()
                ? body.get("description").asString()
                : null;
        LedgerService.Registration registration = ledger.register(id, kind, amount.money(), amount.currency(),
                occurredAt, description);
        if (registration.pendingId() != null) {
            return ResponseEntity.status(HttpStatus.ACCEPTED).body(new PendingExpenseResponse(registration.pendingId(), "PENDING"));
        }
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(EntryResponse.from(registration.entry(), amount.currency(), registration.targetJustReached()));
    }

    private YearMonth parseMonth(String month) {
        try { return YearMonth.parse(month); } catch (DateTimeParseException e) { throw new IllegalArgumentException("Mês inválido"); }
    }

    private LedgerKind kindField(JsonNode body, String field) {
        if (!body.has(field) || !body.get(field).isString()) throw new IllegalArgumentException("O campo " + field + " é obrigatório");
        String raw = body.get(field).asString();
        try { return LedgerKind.valueOf(raw); } catch (IllegalArgumentException e) { throw new IllegalArgumentException("Kind inválido: " + raw); }
    }

    private LocalDate dateField(JsonNode body, String field) {
        if (!body.has(field) || !body.get(field).isString()) throw new IllegalArgumentException("O campo " + field + " é obrigatório");
        String raw = body.get(field).asString();
        try { return LocalDate.parse(raw); } catch (Exception e) { throw new IllegalArgumentException("Data inválida, use YYYY-MM-DD"); }
    }

    // Só documentação do contrato (ADR-0037): a leitura continua manual via JsonNode.
    record RegisterEntryBody(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LedgerKind kind,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) MoneyDTO amount,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, format = "date") String occurredAt,
            @Schema(nullable = true) String description) {}

    record MoneyDTO(@Schema(requiredMode = Schema.RequiredMode.REQUIRED, pattern = "^\\d{1,17}\\.\\d{2}$") String amount, @Schema(requiredMode = Schema.RequiredMode.REQUIRED) EnvelopeCurrency currency) {
        static MoneyDTO of(Money money, EnvelopeCurrency currency) {
            return money == null ? null : new MoneyDTO(money.toPlainString(), currency);
        }
    }
    record EntryResponse(UUID id, UUID envelopeId, String kind, MoneyDTO amount, String occurredAt, String description, UUID authorId, Instant createdAt, boolean targetJustReached) {
        static EntryResponse from(LedgerEntry e, EnvelopeCurrency currency, boolean targetJustReached) {
            return new EntryResponse(e.id(), e.envelopeId(), e.kind().name(),
                    MoneyDTO.of(e.amount(), currency),
                    e.occurredAt().toString(), e.description(), e.authorId(), e.createdAt(), targetJustReached);
        }
    }
    record PendingExpenseResponse(UUID id, @Schema(allowableValues = "PENDING") String status) {}
    record EntryPageResponse(List<EntryResponse> items, int page, int size, boolean hasNext) {
        static EntryPageResponse from(Page<LedgerEntry> page, EnvelopeCurrency currency) {
            return new EntryPageResponse(page.getContent().stream().map(entry -> EntryResponse.from(entry, currency, false)).toList(),
                    page.getNumber(), page.getSize(), page.hasNext());
        }
    }
}
