package br.com.controlegastos.investments.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Degraus reais do CDI (SGS 12, BCB), os mesmos do seed da V30. */
public final class RealCdiRates {

    private static final String[][] STEPS = {
        {"2023-01-01", "0.050788"}, {"2023-08-03", "0.049037"}, {"2023-09-21", "0.047279"},
        {"2023-11-03", "0.045513"}, {"2023-12-14", "0.043739"}, {"2024-02-01", "0.041957"},
        {"2024-03-21", "0.040168"}, {"2024-05-09", "0.039270"}, {"2024-09-19", "0.040168"},
        {"2024-11-07", "0.041957"}, {"2024-12-12", "0.045513"}, {"2025-01-30", "0.049037"},
        {"2025-03-20", "0.052531"}, {"2025-05-08", "0.054266"}, {"2025-06-20", "0.055131"},
        {"2026-03-19", "0.054266"}, {"2026-04-30", "0.053400"}, {"2026-06-18", "0.052531"},
        {"2026-08-06", "0.051660"}, {"2026-09-17", "0.050788"},
    };

    private RealCdiRates() {
    }

    public static CdiRates all() {
        return new CdiRates(java.util.Arrays.stream(STEPS)
                .map(s -> new CdiRatePeriod(LocalDate.parse(s[0]), new BigDecimal(s[1])))
                .toList());
    }

    public static CdiRates of(String... dateAndValue) {
        var periods = new java.util.ArrayList<CdiRatePeriod>();
        for (int i = 0; i < dateAndValue.length; i += 2) {
            periods.add(new CdiRatePeriod(LocalDate.parse(dateAndValue[i]), new BigDecimal(dateAndValue[i + 1])));
        }
        return new CdiRates(List.copyOf(periods));
    }
}
