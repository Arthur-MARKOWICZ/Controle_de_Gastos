package br.com.controlegastos.envelopes.domain;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

class BudgetSplitTest {

    private static BudgetSplitPart part(int percentage) {
        return new BudgetSplitPart("Parte", EnvelopePurpose.LIMIT, false, percentage);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 100})
    @DisplayName("percentual inteiro de 1 a 100 é aceito")
    void acceptsPercentageInRange(int percentage) {
        assertThatCode(() -> part(percentage)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0, 101})
    @DisplayName("percentual fora de 1..100 é recusado")
    void rejectsPercentageOutOfRange(int percentage) {
        assertThatThrownBy(() -> part(percentage)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @EnumSource(value = EnvelopePurpose.class, names = {"SAVINGS_TARGET", "ANNUAL_EXPENSE", "TRAVEL"})
    @DisplayName("só FIXED, LIMIT e GOAL podem ser parte")
    void rejectsPurpose(EnvelopePurpose purpose) {
        assertThatThrownBy(() -> new BudgetSplitPart("Parte", purpose, false, 10))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("nome em branco é recusado")
    void rejectsBlankName() {
        assertThatThrownBy(() -> new BudgetSplitPart(" ", EnvelopePurpose.LIMIT, false, 10))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("a soma das partes pode ser 100, mas não 101")
    void sumOfParts() {
        assertThatCode(() -> BudgetSplit.validateParts(List.of(part(60), part(40)))).doesNotThrowAnyException();
        assertThatThrownBy(() -> BudgetSplit.validateParts(List.of(part(61), part(40))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("divisão sem nenhuma parte é recusada")
    void rejectsEmpty() {
        assertThatThrownBy(() -> BudgetSplit.validateParts(List.of())).isInstanceOf(IllegalArgumentException.class);
    }
}
