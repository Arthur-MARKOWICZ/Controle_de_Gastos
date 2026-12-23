package br.com.controlegastos.investments.web;

import br.com.controlegastos.investments.application.NetAccess;
import br.com.controlegastos.investments.application.TreasuryPositionService;
import br.com.controlegastos.investments.domain.TreasuryType;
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
@RequestMapping("/api/v1/investments")
class TreasuryController {

    private final TreasuryPositionService service;
    private final NetAccess access;

    TreasuryController(TreasuryPositionService service, NetAccess access) {
        this.service = service;
        this.access = access;
    }

    @GetMapping("/treasury-bonds")
    List<TreasuryBondResponse> bonds() {
        return service.catalog().stream()
                .map(p -> new TreasuryBondResponse(p.type().name(), p.maturityDate().toString(),
                        MoneyJson.Dto.of(p.sellPrice()), p.priceDate().toString()))
                .toList();
    }

    @GetMapping("/treasury-positions")
    List<TreasuryResponse> list() {
        boolean net = access.allowed();
        return service.list().stream().map(view -> TreasuryResponse.from(view, net)).toList();
    }

    @PostMapping("/treasury-positions")
    @ResponseStatus(HttpStatus.CREATED)
    TreasuryResponse create(@RequestBody JsonNode body) {
        String quantity = JsonFields.string(body, "quantity");
        if (!quantity.matches("^\\d{1,9}\\.\\d{2}$")) {
            throw new IllegalArgumentException("Quantity deve ter exatamente duas casas decimais");
        }
        var command = new TreasuryPositionService.Command(
                JsonFields.required(body, "type", TreasuryType.class), JsonFields.date(body, "maturityDate"),
                new BigDecimal(quantity), MoneyJson.required(body, "unitPrice"),
                JsonFields.date(body, "purchaseDate"));
        return TreasuryResponse.from(service.register(command), access.allowed());
    }

    @DeleteMapping("/treasury-positions/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable UUID id) {
        service.delete(id);
    }

    record TreasuryBondResponse(String type, String maturityDate, MoneyJson.Dto unitPrice, String priceDate) {
    }
}
