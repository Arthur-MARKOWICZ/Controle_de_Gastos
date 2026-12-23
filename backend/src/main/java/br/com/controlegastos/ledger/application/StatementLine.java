package br.com.controlegastos.ledger.application;

import br.com.controlegastos.shared.money.Money;
import java.time.LocalDate;

/**
 * Transação lida do arquivo. {@code amount} é sempre positivo; {@code ignored} marca entradas (créditos).
 * Linha rejeitada tem {@code rejectionReason} e pode não ter data ou valor.
 */
public record StatementLine(LocalDate occurredAt, Money amount, String description, String fingerprint,
                            boolean ignored, String rejectionReason) {
}
