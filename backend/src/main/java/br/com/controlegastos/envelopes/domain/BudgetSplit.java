package br.com.controlegastos.envelopes.domain;

import java.util.List;

/** Divisão de renda salva por pessoa (ADR-0057). */
public record BudgetSplit(BudgetSplitTemplate template, List<BudgetSplitPart> parts) {

    public BudgetSplit {
        validateParts(parts);
        parts = List.copyOf(parts);
    }

    public static void validateParts(List<BudgetSplitPart> parts) {
        if (parts == null || parts.isEmpty()) {
            throw new IllegalArgumentException("Informe ao menos uma parte");
        }
        // Soma sem estouro: cada parte já está entre 1 e 100.
        if (parts.stream().mapToLong(BudgetSplitPart::percentage).sum() > 100) {
            throw new IllegalArgumentException("A soma dos percentuais não pode passar de 100%");
        }
    }

    /** O fluxo só cria verbas que consomem renda todo mês. */
    public static void requireAllowedPurpose(EnvelopePurpose purpose) {
        if (purpose != EnvelopePurpose.FIXED && purpose != EnvelopePurpose.LIMIT && purpose != EnvelopePurpose.GOAL) {
            throw new IllegalArgumentException("Tipo de verba não aceito na divisão de renda");
        }
    }
}
