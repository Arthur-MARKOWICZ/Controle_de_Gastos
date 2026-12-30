package br.com.controlegastos.envelopes.domain;

public class UnsupportedCurrencyException extends RuntimeException {

    public UnsupportedCurrencyException() {
        super("Moeda não suportada");
    }
}
