package br.com.controlegastos.investments.web;

import br.com.controlegastos.investments.application.NetAccess;
import br.com.controlegastos.investments.application.SavingsDepositService;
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
@RequestMapping("/api/v1/investments/savings-deposits")
class SavingsDepositController {

    private final SavingsDepositService service;
    private final NetAccess access;

    SavingsDepositController(SavingsDepositService service, NetAccess access) {
        this.service = service;
        this.access = access;
    }

    @GetMapping
    List<SavingsResponse> list() {
        boolean net = access.allowed();
        return service.list().stream().map(view -> SavingsResponse.from(view, net)).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    SavingsResponse create(@RequestBody JsonNode body) {
        return SavingsResponse.from(
                service.register(MoneyJson.required(body, "amount"), JsonFields.date(body, "depositDate")),
                access.allowed());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable UUID id) {
        service.delete(id);
    }
}
