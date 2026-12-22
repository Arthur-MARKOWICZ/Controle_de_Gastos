package br.com.controlegastos.sharing.application;

import br.com.controlegastos.shared.money.Money;

/** Quando o gasto de um participante precisa de aprovação (ADR-0041). Limites nulos = sem restrição. */
public final class ExpenseApprovalPolicy {

    private ExpenseApprovalPolicy() {
    }

    public static boolean requiresApproval(Money amount, Money participantLimit, Money envelopeThreshold,
                                           Money monthlyAllowance, Money unapprovedSpentInMonth) {
        Money limit = participantLimit != null ? participantLimit : envelopeThreshold;
        if (limit != null && amount.compareTo(limit) > 0) return true;
        return monthlyAllowance != null && unapprovedSpentInMonth.add(amount).compareTo(monthlyAllowance) > 0;
    }
}
