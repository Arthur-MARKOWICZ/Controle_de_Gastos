package br.com.controlegastos.envelopes.application;

/** O disponível mudou desde que a pessoa revisou a divisão. */
public final class BudgetSplitStaleException extends RuntimeException {

    BudgetSplitStaleException() {
        super("O disponível para dividir mudou. Revise os valores antes de confirmar.");
    }
}
