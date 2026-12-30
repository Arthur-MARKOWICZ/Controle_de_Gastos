package br.com.controlegastos.envelopes.application;

import org.springframework.modulith.NamedInterface;

/** O valor enviado não está na moeda da verba (ADR-0056). */
@NamedInterface
public class CurrencyMismatchException extends RuntimeException {

    public CurrencyMismatchException() {
        super("A moeda do valor é diferente da moeda da verba. Não há conversão entre moedas.");
    }
}
