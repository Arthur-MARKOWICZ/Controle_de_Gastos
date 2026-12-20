package br.com.controlegastos.identity.application;

/** Falha no pareamento; o motivo define o status e o código devolvidos pela API. */
public final class AgentPairingException extends RuntimeException {

    public enum Reason { INVALID, NOT_FOUND, PENDING, SLOW_DOWN, EXPIRED, DENIED, FORBIDDEN }

    private final Reason reason;

    public AgentPairingException(Reason reason) {
        super(reason.name(), null, false, false);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
