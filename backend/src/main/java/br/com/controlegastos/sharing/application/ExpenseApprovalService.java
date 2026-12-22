package br.com.controlegastos.sharing.application;

import br.com.controlegastos.envelopes.ParticipantRemovedEvent;
import br.com.controlegastos.envelopes.application.EnvelopeNotFoundException;
import br.com.controlegastos.envelopes.application.EnvelopeService;
import br.com.controlegastos.envelopes.application.PendingApprovalCounter;
import br.com.controlegastos.envelopes.domain.Envelope;
import br.com.controlegastos.envelopes.domain.EnvelopeParticipant;
import br.com.controlegastos.identity.application.AuthenticationService;
import br.com.controlegastos.ledger.application.ExpenseGate;
import br.com.controlegastos.ledger.application.LedgerSharingPort;
import br.com.controlegastos.shared.money.Money;
import br.com.controlegastos.sharing.domain.PendingExpense;
import br.com.controlegastos.sharing.domain.PendingStatus;
import br.com.controlegastos.sharing.events.PendingExpenseCreated;
import br.com.controlegastos.sharing.events.PendingExpenseDecided;
import br.com.controlegastos.sharing.infrastructure.PendingExpenseRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Gasto de participante acima do limite ou da mesada fica pendente até o proprietário decidir (ADR-0041). */
@Service
public class ExpenseApprovalService implements ExpenseGate, PendingApprovalCounter {

    private static final Logger log = LoggerFactory.getLogger(ExpenseApprovalService.class);

    private final EnvelopeService envelopes;
    private final AuthenticationService authentication;
    private final LedgerSharingPort ledger;
    private final PendingExpenseRepository pendings;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public ExpenseApprovalService(EnvelopeService envelopes, AuthenticationService authentication,
                                  LedgerSharingPort ledger, PendingExpenseRepository pendings,
                                  ApplicationEventPublisher events, Clock clock) {
        this.envelopes = envelopes;
        this.authentication = authentication;
        this.ledger = ledger;
        this.pendings = pendings;
        this.events = events;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public int pendingCount(UUID envelopeId) {
        return pendings.countByEnvelopeIdAndStatus(envelopeId, PendingStatus.PENDING);
    }

    @Override
    @Transactional
    public Optional<UUID> holdIfApprovalRequired(Envelope envelope, UUID authorId, Money amount, LocalDate occurredAt,
                                                 String description) {
        EnvelopeParticipant participant = envelopes.findParticipant(envelope.id(), authorId).orElse(null);
        if (participant == null) return Optional.empty();
        Money spent = Money.zero();
        if (participant.monthlyAllowance() != null) {
            YearMonth month = YearMonth.from(occurredAt);
            List<UUID> approved = pendings.findByEnvelopeIdAndRequesterIdAndStatus(envelope.id(), authorId, PendingStatus.APPROVED)
                    .stream().map(PendingExpense::ledgerEntryId).toList();
            spent = ledger.expensesByAuthorExcluding(envelope.id(), authorId, month.atDay(1), month.atEndOfMonth(), approved);
        }
        if (!ExpenseApprovalPolicy.requiresApproval(amount, participant.approvalLimit(), envelope.approvalThreshold(),
                participant.monthlyAllowance(), spent)) {
            return Optional.empty();
        }
        PendingExpense pending = pendings.save(new PendingExpense(
                envelope.id(), authorId, amount, normalize(description), occurredAt, clock.instant()));
        events.publishEvent(new PendingExpenseCreated(pending.id(), envelope.id(), envelope.name(),
                envelope.purpose().name(), YearMonth.from(occurredAt), envelope.ownerId(), authorId));
        log.info("pending_expense_created pendingId={} envelopeId={} requesterId={}", pending.id(), envelope.id(), authorId);
        return Optional.of(pending.id());
    }

    /** Dono vê todas as pendências; solicitante só as próprias (inclusive dependente). */
    @Transactional(readOnly = true)
    public List<PendingExpense> list(UUID envelopeId) {
        Envelope envelope = envelopes.getVisible(envelopeId);
        UUID userId = authentication.currentUserId();
        if (envelope.ownerId().equals(userId)) {
            return pendings.findByEnvelopeIdOrderByCreatedAtDesc(envelopeId).stream()
                    .filter(pending -> envelopes.isParticipant(envelopeId, pending.requesterId()))
                    .toList();
        }
        return pendings.findByEnvelopeIdAndRequesterIdOrderByCreatedAtDesc(envelopeId, userId);
    }

    @Transactional
    public PendingExpense approve(UUID envelopeId, UUID pendingId) {
        Envelope envelope = envelopes.requireOwned(envelopeId);
        PendingExpense pending = requirePending(envelopeId, pendingId);
        UUID entryId = ledger.registerApprovedExpense(envelopeId, pending.requesterId(), pending.amount(),
                pending.occurredAt(), pending.description());
        pending.approve(envelope.ownerId(), entryId, clock.instant());
        return decided(envelope, pending, true);
    }

    @Transactional
    public PendingExpense reject(UUID envelopeId, UUID pendingId) {
        Envelope envelope = envelopes.requireOwned(envelopeId);
        PendingExpense pending = requirePending(envelopeId, pendingId);
        pending.reject(envelope.ownerId(), clock.instant());
        return decided(envelope, pending, false);
    }

    /** Remover o participante rejeita o que ele deixou pendente: o reconvite não herda pendências antigas. */
    @EventListener
    void onParticipantRemoved(ParticipantRemovedEvent event) {
        for (PendingExpense pending : pendings.findByEnvelopeIdAndRequesterIdAndStatusOrderByCreatedAtAsc(
                event.envelopeId(), event.userId(), PendingStatus.PENDING)) {
            pending.reject(event.removedBy(), clock.instant());
            pendings.save(pending);
        }
    }

    private PendingExpense requirePending(UUID envelopeId, UUID pendingId) {
        PendingExpense pending = pendings.findForDecision(pendingId, envelopeId)
                .orElseThrow(() -> new EnvelopeNotFoundException(envelopeId));
        if (!pending.isPending()) throw new ApprovalAlreadyDecidedException();
        if (!envelopes.isParticipant(envelopeId, pending.requesterId())) {
            throw new EnvelopeNotFoundException(envelopeId);
        }
        return pending;
    }

    private PendingExpense decided(Envelope envelope, PendingExpense pending, boolean approved) {
        PendingExpense saved = pendings.save(pending);
        events.publishEvent(new PendingExpenseDecided(saved.id(), envelope.id(), envelope.ownerId(),
                saved.requesterId(), approved));
        log.info("pending_expense_decided pendingId={} envelopeId={} approved={}", saved.id(), envelope.id(), approved);
        return saved;
    }

    private static String normalize(String description) {
        return description == null || description.isBlank() ? null : description.trim();
    }
}
