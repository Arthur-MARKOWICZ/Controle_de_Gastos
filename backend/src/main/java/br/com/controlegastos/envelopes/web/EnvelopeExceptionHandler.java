package br.com.controlegastos.envelopes.web;

import br.com.controlegastos.envelopes.application.BudgetSplitIncomeMissingException;
import br.com.controlegastos.envelopes.application.BudgetSplitStaleException;
import br.com.controlegastos.envelopes.application.CurrencyLockedException;
import br.com.controlegastos.envelopes.application.CurrencyMismatchException;
import br.com.controlegastos.envelopes.application.EnvelopeForbiddenException;
import br.com.controlegastos.envelopes.application.EnvelopeNotFoundException;
import br.com.controlegastos.envelopes.domain.AllocationExceedsIncomeException;
import br.com.controlegastos.envelopes.domain.GoalResetNotAllowedException;
import br.com.controlegastos.envelopes.domain.SystemEnvelopeException;
import br.com.controlegastos.envelopes.domain.UnsupportedCurrencyException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice
class EnvelopeExceptionHandler {

    @ExceptionHandler(EnvelopeNotFoundException.class)
    ProblemDetail notFound(EnvelopeNotFoundException ex) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
        p.setTitle("Verba não encontrada");
        p.setProperty("code", "ENVELOPE_NOT_FOUND");
        return p;
    }

    @ExceptionHandler(EnvelopeForbiddenException.class)
    ProblemDetail forbidden(EnvelopeForbiddenException ex) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, ex.getMessage());
        p.setTitle("Operação não permitida");
        p.setProperty("code", "FORBIDDEN");
        return p;
    }

    @ExceptionHandler(SystemEnvelopeException.class)
    ProblemDetail systemEnvelope(SystemEnvelopeException ex) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
        p.setTitle("Verba de sistema");
        p.setProperty("code", "SYSTEM_ENVELOPE_IMMUTABLE");
        return p;
    }

    @ExceptionHandler(GoalResetNotAllowedException.class)
    ProblemDetail goalReset(GoalResetNotAllowedException ex) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
        p.setTitle("Nada pendente a reiniciar");
        p.setProperty("code", "GOAL_RESET_NOT_ALLOWED");
        return p;
    }

    @ExceptionHandler(AllocationExceedsIncomeException.class)
    ProblemDetail allocation(AllocationExceedsIncomeException ex) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
        p.setTitle("Alocação excede a renda");
        p.setProperty("code", "allocation.exceeds_income");
        p.setProperty("excess", ex.excess().toPlainString());
        p.setProperty("currency", ex.excess().currency());
        return p;
    }

    @ExceptionHandler(UnsupportedCurrencyException.class)
    ProblemDetail unsupportedCurrency(UnsupportedCurrencyException ex) {
        return problem(HttpStatus.BAD_REQUEST, "CURRENCY_NOT_SUPPORTED", "Moeda não suportada", ex.getMessage());
    }

    @ExceptionHandler(CurrencyMismatchException.class)
    ProblemDetail currencyMismatch(CurrencyMismatchException ex) {
        return problem(HttpStatus.BAD_REQUEST, "CURRENCY_MISMATCH", "Moeda diferente da verba", ex.getMessage());
    }

    @ExceptionHandler(CurrencyLockedException.class)
    ProblemDetail currencyLocked(CurrencyLockedException ex) {
        return problem(HttpStatus.CONFLICT, "CURRENCY_LOCKED", "Moeda travada", ex.getMessage());
    }

    @ExceptionHandler(BudgetSplitStaleException.class)
    ProblemDetail budgetSplitStale(BudgetSplitStaleException ex) {
        return problem(HttpStatus.CONFLICT, "BUDGET_SPLIT_STALE", "O disponível mudou", ex.getMessage());
    }

    @ExceptionHandler(BudgetSplitIncomeMissingException.class)
    ProblemDetail budgetSplitIncomeMissing(BudgetSplitIncomeMissingException ex) {
        return problem(HttpStatus.NOT_FOUND, "INCOME_NOT_CONFIGURED", "Renda não configurada", ex.getMessage());
    }

    private static ProblemDetail problem(HttpStatus status, String code, String title, String detail) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(status, detail);
        p.setTitle(title);
        p.setProperty("code", code);
        return p;
    }
}
