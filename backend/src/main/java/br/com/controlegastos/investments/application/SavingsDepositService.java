package br.com.controlegastos.investments.application;

import br.com.controlegastos.identity.application.AuthenticationService;
import br.com.controlegastos.investments.domain.SavingsDeposit;
import br.com.controlegastos.investments.domain.SavingsRate;
import br.com.controlegastos.investments.domain.SavingsYield;
import br.com.controlegastos.investments.infrastructure.SavingsDepositRepository;
import br.com.controlegastos.investments.infrastructure.SavingsRateRepository;
import br.com.controlegastos.shared.money.Money;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Depósitos de poupança do titular autenticado. */
@Service
public class SavingsDepositService {

    private static final ZoneId SAO_PAULO = ZoneId.of("America/Sao_Paulo");

    private final SavingsDepositRepository deposits;
    private final SavingsRateRepository rates;
    private final AuthenticationService authentication;
    private final Clock clock;

    public SavingsDepositService(SavingsDepositRepository deposits, SavingsRateRepository rates,
                                 AuthenticationService authentication, Clock clock) {
        this.deposits = deposits;
        this.rates = rates;
        this.authentication = authentication;
        this.clock = clock;
    }

    @Transactional
    public SavingsDepositView register(Money amount, LocalDate depositDate) {
        SavingsDeposit deposit = SavingsDeposit.register(
                authentication.currentUserId(), amount, depositDate, today(), clock.instant());
        return views(List.of(deposits.save(deposit))).getFirst();
    }

    @Transactional(readOnly = true)
    public List<SavingsDepositView> list() {
        return list(authentication.currentUserId());
    }

    List<SavingsDepositView> list(UUID ownerId) {
        return views(deposits.findListing(ownerId));
    }

    @Transactional
    public void delete(UUID id) {
        deposits.delete(deposits.findByIdAndOwnerId(id, authentication.currentUserId())
                .orElseThrow(InvestmentNotFoundException::new));
    }

    private List<SavingsDepositView> views(List<SavingsDeposit> listing) {
        if (listing.isEmpty()) return List.of();
        Map<LocalDate, BigDecimal> byStart = rates.findAll().stream()
                .collect(Collectors.toMap(SavingsRate::startDate, SavingsRate::monthlyPercent));
        LocalDate today = today();
        return listing.stream()
                .map(d -> new SavingsDepositView(d,
                        SavingsYield.balance(d.amount(), d.depositDate(), today, byStart)))
                .toList();
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(SAO_PAULO));
    }
}
