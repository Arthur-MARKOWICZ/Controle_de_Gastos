package br.com.controlegastos.sharing.events;

import java.util.UUID;

/** O proprietário aprovou ou rejeitou um gasto pendente. */
public record PendingExpenseDecided(UUID pendingId, UUID envelopeId, UUID ownerId, UUID requesterId,
                                    boolean approved) {
}
