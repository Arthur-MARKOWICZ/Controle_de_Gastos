package br.com.controlegastos.investments.web;

import br.com.controlegastos.investments.application.CdbPositionNotFoundException;
import br.com.controlegastos.investments.domain.CdiSeriesUnavailableException;
import br.com.controlegastos.investments.domain.CdiStartBeforeSeriesException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = {CdbPositionController.class, PortfolioSummaryController.class,
        ComparisonController.class})
class CdbPositionExceptionHandler {

    @ExceptionHandler(CdbPositionNotFoundException.class)
    ProblemDetail notFound() {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.NOT_FOUND, "Posição de CDB não encontrada");
        problem.setTitle("Posição de CDB não encontrada");
        problem.setProperty("code", "CDB_POSITION_NOT_FOUND");
        return problem;
    }

    @ExceptionHandler(CdiStartBeforeSeriesException.class)
    ProblemDetail startBeforeSeries(CdiStartBeforeSeriesException exception) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST, "A data de início de um CDB CDI não pode ser anterior a "
                        + exception.earliestStart());
        problem.setTitle("Início anterior à série do CDI");
        problem.setProperty("code", "CDB_CDI_START_BEFORE_SERIES");
        return problem;
    }

    @ExceptionHandler(CdiSeriesUnavailableException.class)
    ProblemDetail seriesUnavailable() {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.SERVICE_UNAVAILABLE, "A série do CDI não está disponível no momento");
        problem.setTitle("Série do CDI indisponível");
        problem.setProperty("code", "CDI_SERIES_UNAVAILABLE");
        return problem;
    }
}
