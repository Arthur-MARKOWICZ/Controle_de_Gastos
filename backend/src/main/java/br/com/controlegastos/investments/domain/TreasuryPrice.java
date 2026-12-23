package br.com.controlegastos.investments.domain;

import br.com.controlegastos.shared.money.Money;
import java.time.LocalDate;

/** Último preço de resgate publicado de um título. */
public record TreasuryPrice(TreasuryType type, LocalDate maturityDate, LocalDate priceDate, Money sellPrice) {
}
