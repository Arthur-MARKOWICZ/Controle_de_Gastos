package br.com.controlegastos.ledger.application;

import br.com.controlegastos.shared.money.Money;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import br.com.controlegastos.ledger.infrastructure.LedgerEntryRepository;
import org.springframework.modulith.NamedInterface;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Leituras e o registro aprovado que o módulo sharing precisa do ledger (acerto e aprovação, ADR-0041). */
@Service
@NamedInterface("sharing")
public class LedgerSharingPort {

    private static final UUID NIL = new UUID(0, 0);

    private final LedgerEntryRepository entries;
    private final LedgerService ledger;

    LedgerSharingPort(LedgerEntryRepository entries, LedgerService ledger) {
        this.entries = entries;
        this.ledger = ledger;
    }

    /** Gastos ativos do período por autor; excluídos logicamente e pendentes não aparecem. */
    @Transactional(readOnly = true)
    public Map<UUID, Money> expensesByAuthor(UUID envelopeId, LocalDate from, LocalDate to) {
        Map<UUID, Money> totals = new LinkedHashMap<>();
        for (Object[] row : entries.sumExpensesByAuthor(envelopeId, from, to)) {
            totals.put((UUID) row[0], Money.brl((BigDecimal) row[1]));
        }
        return totals;
    }

    /** Soma dos gastos ativos do autor no período, fora os lançamentos informados (já aprovados). */
    @Transactional(readOnly = true)
    public Money expensesByAuthorExcluding(UUID envelopeId, UUID authorId, LocalDate from, LocalDate to,
                                           Collection<UUID> excludedEntryIds) {
        List<UUID> excluded = new java.util.ArrayList<>(excludedEntryIds);
        excluded.add(NIL);
        return Money.brl(entries.sumExpensesByAuthorExcluding(envelopeId, authorId, from, to, excluded));
    }

    /** Cria o lançamento aprovado em nome do solicitante, com a data original; devolve o id do lançamento. */
    @Transactional
    public UUID registerApprovedExpense(UUID envelopeId, UUID authorId, Money amount, LocalDate occurredAt,
                                        String description) {
        return ledger.registerApproved(envelopeId, authorId, amount, occurredAt, description).entry().id();
    }
}
