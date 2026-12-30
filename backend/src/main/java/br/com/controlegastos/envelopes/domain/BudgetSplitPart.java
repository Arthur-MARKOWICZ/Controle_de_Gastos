package br.com.controlegastos.envelopes.domain;

/** Parte da divisão de renda: percentual inteiro sobre o disponível. */
public record BudgetSplitPart(String name, EnvelopePurpose purpose, boolean wealthAllocation, int percentage) {

    public BudgetSplitPart {
        if (name == null || name.isBlank() || name.trim().length() > 80) {
            throw new IllegalArgumentException("O nome deve ter entre 1 e 80 caracteres");
        }
        name = name.trim();
        BudgetSplit.requireAllowedPurpose(purpose);
        if (percentage < 1 || percentage > 100) {
            throw new IllegalArgumentException("O percentual deve ser um inteiro de 1 a 100");
        }
    }
}
