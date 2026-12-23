package br.com.controlegastos.ledger.web;

import br.com.controlegastos.ledger.application.LedgerEntryNotFoundException;
import br.com.controlegastos.ledger.application.StatementImportException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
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

    @ExceptionHandler(StatementImportException.class)
    ProblemDetail invalidStatement(StatementImportException ex) {
        return problem(HttpStatus.BAD_REQUEST, "IMPORT_INVALID", "Arquivo inválido", ex.getMessage());
    }

    // Global: o limite de multipart estoura antes de haver um controller escolhido.
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ProblemDetail fileTooLarge() {
        return problem(HttpStatus.CONTENT_TOO_LARGE, "IMPORT_TOO_LARGE", "Arquivo grande demais",
                "O arquivo deve ter no máximo 512 KB");
    }

    @ExceptionHandler({MultipartException.class, MissingServletRequestPartException.class})
    ProblemDetail invalidUpload() {
        return problem(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Requisição inválida", "Envie um arquivo.");
    }

    private ProblemDetail problem(HttpStatus status, String code, String title, String detail) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(status, detail);
        p.setTitle(title);
        p.setProperty("code", code);
        return p;
    }
}
