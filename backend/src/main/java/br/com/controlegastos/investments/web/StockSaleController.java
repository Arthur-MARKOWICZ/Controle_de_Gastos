package br.com.controlegastos.investments.web;

import br.com.controlegastos.investments.application.StockSaleService;
import br.com.controlegastos.investments.domain.B3Ticker;
import br.com.controlegastos.investments.domain.StockSale;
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
@RequestMapping("/api/v1/investments/sales")
class StockSaleController {

    private final StockSaleService service;

    StockSaleController(StockSaleService service) {
        this.service = service;
    }

    @GetMapping
    List<StockSaleResponse> list() {
        return service.list().stream().map(StockSaleResponse::from).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    StockSaleResponse create(@RequestBody JsonNode body) {
        JsonNode quantity = body.path("quantity");
        if (!quantity.isIntegralNumber() || !quantity.canConvertToLong()) {
            throw new IllegalArgumentException("O campo quantity deve ser um inteiro");
        }
        return StockSaleResponse.from(service.register(new StockSaleService.Command(
                B3Ticker.of(JsonFields.string(body, "ticker")), quantity.asLong(),
                MoneyJson.required(body, "unitPrice"), JsonFields.date(body, "saleDate"))));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable UUID id) {
        service.delete(id);
    }

    record StockSaleResponse(UUID id, String ticker, long quantity, MoneyJson.Dto unitPrice, String saleDate,
                             MoneyJson.Dto averagePrice, MoneyJson.Dto realizedResult, String createdAt) {

        static StockSaleResponse from(StockSaleService.View view) {
            StockSale sale = view.sale();
            return new StockSaleResponse(sale.id(), sale.ticker(), sale.quantity(),
                    MoneyJson.Dto.of(sale.unitPrice()), sale.saleDate().toString(),
                    MoneyJson.Dto.of(view.result().averagePrice()), MoneyJson.Dto.of(view.result().realizedResult()),
                    sale.createdAt().toString());
        }
    }
}
