package br.com.controlegastos.envelopes.web;

import br.com.controlegastos.envelopes.application.AvailableBalanceQuery;
import br.com.controlegastos.envelopes.application.EnvelopeService;
import br.com.controlegastos.envelopes.application.PendingApprovalCounter;
import br.com.controlegastos.envelopes.domain.Envelope;
import br.com.controlegastos.envelopes.domain.EnvelopeContext;
import br.com.controlegastos.envelopes.domain.EnvelopePurpose;
import br.com.controlegastos.envelopes.domain.SavingsDeadline;
import br.com.controlegastos.envelopes.domain.AnnualExpenseFundingMode;
import br.com.controlegastos.identity.application.AuthenticationService;
import br.com.controlegastos.shared.money.Money;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/v1/envelopes")
public class EnvelopeController {

    private final EnvelopeService envelopes;
    private final AuthenticationService authentication;
    private final PendingApprovalCounter pendingApprovals;
    private final AvailableBalanceQuery balances;
    private final Clock clock;

    EnvelopeController(EnvelopeService envelopes, AuthenticationService authentication,
                       PendingApprovalCounter pendingApprovals, AvailableBalanceQuery balances,
                       Clock clock) {
        this.balances = balances;
        this.clock = clock;
        this.pendingApprovals = pendingApprovals;
        this.envelopes = envelopes;
        this.authentication = authentication;
    }

    @GetMapping
    List<EnvelopeResponse> list(@RequestParam(required = false) String month) {
        YearMonth ym = parseMonthOrCurrent(month);
        var visibles = envelopes.listVisible();
        return visibles.stream().map(e -> toResponse(e, ym)).toList();
    }

    @PutMapping("/uncategorized")
    EnvelopeResponse uncategorized() {
        return toResponse(envelopes.getOrCreateUncategorized(), YearMonth.now(EnvelopeService.BUSINESS_ZONE));
    }

    @GetMapping("/{id}")
    EnvelopeResponse get(@PathVariable UUID id, @RequestParam(required = false) String month) {
        YearMonth ym = parseMonthOrCurrent(month);
        Envelope envelope = envelopes.getVisible(id);
        return toResponse(envelope, ym);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(schema = @Schema(implementation = CreateEnvelopeBody.class)))
    EnvelopeResponse create(@RequestBody JsonNode body) {
        String name = textField(body, "name");
        EnvelopePurpose purpose = purposeField(body, "purpose");
        Money baseAmount = purpose == EnvelopePurpose.ANNUAL_EXPENSE ? Money.zero() : moneyField(body, "baseAmount");
        Money targetAmount = body.has("targetAmount") ? moneyField(body, "targetAmount") : null;
        boolean wealthAllocation = optionalBooleanField(body, "wealthAllocation", false);
        Optional<YearMonth> targetMonth = targetMonthField(body);
        if (targetMonth != null && purpose != EnvelopePurpose.SAVINGS_TARGET) {
            throw new IllegalArgumentException("Somente meta de acumulação pode ter prazo");
        }
        EnvelopeContext context = body.has("context") ? contextField(body) : EnvelopeContext.PERSONAL;
        Envelope created = purpose == EnvelopePurpose.ANNUAL_EXPENSE
                ? envelopes.createAnnualExpense(name, moneyField(body, "annualAmount"), dueDateField(body),
                        fundingModeField(body), wealthAllocation, context)
                : envelopes.create(name, purpose, baseAmount, targetAmount, wealthAllocation,
                        targetMonth == null ? null : targetMonth.orElse(null), context);
        YearMonth current = YearMonth.now(EnvelopeService.BUSINESS_ZONE);
        return toResponse(created, current);
    }

    @PatchMapping("/{id}")
    @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(schema = @Schema(implementation = UpdateEnvelopeBody.class)))
    EnvelopeResponse update(@PathVariable UUID id, @RequestBody JsonNode body) {
        if (body == null || !body.isObject() || body.size() == 0) {
            throw new IllegalArgumentException("Informe ao menos um campo para atualização");
        }
        long version = versionField(body);
        String name = body.has("name") ? textField(body, "name") : null;
        EnvelopePurpose purpose = body.has("purpose") ? purposeField(body, "purpose") : null;
        Money baseAmount = body.has("baseAmount") ? moneyField(body, "baseAmount") : null;
        Money targetAmount = body.has("targetAmount") ? moneyField(body, "targetAmount") : null;
        Money annualAmount = body.has("annualAmount") ? moneyField(body, "annualAmount") : null;
        MonthDay dueDate = body.has("dueMonth") || body.has("dueDay") ? dueDateField(body) : null;
        AnnualExpenseFundingMode fundingMode = body.has("fundingMode") ? fundingModeField(body) : null;
        Boolean wealthAllocation = body.has("wealthAllocation") ? booleanField(body, "wealthAllocation") : null;
        Optional<YearMonth> targetMonth = targetMonthField(body);
        EnvelopeContext context = body.has("context") ? contextField(body) : null;
        // Validate no extra fields
        var fieldIt = body.properties().iterator();
        while (fieldIt.hasNext()) {
            String f = fieldIt.next().getKey();
            if (!List.of("name", "purpose", "baseAmount", "targetAmount", "annualAmount", "dueMonth", "dueDay",
                    "fundingMode", "wealthAllocation", "targetMonth", "context", "version").contains(f)) {
                throw new IllegalArgumentException("Campo não permitido: " + f);
            }
        }
        boolean annual = annualAmount != null || dueDate != null || fundingMode != null;
        if (annual && targetMonth != null) {
            throw new IllegalArgumentException("Somente meta de acumulação pode ter prazo");
        }
        Envelope updated = annualAmount != null || dueDate != null || fundingMode != null
                ? envelopes.updateAnnualExpense(id, version, name, annualAmount, dueDate, fundingMode, wealthAllocation,
                        context)
                : envelopes.update(id, version, name, purpose, baseAmount, targetAmount, wealthAllocation, targetMonth,
                        context);
        YearMonth current = YearMonth.now(EnvelopeService.BUSINESS_ZONE);
        return toResponse(updated, current);
    }

    @PostMapping("/{id}/archive")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void archive(@PathVariable UUID id) {
        envelopes.archive(id);
    }

    private YearMonth parseMonthOrCurrent(String month) {
        if (month == null) return YearMonth.now(EnvelopeService.BUSINESS_ZONE);
        return parseMonth(month);
    }

    private YearMonth parseMonth(String month) {
        try {
            return YearMonth.parse(month);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("O mês deve usar o formato YYYY-MM");
        }
    }

    /** Nulo: campo ausente; vazio: {@code ""} (remover). */
    private Optional<YearMonth> targetMonthField(JsonNode body) {
        if (!body.has("targetMonth")) return null;
        String raw = textField(body, "targetMonth");
        if (raw.isEmpty()) return Optional.empty();
        if (!raw.matches("\\d{4}-\\d{2}")) throw new IllegalArgumentException("O mês deve usar o formato YYYY-MM");
        return Optional.of(parseMonth(raw));
    }

    private DeadlineDTO deadlineOf(Envelope e) {
        if (e.targetMonth() == null) return null;
        LocalDate today = LocalDate.now(clock.withZone(EnvelopeService.BUSINESS_ZONE));
        SavingsDeadline deadline = SavingsDeadline.of(e.targetMonth(), e.targetAmount(),
                balances.availableFor(e, YearMonth.from(today)), today);
        Money monthly = deadline.monthlyRequired();
        return new DeadlineDTO(deadline.targetMonth().toString(), deadline.status().name(), deadline.monthsLeft(),
                monthly == null ? null : new MoneyDTO(monthly.toPlainString(), monthly.currency()));
    }

    private String textField(JsonNode body, String field) {
        if (!body.has(field) || !body.get(field).isString()) {
            throw new IllegalArgumentException("O campo " + field + " é obrigatório");
        }
        String value = body.get(field).asString();
        if (field.equals("name")) {
            if (value == null || value.trim().isEmpty() || value.trim().length() > 80) {
                throw new IllegalArgumentException("O nome deve ter entre 1 e 80 caracteres");
            }
            return value.trim();
        }
        return value;
    }

    private EnvelopePurpose purposeField(JsonNode body, String field) {
        String raw = textField(body, field);
        try {
            return EnvelopePurpose.valueOf(raw);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Propósito inválido: " + raw);
        }
    }

    private Money moneyField(JsonNode body, String field) {
        if (!body.has(field) || !body.get(field).isObject()) {
            throw new IllegalArgumentException("O campo " + field + " é obrigatório");
        }
        JsonNode node = body.get(field);
        if (!node.has("amount") || !node.get("amount").isString() || !node.has("currency")) {
            throw new IllegalArgumentException("Money deve ter amount e currency");
        }
        if (!"BRL".equals(node.get("currency").asString())) {
            throw new IllegalArgumentException("Moeda deve ser BRL");
        }
        String amountStr = node.get("amount").asString();
        if (!amountStr.matches("^\\d{1,17}\\.\\d{2}$")) {
            throw new IllegalArgumentException("Amount deve ter exatamente duas casas decimais");
        }
        if (node.size() != 2) throw new IllegalArgumentException("Money deve ter apenas amount e currency");
        return Money.brl(amountStr);
    }

    private MonthDay dueDateField(JsonNode body) {
        if (!body.has("dueMonth") || !body.has("dueDay") || !body.get("dueMonth").isInt() || !body.get("dueDay").isInt()) {
            throw new IllegalArgumentException("Informe mês e dia de vencimento");
        }
        try { return MonthDay.of(body.get("dueMonth").asInt(), body.get("dueDay").asInt()); }
        catch (RuntimeException exception) { throw new IllegalArgumentException("Data de vencimento inválida"); }
    }

    private AnnualExpenseFundingMode fundingModeField(JsonNode body) {
        if (!body.has("fundingMode") || !body.get("fundingMode").isString()) throw new IllegalArgumentException("Informe o modo de provisão");
        try { return AnnualExpenseFundingMode.valueOf(body.get("fundingMode").asString()); }
        catch (IllegalArgumentException exception) { throw new IllegalArgumentException("Modo de provisão inválido"); }
    }

    private EnvelopeContext contextField(JsonNode body) {
        String raw = textField(body, "context");
        try {
            return EnvelopeContext.valueOf(raw);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Contexto inválido: " + raw);
        }
    }

    private long versionField(JsonNode body) {
        if (!body.has("version") || !body.get("version").isIntegralNumber()) {
            throw new IllegalArgumentException("O campo version é obrigatório");
        }
        long version = body.get("version").asLong();
        if (version < 0) {
            throw new IllegalArgumentException("O campo version deve ser não negativo");
        }
        return version;
    }

    private boolean optionalBooleanField(JsonNode body, String field, boolean defaultValue) {
        if (!body.has(field) || body.get(field).isNull()) return defaultValue;
        return booleanField(body, field);
    }

    private boolean booleanField(JsonNode body, String field) {
        if (!body.has(field) || !body.get(field).isBoolean()) {
            throw new IllegalArgumentException("O campo " + field + " deve ser booleano");
        }
        return body.get(field).asBoolean();
    }

    private EnvelopeResponse toResponse(Envelope e, YearMonth month) {
        // Contrato documentado: em GET /envelopes*, available/isNegative/goalProgress NÃO são saldo
        // autoritativo (available espelha baseAmount; isNegative sempre false; goalProgress nulo).
        // Fonte de saldo real com carry/ledger: GET /api/v1/ledger/summary.
        UUID currentUser = authentication.currentUserId();
        String role = e.ownerId().equals(currentUser) ? "OWNER" : "PARTICIPANT";
        var profile = envelopes.participantProfileOf(e, currentUser);
        // Dependente não vê valores da verba (ADR-0041): valores zerados e metas omitidas.
        boolean hideBalance = !envelopes.canSeeBalance(e, currentUser);
        Money base = hideBalance ? Money.zero() : e.baseAmount();
        return new EnvelopeResponse(
                e.id(), e.ownerId(), e.name(), e.purpose().name(),
                new MoneyDTO(base.toPlainString(), base.currency()),
                e.targetAmount() == null || hideBalance ? null : new MoneyDTO(e.targetAmount().toPlainString(), e.targetAmount().currency()),
                hideBalance ? null : e.targetReachedAt(),
                e.annualAmount() == null || hideBalance ? null : new AnnualExpenseDTO(new MoneyDTO(e.annualAmount().toPlainString(), e.annualAmount().currency()),
                        e.annualDueDate().getMonthValue(), e.annualDueDate().getDayOfMonth(), e.annualFundingMode().name()),
                null,
                new MoneyDTO(base.toPlainString(), base.currency()),
                false, role, e.wealthAllocation(),
                e.createdAt(), e.archivedAt(), e.version(), e.isSystem(),
                profile == null ? null : profile.name(),
                envelopes.isShared(e, currentUser),
                role.equals("OWNER") ? pendingApprovals.pendingCount(e.id()) : 0,
                hideBalance ? null : deadlineOf(e),
                e.context().name(),
                !envelopes.isOutsidePersonalBudget(e)
        );
    }

    // Só documentação do contrato (ADR-0037): a leitura continua manual via JsonNode.
    record CreateEnvelopeBody(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) EnvelopePurpose purpose,
            MoneyDTO baseAmount, MoneyDTO targetAmount, MoneyDTO annualAmount,
            Integer dueMonth, Integer dueDay, AnnualExpenseFundingMode fundingMode, Boolean wealthAllocation,
            @Schema(pattern = "^(\\d{4}-\\d{2})?$") String targetMonth,
            EnvelopeContext context) {}

    record UpdateEnvelopeBody(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Long version,
            String name, EnvelopePurpose purpose,
            MoneyDTO baseAmount, MoneyDTO targetAmount, MoneyDTO annualAmount,
            Integer dueMonth, Integer dueDay, AnnualExpenseFundingMode fundingMode, Boolean wealthAllocation,
            @Schema(pattern = "^(\\d{4}-\\d{2})?$") String targetMonth,
            EnvelopeContext context) {}

    record MoneyDTO(@Schema(requiredMode = Schema.RequiredMode.REQUIRED, pattern = "^\\d{1,17}\\.\\d{2}$") String amount, @Schema(requiredMode = Schema.RequiredMode.REQUIRED, allowableValues = "BRL") String currency) {}
    record AnnualExpenseDTO(MoneyDTO annualAmount, int dueMonth, int dueDay, String fundingMode) {}
    record GoalProgressDTO(MoneyDTO plannedAmount, MoneyDTO contributedAmount, MoneyDTO remainingAmount, int percent) {}

    record EnvelopeResponse(UUID id, UUID ownerId, String name, String purpose,
                            MoneyDTO baseAmount, MoneyDTO targetAmount, Instant targetReachedAt, AnnualExpenseDTO annualExpense, GoalProgressDTO goalProgress, MoneyDTO available,
                            boolean isNegative, String role, boolean wealthAllocation,
                            Instant createdAt, Instant archivedAt, long version, boolean system,
                            @Schema(nullable = true, allowableValues = {"MEMBER", "DEPENDENT"}) String participantProfile,
                            boolean shared, int pendingApprovalCount,
                            DeadlineDTO deadline,
                            @Schema(allowableValues = {"PERSONAL", "BUSINESS"}) String context,
                            boolean countsInPersonalBudget) {}
    record DeadlineDTO(String targetMonth, @Schema(allowableValues = {"OPEN", "REACHED", "OVERDUE"}) String status,
                       int monthsLeft, MoneyDTO monthlyRequired) {}
}
