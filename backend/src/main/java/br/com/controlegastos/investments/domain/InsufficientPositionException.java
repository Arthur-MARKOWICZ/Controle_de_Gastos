package br.com.controlegastos.investments.domain;

/** Alguma venda passaria da quantidade comprada até a sua data. Vira 400. */
public class InsufficientPositionException extends IllegalArgumentException {
    public InsufficientPositionException() {
        super("A quantidade vendida passa da quantidade comprada na data");
    }
}
