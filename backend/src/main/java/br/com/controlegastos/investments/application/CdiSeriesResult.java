package br.com.controlegastos.investments.application;

import java.util.List;

/** Resultado fechado da consulta da série do CDI (ADR-0039). */
public sealed interface CdiSeriesResult {

    /** Série em ordem de data, já sem valores inválidos. */
    record Available(List<CdiDailyRate> rates) implements CdiSeriesResult {
    }

    /** Indisponibilidade, erro HTTP ou corpo inválido; o código vai para o log. */
    record Unavailable(String code) implements CdiSeriesResult {
    }
}
