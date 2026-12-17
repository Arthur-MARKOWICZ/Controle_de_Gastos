package br.com.controlegastos.investments.domain;

import java.time.LocalDate;

/** Início de CDB CDI anterior ao primeiro período do CDI conhecido (ADR-0039). */
public class CdiStartBeforeSeriesException extends IllegalArgumentException {

    private final LocalDate earliestStart;

    public CdiStartBeforeSeriesException(LocalDate earliestStart) {
        super("A data de início de um CDB CDI não pode ser anterior a " + earliestStart);
        this.earliestStart = earliestStart;
    }

    public LocalDate earliestStart() {
        return earliestStart;
    }
}
