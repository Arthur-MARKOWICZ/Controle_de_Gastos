package br.com.controlegastos.envelopes.application;

import br.com.controlegastos.shared.money.Money;
import java.util.UUID;
import org.springframework.modulith.NamedInterface;

/** Porta para os lançamentos da viagem; implementada pelo módulo ledger (ADR-0056). */
@NamedInterface
public interface TravelLedgerQuery {

    /** Soma dos gastos ativos da viagem inteira, sem recorte de mês. */
    Money spentOn(UUID envelopeId);

    /** A viagem já teve lançamento, contando os excluídos e os que saíram para outra verba. */
    boolean hadEntries(UUID envelopeId);
}
