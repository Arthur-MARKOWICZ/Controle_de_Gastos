package br.com.controlegastos.investments.web;

import br.com.controlegastos.investments.application.InvestmentNotFoundException;
import br.com.controlegastos.investments.application.SavingsSeriesUnavailableException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = {TreasuryController.class, SavingsDepositController.class,
        InvestmentIncomeController.class, ComparisonController.class,
        StockSaleController.class})
class ExpandedPortfolioExceptionHandler {

    @ExceptionHandler(InvestmentNotFoundException.class)
    ProblemDetail notFound() {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "Item não encontrado");
        problem.setTitle("Item não encontrado");
        problem.setProperty("code", "INVESTMENT_NOT_FOUND");
        return problem;
    }

    @ExceptionHandler(SavingsSeriesUnavailableException.class)
    ProblemDetail savingsUnavailable() {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.SERVICE_UNAVAILABLE, "A série da poupança não está disponível no momento");
        problem.setTitle("Série da poupança indisponível");
        problem.setProperty("code", "SAVINGS_SERIES_UNAVAILABLE");
        return problem;
    }
}
