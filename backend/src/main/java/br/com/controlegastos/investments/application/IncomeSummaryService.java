package br.com.controlegastos.investments.application;

import br.com.controlegastos.identity.application.AuthenticationService;
import br.com.controlegastos.investments.domain.IncomeType;
import br.com.controlegastos.investments.domain.InvestmentIncome;
import br.com.controlegastos.investments.infrastructure.InvestmentIncomeRepository;
import br.com.controlegastos.shared.money.Money;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Proventos brutos dos 12 meses até hoje, por ticker e por mês, e o que o titular recebeu sobre a posição. */
@Service
public class IncomeSummaryService {

    private final InvestmentIncomeRepository incomes;
    private final PortfolioSummaryService portfolio;
    private final AuthenticationService authentication;
    private final NetAccess access;

    public IncomeSummaryService(InvestmentIncomeRepository incomes, PortfolioSummaryService portfolio,
                                AuthenticationService authentication, NetAccess access) {
        this.incomes = incomes;
        this.portfolio = portfolio;
        this.authentication = authentication;
        this.access = access;
    }

    public record Ticker(String ticker, Money total, BigDecimal yieldOnCost, BigDecimal yieldOnValue) {
    }

    /** {@code nextTwelveMonths} é a média mensal × 12, ou seja, o próprio total sem amortizações. */
    public record Summary(Money total, List<Ticker> tickers, Map<YearMonth, Money> months, Money nextTwelveMonths) {
    }

    @Transactional(readOnly = true)
    public Summary summarize() {
        LocalDate today = access.today();
        List<InvestmentIncome> recent = incomes.findListing(authentication.currentUserId()).stream()
                .filter(i -> i.paymentDate().isAfter(today.minusMonths(12)) && !i.paymentDate().isAfter(today))
                .toList();
        PortfolioSummary summary = portfolio.summarize();
        // Um ticker pode estar em mais de uma classe: custo e valor são a soma das posições.
        Map<String, List<PortfolioStockPosition>> positions = Stream
                .of(summary.stocks(), summary.fiis(), summary.fiagros())
                .flatMap(List::stream)
                .collect(Collectors.groupingBy(PortfolioStockPosition::ticker));
        Map<String, List<InvestmentIncome>> byTicker = recent.stream()
                .collect(Collectors.groupingBy(InvestmentIncome::ticker, TreeMap::new, Collectors.toList()));
        List<Ticker> tickers = byTicker.entrySet().stream().map(entry -> {
            List<PortfolioStockPosition> held = positions.getOrDefault(entry.getKey(), List.of());
            Money earned = sum(entry.getValue().stream().filter(i -> i.type() != IncomeType.AMORTIZATION).toList());
            return new Ticker(entry.getKey(), sum(entry.getValue()),
                    percent(earned, total(held, PortfolioStockPosition::acquisitionCost)),
                    percent(earned, total(held, PortfolioStockPosition::currentValue)));
        }).toList();
        Map<YearMonth, Money> months = recent.stream().collect(Collectors.toMap(
                i -> YearMonth.from(i.paymentDate()), InvestmentIncome::grossAmount, Money::add, TreeMap::new));
        return new Summary(sum(recent), tickers, months,
                sum(recent.stream().filter(i -> i.type() != IncomeType.AMORTIZATION).toList()));
    }

    /** Nulo sem posição ou se faltar o valor de alguma. */
    private static Money total(List<PortfolioStockPosition> held, Function<PortfolioStockPosition, Money> field) {
        if (held.isEmpty() || held.stream().map(field).anyMatch(Objects::isNull)) return null;
        return held.stream().map(field).reduce(Money.zero(), Money::add);
    }

    private static Money sum(List<InvestmentIncome> entries) {
        return entries.stream().map(InvestmentIncome::grossAmount).reduce(Money.zero(), Money::add);
    }

    private static BigDecimal percent(Money earned, Money base) {
        if (base == null || base.compareTo(Money.zero()) <= 0) return null;
        return earned.amount().movePointRight(2).divide(base.amount(), 2, RoundingMode.HALF_EVEN);
    }
}
