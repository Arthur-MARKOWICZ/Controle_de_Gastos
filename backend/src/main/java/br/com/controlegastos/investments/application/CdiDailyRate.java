package br.com.controlegastos.investments.application;

import java.math.BigDecimal;
import java.time.LocalDate;

/** CDI diário em percentual, como o BCB publica (ex.: 0.050788) para um dia útil. */
public record CdiDailyRate(LocalDate date, BigDecimal dailyPercent) {
}
