package br.com.controlegastos.sharing.application;

import br.com.controlegastos.envelopes.application.EnvelopeForbiddenException;
import br.com.controlegastos.envelopes.application.EnvelopeService;
import br.com.controlegastos.envelopes.domain.Envelope;
import br.com.controlegastos.envelopes.domain.EnvelopeCurrency;
import br.com.controlegastos.envelopes.domain.EnvelopeParticipant;
import br.com.controlegastos.envelopes.domain.ParticipantProfile;
import br.com.controlegastos.envelopes.domain.SplitMode;
import br.com.controlegastos.identity.application.AuthenticationService;
import br.com.controlegastos.income.application.IncomeQuery;
import br.com.controlegastos.income.application.IncomeSnapshot;
import br.com.controlegastos.ledger.application.LedgerSharingPort;
import br.com.controlegastos.shared.money.Money;
import br.com.controlegastos.sharing.domain.SettlementPayment;
import br.com.controlegastos.sharing.infrastructure.SettlementPaymentRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Divisão do aporte por renda ou igualitária e acerto de contas entre os membros (ADR-0041). */
@Service
public class SplitService {

    private static final Logger log = LoggerFactory.getLogger(SplitService.class);
    private static final Money ONE = Money.brl("1.00");
    private static final LocalDate TRIP_START = LocalDate.of(1, 1, 1);
    private static final LocalDate TRIP_END = LocalDate.of(9999, 12, 31);

    private final EnvelopeService envelopes;
    private final AuthenticationService authentication;
    private final IncomeQuery incomes;
    private final LedgerSharingPort ledger;
    private final SettlementPaymentRepository payments;
    private final Clock clock;

    public SplitService(EnvelopeService envelopes, AuthenticationService authentication, IncomeQuery incomes,
                        LedgerSharingPort ledger, SettlementPaymentRepository payments, Clock clock) {
        this.envelopes = envelopes;
        this.authentication = authentication;
        this.incomes = incomes;
        this.ledger = ledger;
        this.payments = payments;
        this.clock = clock;
    }

    /** Membro da divisão (proprietário ou participante MEMBER) com os consentimentos de renda vigentes. */
    private record Member(UUID userId, boolean useConsent, boolean displayConsent) {
    }

    /** Pesos (renda ou 1.00) e rendas conhecidas dos membros, na ordem: proprietário, depois por convite. */
    private record Weights(Map<UUID, Money> weights, Map<UUID, Money> incomes) {
    }

    @Transactional(readOnly = true)
    public SplitView split(UUID envelopeId, YearMonth month) {
        Envelope envelope = envelopes.requireMemberAccess(envelopeId);
        List<Member> members = members(envelope);
        Weights weights = weights(envelope, members, month);
        Map<UUID, Money> shares = SplitCalculator.allocate(envelope.baseAmount(), weights.weights());
        UUID viewer = authentication.currentUserId();
        boolean proportional = envelope.splitMode() == SplitMode.INCOME_PROPORTIONAL;
        BigDecimal totalIncome = weights.weights().values().stream().map(Money::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        String percentage = proportional
                ? envelope.baseAmount().amount().multiply(BigDecimal.valueOf(100))
                        .divide(totalIncome, 2, RoundingMode.HALF_UP).toPlainString()
                : null;
        List<ShareView> views = new ArrayList<>();
        for (Member member : members) {
            // A renda só sai para o próprio titular ou com consentimento de exibição vigente.
            Money income = proportional && (member.userId().equals(viewer) || member.displayConsent())
                    ? weights.incomes().get(member.userId()) : null;
            views.add(new ShareView(member.userId(), shares.get(member.userId()), income));
        }
        return new SplitView(percentage, views);
    }

    @Transactional(readOnly = true)
    public SettlementView settlement(UUID envelopeId, LocalDate from, LocalDate to) {
        Envelope envelope = envelopes.requireMemberAccess(envelopeId);
        boolean wholeTrip = coversWholeTrip(envelope, from, to);
        if (!wholeTrip && (from == null || to == null || from.isAfter(to))) {
            throw new IllegalArgumentException("Intervalo de datas inválido");
        }
        List<BalanceView> balances = wholeTrip
                ? balances(envelope, TRIP_START, TRIP_END) : balances(envelope, from, to);
        return new SettlementView(envelope.currency(), balances, transfersOf(balances));
    }

    /** Viagem sem período: todos os gastos e recebimentos. Uma data só é recusada (ADR-0056). */
    private static boolean coversWholeTrip(Envelope envelope, LocalDate from, LocalDate to) {
        if (!envelope.isTravel()) return false;
        if ((from == null) != (to == null)) throw new IllegalArgumentException("Informe as duas datas ou nenhuma");
        return from == null;
    }

    /** Saldos do período; abate todo recebimento registrado até o fim de {@code to}, não só os do período. */
    private List<BalanceView> balances(Envelope envelope, LocalDate from, LocalDate to) {
        Instant end = to.plusDays(1).atStartOfDay(EnvelopeService.BUSINESS_ZONE).toInstant();
        return balances(envelope, from, to, YearMonth.from(to),
                payments.findByEnvelopeIdAndRegisteredAtLessThan(envelope.id(), end));
    }

    /**
     * Só o credor registra; o valor não pode passar da dívida do pagador no período, calculada pela mesma regra da
     * consulta. Sem {@code from}/{@code to}, vale o mês corrente (o período que os clientes exibem) ou, em viagem,
     * a viagem inteira. Devolve a moeda do recebimento, que é a da verba.
     */
    @Transactional
    public EnvelopeCurrency registerPayment(UUID envelopeId, UUID payerId, Money amount, LocalDate from, LocalDate to) {
        Envelope envelope = envelopes.requireMemberAccess(envelopeId);
        UUID receiverId = authentication.currentUserId();
        YearMonth current = YearMonth.now(clock.withZone(EnvelopeService.BUSINESS_ZONE));
        boolean wholeTrip = coversWholeTrip(envelope, from, to);
        LocalDate periodFrom = wholeTrip ? TRIP_START : from != null ? from : current.atDay(1);
        LocalDate periodTo = wholeTrip ? TRIP_END : to != null ? to : current.atEndOfMonth();
        if (periodFrom.isAfter(periodTo)) throw new IllegalArgumentException("Intervalo de datas inválido");
        // Valida contra o saldo abatendo todos os recebimentos da verba, sem corte superior por `to`.
        List<BalanceView> balances = balances(envelope, periodFrom, periodTo, YearMonth.from(periodTo),
                payments.findByEnvelopeId(envelopeId));
        Money receiverBalance = balanceOf(balances, receiverId);
        if (receiverBalance == null || receiverBalance.compareTo(Money.zero()) <= 0) {
            throw new EnvelopeForbiddenException("Somente o credor registra recebimentos");
        }
        Money payerBalance = balanceOf(balances, payerId);
        if (payerId.equals(receiverId) || payerBalance == null || payerBalance.compareTo(Money.zero()) >= 0) {
            throw new IllegalArgumentException("O pagador não tem dívida na verba");
        }
        if (amount.compareTo(Money.zero()) <= 0 || amount.compareTo(Money.zero().subtract(payerBalance)) > 0) {
            throw new IllegalArgumentException("O valor deve ser positivo e não pode passar da dívida");
        }
        payments.save(new SettlementPayment(envelopeId, payerId, receiverId, amount, clock.instant()));
        log.info("settlement_payment_registered envelopeId={} payerId={} receiverId={}", envelopeId, payerId, receiverId);
        return envelope.currency();
    }

    private List<BalanceView> balances(Envelope envelope, LocalDate from, LocalDate to, YearMonth month,
                                       List<SettlementPayment> settled) {
        List<Member> members = members(envelope);
        Weights weights = weights(envelope, members, month);
        Map<UUID, Money> spent = ledger.expensesByAuthor(envelope.id(), from, to);
        Map<UUID, Money> paid = new LinkedHashMap<>();
        Money total = Money.zero();
        for (Member member : members) {
            Money value = spent.getOrDefault(member.userId(), Money.zero());
            paid.put(member.userId(), value);
            total = total.add(value);
        }
        Map<UUID, Money> fair = SplitCalculator.allocate(total, weights.weights());
        Map<UUID, Money> net = new LinkedHashMap<>();
        for (Member member : members) {
            net.put(member.userId(), paid.get(member.userId()).subtract(fair.get(member.userId())));
        }
        for (SettlementPayment payment : settled) {
            net.computeIfPresent(payment.payerId(), (id, balance) -> balance.add(payment.amount()));
            net.computeIfPresent(payment.receiverId(), (id, balance) -> balance.subtract(payment.amount()));
        }
        List<BalanceView> result = new ArrayList<>();
        for (Member member : members) {
            UUID id = member.userId();
            result.add(new BalanceView(id, paid.get(id), fair.get(id), net.get(id)));
        }
        return result;
    }

    private static List<SettlementCalculator.Transfer> transfersOf(List<BalanceView> balances) {
        Map<UUID, Money> net = new LinkedHashMap<>();
        balances.forEach(balance -> net.put(balance.userId(), balance.balance()));
        return SettlementCalculator.transfers(net);
    }

    private static Money balanceOf(List<BalanceView> balances, UUID userId) {
        return balances.stream().filter(balance -> balance.userId().equals(userId))
                .map(BalanceView::balance).findFirst().orElse(null);
    }

    private List<Member> members(Envelope envelope) {
        List<Member> members = new ArrayList<>();
        members.add(new Member(envelope.ownerId(), envelope.ownerIncomeUseConsentAt() != null,
                envelope.ownerIncomeDisplayConsentAt() != null));
        for (EnvelopeParticipant participant : envelopes.listParticipants(envelope.id())) {
            if (participant.profile() == ParticipantProfile.MEMBER) {
                members.add(new Member(participant.userId(), participant.incomeUseConsentAt() != null,
                        participant.incomeDisplayConsentAt() != null));
            }
        }
        return members;
    }

    private Weights weights(Envelope envelope, List<Member> members, YearMonth month) {
        Map<UUID, Money> weights = new LinkedHashMap<>();
        Map<UUID, Money> known = new LinkedHashMap<>();
        if (envelope.splitMode() == SplitMode.EQUAL) {
            members.forEach(member -> weights.put(member.userId(), ONE));
            return new Weights(weights, known);
        }
        List<UUID> missing = new ArrayList<>();
        for (Member member : members) {
            Optional<Money> income = member.useConsent()
                    ? incomes.findEffective(member.userId(), month).map(IncomeSnapshot::amount)
                            .filter(amount -> amount.compareTo(Money.zero()) > 0)
                    : Optional.empty();
            if (income.isPresent()) {
                weights.put(member.userId(), income.get());
                known.put(member.userId(), income.get());
            } else {
                missing.add(member.userId());
            }
        }
        if (!missing.isEmpty()) throw new IncomeConsentMissingException(missing);
        return new Weights(weights, known);
    }

    public record ShareView(UUID userId, Money share, Money income) {
    }

    public record SplitView(String percentage, List<ShareView> shares) {
    }

    public record BalanceView(UUID userId, Money paid, Money fairShare, Money balance) {
    }

    public record SettlementView(EnvelopeCurrency currency, List<BalanceView> balances, List<SettlementCalculator.Transfer> transfers) {
    }
}
