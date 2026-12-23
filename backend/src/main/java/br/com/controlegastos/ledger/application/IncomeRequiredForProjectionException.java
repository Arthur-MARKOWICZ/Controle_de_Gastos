package br.com.controlegastos.ledger.application;

public final class IncomeRequiredForProjectionException extends RuntimeException {
    IncomeRequiredForProjectionException() {
        super("Informe a renda mensal para projetar o saldo");
    }
}
