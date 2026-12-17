package br.com.controlegastos.investments.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CdiPercentTest {

    @ParameterizedTest
    @ValueSource(strings = {"90.00", "100.00", "110.50", "300.00", "0.01"})
    void acceptsPositivePercentWithTwoPlacesUpToMax(String raw) {
        assertThat(CdiPercent.of(raw).toPlainString()).isEqualTo(raw);
    }

    @ParameterizedTest
    @ValueSource(strings = {"110", "110.000", "110.0", "0.00", "-5.00", "300.01", "abc", "", " ", "1e2"})
    void rejectsInvalidPercent(String raw) {
        assertThatThrownBy(() -> CdiPercent.of(raw)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsNull() {
        assertThatThrownBy(() -> CdiPercent.of(null)).isInstanceOf(IllegalArgumentException.class);
    }
}
