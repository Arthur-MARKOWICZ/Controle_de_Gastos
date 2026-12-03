package br.com.controlegastos.ledger.application;

import br.com.controlegastos.shared.money.Money;
import java.util.UUID;

public record MonthClosingContribution(UUID envelopeId, Money amount) {
}
