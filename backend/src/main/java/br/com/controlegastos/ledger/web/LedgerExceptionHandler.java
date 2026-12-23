package br.com.controlegastos.ledger.web;

import br.com.controlegastos.ledger.application.LedgerEntryNotFoundException;
import br.com.controlegastos.ledger.application.SuggestionNotFoundException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

// Precede o handler genérico de identity, que trataria o 404 como erro interno.
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice
class LedgerExceptionHandler {

    @ExceptionHandler(SuggestionNotFoundException.class)
    ProblemDetail suggestionNotFound() {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND,
                "A sugestão não está mais disponível. Recarregue a lista.");
        p.setTitle("Sugestão não encontrada");
        p.setProperty("code", "SUBSCRIPTION_SUGGESTION_NOT_FOUND");
        return p;
    }

    @ExceptionHandler(LedgerEntryNotFoundException.class)
    ProblemDetail entryNotFound(LedgerEntryNotFoundException ex) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "Lançamento não encontrado");
        p.setTitle("Lançamento não encontrado");
        p.setProperty("code", "LEDGER_ENTRY_NOT_FOUND");
        return p;
    }
}
