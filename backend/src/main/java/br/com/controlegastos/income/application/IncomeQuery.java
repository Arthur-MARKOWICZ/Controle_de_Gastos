package br.com.controlegastos.income.application;

import br.com.controlegastos.income.domain.IncomeEntry;
import br.com.controlegastos.income.infrastructure.IncomeEntryRepository;
import br.com.controlegastos.income.infrastructure.MonthlyIncomeRepository;
import br.com.controlegastos.shared.money.Money;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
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

    /** Soma das rendas extras ativas do titular no período; {@code textPattern} (LIKE em minúsculas) é opcional. */
    @Transactional(readOnly = true)
    public Money extraTotal(UUID ownerId, LocalDate from, LocalDate to, String textPattern) {
        return Money.brl(extras.sumTimeline(ownerId, from, to, textPattern != null, textPattern != null ? textPattern : ""));
    }

    /**
     * Rendas extras ativas do titular no período, já na ordem do feed e estritamente após a posição
     * (data, criação, id), que é nula no início. {@code textPattern} é um padrão LIKE em minúsculas.
     */
    @Transactional(readOnly = true)
    public List<ExtraIncomeSnapshot> extraEntries(UUID ownerId, LocalDate from, LocalDate to, String textPattern,
            LocalDate afterDate, Instant afterCreatedAt, UUID afterId, int limit) {
        return extras.findTimeline(ownerId, from, to, textPattern, afterDate, afterCreatedAt, afterId, limit).stream()
                .map(e -> new ExtraIncomeSnapshot(e.id(), e.amount(), e.description(), e.occurredOn(), e.createdAt()))
                .toList();
    }

    public record ExtraIncomeSnapshot(UUID id, Money amount, String description, LocalDate occurredOn, Instant createdAt) { }
}
