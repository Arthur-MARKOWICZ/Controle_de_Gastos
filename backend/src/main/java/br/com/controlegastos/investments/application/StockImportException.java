package br.com.controlegastos.investments.application;

/** Recusa do arquivo ou do pedido inteiro; a mensagem vai para o titular e não carrega dados da planilha. */
public class StockImportException extends RuntimeException {

    public StockImportException(String message) {
        super(message);
    }
}
