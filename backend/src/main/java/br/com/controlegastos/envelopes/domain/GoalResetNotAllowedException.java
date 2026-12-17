package br.com.controlegastos.envelopes.domain;

/** A meta não tem pendente positivo a reiniciar (ou já foi reiniciada neste mês). */
public class GoalResetNotAllowedException extends RuntimeException {

    public GoalResetNotAllowedException(String message) {
        super(message);
    }
}
