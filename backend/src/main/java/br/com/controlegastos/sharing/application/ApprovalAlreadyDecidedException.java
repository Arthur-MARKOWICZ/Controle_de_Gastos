package br.com.controlegastos.sharing.application;

public class ApprovalAlreadyDecidedException extends RuntimeException {

    public ApprovalAlreadyDecidedException() {
        super("O gasto pendente já foi decidido");
    }
}
