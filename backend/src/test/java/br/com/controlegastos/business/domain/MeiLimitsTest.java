package br.com.controlegastos.business.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class MeiLimitsTest {

    @ParameterizedTest(name = "{0}, abertura {1}: {2}")
    @CsvSource({
            "2025, 2020-01-01, 81000.00",
            "2026, 2020-01-01, 81000.00",
            "2027, 2025-06-01, 110000.00",
            "2028, 2025-06-01, 140000.00",
            "2030, 2025-06-01, 140000.00",
            "2026, 2026-03-15, 67500.00",
            "2027, 2027-03-15, 91666.70",
            "2027, 2027-03-31, 91666.70",
            "2027, 2027-12-31, 9166.67",
            "2027, 2027-01-02, 110000.00",
            "2028, 2028-01-02, 140000.00",
            "2028, 2028-07-01, 70000.02",
    })
    void limit(int year, LocalDate openingDate, String expected) {
        assertThat(MeiLimits.limitFor(year, openingDate).toPlainString()).isEqualTo(expected);
    }

    @Test
    @DisplayName("cada vigência traz anual, mensal, lei e data de conferência")
    void sourceAndValues() {
        MeiLimits.Limit current = MeiLimits.forYear(2026);
        MeiLimits.Limit next = MeiLimits.forYear(2027);

        assertThat(current.monthly()).isEqualByComparingTo(new BigDecimal("6750.00"));
        assertThat(current.law()).contains("LC 123/2006");
        assertThat(next.annual()).isEqualByComparingTo(new BigDecimal("110000.00"));
        assertThat(next.monthly()).isEqualByComparingTo(new BigDecimal("9166.67"));
        assertThat(next.law()).contains("LC 238/2026");
        assertThat(next.checkedOn()).isEqualTo(LocalDate.of(2026, 12, 23));
        assertThat(MeiLimits.forYear(2028).monthly()).isEqualByComparingTo(new BigDecimal("11666.67"));
    }
}
