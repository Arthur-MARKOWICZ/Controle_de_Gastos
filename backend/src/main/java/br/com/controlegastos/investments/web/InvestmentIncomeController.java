package br.com.controlegastos.investments.web;

import br.com.controlegastos.investments.application.IncomeSummaryService;
import br.com.controlegastos.investments.application.InvestmentIncomeService;
import br.com.controlegastos.investments.application.InvestmentIncomeView;
import br.com.controlegastos.investments.application.NetAccess;
import br.com.controlegastos.investments.domain.B3Ticker;
import br.com.controlegastos.investments.domain.IncomeType;
import br.com.controlegastos.investments.domain.InvestmentIncome;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/v1/investments/incomes")
class InvestmentIncomeController {

    private final InvestmentIncomeService service;
    private final NetAccess access;

    private final IncomeSummaryService summaries;

    InvestmentIncomeController(InvestmentIncomeService service, NetAccess access, IncomeSummaryService summaries) {
        this.service = service;
        this.access = access;
        this.summaries = summaries;
    }

    @GetMapping("/summary")
    IncomeSummaryResponse summary() {
        var summary = summaries.summarize();
        return new IncomeSummaryResponse(MoneyJson.Dto.of(summary.total()),
                summary.tickers().stream().map(t -> new TickerIncomeResponse(t.ticker(),
                        MoneyJson.Dto.of(t.total()), percent(t.yieldOnCost()), percent(t.yieldOnValue()))).toList(),
                summary.months().entrySet().stream().map(m -> new IncomeMonthResponse(m.getKey().toString(),
                        MoneyJson.Dto.of(m.getValue()))).toList(),
                MoneyJson.Dto.of(summary.nextTwelveMonths()), true);
    }

    private static String percent(BigDecimal value) {
        return value == null ? null : value.toPlainString();
    }

    @GetMapping
    List<IncomeResponse> list() {
        boolean net = access.allowed();
        return service.list().stream().map(view -> IncomeResponse.from(view, net)).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    IncomeResponse create(@RequestBody JsonNode body) {
        var command = new InvestmentIncomeService.Command(B3Ticker.of(JsonFields.string(body, "ticker")),
                JsonFields.required(body, "type", IncomeType.class), JsonFields.date(body, "paymentDate"),
                MoneyJson.required(body, "grossAmount"));
        return IncomeResponse.from(service.register(command), access.allowed());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable UUID id) {
        service.delete(id);
    }

    record IncomeSummaryResponse(MoneyJson.Dto total, List<TickerIncomeResponse> tickers,
                                 List<IncomeMonthResponse> months, MoneyJson.Dto nextTwelveMonths,
                                 @Schema(description = "Sempre verdadeiro: média dos últimos 12 meses, "
                                         + "sem amortizações") boolean estimate) {
    }

    record TickerIncomeResponse(String ticker, MoneyJson.Dto total,
                                @Schema(description = "Proventos recebidos pelo titular em 12 meses sobre o custo "
                                        + "da posição, em %. Não é o dividend yield de mercado.") String yieldOnCost,
                                @Schema(description = "Proventos recebidos pelo titular em 12 meses sobre o valor "
                                        + "atual da posição, em %. Não é o dividend yield de mercado.")
                                String yieldOnValue) {
    }

    record IncomeMonthResponse(String month, MoneyJson.Dto total) {
    }

    record IncomeResponse(UUID id, String ticker, String type, String paymentDate, MoneyJson.Dto grossAmount,
                          MoneyJson.Dto incomeTax, MoneyJson.Dto netAmount) {

        static IncomeResponse from(InvestmentIncomeView view, boolean net) {
            InvestmentIncome income = view.income();
            return new IncomeResponse(income.id(), income.ticker(), income.type().name(),
                    income.paymentDate().toString(), MoneyJson.Dto.of(income.grossAmount()),
                    net ? MoneyJson.Dto.of(view.incomeTax()) : null,
                    net ? MoneyJson.Dto.of(income.grossAmount().subtract(view.incomeTax())) : null);
        }
    }
}
