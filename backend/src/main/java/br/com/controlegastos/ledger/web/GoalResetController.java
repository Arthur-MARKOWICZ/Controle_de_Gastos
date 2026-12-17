package br.com.controlegastos.ledger.web;

import br.com.controlegastos.ledger.application.LedgerService;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/envelopes/{id}/reset-goal")
public class GoalResetController {

    private final LedgerService ledger;

    GoalResetController(LedgerService ledger) {
        this.ledger = ledger;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void reset(@PathVariable UUID id) {
        ledger.resetGoal(id);
    }
}
