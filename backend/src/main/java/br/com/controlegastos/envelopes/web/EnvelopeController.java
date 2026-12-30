package br.com.controlegastos.envelopes.web;

import br.com.controlegastos.envelopes.application.AvailableBalanceQuery;
import br.com.controlegastos.envelopes.application.BudgetSplitService;
import br.com.controlegastos.envelopes.application.EnvelopeService;
import br.com.controlegastos.envelopes.application.PendingApprovalCounter;
import br.com.controlegastos.envelopes.application.TravelService;
import br.com.controlegastos.envelopes.application.TravelView;
import br.com.controlegastos.envelopes.domain.BudgetSplit;
import br.com.controlegastos.envelopes.domain.BudgetSplitPart;
import br.com.controlegastos.envelopes.domain.BudgetSplitTemplate;
import br.com.controlegastos.envelopes.domain.Envelope;
import br.com.controlegastos.envelopes.domain.EnvelopeContext;
import br.com.controlegastos.envelopes.domain.EnvelopeCurrency;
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
    private final TravelService travels;
    private final BudgetSplitService budgetSplits;
    private final Clock clock;

    EnvelopeController(EnvelopeService envelopes, AuthenticationService authentication,
                       PendingApprovalCounter pendingApprovals, AvailableBalanceQuery balances,
                       TravelService travels, BudgetSplitService budgetSplits, Clock clock) {
        this.budgetSplits = budgetSplits;
        this.travels = travels;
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

    @GetMapping("/budget-split")
    BudgetSplitResponse budgetSplit() {
        var overview = budgetSplits.overview();
        return new BudgetSplitResponse(MoneyDTO.of(overview.income(), EnvelopeCurrency.BRL),
                MoneyDTO.of(overview.available(), EnvelopeCurrency.BRL), SavedSplitDTO.of(overview.split()));
    }

    @PostMapping("/budget-split")
    @ResponseStatus(HttpStatus.CREATED)
    @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(schema = @Schema(implementation = ConfirmBudgetSplitBody.class)))
    List<EnvelopeResponse> confirmBudgetSplit(@RequestBody JsonNode body) {
        BudgetSplit split = new BudgetSplit(templateField(body),
                arrayField(body, "parts").stream().map(this::splitPart).toList());
        var requested = arrayField(body, "envelopes").stream()
                .map(item -> new BudgetSplitService.NewEnvelope(textField(item, "name"), purposeField(item, "purpose"),
                        booleanField(item, "wealthAllocation"), moneyField(item, "amount")))
                .toList();
        var created = budgetSplits.confirm(split, requested, moneyField(body, "expectedAvailable"));
        YearMonth current = YearMonth.now(EnvelopeService.BUSINESS_ZONE);
        return created.stream().map(e -> toResponse(e, current)).toList();
    }

    private BudgetSplitPart splitPart(JsonNode node) {
        JsonNode percentage = node.get("percentage");
        if (percentage == null || !percentage.isInt()) {
            throw new IllegalArgumentException("O percentual deve ser um inteiro de 1 a 100");
        }
        return new BudgetSplitPart(textField(node, "name"), purposeField(node, "purpose"),
                booleanField(node, "wealthAllocation"), percentage.asInt());
    }

    private BudgetSplitTemplate templateField(JsonNode body) {
        String raw = textField(body, "template");
        try {
            return BudgetSplitTemplate.valueOf(raw);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Modelo inválido: " + raw);
        }
    }

    private static List<JsonNode> arrayField(JsonNode body, String field) {
        if (!body.has(field) || !body.get(field).isArray()) {
            throw new IllegalArgumentException("O campo " + field + " é obrigatório");
        }
        return body.get(field).valueStream().toList();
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
        if (purpose == EnvelopePurpose.TRAVEL) return createTravel(name, body);
        requireNoTravelFields(body);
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

    private EnvelopeResponse createTravel(String name, JsonNode body) {
        requireNoMonthlyFields(body);
        if (optionalBooleanField(body, "wealthAllocation", false)) {
            throw new IllegalArgumentException("Viagem não pode ser alocação de patrimônio");
        }
        EnvelopeCurrency currency = body.has("currency") ? currencyField(body) : EnvelopeCurrency.BRL;
        EnvelopeContext context = body.has("context") ? contextField(body) : EnvelopeContext.PERSONAL;
        Envelope created = travels.create(name, currency, orNull(plannedField(body)), orNull(civilDateField(body, "startDate")),
                orNull(civilDateField(body, "endDate")), context);
        return toResponse(created, YearMonth.now(EnvelopeService.BUSINESS_ZONE));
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
                    "fundingMode", "wealthAllocation", "targetMonth", "context", "version", "currency", "plannedAmount",
                    "startDate", "endDate").contains(f)) {
                throw new IllegalArgumentException("Campo não permitido: " + f);
            }
        }
        if (TRAVEL_FIELDS.stream().anyMatch(body::has)) {
            requireNoMonthlyFields(body);
            if (purpose != null && purpose != EnvelopePurpose.TRAVEL) {
                throw new IllegalArgumentException("Viagem não muda de propósito");
            }
            return toResponse(travels.update(id, version, new TravelService.Changes(name,
                    body.has("currency") ? currencyField(body) : null, plannedField(body),
                    civilDateField(body, "startDate"), civilDateField(body, "endDate"), wealthAllocation, context)),
                    YearMonth.now(EnvelopeService.BUSINESS_ZONE));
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

    private static final List<String> TRAVEL_FIELDS = List.of("currency", "plannedAmount", "startDate", "endDate");

    /** Campos das verbas mensais, de meta e de gasto anual, que uma viagem não tem. */
    private static final List<String> MONTHLY_FIELDS = List.of("baseAmount", "targetAmount", "targetMonth",
            "annualAmount", "dueMonth", "dueDay", "fundingMode");

    private static void requireNoMonthlyFields(JsonNode body) {
        if (MONTHLY_FIELDS.stream().anyMatch(body::has)) {
            throw new IllegalArgumentException("Viagem aceita só nome, moeda, planejado e datas");
        }
    }

    /** Verba de outro propósito fica sempre em BRL; repetir essa moeda é aceito. */
    private static void requireNoTravelFields(JsonNode body) {
        boolean foreign = body.has("currency") && currencyField(body) != EnvelopeCurrency.BRL;
        if (foreign || TRAVEL_FIELDS.stream().anyMatch(field -> !field.equals("currency") && body.has(field))) {
            throw new IllegalArgumentException("Somente viagem pode ter moeda, planejado e datas");
        }
    }

    private static <T> T orNull(Optional<T> field) {
        return field == null ? null : field.orElse(null);
    }

    private static EnvelopeCurrency currencyField(JsonNode body) {
        if (!body.get("currency").isString()) throw new IllegalArgumentException("A moeda deve ser um código");
        return EnvelopeCurrency.parse(body.get("currency").asString());
    }

    /** Nulo: campo ausente; vazio: {@code null} (remover). */
    private static Optional<TravelService.PlannedAmount> plannedField(JsonNode body) {
        if (!body.has("plannedAmount")) return null;
        JsonNode node = body.get("plannedAmount");
        if (node.isNull()) return Optional.empty();
        if (!node.isObject() || !node.has("currency") || !node.get("currency").isString()) {
            throw new IllegalArgumentException("Money deve ter amount e currency");
        }
        return Optional.of(new TravelService.PlannedAmount(decimal(node), currencyField(node)));
    }

    /** Nulo: campo ausente; vazio: {@code null} (remover). */
    private static Optional<LocalDate> civilDateField(JsonNode body, String field) {
        if (!body.has(field)) return null;
        if (body.get(field).isNull()) return Optional.empty();
        String raw = body.get(field).isString() ? body.get(field).asString() : "";
        if (!raw.matches("\\d{4}-\\d{2}-\\d{2}")) throw new IllegalArgumentException("Data inválida, use YYYY-MM-DD");
        try {
            return Optional.of(LocalDate.parse(raw));
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Data inválida, use YYYY-MM-DD");
        }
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
                monthly == null ? null : MoneyDTO.of(monthly, e.currency()));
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
        return decimal(node);
    }

    private static Money decimal(JsonNode node) {
        if (!node.has("amount") || !node.get("amount").isString()) {
            throw new IllegalArgumentException("Money deve ter amount e currency");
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
        // Exceção: em viagem, os dois refletem planejado menos gasto (ADR-0056).
        // Fonte de saldo real com carry/ledger: GET /api/v1/ledger/summary.
        UUID currentUser = authentication.currentUserId();
        String role = e.ownerId().equals(currentUser) ? "OWNER" : "PARTICIPANT";
        var profile = envelopes.participantProfileOf(e, currentUser);
        // Dependente não vê valores da verba (ADR-0041): valores zerados e metas omitidas.
        boolean hideBalance = !envelopes.canSeeBalance(e, currentUser);
        Money base = hideBalance ? Money.zero() : e.baseAmount();
        TravelView travel = travels.view(e, currentUser);
        Money available = travel == null ? base : travel.available();
        return new EnvelopeResponse(
                e.id(), e.ownerId(), e.name(), e.purpose().name(),
                MoneyDTO.of(base, e.currency()),
                e.targetAmount() == null || hideBalance ? null : MoneyDTO.of(e.targetAmount(), e.currency()),
                hideBalance ? null : e.targetReachedAt(),
                e.annualAmount() == null || hideBalance ? null : new AnnualExpenseDTO(MoneyDTO.of(e.annualAmount(), e.currency()),
                        e.annualDueDate().getMonthValue(), e.annualDueDate().getDayOfMonth(), e.annualFundingMode().name()),
                null,
                MoneyDTO.of(available, e.currency()),
                available.isNegative(), role, e.wealthAllocation(),
                e.createdAt(), e.archivedAt(), e.version(), e.isSystem(),
                profile == null ? null : profile.name(),
                envelopes.isShared(e, currentUser),
                role.equals("OWNER") ? pendingApprovals.pendingCount(e.id()) : 0,
                hideBalance ? null : deadlineOf(e),
                e.context().name(),
                !envelopes.isOutsidePersonalBudget(e),
                e.currency(),
                travel == null ? null : TravelDTO.of(travel, e.currency())
        );
    }

    // Só documentação do contrato (ADR-0037): a leitura continua manual via JsonNode.
    record CreateEnvelopeBody(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) EnvelopePurpose purpose,
            MoneyDTO baseAmount, MoneyDTO targetAmount, MoneyDTO annualAmount,
            Integer dueMonth, Integer dueDay, AnnualExpenseFundingMode fundingMode, Boolean wealthAllocation,
            @Schema(pattern = "^(\\d{4}-\\d{2})?$") String targetMonth,
            EnvelopeContext context,
            EnvelopeCurrency currency, MoneyDTO plannedAmount,
            @Schema(nullable = true, format = "date") String startDate,
            @Schema(nullable = true, format = "date") String endDate) {}

    record UpdateEnvelopeBody(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Long version,
            String name, EnvelopePurpose purpose,
            MoneyDTO baseAmount, MoneyDTO targetAmount, MoneyDTO annualAmount,
            Integer dueMonth, Integer dueDay, AnnualExpenseFundingMode fundingMode, Boolean wealthAllocation,
            @Schema(pattern = "^(\\d{4}-\\d{2})?$") String targetMonth,
            EnvelopeContext context,
            EnvelopeCurrency currency, MoneyDTO plannedAmount,
            @Schema(nullable = true, format = "date") String startDate,
            @Schema(nullable = true, format = "date") String endDate) {}

    record BudgetSplitResponse(@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) MoneyDTO income,
                               @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) MoneyDTO available,
                               @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) SavedSplitDTO split) {}

    record SavedSplitDTO(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) BudgetSplitTemplate template,
                         @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<SplitPartDTO> parts) {
        static SavedSplitDTO of(BudgetSplit split) {
            return split == null ? null : new SavedSplitDTO(split.template(), split.parts().stream()
                    .map(p -> new SplitPartDTO(p.name(), p.purpose(), p.wealthAllocation(), p.percentage()))
                    .toList());
        }
    }

    record SplitPartDTO(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
                        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, allowableValues = {"FIXED", "LIMIT", "GOAL"}) EnvelopePurpose purpose,
                        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean wealthAllocation,
                        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "1", maximum = "100") int percentage) {}

    record SplitEnvelopeDTO(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
                            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, allowableValues = {"FIXED", "LIMIT", "GOAL"}) EnvelopePurpose purpose,
                            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean wealthAllocation,
                            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) MoneyDTO amount) {}

    record ConfirmBudgetSplitBody(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) BudgetSplitTemplate template,
                                  @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<SplitPartDTO> parts,
                                  @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<SplitEnvelopeDTO> envelopes,
                                  @Schema(requiredMode = Schema.RequiredMode.REQUIRED) MoneyDTO expectedAvailable) {}

    record MoneyDTO(@Schema(requiredMode = Schema.RequiredMode.REQUIRED, pattern = "^\\d{1,17}\\.\\d{2}$") String amount, @Schema(requiredMode = Schema.RequiredMode.REQUIRED) EnvelopeCurrency currency) {
        static MoneyDTO of(Money money, EnvelopeCurrency currency) {
            return money == null ? null : new MoneyDTO(money.toPlainString(), currency);
        }
    }

    @Schema(description = "Só em viagem. Para DEPENDENT, valores e currencyLocked são nulos")
    record TravelDTO(MoneyDTO plannedAmount, MoneyDTO spentAmount,
                     MoneyDTO remainingAmount, MoneyDTO exceededAmount,
                     @Schema(nullable = true, format = "date") String startDate,
                     @Schema(nullable = true, format = "date") String endDate,
                     @Schema(nullable = true, description = "A moeda não pode mais ser trocada") Boolean currencyLocked) {
        static TravelDTO of(TravelView view, EnvelopeCurrency currency) {
            return new TravelDTO(MoneyDTO.of(view.plannedAmount(), currency), MoneyDTO.of(view.spentAmount(), currency),
                    MoneyDTO.of(view.remainingAmount(), currency), MoneyDTO.of(view.exceededAmount(), currency),
                    view.startDate() == null ? null : view.startDate().toString(),
                    view.endDate() == null ? null : view.endDate().toString(), view.currencyLocked());
        }
    }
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
                            boolean countsInPersonalBudget,
                            EnvelopeCurrency currency,
                            TravelDTO travel) {}
    record DeadlineDTO(String targetMonth, @Schema(allowableValues = {"OPEN", "REACHED", "OVERDUE"}) String status,
                       int monthsLeft, MoneyDTO monthlyRequired) {}
}
