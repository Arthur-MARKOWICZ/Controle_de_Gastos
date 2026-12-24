package br.com.controlegastos.investments.application;

import br.com.controlegastos.identity.application.AuthenticationService;
import br.com.controlegastos.investments.domain.CdiRates;
import br.com.controlegastos.investments.domain.CdiSeriesUnavailableException;
import br.com.controlegastos.investments.domain.PortfolioReturns;
import br.com.controlegastos.investments.domain.PortfolioReturns.Flow;
import br.com.controlegastos.investments.domain.PortfolioReturns.Kind;
import br.com.controlegastos.investments.domain.PortfolioReturns.MonthReturn;
import br.com.controlegastos.investments.domain.PortfolioSnapshot;
import br.com.controlegastos.investments.infrastructure.CdiRatePeriodRepository;
import br.com.controlegastos.investments.infrastructure.InvestmentIncomeRepository;
import br.com.controlegastos.investments.infrastructure.PortfolioSnapshotRepository;
import br.com.controlegastos.investments.infrastructure.StockLotRepository;
import br.com.controlegastos.investments.infrastructure.StockSaleRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Rendimento mensal e do ano dos meses encerrados, calculado na leitura, ao lado do CDI. */
@Service
public class PortfolioReturnsService {

    private final PortfolioSnapshotRepository snapshots;
    private final StockLotRepository lots;
    private final StockSaleRepository sales;
    private final InvestmentIncomeRepository incomes;
    private final CdiRatePeriodRepository cdiPeriods;
    private final AuthenticationService authentication;
    private final NetAccess access;

    public PortfolioReturnsService(PortfolioSnapshotRepository snapshots, StockLotRepository lots,
                                   StockSaleRepository sales, InvestmentIncomeRepository incomes,
                                   CdiRatePeriodRepository cdiPeriods, AuthenticationService authentication,
                                   NetAccess access) {
        this.snapshots = snapshots;
        this.lots = lots;
        this.sales = sales;
        this.incomes = incomes;
        this.cdiPeriods = cdiPeriods;
        this.authentication = authentication;
        this.access = access;
    }

    public record Month(MonthReturn result, BigDecimal cdi) {
    }

    /** {@code fromMonth}, {@code toMonth} e {@code cdi} são nulos quando o ano não tem retorno. */
    public record Year(int year, BigDecimal returnPct, YearMonth fromMonth, YearMonth toMonth, BigDecimal cdi,
                       List<Month> months) {
    }

    /** Do mês do primeiro snapshot até o último mês encerrado. */
    @Transactional(readOnly = true)
    public List<Year> yearly() {
        UUID ownerId = authentication.currentUserId();
        List<PortfolioSnapshot> history = snapshots.findHistory(ownerId);
        if (history.isEmpty()) return List.of();
        Map<YearMonth, PortfolioSnapshot> byMonth = history.stream()
                .collect(Collectors.toMap(PortfolioSnapshot::month, Function.identity()));
        List<Flow> flows = flows(ownerId);
        CdiRates rates = new CdiRates(cdiPeriods.findAll());
        YearMonth current = YearMonth.from(access.today());

        Map<Integer, List<MonthReturn>> years = new LinkedHashMap<>();
        for (YearMonth month = history.getFirst().month(); month.isBefore(current); month = month.plusMonths(1)) {
            years.computeIfAbsent(month.getYear(), y -> new ArrayList<>()).add(PortfolioReturns.monthly(
                    month, byMonth.get(month.minusMonths(1)), byMonth.get(month), flows));
        }
        return years.entrySet().stream().map(year -> year(year.getKey(), year.getValue(), rates)).toList();
    }

    private static Year year(int year, List<MonthReturn> months, CdiRates rates) {
        BigDecimal total = PortfolioReturns.yearToDate(months);
        YearMonth from = total == null ? null : months.stream()
                .filter(m -> m.returnPct() != null).findFirst().orElseThrow().month();
        YearMonth to = total == null ? null : months.getLast().month();
        return new Year(year, total, from, to, total == null ? null : cdi(rates, from, to),
                months.stream().map(m -> new Month(m, cdi(rates, m.month(), m.month()))).toList());
    }

    /** CDI acumulado de {@code from} a {@code to}, inclusive; nulo se a série começa depois. */
    private static BigDecimal cdi(CdiRates rates, YearMonth from, YearMonth to) {
        LocalDate start = from.atDay(1);
        try {
            if (start.isBefore(rates.firstStart())) return null;
        } catch (CdiSeriesUnavailableException emptySeries) {
            return null;
        }
        return rates.growthFactor(start, to.plusMonths(1).atDay(1), BigDecimal.valueOf(100))
                .subtract(BigDecimal.ONE).movePointRight(2).setScale(2, RoundingMode.HALF_EVEN);
    }

    private List<Flow> flows(UUID ownerId) {
        List<Flow> flows = new ArrayList<>();
        lots.findListing(ownerId).forEach(lot -> flows.add(
                new Flow(Kind.PURCHASE, lot.acquisitionCost(), lot.purchaseDate(), lot.createdAt())));
        sales.findListing(ownerId).forEach(sale -> flows.add(
                new Flow(Kind.SALE, sale.grossValue(), sale.saleDate(), sale.createdAt())));
        incomes.findListing(ownerId).forEach(income -> flows.add(
                new Flow(Kind.INCOME, income.grossAmount(), income.paymentDate(), null)));
        return flows;
    }
}
