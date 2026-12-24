package br.com.controlegastos.privacy.web;

import br.com.controlegastos.privacy.application.TitularRightsService;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/privacy")
public class TitularRightsController {

    private final TitularRightsService rights;

    TitularRightsController(TitularRightsService rights) {
        this.rights = rights;
    }

    @GetMapping("/export")
    Map<String, Object> export() {
        return rights.exportCurrentTitular();
    }

    @DeleteMapping("/account")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void erase(@RequestBody EraseAccountRequest body) {
        if (body == null) {
            throw new IllegalArgumentException("Informe a senha ou a prova de reautenticação");
        }
        rights.eraseCurrentTitular(body.password(), body.reauthToken());
    }

    @Schema(name = "EraseAccountRequest", description = "Senha da conta ou prova OAuth de reautenticação; exatamente um dos dois.")
    public record EraseAccountRequest(String password, String reauthToken) {
    }
}
