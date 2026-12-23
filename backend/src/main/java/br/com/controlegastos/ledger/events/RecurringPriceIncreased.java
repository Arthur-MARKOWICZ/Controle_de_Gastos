package br.com.controlegastos.ledger.events;

import java.time.YearMonth;
import java.util.UUID;

/** Uma assinatura foi confirmada por valor maior que o anterior; sem valores nem descrição. */
public record RecurringPriceIncreased(UUID ownerId, UUID envelopeId, String envelopeName, String envelopePurpose,
                                      YearMonth month) {
}
