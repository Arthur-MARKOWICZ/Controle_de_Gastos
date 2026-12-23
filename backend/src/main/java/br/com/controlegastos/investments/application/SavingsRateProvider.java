package br.com.controlegastos.investments.application;

import java.time.LocalDate;

public interface SavingsRateProvider {

    /** Rendimento mensal (% ao mês) por data de início, no intervalo de no máximo 10 anos. */
    CdiSeriesResult fetchSavings(LocalDate from, LocalDate to);
}
