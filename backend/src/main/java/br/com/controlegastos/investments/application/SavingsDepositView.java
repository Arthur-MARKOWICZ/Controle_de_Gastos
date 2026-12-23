package br.com.controlegastos.investments.application;

import br.com.controlegastos.investments.domain.SavingsDeposit;
import br.com.controlegastos.shared.money.Money;

/** Depósito com o saldo creditado até hoje; a poupança é isenta. */
public record SavingsDepositView(SavingsDeposit deposit, Money balance) {
}
