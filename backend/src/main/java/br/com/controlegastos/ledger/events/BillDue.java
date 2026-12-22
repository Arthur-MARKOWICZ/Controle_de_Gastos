package br.com.controlegastos.ledger.events;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Uma conta vence amanhã. {@code sourceId} é a recorrência ou a verba de gasto anual;
 * sem valores nem descrição.
 */
public record BillDue(UUID ownerId, UUID sourceId, LocalDate dueDate, UUID envelopeId, String envelopeName,
                      String envelopePurpose) {
}
