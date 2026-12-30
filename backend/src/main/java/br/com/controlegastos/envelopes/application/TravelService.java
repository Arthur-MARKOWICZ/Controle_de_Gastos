package br.com.controlegastos.envelopes.application;

import br.com.controlegastos.envelopes.TravelPlanChangedEvent;
import br.com.controlegastos.envelopes.domain.Envelope;
import br.com.controlegastos.envelopes.domain.EnvelopeContext;
import br.com.controlegastos.envelopes.domain.EnvelopeCurrency;
import br.com.controlegastos.envelopes.infrastructure.EnvelopeRepository;
import br.com.controlegastos.identity.application.AuthenticationService;
import br.com.controlegastos.shared.money.Money;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.modulith.NamedInterface;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Verba de viagem: plano opcional, moeda única e nenhum vínculo com a renda mensal (ADR-0056). */
@Service
@NamedInterface
public class TravelService {

    private final EnvelopeService envelopes;
    private final EnvelopeRepository repository;
    private final TravelLedgerQuery ledger;
    private final PendingApprovalCounter pendingApprovals;
    private final AuthenticationService authentication;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    TravelService(EnvelopeService envelopes, EnvelopeRepository repository, TravelLedgerQuery ledger,
                  PendingApprovalCounter pendingApprovals, AuthenticationService authentication,
                  ApplicationEventPublisher events, Clock clock) {
        this.envelopes = envelopes;
        this.repository = repository;
        this.ledger = ledger;
        this.pendingApprovals = pendingApprovals;
        this.authentication = authentication;
        this.events = events;
        this.clock = clock;
    }

    /** Valor com a moeda informada por quem chama, para conferir com a da viagem. */
    public record PlannedAmount(Money amount, EnvelopeCurrency currency) {
    }

    /** Em cada campo, nulo mantém o valor atual e {@code Optional} vazio remove. */
    public record Changes(String name, EnvelopeCurrency currency, Optional<PlannedAmount> plannedAmount,
                          Optional<LocalDate> startDate, Optional<LocalDate> endDate, Boolean wealthAllocation,
                          EnvelopeContext context) {
    }

    @Transactional
    public Envelope create(String name, EnvelopeCurrency currency, PlannedAmount planned, LocalDate startDate,
                           LocalDate endDate, EnvelopeContext context) {
        Envelope travel = Envelope.createTravel(authentication.currentUserId(), name, currency,
                amountIn(currency, planned), startDate, endDate, clock.instant());
        envelopes.applyContext(travel, context);
        return repository.save(travel);
    }

    @Transactional
    public Envelope update(UUID envelopeId, long expectedVersion, Changes changes) {
        envelopes.lockTravel(envelopeId);
        Envelope travel = envelopes.requireEditable(envelopeId, expectedVersion);
        if (!travel.isTravel()) {
            throw new IllegalArgumentException("Somente viagem pode ter moeda, planejado e datas");
        }
        EnvelopeCurrency currency = changes.currency() == null ? travel.currency() : changes.currency();
        if (currency != travel.currency()) {
            if (isCurrencyLocked(travel)) throw new CurrencyLockedException();
            if (travel.plannedAmount() != null && changes.plannedAmount() == null) {
                throw new IllegalArgumentException("Ao trocar a moeda, informe o novo planejado ou remova-o");
            }
        }
        Money previousPlanned = travel.plannedAmount();
        travel.changeTravel(currency,
                changes.plannedAmount() == null ? previousPlanned
                        : amountIn(currency, changes.plannedAmount().orElse(null)),
                changes.startDate() == null ? travel.startDate() : changes.startDate().orElse(null),
                changes.endDate() == null ? travel.endDate() : changes.endDate().orElse(null));
        if (changes.name() != null) travel.rename(changes.name());
        if (changes.wealthAllocation() != null) travel.markWealthAllocation(changes.wealthAllocation());
        if (changes.context() != null) envelopes.applyContext(travel, changes.context());
        Envelope saved = repository.save(travel);
        if (!Objects.equals(previousPlanned, saved.plannedAmount())) {
            events.publishEvent(new TravelPlanChangedEvent(saved, previousPlanned));
        }
        return saved;
    }

    /** Nulo em verba de outro propósito. */
    @Transactional(readOnly = true)
    public TravelView view(Envelope envelope, UUID viewerId) {
        if (!envelope.isTravel()) return null;
        if (!envelopes.canSeeBalance(envelope, viewerId)) return TravelView.hidden(envelope);
        return TravelView.of(envelope, ledger.spentOn(envelope.id()), isCurrencyLocked(envelope));
    }

    // Pendências primeiro: a aprovação concorrente troca a pendência por um lançamento, que a segunda consulta vê.
    private boolean isCurrencyLocked(Envelope travel) {
        return pendingApprovals.pendingCount(travel.id()) > 0 || ledger.hadEntries(travel.id());
    }

    private static Money amountIn(EnvelopeCurrency currency, PlannedAmount planned) {
        if (planned == null) return null;
        if (planned.currency() != currency) throw new CurrencyMismatchException();
        return planned.amount();
    }
}
