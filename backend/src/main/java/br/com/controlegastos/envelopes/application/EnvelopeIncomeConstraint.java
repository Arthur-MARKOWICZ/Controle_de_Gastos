package br.com.controlegastos.envelopes.application;

import br.com.controlegastos.business.application.BusinessProfileService;
import br.com.controlegastos.envelopes.domain.EnvelopeContext;
import br.com.controlegastos.envelopes.domain.MonthlyCommittedAllocation;
import br.com.controlegastos.envelopes.infrastructure.EnvelopeRepository;
import br.com.controlegastos.income.application.IncomeChangeConstraint;
import br.com.controlegastos.shared.money.Money;
import java.time.YearMonth;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class EnvelopeIncomeConstraint implements IncomeChangeConstraint {

    private final EnvelopeRepository envelopes;

    private final BusinessProfileService business;

    EnvelopeIncomeConstraint(EnvelopeRepository envelopes, BusinessProfileService business) {
        this.envelopes = envelopes;
        this.business = business;
    }

    @Override
    public Money minimumIncomeFor(UUID ownerId, YearMonth month) {
        boolean separate = business.separatesBusiness(ownerId);
        return MonthlyCommittedAllocation.totalFor(envelopes.findActiveByOwnerId(ownerId).stream()
                .filter(envelope -> !separate || envelope.context() != EnvelopeContext.BUSINESS)
                .toList(), month);
    }
}
