package br.com.controlegastos.envelopes.application;

public class CurrencyLockedException extends RuntimeException {

    public CurrencyLockedException() {
        super("A moeda da viagem não pode mudar depois do primeiro gasto");
    }
}
