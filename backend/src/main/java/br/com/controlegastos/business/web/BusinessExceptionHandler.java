package br.com.controlegastos.business.web;

import br.com.controlegastos.business.application.BusinessConflictException;
import br.com.controlegastos.business.application.BusinessNotFoundException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Global: a troca de contexto da verba também recusa por falta de perfil. */
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice
class BusinessExceptionHandler {

    @ExceptionHandler(BusinessConflictException.class)
    ProblemDetail conflict(BusinessConflictException exception) {
        return problem(HttpStatus.CONFLICT, exception.code(), "Operação não permitida", exception.getMessage());
    }

    @ExceptionHandler(BusinessNotFoundException.class)
    ProblemDetail notFound(BusinessNotFoundException exception) {
        return problem(HttpStatus.NOT_FOUND, exception.code(), "Não encontrado", exception.getMessage());
    }

    private static ProblemDetail problem(HttpStatus status, String code, String title, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        problem.setProperty("code", code);
        return problem;
    }
}
