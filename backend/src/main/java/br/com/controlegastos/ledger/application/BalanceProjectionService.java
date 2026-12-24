package br.com.controlegastos.ledger.application;

import br.com.controlegastos.envelopes.application.EnvelopeForbiddenException;
import br.com.controlegastos.envelopes.application.EnvelopeService;
import br.com.controlegastos.envelopes.domain.Envelope;
import br.com.controlegastos.identity.application.AuthenticationService;
import br.com.controlegastos.income.application.IncomeQuery;
import br.com.controlegastos.ledger.domain.BalanceProjection;
import br.com.controlegastos.ledger.domain.LedgerKind;
import br.com.controlegastos.ledger.domain.RecurringEntry;
import br.com.controlegastos.ledger.infrastructure.RecurringEntryRepository;
import br.com.controlegastos.shared.money.Money;
import java.time.Clock;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Monta a projeção das verbas de que o usuário é proprietário; só lê e nunca registra valores em log. */
@Service
public class BalanceProjectionService {

    private final EnvelopeService envelopes;
    private final AuthenticationService authentication;
    private final IncomeQuery incomes;
    private final LedgerService ledger;
    private final RecurringEntryRepository recurrences;
    private final Clock clock;

    BalanceProjectionService(EnvelopeService envelopes, AuthenticationService authentication, IncomeQuery incomes,
                             LedgerService ledger, RecurringEntryRepository recurrences, Clock clock) {
        this.envelopes = envelopes;
        this.authentication = authentication;
        this.incomes = incomes;
        this.ledger = ledger;
        this.recurrences = recurrences;
        this.clock = clock;
    }

    public record Adjustment(UUID envelopeId, Money amount) {
    }

    public record Projection(Money savedAmount, BalanceProjection.Scenario baseline, BalanceProjection.Scenario scenario) {
    }

    @Transactional(readOnly = true)
    public Projection project(List<Adjustment> cuts, List<Adjustment> extraContributions) {
        Map<UUID, Money> cutById = byEnvelope(cuts);
        Map<UUID, Money> extraById = byEnvelope(extraContributions);
        UUID userId = authentication.currentUserId();
        YearMonth month = YearMonth.now(clock.withZone(EnvelopeService.BUSINESS_ZONE));
        Money income = incomes.findEffective(userId, month)
                .orElseThrow(IncomeRequiredForProjectionException::new)
                .amount();

        Map<UUID, Money> outflows = new LinkedHashMap<>();
        Money outflow = Money.zero();
        List<BalanceProjection.Goal> goals = new ArrayList<>();
        List<BalanceProjection.Goal> simulatedGoals = new ArrayList<>();
        for (Envelope envelope : envelopes.listVisible()) {
            if (!envelope.isOwnedBy(userId) || envelopes.isOutsidePersonalBudget(envelope)) continue;
            if (envelope.resetsBalanceEachMonth()) {
                Money value = BalanceProjection.envelopeOutflow(envelope.baseAmount(),
                        activeRecurrences(envelope, LedgerKind.EXPENSE));
                outflows.put(envelope.id(), value);
                outflow = outflow.add(value);
            } else if (envelope.isAnnualExpense()) {
                outflow = outflow.add(BalanceProjection.annualOutflow(envelope.annualAmount()));
            } else if (envelope.isSavingsTarget()) {
                Money available = ledger.availableFor(envelope, month);
                Money recurring = activeRecurrences(envelope, LedgerKind.CONTRIBUTION);
                goals.add(goal(envelope, available, recurring, Money.zero()));
                simulatedGoals.add(goal(envelope, available, recurring,
                        extraById.getOrDefault(envelope.id(), Money.zero())));
            }
        }

        Money simulatedOutflow = outflow;
        for (var cut : cutById.entrySet()) {
            Money limit = outflows.get(cut.getKey());
            if (limit == null) throw rejected(cut.getKey(), userId, "O corte só vale para limite ou compromisso fixo");
            if (cut.getValue().compareTo(limit) > 0) {
                throw new IllegalArgumentException("O corte não pode ser maior que a saída mensal da verba");
            }
            simulatedOutflow = simulatedOutflow.subtract(cut.getValue());
        }
        for (UUID id : extraById.keySet()) {
            if (goals.stream().noneMatch(goal -> goal.envelopeId().equals(id))) {
                throw rejected(id, userId, "O aporte adicional só vale para meta de acumulação");
            }
        }

        Money saved = goals.stream().map(BalanceProjection.Goal::available).reduce(Money.zero(), Money::add);
        return new Projection(saved,
                BalanceProjection.project(income, outflow, goals, month),
                BalanceProjection.project(income, simulatedOutflow, simulatedGoals, month));
    }

    /** Alheia, inexistente ou arquivada: 404. Só compartilhada: 403. Própria com propósito errado: 400. */
    private RuntimeException rejected(UUID envelopeId, UUID userId, String wrongPurpose) {
        Envelope envelope = envelopes.getVisible(envelopeId);
        return envelope.isOwnedBy(userId)
                ? new IllegalArgumentException(wrongPurpose)
                : new EnvelopeForbiddenException("Somente o proprietário pode simular ajustes na verba");
    }

    private Money activeRecurrences(Envelope envelope, LedgerKind kind) {
        return recurrences.findActiveListing(envelope.id()).stream()
                .filter(entry -> entry.active() && entry.kind() == kind)
                .map(RecurringEntry::amount)
                .reduce(Money.zero(), Money::add);
    }

    private static BalanceProjection.Goal goal(Envelope envelope, Money available, Money recurring, Money extra) {
        return new BalanceProjection.Goal(envelope.id(), envelope.name(), envelope.targetAmount(), available,
                recurring, extra);
    }

    private static Map<UUID, Money> byEnvelope(List<Adjustment> adjustments) {
        Map<UUID, Money> result = new LinkedHashMap<>();
        for (Adjustment adjustment : adjustments) {
            if (adjustment.amount().compareTo(Money.zero()) <= 0) {
                throw new IllegalArgumentException("O ajuste deve ser positivo");
            }
            if (result.put(adjustment.envelopeId(), adjustment.amount()) != null) {
                throw new IllegalArgumentException("Cada verba aparece no máximo uma vez por lista");
            }
        }
        return result;
    }
}
