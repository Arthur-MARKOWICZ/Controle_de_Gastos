package br.com.controlegastos.ledger.application;

import br.com.controlegastos.envelopes.application.TravelLedgerQuery;
import br.com.controlegastos.ledger.infrastructure.LedgerEntryRepository;
import br.com.controlegastos.shared.money.Money;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Fora do LedgerService para não criar ciclo com o módulo de verbas. */
@Component
class TravelLedgerAdapter implements TravelLedgerQuery {

    private final LedgerEntryRepository entries;

    TravelLedgerAdapter(LedgerEntryRepository entries) {
        this.entries = entries;
    }

    @Override
    @Transactional(readOnly = true)
    public Money spentOn(UUID envelopeId) {
        return Money.brl(entries.sumExpenses(envelopeId));
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hadEntries(UUID envelopeId) {
        return entries.hadEntries(envelopeId);
    }
}
