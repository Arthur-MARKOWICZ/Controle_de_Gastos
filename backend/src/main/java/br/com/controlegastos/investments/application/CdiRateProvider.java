package br.com.controlegastos.investments.application;

import java.time.LocalDate;

/** Fonte externa da série diária do CDI (porta do ADR-0039; adaptador do BCB/SGS 12). */
public interface CdiRateProvider {

    /** Série desde {@code from} (inclusive). Nunca lança exceção por falha do provedor. */
    CdiSeriesResult fetchSince(LocalDate from);
}
