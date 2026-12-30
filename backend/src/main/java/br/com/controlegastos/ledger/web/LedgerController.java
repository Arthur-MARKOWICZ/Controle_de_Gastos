package br.com.controlegastos.ledger.web;

import br.com.controlegastos.envelopes.application.EnvelopeService;
import br.com.controlegastos.envelopes.application.PendingApprovalCounter;
import br.com.controlegastos.envelopes.application.TravelService;
import br.com.controlegastos.envelopes.application.TravelView;
import br.com.controlegastos.envelopes.domain.Envelope;
import br.com.controlegastos.envelopes.domain.EnvelopeCurrency;
import br.com.controlegastos.envelopes.domain.SavingsDeadline;
import br.com.controlegastos.identity.application.AuthenticationService;
import br.com.controlegastos.income.application.IncomeQuery;
import br.com.controlegastos.ledger.application.ExpenseSuggestionService;
import br.com.controlegastos.ledger.application.LedgerService;
import br.com.controlegastos.shared.money.Money;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/ledger")
public class LedgerController {

    private final EnvelopeService envelopes;
    private final LedgerService ledger;
    private final ExpenseSuggestionService suggestions;
    private final IncomeQuery incomes;
    private final AuthenticationService authentication;
    private final PendingApprovalCounter pendingApprovals;
    private final TravelService travels;
    private final Clock clock;

    LedgerController(EnvelopeService envelopes, LedgerService ledger,
                     ExpenseSuggestionService suggestions,
                     IncomeQuery incomes, AuthenticationService authentication,
                     PendingApprovalCounter pendingApprovals, TravelService travels, Clock clock) {
        this.travels = travels;
        this.clock = clock;
        this.pendingApprovals = pendingApprovals;
        this.envelopes = envelopes;
        this.ledger = ledger;
        this.suggestions = suggestions;
        this.incomes = incomes;
        this.authentication = authentication;
    }

    @GetMapping("/expense-suggestions")
    ExpenseSuggestionsResponse expenseSuggestions() {
        ExpenseSuggestionService.SuggestionResult result = suggestions.suggest();
        List<ExpenseSuggestionItem> items = result.items().stream()
                .map(item -> new ExpenseSuggestionItem(
                        item.envelopeId(),
                        item.name(),
                        item.suggestedAmount() == null ? null : MoneyJson.Dto.of(item.suggestedAmount())))
                .toList();
        return new ExpenseSuggestionsResponse(result.asOf().toOffsetDateTime().toString(), items);
    }

    @GetMapping("/summary")
    SummaryResponse summary(@RequestParam(required = false) String month) {
        YearMonth ym = month == null ? YearMonth.now(clock.withZone(EnvelopeService.BUSINESS_ZONE)) : parseMonth(month);
        UUID userId = authentication.currentUserId();
        var visible = envelopes.listVisible();
        LocalDate today = LocalDate.now(clock.withZone(EnvelopeService.BUSINESS_ZONE));
        List<SummaryEnvelope> envelopeViews = visible.stream().map(e -> {
            // Dependente não vê saldo nem metas (ADR-0041): valores zerados, metas omitidas.
            boolean hide = !envelopes.canSeeBalance(e, userId);
            Money available = hide ? Money.zero() : ledger.availableFor(e, ym);
            GoalProgressDTO goalProgress = !hide && e.purpose() == br.com.controlegastos.envelopes.domain.EnvelopePurpose.GOAL
                    ? GoalProgressDTO.from(ledger.goalProgressFor(e, ym)) : null;
            String role = e.ownerId().equals(userId) ? "OWNER" : "PARTICIPANT";
            Money base = hide ? Money.zero() : e.baseAmount();
            TravelView travel = travels.view(e, userId);
            var profile = envelopes.participantProfileOf(e, userId);
            return new SummaryEnvelope(e.id(), e.ownerId(), e.name(), e.purpose().name(),
                    MoneyDTO.of(base, e.currency()),
                    e.targetAmount() == null || hide ? null : MoneyDTO.of(e.targetAmount(), e.currency()),
                    hide ? null : e.targetReachedAt(),
                    e.annualAmount() == null || hide ? null : new AnnualExpenseDTO(MoneyDTO.of(e.annualAmount(), e.currency()),
                            e.annualDueDate().getMonthValue(), e.annualDueDate().getDayOfMonth(), e.annualFundingMode().name()),
                    goalProgress,
                    MoneyDTO.of(available, e.currency()),
                    available.isNegative(), role, e.wealthAllocation(), e.createdAt(), e.archivedAt(), e.version(), e.isSystem(),
                    profile == null ? null : profile.name(),
                    envelopes.isShared(e, userId),
                    role.equals("OWNER") ? pendingApprovals.pendingCount(e.id()) : 0,
                    hide ? null : deadlineOf(e, today),
                    e.context().name(),
                    !envelopes.isOutsidePersonalBudget(e),
                    e.currency(),
                    travel == null ? null : TravelDTO.of(travel, e.currency()));
        }).toList();

        Money allocated = visible.stream()
                .filter(envelope -> envelopes.canSeeBalance(envelope, userId))
                .filter(envelope -> !envelopes.isOutsidePersonalBudget(envelope))
                .map(envelope -> ledger.provisionFor(envelope, ym))
                .reduce(Money.zero(), Money::add);

        var incomeOpt = incomes.findEffective(userId, ym);
        Money fixedIncome = incomeOpt.map(income -> income.amount()).orElse(Money.zero());
        Money unallocated = fixedIncome.add(incomes.extraTotal(userId, ym)).subtract(allocated);
        if (unallocated.isNegative()) unallocated = Money.zero();
        IncomeDTO incomeDTO = null;
        BigDecimal usagePct = BigDecimal.ZERO;
        if (incomeOpt.isPresent()) {
            incomeDTO = new IncomeDTO(fixedIncome.toPlainString(), fixedIncome.currency(), ym.toString(), incomeOpt.get().changedAt());
            if (!fixedIncome.equals(Money.zero())) {
                usagePct = allocated.amount()
                        .multiply(BigDecimal.valueOf(100))
                        .divide(fixedIncome.amount(), 2, RoundingMode.HALF_UP);
            }
        }

        return new SummaryResponse(
                incomeDTO,
                MoneyDTO.of(allocated, EnvelopeCurrency.BRL),
                MoneyDTO.of(unallocated, EnvelopeCurrency.BRL),
                usagePct,
                envelopeViews
        );
    }

    /** O prazo é sempre calculado com o saldo de hoje, não com o do mês consultado. */
    private DeadlineDTO deadlineOf(Envelope e, LocalDate today) {
        if (e.targetMonth() == null) return null;
        SavingsDeadline deadline = SavingsDeadline.of(e.targetMonth(), e.targetAmount(),
                ledger.availableFor(e, YearMonth.from(today)), today);
        Money monthly = deadline.monthlyRequired();
        return new DeadlineDTO(deadline.targetMonth().toString(), deadline.status().name(), deadline.monthsLeft(),
                monthly == null ? null : MoneyDTO.of(monthly, EnvelopeCurrency.BRL));
    }

    private YearMonth parseMonth(String month) {
        try { return YearMonth.parse(month); } catch (DateTimeParseException e) { throw new IllegalArgumentException("Mês inválido"); }
    }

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
    record GoalProgressDTO(MoneyDTO plannedAmount, MoneyDTO contributedAmount, MoneyDTO remainingAmount, int percent) {
        static GoalProgressDTO from(LedgerService.GoalProgress progress) {
            return new GoalProgressDTO(
                    MoneyDTO.of(progress.plannedAmount(), EnvelopeCurrency.BRL),
                    MoneyDTO.of(progress.contributedAmount(), EnvelopeCurrency.BRL),
                    MoneyDTO.of(progress.remainingAmount(), EnvelopeCurrency.BRL),
                    progress.percent());
        }
    }
    record IncomeDTO(String amount, String currency, String effectiveFrom, Instant changedAt) {}
    record SummaryEnvelope(UUID id, UUID ownerId, String name, String purpose, MoneyDTO baseAmount, MoneyDTO targetAmount, Instant targetReachedAt, AnnualExpenseDTO annualExpense, GoalProgressDTO goalProgress, MoneyDTO available, boolean isNegative, String role, boolean wealthAllocation, Instant createdAt, Instant archivedAt, long version, boolean system,
                            @Schema(nullable = true, allowableValues = {"MEMBER", "DEPENDENT"}) String participantProfile,
                            boolean shared, int pendingApprovalCount,
                            DeadlineDTO deadline,
                            @Schema(allowableValues = {"PERSONAL", "BUSINESS"}) String context,
                            boolean countsInPersonalBudget,
                            EnvelopeCurrency currency,
                            TravelDTO travel) {}
    record DeadlineDTO(String targetMonth, @Schema(allowableValues = {"OPEN", "REACHED", "OVERDUE"}) String status,
                       int monthsLeft, MoneyDTO monthlyRequired) {}
    record SummaryResponse(IncomeDTO income, MoneyDTO allocated, MoneyDTO unallocated, BigDecimal usagePct, List<SummaryEnvelope> envelopes) {}
    record ExpenseSuggestionItem(UUID envelopeId, String name, MoneyJson.Dto suggestedAmount) {}
    record ExpenseSuggestionsResponse(String asOf, List<ExpenseSuggestionItem> items) {}
}
