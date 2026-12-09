package br.com.controlegastos.income.domain;

/** Renda extra inexistente, removida ou de outro titular: todas respondem 404. */
public class IncomeEntryNotFoundException extends RuntimeException {

    public IncomeEntryNotFoundException() {
        super("Renda extra não encontrada");
    }
}
