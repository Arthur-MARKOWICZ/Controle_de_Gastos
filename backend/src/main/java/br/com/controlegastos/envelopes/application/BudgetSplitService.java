package br.com.controlegastos.envelopes.application;

import br.com.controlegastos.envelopes.domain.AllocationExceedsIncomeException;
import br.com.controlegastos.envelopes.domain.BudgetSplit;
import br.com.controlegastos.envelopes.domain.Envelope;
import br.com.controlegastos.envelopes.domain.EnvelopePurpose;
import br.com.controlegastos.envelopes.infrastructure.BudgetSplitRepository;
import br.com.controlegastos.identity.application.AuthenticationService;
import br.com.controlegastos.income.application.IncomeQuery;
import br.com.controlegastos.shared.money.Money;
import java.time.Clock;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Divisão de renda em verbas (ADR-0057). */
@Service
public class BudgetSplitService {

    private final BudgetSplitRepository splits;
    private final EnvelopeService envelopes;
    private final EnvelopeIncomeConstraint committed;
    private final IncomeQuery incomes;
    private final AuthenticationService authentication;
    private final Clock clock;

    BudgetSplitService(BudgetSplitRepository splits, EnvelopeService envelopes, EnvelopeIncomeConstraint committed,
                       IncomeQuery incomes, AuthenticationService authentication, Clock clock) {
        this.splits = splits;
        this.envelopes = envelopes;
        this.committed = committed;
        this.incomes = incomes;
        this.authentication = authentication;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Overview overview() {
        UUID ownerId = authentication.currentUserId();
        YearMonth month = currentMonth();
        Optional<Money> income = incomes.findEffective(ownerId, month).map(snapshot -> snapshot.amount());
        return new Overview(income.orElse(null),
                income.map(value -> available(ownerId, month, value)).orElse(null),
                splits.findByOwnerId(ownerId).orElse(null));
    }

    /** Cria todas as verbas e grava a divisão, ou nada. */
    @Transactional
    public List<Envelope> confirm(BudgetSplit split, List<NewEnvelope> requested, Money expectedAvailable) {
        if (requested.isEmpty()) {
            throw new IllegalArgumentException("Informe ao menos uma verba");
        }
        UUID ownerId = authentication.currentUserId();
        YearMonth month = currentMonth();
        splits.saveAndLock(ownerId, split.template(), clock.instant());
        Money income = incomes.findEffective(ownerId, month)
                .orElseThrow(BudgetSplitIncomeMissingException::new)
                .amount();
        Money available = available(ownerId, month, income);
        if (!available.equals(expectedAvailable)) {
            throw new BudgetSplitStaleException();
        }
        Money total = requested.stream().map(NewEnvelope::amount).reduce(Money.zero(), Money::add);
        if (total.compareTo(available) > 0) {
            throw new AllocationExceedsIncomeException(total.subtract(available));
        }
        List<Envelope> created = requested.stream()
                .map(item -> envelopes.create(item.name(), item.purpose(), item.amount(), null,
                        item.wealthAllocation()))
                .toList();
        splits.replaceParts(ownerId, split.parts());
        return created;
    }

    private Money available(UUID ownerId, YearMonth month, Money income) {
        Money free = income.subtract(committed.minimumIncomeFor(ownerId, month));
        return free.isNegative() ? Money.zero() : free;
    }

    private YearMonth currentMonth() {
        return YearMonth.now(clock.withZone(EnvelopeService.BUSINESS_ZONE));
    }

    /** Sem renda, {@code income} e {@code available} são nulos; sem divisão salva, {@code split} é nulo. */
    public record Overview(Money income, Money available, BudgetSplit split) {}

    public record NewEnvelope(String name, EnvelopePurpose purpose, boolean wealthAllocation, Money amount) {

        public NewEnvelope {
            BudgetSplit.requireAllowedPurpose(purpose);
            if (amount.compareTo(Money.zero()) <= 0) {
                throw new IllegalArgumentException("O valor da verba deve ser maior que zero");
            }
        }
    }
}
