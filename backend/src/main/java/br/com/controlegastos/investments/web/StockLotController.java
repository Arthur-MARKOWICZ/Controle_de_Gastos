package br.com.controlegastos.investments.web;

import br.com.controlegastos.investments.application.StockLotService;
import br.com.controlegastos.investments.application.StockLotView;
import br.com.controlegastos.investments.domain.AssetType;
import br.com.controlegastos.investments.domain.B3Ticker;
import br.com.controlegastos.investments.domain.StockLot;
import br.com.controlegastos.investments.domain.StockQuote;
import br.com.controlegastos.shared.money.Money;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/v1/investments/stocks")
class StockLotController {

    private final StockLotService service;

    StockLotController(StockLotService service) {
        this.service = service;
    }

    @GetMapping
    List<StockLotResponse> list() {
        return service.list().stream().map(StockLotResponse::from).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    StockLotResponse create(@RequestBody JsonNode body) {
        return StockLotResponse.from(service.register(command(body)));
    }

    @PutMapping("/tickers/{ticker}/asset-type")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changeAssetType(@PathVariable String ticker, @RequestBody JsonNode body) {
        service.changeAssetType(B3Ticker.of(ticker), JsonFields.required(body, "assetType", AssetType.class));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable UUID id) {
        service.delete(id);
    }

    static StockLotService.Command command(JsonNode body) {
        if (!body.has("ticker") || !body.get("ticker").isString()) throw new IllegalArgumentException("O campo ticker é obrigatório");
        if (!body.has("quantity") || !body.get("quantity").isIntegralNumber() || !body.get("quantity").canConvertToLong()) {
            throw new IllegalArgumentException("O campo quantity deve ser um inteiro");
        }
        if (!body.has("purchaseDate") || !body.get("purchaseDate").isString()) {
            throw new IllegalArgumentException("O campo purchaseDate é obrigatório");
        }
        LocalDate purchaseDate;
        try {
            purchaseDate = LocalDate.parse(body.get("purchaseDate").asString());
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException("O campo purchaseDate deve ser uma data ISO", exception);
        }
        return new StockLotService.Command(B3Ticker.of(body.get("ticker").asString()), body.get("quantity").asLong(),
                MoneyJson.required(body, "unitPrice"), purchaseDate,
                JsonFields.choice(body, "assetType", AssetType.STOCK));
    }

    /** {@code currentQuote} e {@code currentValue} vêm sempre, nulos quando o ticker ainda não tem cotação. */
    record StockLotResponse(UUID id, String ticker, long quantity, MoneyJson.Dto unitPrice,
                            MoneyJson.Dto acquisitionCost, String purchaseDate, String createdAt,
                            QuoteDto currentQuote, MoneyJson.Dto currentValue, String assetType) {
        static StockLotResponse from(StockLotView view) {
            StockLot lot = view.lot();
            Money currentValue = view.currentValue();
            return new StockLotResponse(lot.id(), lot.ticker(), lot.quantity(), MoneyJson.Dto.of(lot.unitPrice()),
                    MoneyJson.Dto.of(lot.acquisitionCost()), lot.purchaseDate().toString(), lot.createdAt().toString(),
                    QuoteDto.of(view.quote()), currentValue == null ? null : MoneyJson.Dto.of(currentValue),
                    lot.assetType().name());
        }
    }

    record QuoteDto(MoneyJson.Dto price, String quotedAt) {
        static QuoteDto of(StockQuote quote) {
            return quote == null ? null : new QuoteDto(MoneyJson.Dto.of(quote.price()), quote.quotedAt().toString());
        }
    }
}
