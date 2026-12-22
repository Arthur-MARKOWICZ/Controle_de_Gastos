package br.com.controlegastos.sharing.application;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.controlegastos.shared.money.Money;
import org.junit.jupiter.api.Test;

/**
 * Regra de aprovação (design.md, decisão 6). Contrato esperado:
 * {@code ExpenseApprovalPolicy.requiresApproval(amount, participantLimit, envelopeThreshold, monthlyAllowance,
 * unapprovedSpentInMonth)}; limites e mesada nulos significam "sem restrição". O limite do participante,
 * quando presente, substitui o da verba. Valor igual ao limite NÃO exige aprovação.
 */
class ExpenseApprovalPolicyTest {

    private static Money m(String value) {
        return value == null ? null : Money.brl(value);
    }

    private boolean requires(String amount, String participantLimit, String threshold, String allowance, String spent) {
        return ExpenseApprovalPolicy.requiresApproval(m(amount), m(participantLimit), m(threshold), m(allowance), m(spent));
    }

    @Test
    void noLimitsMeansNoApproval() {
        assertThat(requires("900.00", null, null, null, "0.00")).isFalse();
    }

    @Test
    void amountAboveEnvelopeThresholdRequiresApproval() {
        assertThat(requires("250.00", null, "200.00", null, "0.00")).isTrue();
    }

    @Test
    void amountEqualToThresholdIsRegisteredNormally() {
        assertThat(requires("200.00", null, "200.00", null, "0.00")).isFalse();
    }

    @Test
    void participantLimitOverridesEnvelopeThreshold() {
        assertThat(requires("60.00", "50.00", "200.00", null, "0.00")).isTrue();
        assertThat(requires("150.00", "300.00", "100.00", null, "0.00")).isFalse();
    }

    @Test
    void allowanceExceededRequiresApproval() {
        assertThat(requires("30.00", null, null, "100.00", "80.00")).isTrue();
    }

    @Test
    void spendingExactlyTheAllowanceIsAllowed() {
        assertThat(requires("20.00", null, null, "100.00", "80.00")).isFalse();
    }
}
