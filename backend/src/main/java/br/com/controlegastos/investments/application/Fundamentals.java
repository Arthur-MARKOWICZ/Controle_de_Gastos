package br.com.controlegastos.investments.application;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Indicadores de um ativo na data de referência do provedor. Percentuais vêm em % (12.3 = 12,3%);
 * o que o provedor não informa é nulo.
 */
public record Fundamentals(LocalDate referenceDate, BigDecimal referencePrice, BigDecimal lpa, BigDecimal vpa,
                           BigDecimal dividendYield, BigDecimal roe, BigDecimal roic, BigDecimal grossMargin,
                           BigDecimal ebitdaMargin, BigDecimal netMargin, BigDecimal netDebtEbitda,
                           BigDecimal debtEquity, BigDecimal evEbitda, BigDecimal vacancy) {
}
