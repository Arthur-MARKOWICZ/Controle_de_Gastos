package br.com.controlegastos.investments.application;

import br.com.controlegastos.investments.domain.InvestmentIncome;
import br.com.controlegastos.shared.money.Money;

/** Provento com o imposto estimado. */
public record InvestmentIncomeView(InvestmentIncome income, Money incomeTax) {
}
