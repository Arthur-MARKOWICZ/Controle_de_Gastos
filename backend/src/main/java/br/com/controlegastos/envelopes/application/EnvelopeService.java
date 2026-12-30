package br.com.controlegastos.envelopes.application;

import br.com.controlegastos.business.application.BusinessProfileService;
import br.com.controlegastos.envelopes.domain.AllocationExceedsIncomeException;
import br.com.controlegastos.envelopes.domain.AnnualExpenseFundingMode;
import br.com.controlegastos.envelopes.domain.BaseAllocation;
import br.com.controlegastos.envelopes.domain.Envelope;
import br.com.controlegastos.envelopes.domain.EnvelopeContext;
import br.com.controlegastos.envelopes.domain.EnvelopeCurrency;
import br.com.controlegastos.envelopes.domain.EnvelopeParticipant;
import br.com.controlegastos.envelopes.domain.EnvelopePurpose;
import br.com.controlegastos.envelopes.domain.ParticipantProfile;
import br.com.controlegastos.envelopes.domain.SplitMode;
import br.com.controlegastos.envelopes.domain.MonthlyAllocationPlan;
import br.com.controlegastos.envelopes.domain.MonthlyCommittedAllocation;
import br.com.controlegastos.envelopes.domain.SystemEnvelopeException;
import br.com.controlegastos.envelopes.domain.SystemKind;
import br.com.controlegastos.envelopes.infrastructure.EnvelopeParticipantRepository;
import br.com.controlegastos.envelopes.infrastructure.EnvelopeRepository;
import br.com.controlegastos.identity.application.AuthenticationService;
import br.com.controlegastos.income.application.IncomeQuery;
import br.com.controlegastos.shared.money.Money;
import java.time.Clock;
import java.time.Instant;
import java.time.MonthDay;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.modulith.NamedInterface;
import br.com.controlegastos.envelopes.EnvelopeArchivedEvent;
import br.com.controlegastos.envelopes.ParticipantRemovedEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@NamedInterface
public class EnvelopeService {

    public static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Sao_Paulo");

    private final EnvelopeRepository envelopes;
    private final EnvelopeParticipantRepository participants;
    private final AuthenticationService authentication;
    private final IncomeQuery incomes;
    private final Clock clock;
    private final ApplicationEventPublisher events;
    private final BusinessProfileService business;

    public EnvelopeService(EnvelopeRepository envelopes,
                           EnvelopeParticipantRepository participants,
                           AuthenticationService authentication,
                           IncomeQuery incomes,
                           Clock clock,
                           ApplicationEventPublisher events,
                           BusinessProfileService business) {
        this.business = business;
        this.envelopes = envelopes;
        this.events = events;
        this.participants = participants;
        this.authentication = authentication;
        this.incomes = incomes;
        this.clock = clock;
    }

    @Transactional
    public Envelope create(String name, EnvelopePurpose purpose, Money baseAmount, Money targetAmount,
                           boolean wealthAllocation) {
        return create(name, purpose, baseAmount, targetAmount, wealthAllocation, null);
    }

    @Transactional
    public Envelope create(String name, EnvelopePurpose purpose, Money baseAmount, Money targetAmount,
                           boolean wealthAllocation, YearMonth targetMonth) {
        return create(name, purpose, baseAmount, targetAmount, wealthAllocation, targetMonth,
                EnvelopeContext.PERSONAL);
    }

    @Transactional
    public Envelope create(String name, EnvelopePurpose purpose, Money baseAmount, Money targetAmount,
                           boolean wealthAllocation, YearMonth targetMonth, EnvelopeContext context) {
        Objects.requireNonNull(name);
        Objects.requireNonNull(purpose);
        Objects.requireNonNull(baseAmount);
        Instant now = clock.instant();
        UUID ownerId = authentication.currentUserId();
        YearMonth month = YearMonth.now(clock.withZone(BUSINESS_ZONE));
        Envelope envelope = Envelope.create(ownerId, name, purpose, baseAmount, targetAmount, now);
        applyContext(envelope, context);
        ensureFitsIncome(envelope, month);
        envelope.markWealthAllocation(wealthAllocation);
        if (targetMonth != null) envelope.changeTargetMonth(targetMonth, month);
        return envelopes.save(envelope);
    }

    @Transactional
    public Envelope createAnnualExpense(String name, Money annualAmount, MonthDay dueDate,
                                        AnnualExpenseFundingMode fundingMode, boolean wealthAllocation) {
        return createAnnualExpense(name, annualAmount, dueDate, fundingMode, wealthAllocation,
                EnvelopeContext.PERSONAL);
    }

    @Transactional
    public Envelope createAnnualExpense(String name, Money annualAmount, MonthDay dueDate,
                                        AnnualExpenseFundingMode fundingMode, boolean wealthAllocation,
                                        EnvelopeContext context) {
        UUID ownerId = authentication.currentUserId();
        Instant now = clock.instant();
        YearMonth month = YearMonth.now(clock.withZone(BUSINESS_ZONE));
        Envelope candidate = Envelope.createAnnualExpense(ownerId, name, annualAmount, dueDate, fundingMode, now);
        candidate.markWealthAllocation(wealthAllocation);
        applyContext(candidate, context);
        ensureFitsIncome(candidate, month);
        return envelopes.save(candidate);
    }

    /** Sem @Transactional: o save abre a própria transação, então a violação do índice único é capturável aqui.
     * Devolve a verba "Sem categoria" do usuário, criando-a na primeira vez (idempotente sob corrida). */
    public Envelope getOrCreateUncategorized() {
        UUID ownerId = authentication.currentUserId();
        return envelopes.findByOwnerIdAndSystemKind(ownerId, SystemKind.UNCATEGORIZED)
                .orElseGet(() -> createUncategorized(ownerId));
    }

    private Envelope createUncategorized(UUID ownerId) {
        try {
            return envelopes.saveAndFlush(Envelope.createUncategorized(ownerId, clock.instant()));
        } catch (DataIntegrityViolationException raced) {
            return envelopes.findByOwnerIdAndSystemKind(ownerId, SystemKind.UNCATEGORIZED).orElseThrow(() -> raced);
        }
    }

    @Transactional(readOnly = true)
    public List<Envelope> listVisible() {
        UUID userId = authentication.currentUserId();
        return envelopes.findVisibleByUserId(userId);
    }

    /** Sem sessão: verbas de gasto anual de todas as contas, para o job de vencimento. */
    @Transactional(readOnly = true)
    public List<Envelope> listAllActiveAnnualExpenses() {
        return envelopes.findByPurposeAndArchivedAtIsNull(EnvelopePurpose.ANNUAL_EXPENSE);
    }

    /** Sem sessão: verbas das recorrências que vencem, para o job de vencimento. */
    @Transactional(readOnly = true)
    public List<Envelope> listByIds(java.util.Collection<UUID> ids) {
        return envelopes.findAllById(ids);
    }

    @Transactional(readOnly = true)
    public List<Envelope> listVisibleIncludingArchived() {
        return envelopes.findVisibleIncludingArchivedByUserId(authentication.currentUserId());
    }

    @Transactional(readOnly = true)
    public Envelope getVisible(UUID envelopeId) {
        UUID userId = authentication.currentUserId();
        Envelope envelope = envelopes.findById(envelopeId)
                .orElseThrow(() -> new EnvelopeNotFoundException(envelopeId));
        boolean visible = envelopes.isVisibleToUser(envelopeId, userId);
        if (!visible) {
            // fallback to owner check for cases where participant table not yet used but envelope owner is user
            if (!envelope.ownerId().equals(userId)) {
                throw new EnvelopeNotFoundException(envelopeId);
            }
        }
        if (envelope.isArchived()) {
            throw new EnvelopeNotFoundException(envelopeId);
        }
        return envelope;
    }

    @Transactional
    public Envelope update(UUID envelopeId, long expectedVersion, String newName, EnvelopePurpose newPurpose,
                           Money newBaseAmount, Money newTargetAmount, Boolean wealthAllocation) {
        return update(envelopeId, expectedVersion, newName, newPurpose, newBaseAmount, newTargetAmount,
                wealthAllocation, null);
    }

    /** {@code newTargetMonth}: nulo mantém o prazo, vazio remove. */
    @Transactional
    public Envelope update(UUID envelopeId, long expectedVersion, String newName, EnvelopePurpose newPurpose,
                           Money newBaseAmount, Money newTargetAmount, Boolean wealthAllocation,
                           Optional<YearMonth> newTargetMonth) {
        return update(envelopeId, expectedVersion, newName, newPurpose, newBaseAmount, newTargetAmount,
                wealthAllocation, newTargetMonth, null);
    }

    /** {@code newContext} nulo mantém o contexto. */
    @Transactional
    public Envelope update(UUID envelopeId, long expectedVersion, String newName, EnvelopePurpose newPurpose,
                           Money newBaseAmount, Money newTargetAmount, Boolean wealthAllocation,
                           Optional<YearMonth> newTargetMonth, EnvelopeContext newContext) {
        UUID userId = authentication.currentUserId();
        Envelope envelope = envelopes.findById(envelopeId)
                .orElseThrow(() -> new EnvelopeNotFoundException(envelopeId));
        if (!envelope.ownerId().equals(userId)) {
            // No prazo, terceiro recebe 404 para não revelar que a meta existe (ADR-0042).
            if ((newTargetMonth != null || newContext != null) && !envelopes.isVisibleToUser(envelopeId, userId)) {
                throw new EnvelopeNotFoundException(envelopeId);
            }
            throw ownerOnly(envelope, userId, "Somente o proprietário pode editar a verba");
        }
        if (envelope.isArchived()) {
            throw new EnvelopeNotFoundException(envelopeId);
        }
        requireVersion(envelope, expectedVersion);
        if (newName != null) envelope.rename(newName);
        if (newPurpose != null || newBaseAmount != null || newTargetAmount != null) {
            EnvelopePurpose effectivePurpose = newPurpose == null ? envelope.purpose() : newPurpose;
            envelope.changeFinancialConfiguration(
                    effectivePurpose,
                    newBaseAmount == null ? envelope.baseAmount() : newBaseAmount,
                    effectivePurpose == EnvelopePurpose.SAVINGS_TARGET
                            ? (newTargetAmount == null ? envelope.targetAmount() : newTargetAmount)
                            : null);
        }
        if (wealthAllocation != null) envelope.markWealthAllocation(wealthAllocation);
        YearMonth month = YearMonth.now(clock.withZone(BUSINESS_ZONE));
        if (newTargetMonth != null) envelope.changeTargetMonth(newTargetMonth.orElse(null), month);
        if (newContext != null) applyContext(envelope, newContext);
        ensureFitsIncome(envelope, month);
        return envelopes.save(envelope);
    }

    @Transactional
    public Envelope updateAnnualExpense(UUID envelopeId, long expectedVersion, String newName, Money annualAmount,
                                        MonthDay dueDate, AnnualExpenseFundingMode fundingMode,
                                        Boolean wealthAllocation) {
        return updateAnnualExpense(envelopeId, expectedVersion, newName, annualAmount, dueDate, fundingMode,
                wealthAllocation, null);
    }

    @Transactional
    public Envelope updateAnnualExpense(UUID envelopeId, long expectedVersion, String newName, Money annualAmount,
                                        MonthDay dueDate, AnnualExpenseFundingMode fundingMode,
                                        Boolean wealthAllocation, EnvelopeContext newContext) {
        Envelope envelope = envelopes.findById(envelopeId).orElseThrow(() -> new EnvelopeNotFoundException(envelopeId));
        UUID userId = authentication.currentUserId();
        if (!envelope.isOwnedBy(userId)) {
            throw ownerOnly(envelope, userId, "Somente o proprietário pode editar a verba");
        }
        if (envelope.isArchived() || !envelope.isAnnualExpense()) {
            throw new EnvelopeNotFoundException(envelopeId);
        }
        requireVersion(envelope, expectedVersion);
        if (newName != null) envelope.rename(newName);
        if (annualAmount != null || dueDate != null || fundingMode != null) {
            envelope.changeAnnualExpense(annualAmount == null ? envelope.annualAmount() : annualAmount,
                    dueDate == null ? envelope.annualDueDate() : dueDate,
                    fundingMode == null ? envelope.annualFundingMode() : fundingMode);
        }
        if (wealthAllocation != null) envelope.markWealthAllocation(wealthAllocation);
        YearMonth month = YearMonth.now(clock.withZone(BUSINESS_ZONE));
        if (newContext != null) applyContext(envelope, newContext);
        ensureFitsIncome(envelope, month);
        return envelopes.save(envelope);
    }

    /** Viagem ativa do usuário corrente, na versão esperada. */
    Envelope requireEditable(UUID envelopeId, long expectedVersion) {
        UUID userId = authentication.currentUserId();
        Envelope envelope = envelopes.findById(envelopeId)
                .orElseThrow(() -> new EnvelopeNotFoundException(envelopeId));
        if (!envelope.isOwnedBy(userId)) {
            // 404 para terceiro em qualquer propósito: o pedido traz campos de viagem.
            if (!envelopes.isVisibleToUser(envelopeId, userId)) throw new EnvelopeNotFoundException(envelopeId);
            throw new EnvelopeForbiddenException("Somente o proprietário pode editar a verba");
        }
        if (envelope.isArchived()) throw new EnvelopeNotFoundException(envelopeId);
        requireVersion(envelope, expectedVersion);
        return envelope;
    }

    /**
     * Trava as viagens informadas até o fim da transação, para a troca de moeda e o gasto não se cruzarem (ADR-0056).
     * Chamar antes de carregar a verba. Verba de outro propósito não é travada.
     */
    @Transactional
    public void lockTravel(UUID... envelopeIds) {
        envelopes.lockTravel(List.of(envelopeIds));
    }

    @Transactional(readOnly = true)
    public EnvelopeCurrency currencyOf(UUID envelopeId) {
        return envelopes.findById(envelopeId).map(Envelope::currency)
                .orElseThrow(() -> new EnvelopeNotFoundException(envelopeId));
    }

    @Transactional
    public void archive(UUID envelopeId) {
        UUID userId = authentication.currentUserId();
        Envelope envelope = envelopes.findById(envelopeId)
                .orElseThrow(() -> new EnvelopeNotFoundException(envelopeId));
        if (!envelope.ownerId().equals(userId)) {
            throw ownerOnly(envelope, userId, "Somente o proprietário pode arquivar a verba");
        }
        if (envelope.isArchived()) return;
        envelope.archive(clock.instant());
        envelopes.save(envelope);
        events.publishEvent(new EnvelopeArchivedEvent(envelope.id()));
    }

    /** Persiste o reinício da meta; o pendente e o saldo são calculados pelo ledger e a regra fica no domínio. */
    @Transactional
    public void resetGoal(Envelope envelope, YearMonth month, Money pending, Money available) {
        envelope.resetGoal(month, pending, available);
        envelopes.save(envelope);
    }

    /** Garante que o usuário corrente é o proprietário da verba ativa. */
    @Transactional(readOnly = true)
    public Envelope requireOwned(UUID envelopeId) {
        UUID userId = authentication.currentUserId();
        Envelope envelope = envelopes.findById(envelopeId)
                .orElseThrow(() -> new EnvelopeNotFoundException(envelopeId));
        if (envelope.isArchived()) {
            throw new EnvelopeNotFoundException(envelopeId);
        }
        if (!envelope.ownerId().equals(userId)) {
            throw ownerOnly(envelope, userId, "Somente o proprietário pode gerenciar o compartilhamento");
        }
        return envelope;
    }

    @Transactional(readOnly = true)
    public boolean isParticipant(UUID envelopeId, UUID userId) {
        return participants.existsByEnvelopeIdAndUserId(envelopeId, userId);
    }

    /** Participante sempre vê a verba como compartilhada; o proprietário, só se já convidou alguém. */
    @Transactional(readOnly = true)
    public boolean isShared(Envelope envelope, UUID userId) {
        return !envelope.ownerId().equals(userId) || participants.existsByEnvelopeId(envelope.id());
    }

    @Transactional(readOnly = true)
    public List<EnvelopeParticipant> listParticipants(UUID envelopeId) {
        return participants.findByEnvelopeIdOrderByAddedAtAsc(envelopeId);
    }

    @Transactional
    public EnvelopeParticipant addParticipant(UUID envelopeId, UUID userId, UUID addedBy, Instant now) {
        if (envelopes.findById(envelopeId).map(Envelope::isSystem).orElse(false)) {
            throw new SystemEnvelopeException("A verba \"Sem categoria\" não pode ser compartilhada");
        }
        EnvelopeParticipant row = new EnvelopeParticipant(envelopeId, userId, now, addedBy);
        return participants.save(row);
    }

    @Transactional
    public void removeParticipant(UUID envelopeId, UUID userId) {
        if (!participants.existsByEnvelopeIdAndUserId(envelopeId, userId)) {
            throw new EnvelopeNotFoundException(envelopeId);
        }
        participants.deleteByEnvelopeIdAndUserId(envelopeId, userId);
        // Síncrono, na mesma transação: quem escuta encerra o que dependia da participação (pendentes).
        events.publishEvent(new ParticipantRemovedEvent(envelopeId, userId, authentication.currentUserId()));
    }

    @Transactional(readOnly = true)
    public java.util.Optional<EnvelopeParticipant> findParticipant(UUID envelopeId, UUID userId) {
        return participants.findById(new EnvelopeParticipant.EnvelopeParticipantId(envelopeId, userId));
    }

    /** O usuário é participante com perfil DEPENDENT (o proprietário nunca é). */
    @Transactional(readOnly = true)
    public boolean isDependent(UUID envelopeId, UUID userId) {
        return findParticipant(envelopeId, userId).map(EnvelopeParticipant::isDependent).orElse(false);
    }

    /** Só proprietário e participante MEMBER veem saldo e metas da verba; o dependente não (ADR-0041). */
    @Transactional(readOnly = true)
    public boolean canSeeBalance(Envelope envelope, UUID userId) {
        return envelope.ownerId().equals(userId) || !isDependent(envelope.id(), userId);
    }

    /** Perfil de quem participa da verba; nulo para o proprietário e para quem não participa. */
    @Transactional(readOnly = true)
    public ParticipantProfile participantProfileOf(Envelope envelope, UUID userId) {
        if (envelope.ownerId().equals(userId)) return null;
        return findParticipant(envelope.id(), userId).map(EnvelopeParticipant::profile).orElse(null);
    }

    /** Proprietário ou participante MEMBER; dependente e terceiro não. Lança 404/403 como o resto da API. */
    @Transactional(readOnly = true)
    public Envelope requireMemberAccess(UUID envelopeId) {
        Envelope envelope = getVisible(envelopeId);
        if (isDependent(envelopeId, authentication.currentUserId())) {
            throw new EnvelopeForbiddenException("O perfil de dependente não acessa este recurso");
        }
        return envelope;
    }

    @Transactional
    public Envelope changeSharingRules(UUID envelopeId, SplitMode mode, Money threshold) {
        Envelope envelope = requireOwned(envelopeId);
        envelope.changeSharingRules(mode, threshold);
        return envelopes.save(envelope);
    }

    @Transactional
    public EnvelopeParticipant changeParticipantProfile(UUID envelopeId, UUID userId, ParticipantProfile profile,
                                                        Money approvalLimit, Money monthlyAllowance) {
        requireOwned(envelopeId);
        EnvelopeParticipant participant = findParticipant(envelopeId, userId)
                .orElseThrow(() -> new EnvelopeNotFoundException(envelopeId));
        participant.changeProfile(profile, approvalLimit, monthlyAllowance);
        return participants.save(participant);
    }

    /** Consentimento só do próprio titular (proprietário ou participante MEMBER). Datas guardam só quando foi dado. */
    /** Leitura do consentimento do próprio titular (proprietário ou participante). */
    @Transactional(readOnly = true)
    public IncomeConsent ownIncomeConsent(UUID envelopeId) {
        Envelope envelope = getVisible(envelopeId);
        UUID userId = authentication.currentUserId();
        if (envelope.ownerId().equals(userId)) {
            return new IncomeConsent(envelope.ownerIncomeUseConsentAt() != null,
                    envelope.ownerIncomeDisplayConsentAt() != null);
        }
        EnvelopeParticipant participant = findParticipant(envelopeId, userId)
                .orElseThrow(() -> new EnvelopeNotFoundException(envelopeId));
        return new IncomeConsent(participant.incomeUseConsentAt() != null,
                participant.incomeDisplayConsentAt() != null);
    }

    @Transactional
    public IncomeConsent changeOwnIncomeConsent(UUID envelopeId, boolean useInSplit, boolean showAmount) {
        Envelope envelope = getVisible(envelopeId);
        UUID userId = authentication.currentUserId();
        Instant now = clock.instant();
        if (envelope.ownerId().equals(userId)) {
            envelope.changeOwnerIncomeConsent(useInSplit, showAmount, now);
            envelopes.save(envelope);
            return new IncomeConsent(envelope.ownerIncomeUseConsentAt() != null,
                    envelope.ownerIncomeDisplayConsentAt() != null);
        }
        EnvelopeParticipant participant = findParticipant(envelopeId, userId)
                .orElseThrow(() -> new EnvelopeNotFoundException(envelopeId));
        participant.changeIncomeConsent(useInSplit, showAmount, now);
        participants.save(participant);
        return new IncomeConsent(participant.incomeUseConsentAt() != null,
                participant.incomeDisplayConsentAt() != null);
    }

    public record IncomeConsent(boolean useInSplit, boolean showAmount) {
    }

    /** A verba não conta no orçamento pessoal de ninguém: é do negócio e o dono o mantém separado. */
    @Transactional(readOnly = true)
    public boolean isOutsidePersonalBudget(Envelope envelope) {
        return envelope.context() == EnvelopeContext.BUSINESS && business.separatesBusiness(envelope.ownerId());
    }

    /** Terceiro não pode descobrir que a viagem existe; nos outros propósitos continua "proibido". */
    private RuntimeException ownerOnly(Envelope envelope, UUID userId, String message) {
        return envelope.isTravel() && !envelopes.isVisibleToUser(envelope.id(), userId)
                ? new EnvelopeNotFoundException(envelope.id())
                : new EnvelopeForbiddenException(message);
    }

    void applyContext(Envelope envelope, EnvelopeContext context) {
        if (context == envelope.context()) return;
        if (context == EnvelopeContext.BUSINESS) business.requireBusinessEnvelopeAllowed();
        envelope.changeContext(context);
    }

    private void ensureFitsIncome(Envelope candidate, YearMonth month) {
        if (candidate.isTravel() || isOutsidePersonalBudget(candidate)) {
            return;
        }
        UUID ownerId = candidate.ownerId();
        var incomeOpt = incomes.findEffective(ownerId, month);
        if (incomeOpt.isEmpty()) {
            return;
        }
        Money income = incomeOpt.get().amount();
        List<BaseAllocation> allocations = new ArrayList<>();
        for (Envelope existing : envelopes.findActiveByOwnerId(ownerId)) {
            if (existing.id().equals(candidate.id()) || isOutsidePersonalBudget(existing)) {
                continue;
            }
            allocations.add(new BaseAllocation(existing.id().toString(), MonthlyCommittedAllocation.amountFor(existing, month)));
        }
        allocations.add(new BaseAllocation("candidate", MonthlyCommittedAllocation.amountFor(candidate, month)));
        MonthlyAllocationPlan.create(income, allocations);
    }

    private static void requireVersion(Envelope envelope, long expectedVersion) {
        if (envelope.version() != expectedVersion) {
            throw new OptimisticLockingFailureException("A verba foi alterada em outra requisição");
        }
    }
}
