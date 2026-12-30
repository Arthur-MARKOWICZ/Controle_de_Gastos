package br.com.controlegastos.envelopes.application;

public final class BudgetSplitIncomeMissingException extends RuntimeException {

    BudgetSplitIncomeMissingException() {
        super("Cadastre a renda antes de dividi-la");
    }
}
