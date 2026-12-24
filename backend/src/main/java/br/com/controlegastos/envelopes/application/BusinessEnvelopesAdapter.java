package br.com.controlegastos.envelopes.application;

import br.com.controlegastos.business.application.BusinessEnvelopes;
import br.com.controlegastos.envelopes.domain.EnvelopeContext;
import br.com.controlegastos.envelopes.domain.MonthlyCommittedAllocation;
import br.com.controlegastos.envelopes.infrastructure.EnvelopeRepository;
import br.com.controlegastos.income.application.IncomeQuery;
import java.time.Clock;
import java.time.YearMonth;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class BusinessEnvelopesAdapter implements BusinessEnvelopes {

    private final EnvelopeRepository envelopes;
    private final IncomeQuery incomes;
    private final Clock clock;

    BusinessEnvelopesAdapter(EnvelopeRepository envelopes, IncomeQuery incomes, Clock clock) {
        this.envelopes = envelopes;
        this.incomes = incomes;
        this.clock = clock;
    }

    @Override
    public boolean hasActive(UUID ownerId) {
        return envelopes.findActiveByOwnerId(ownerId).stream()
                .anyMatch(envelope -> envelope.context() == EnvelopeContext.BUSINESS);
    }

    @Override
    public boolean fitsCombined(UUID ownerId) {
        YearMonth month = YearMonth.now(clock.withZone(EnvelopeService.BUSINESS_ZONE));
        return incomes.findEffective(ownerId, month)
                .map(income -> MonthlyCommittedAllocation.totalFor(envelopes.findActiveByOwnerId(ownerId), month)
                        .compareTo(income.amount()) <= 0)
                .orElse(true);
    }
}
