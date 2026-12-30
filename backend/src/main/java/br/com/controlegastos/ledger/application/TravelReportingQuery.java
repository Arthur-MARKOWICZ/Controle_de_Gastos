package br.com.controlegastos.ledger.application;

import br.com.controlegastos.envelopes.domain.EnvelopeCurrency;
import br.com.controlegastos.shared.money.Money;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import org.springframework.modulith.NamedInterface;

/** Gastos de viagens em outras moedas, que {@link LedgerReportingQuery} deixa de fora (ADR-0056). */
@NamedInterface
public interface TravelReportingQuery {

    /** Um total por mês e viagem; ignora viagens em que a pessoa é dependente. */
    List<ForeignTravelTotal> foreignTravelTotals(LocalDate from, LocalDate to);

    record ForeignTravelTotal(YearMonth month, String envelopeName, EnvelopeCurrency currency, Money expenses) {
    }
}
