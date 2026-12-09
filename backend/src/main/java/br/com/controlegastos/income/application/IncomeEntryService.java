package br.com.controlegastos.income.application;

import br.com.controlegastos.identity.application.AuthenticationService;
import br.com.controlegastos.income.domain.IncomeEntry;
import br.com.controlegastos.income.domain.IncomeEntryNotFoundException;
import br.com.controlegastos.income.infrastructure.IncomeEntryRepository;
import br.com.controlegastos.shared.money.Money;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Rendas extras do titular autenticado (ADR-0038). */
@Service
public class IncomeEntryService {

    public record Listing(List<IncomeEntry> entries, Money total) {
    }

    private final IncomeEntryRepository entries;
    private final AuthenticationService authentication;
    private final Clock clock;

    public IncomeEntryService(IncomeEntryRepository entries, AuthenticationService authentication, Clock clock) {
        this.entries = entries;
        this.authentication = authentication;
        this.clock = clock;
    }

    @Transactional
    public IncomeEntry register(Money amount, String description, LocalDate date) {
        return entries.save(IncomeEntry.register(
                authentication.currentUserId(), amount, description, date, clock.instant()));
    }

    /** {@code month} nulo usa o mês atual em America/Sao_Paulo. */
    @Transactional(readOnly = true)
    public Listing list(YearMonth month) {
        YearMonth target = month != null ? month : YearMonth.now(clock.withZone(IncomeService.BUSINESS_ZONE));
        List<IncomeEntry> active = entries.findActive(authentication.currentUserId(), target.atDay(1));
        Money total = active.stream().map(IncomeEntry::amount).reduce(Money.zero(), Money::add);
        return new Listing(active, total);
    }

    @Transactional
    public void remove(UUID id) {
        entries.findActiveById(id, authentication.currentUserId())
                .orElseThrow(IncomeEntryNotFoundException::new)
                .remove(clock.instant());
    }
}
