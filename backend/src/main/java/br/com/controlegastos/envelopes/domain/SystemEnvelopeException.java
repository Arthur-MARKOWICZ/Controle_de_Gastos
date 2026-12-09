package br.com.controlegastos.envelopes.domain;

/** A verba de sistema (ex.: "Sem categoria") não aceita edição, arquivamento nem participantes. */
public class SystemEnvelopeException extends RuntimeException {

    public SystemEnvelopeException(String message) {
        super(message);
    }
}
