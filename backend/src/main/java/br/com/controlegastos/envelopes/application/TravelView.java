package br.com.controlegastos.envelopes.application;

import br.com.controlegastos.envelopes.domain.Envelope;
import br.com.controlegastos.shared.money.Money;
import java.time.LocalDate;
import org.springframework.modulith.NamedInterface;

/** Situação da viagem, na moeda da verba. Para dependente, valores e trava são nulos. */
@NamedInterface
public record TravelView(Money plannedAmount, Money spentAmount, Money remainingAmount, Money exceededAmount,
                         LocalDate startDate, LocalDate endDate, Boolean currencyLocked) {

    static TravelView of(Envelope travel, Money spent, boolean currencyLocked) {
        Money planned = travel.plannedAmount();
        Money balance = planned == null ? null : planned.subtract(spent);
        return new TravelView(planned, spent,
                balance == null ? null : balance.isNegative() ? Money.zero() : balance,
                balance == null ? null : balance.isNegative() ? Money.zero().subtract(balance) : Money.zero(),
                travel.startDate(), travel.endDate(), currencyLocked);
    }

    static TravelView hidden(Envelope travel) {
        return new TravelView(null, null, null, null, travel.startDate(), travel.endDate(), null);
    }

    /** Planejado menos gasto; zero sem planejado ou sem permissão de ver o saldo. */
    public Money available() {
        return plannedAmount == null ? Money.zero() : remainingAmount.subtract(exceededAmount);
    }
}
