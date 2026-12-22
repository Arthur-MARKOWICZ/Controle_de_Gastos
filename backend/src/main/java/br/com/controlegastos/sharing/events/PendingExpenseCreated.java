package br.com.controlegastos.sharing.events;

import java.time.YearMonth;
import java.util.UUID;

/** Um participante criou um gasto pendente de aprovação. */
public record PendingExpenseCreated(UUID pendingId, UUID envelopeId, String envelopeName, String envelopePurpose,
                                    YearMonth month, UUID ownerId, UUID requesterId) {
}
