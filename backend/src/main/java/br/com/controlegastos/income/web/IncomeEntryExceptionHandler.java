package br.com.controlegastos.income.web;

import br.com.controlegastos.income.domain.IncomeEntryNotFoundException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = IncomeEntryController.class)
class IncomeEntryExceptionHandler {

    @ExceptionHandler(IncomeEntryNotFoundException.class)
    ProblemDetail notFound(IncomeEntryNotFoundException exception) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, exception.getMessage());
        problem.setTitle("Renda extra não encontrada");
        problem.setProperty("code", "INCOME_ENTRY_NOT_FOUND");
        return problem;
    }
}
