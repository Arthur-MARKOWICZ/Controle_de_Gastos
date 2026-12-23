package br.com.controlegastos.investments.application;

import br.com.controlegastos.identity.application.AuthenticationService;
import br.com.controlegastos.investments.domain.B3Ticker;
import br.com.controlegastos.investments.domain.IncomeTaxRules;
import br.com.controlegastos.investments.domain.IncomeType;
import br.com.controlegastos.investments.domain.InvestmentIncome;
import br.com.controlegastos.investments.infrastructure.InvestmentIncomeRepository;
import br.com.controlegastos.shared.money.Money;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Proventos do titular autenticado. Não geram receita no orçamento (ADR-0034). */
@Service
public class InvestmentIncomeService {

    private final InvestmentIncomeRepository incomes;
    private final AuthenticationService authentication;
    private final Clock clock;

    public InvestmentIncomeService(InvestmentIncomeRepository incomes, AuthenticationService authentication,
                                   Clock clock) {
        this.incomes = incomes;
        this.authentication = authentication;
        this.clock = clock;
    }

    public record Command(B3Ticker ticker, IncomeType type, LocalDate paymentDate, Money grossAmount) {
    }

    @Transactional
    public InvestmentIncomeView register(Command command) {
        LocalDate today = LocalDate.now(clock.withZone(ZoneId.of("America/Sao_Paulo")));
        InvestmentIncome saved = incomes.save(InvestmentIncome.register(authentication.currentUserId(),
                command.ticker(), command.type(), command.paymentDate(), command.grossAmount(),
                today, clock.instant()));
        return list().stream().filter(view -> view.income().id().equals(saved.id())).findFirst().orElseThrow();
    }

    @Transactional(readOnly = true)
    public List<InvestmentIncomeView> list() {
        List<InvestmentIncome> listing = incomes.findListing(authentication.currentUserId());
        Map<String, Money> dividends = listing.stream()
                .filter(i -> i.type() == IncomeType.DIVIDEND)
                .collect(Collectors.toMap(InvestmentIncomeService::companyMonth, InvestmentIncome::grossAmount,
                        Money::add));
        return listing.stream()
                .map(i -> new InvestmentIncomeView(i, IncomeTaxRules.investmentIncome(i.type(), i.grossAmount(),
                        i.paymentDate(), dividends.getOrDefault(companyMonth(i), Money.zero()))))
                .toList();
    }

    Money total(UUID ownerId) {
        return incomes.findListing(ownerId).stream()
                .map(InvestmentIncome::grossAmount).reduce(Money.zero(), Money::add);
    }

    @Transactional
    public void delete(UUID id) {
        incomes.delete(incomes.findByIdAndOwnerId(id, authentication.currentUserId())
                .orElseThrow(InvestmentNotFoundException::new));
    }

    /** As quatro primeiras letras do ticker identificam a empresa. */
    private static String companyMonth(InvestmentIncome income) {
        return income.ticker().substring(0, 4) + YearMonth.from(income.paymentDate());
    }
}
