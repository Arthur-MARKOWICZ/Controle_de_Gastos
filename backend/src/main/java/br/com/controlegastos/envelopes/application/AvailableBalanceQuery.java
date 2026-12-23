package br.com.controlegastos.envelopes.application;

import br.com.controlegastos.envelopes.domain.Envelope;
import br.com.controlegastos.shared.money.Money;
import java.time.YearMonth;
import org.springframework.modulith.NamedInterface;

/** Porta para o prazo da meta usar o saldo real da verba; implementada pelo módulo ledger. */
@NamedInterface
public interface AvailableBalanceQuery {

    Money availableFor(Envelope envelope, YearMonth month);
}
