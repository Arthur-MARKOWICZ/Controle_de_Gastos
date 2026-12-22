package br.com.controlegastos.ledger.application;

import br.com.controlegastos.envelopes.domain.Envelope;
import br.com.controlegastos.shared.money.Money;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.springframework.modulith.NamedInterface;

/**
 * Porta pela qual o compartilhamento (ADR-0041) segura o gasto de participante que precisa de aprovação.
 * O ledger só conhece esta interface; quem implementa é o módulo sharing.
 */
@NamedInterface("sharing")
public interface ExpenseGate {

    /** Devolve o id do gasto pendente se o gasto foi retido (não entra no ledger); vazio se pode registrar. */
    Optional<UUID> holdIfApprovalRequired(Envelope envelope, UUID authorId, Money amount, LocalDate occurredAt,
                                          String description);
}
