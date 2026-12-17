package br.com.controlegastos.investments.domain;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Percentual do CDI em percentual com exatamente duas casas, de 0.01 a 300.00 (ADR-0039).
 * {@code 110.00} equivale a 110% do CDI; ao contrário de {@link AnnualRate}, não é decimal.
 */
public record CdiPercent(BigDecimal value) {

    private static final int SCALE = 2;
    private static final BigDecimal MAX = new BigDecimal("300.00");
    private static final String INVALID = "O percentual do CDI deve ser positivo, até 300.00, com exatamente duas casas decimais";

    public CdiPercent {
        Objects.requireNonNull(value, "O percentual do CDI é obrigatório");
        if (value.scale() != SCALE || value.signum() <= 0 || value.compareTo(MAX) > 0) {
            throw new IllegalArgumentException(INVALID);
        }
    }

    public static CdiPercent of(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("O percentual do CDI é obrigatório");
        }
        final BigDecimal parsed;
        try {
            parsed = new BigDecimal(raw);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("O percentual do CDI deve ser um decimal válido", exception);
        }
        if (!parsed.toPlainString().equals(raw.strip())) {
            throw new IllegalArgumentException(INVALID);
        }
        return new CdiPercent(parsed);
    }

    public String toPlainString() {
        return value.toPlainString();
    }
}
