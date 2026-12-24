package br.com.controlegastos.investments.web;

import br.com.controlegastos.investments.application.PortfolioReturnsService;
import io.swagger.v3.oas.annotations.Operation;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/investments/returns")
class PortfolioReturnsController {

    private final PortfolioReturnsService service;

    PortfolioReturnsController(PortfolioReturnsService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(description = "Rendimento (Dietz modificado) de ações, FIIs e Fiagros nos meses encerrados, "
            + "em percentual, com o CDI do mesmo período. Excluir um lançamento de um mês já registrado no "
            + "histórico distorce o rendimento daquele mês.")
    ReturnsResponse returns() {
        return new ReturnsResponse(service.yearly().stream().map(year -> new YearReturnResponse(
                year.year(), percent(year.returnPct()), month(year.fromMonth()), month(year.toMonth()),
                percent(year.cdi()),
                year.months().stream().map(m -> new MonthReturnResponse(m.result().month().toString(),
                        percent(m.result().returnPct()),
                        m.result().reason() == null ? null : m.result().reason().name(), percent(m.cdi())))
                        .toList()))
                .toList());
    }

    private static String percent(BigDecimal value) {
        return value == null ? null : value.toPlainString();
    }

    private static String month(YearMonth value) {
        return value == null ? null : value.toString();
    }

    record ReturnsResponse(List<YearReturnResponse> years) {
    }

    record YearReturnResponse(int year, String returnPct, String fromMonth, String toMonth, String cdi,
                              List<MonthReturnResponse> months) {
    }

    record MonthReturnResponse(String month, String returnPct, String reason, String cdi) {
    }
}
