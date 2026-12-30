package br.com.controlegastos.envelopes;

import br.com.controlegastos.envelopes.domain.Envelope;
import br.com.controlegastos.shared.money.Money;

/** Publicado de forma síncrona, na transação da edição da viagem; {@code previousPlanned} pode ser nulo. */
public record TravelPlanChangedEvent(Envelope travel, Money previousPlanned) {
}
