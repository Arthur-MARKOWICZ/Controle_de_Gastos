package br.com.controlegastos.investments.application;

import br.com.controlegastos.investments.domain.AnnualRate;
import br.com.controlegastos.investments.domain.CdbPosition;
import br.com.controlegastos.investments.domain.CdiPercent;
import br.com.controlegastos.investments.domain.CdiRatePeriod;
import br.com.controlegastos.investments.domain.CdiRates;
import br.com.controlegastos.investments.domain.CdiSeriesUnavailableException;
import br.com.controlegastos.investments.domain.FixedIncomeProduct;
import br.com.controlegastos.investments.domain.IncomeTaxRules.Taxes;
import br.com.controlegastos.investments.domain.Indexer;
import br.com.controlegastos.investments.domain.SavingsRate;
import br.com.controlegastos.investments.domain.SavingsYield;
import br.com.controlegastos.investments.infrastructure.CdiRatePeriodRepository;
import br.com.controlegastos.investments.infrastructure.SavingsRateRepository;
import br.com.controlegastos.shared.money.Money;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Simulação sem persistência, mantendo a última taxa conhecida; a ordem é a do pedido. */
@Service
public class ComparisonService {

    private final CdiRatePeriodRepository cdiPeriods;
    private final SavingsRateRepository savingsRates;
    private final NetAccess access;

    public ComparisonService(CdiRatePeriodRepository cdiPeriods, SavingsRateRepository savingsRates,
                             NetAccess access) {
        this.cdiPeriods = cdiPeriods;
        this.savingsRates = savingsRates;
        this.access = access;
    }

    /** {@code product} nulo é a poupança. */
    public record Item(FixedIncomeProduct product, Indexer indexer, AnnualRate annualRate, CdiPercent cdiPercent) {
    }

    public record Result(FixedIncomeProduct product, Money grossValue, Taxes taxes) {

        public Money netValue() {
            return grossValue.subtract(taxes.total());
        }
    }

    @Transactional(readOnly = true)
    public List<Result> compare(Money amount, int days, List<Item> items) {
        access.require();
        if (amount.compareTo(Money.zero()) <= 0) throw new IllegalArgumentException("O valor deve ser maior que zero");
        if (days < 1 || days > 3600) throw new IllegalArgumentException("O prazo vai de 1 a 3600 dias");
        if (items.isEmpty() || items.size() > 6) throw new IllegalArgumentException("Compare de 1 a 6 produtos");
        LocalDate today = access.today();
        return items.stream().map(item -> item.product() == null
                ? savings(amount, today, days) : fixedIncome(item, amount, today, days)).toList();
    }

    private Result fixedIncome(Item item, Money amount, LocalDate today, int days) {
        LocalDate end = today.plusDays(days);
        UUID nobody = new UUID(0, 0); // posição descartável, nunca gravada
        CdiRates rates = null;
        CdbPosition position;
        if (item.indexer() == Indexer.CDI) {
            BigDecimal latest = cdiPeriods.findAll().stream()
                    .max(Comparator.comparing(CdiRatePeriod::startDate))
                    .orElseThrow(CdiSeriesUnavailableException::new).dailyPercent();
            rates = new CdiRates(List.of(new CdiRatePeriod(today, latest)));
            position = CdbPosition.registerCdi(nobody, amount, item.cdiPercent(), today, end, rates, today,
                    java.time.Instant.EPOCH);
        } else {
            position = CdbPosition.register(nobody, amount, item.annualRate(), today, end, today,
                    java.time.Instant.EPOCH);
        }
        position.as(item.product());
        CdbPositionView view = CdbPositionView.of(position, end, rates);
        return new Result(item.product(), view.estimatedValue(), view.taxes(end));
    }

    private Result savings(Money amount, LocalDate today, int days) {
        BigDecimal latest = savingsRates.findAll().stream()
                .max(Comparator.comparing(SavingsRate::startDate))
                .orElseThrow(SavingsSeriesUnavailableException::new).monthlyPercent();
        return new Result(null, SavingsYield.balance(amount, today, today.plusDays(days), start -> latest),
                Taxes.NONE);
    }
}
