package br.com.controlegastos.income.application;

import br.com.controlegastos.income.domain.IncomeEntry;
import br.com.controlegastos.income.infrastructure.IncomeEntryRepository;
import br.com.controlegastos.income.infrastructure.MonthlyIncomeRepository;
import br.com.controlegastos.shared.money.Money;
import java.time.YearMonth;
import java.util.Optional;
import java.util.UUID;
import org.springframework.modulith.NamedInterface;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@NamedInterface("query")
public class IncomeQuery {

    private final MonthlyIncomeRepository incomes;

    private final IncomeEntryRepository extras;

    IncomeQuery(MonthlyIncomeRepository incomes, IncomeEntryRepository extras) {
        this.incomes = incomes;
        this.extras = extras;
    }

    @Transactional(readOnly = true)
    public Optional<IncomeSnapshot> findEffective(UUID ownerId, YearMonth month) {
        return incomes.findEffectiveAtOrBefore(ownerId, month).map(m -> m.snapshot());
    }

    /** Soma das rendas extras ativas do mês (ADR-0038); zero sem extras. */
    @Transactional(readOnly = true)
    public Money extraTotal(UUID ownerId, YearMonth month) {
        return extras.findActive(ownerId, month.atDay(1)).stream()
                .map(IncomeEntry::amount)
                .reduce(Money.zero(), Money::add);
    }
}
