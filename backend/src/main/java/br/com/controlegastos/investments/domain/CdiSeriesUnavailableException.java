package br.com.controlegastos.investments.domain;

/** Tabela da série do CDI vazia: não há data mínima para um CDB CDI (ADR-0039). */
public class CdiSeriesUnavailableException extends IllegalStateException {

    public CdiSeriesUnavailableException() {
        super("A série do CDI está vazia");
    }
}
