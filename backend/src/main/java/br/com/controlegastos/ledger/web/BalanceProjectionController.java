package br.com.controlegastos.ledger.web;

import br.com.controlegastos.ledger.application.BalanceProjectionService;
import br.com.controlegastos.ledger.application.IncomeRequiredForProjectionException;
import br.com.controlegastos.ledger.domain.BalanceProjection;
import br.com.controlegastos.shared.money.Money;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import tools.jackson.databind.JsonNode;

/** POST porque os ajustes são dados financeiros e não devem ir na query string; nada é gravado (ADR-0042). */
@RestController
@RequestMapping("/api/v1/projections")
class BalanceProjectionController {

    private final BalanceProjectionService projections;

    BalanceProjectionController(BalanceProjectionService projections) {
        this.projections = projections;
    }

    @PostMapping
    @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(schema = @Schema(implementation = ProjectionBody.class)))
    ResponseEntity<ProjectionResponse> project(@RequestBody JsonNode body) {
        if (body == null || !body.isObject()) throw new IllegalArgumentException("Corpo inválido");
        for (var field : body.properties()) {
            if (!field.getKey().equals("cuts") && !field.getKey().equals("extraContributions")) {
                throw new IllegalArgumentException("Campo não permitido: " + field.getKey());
            }
        }
        var result = projections.project(adjustments(body, "cuts"), adjustments(body, "extraContributions"));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new ProjectionResponse(
                result.savedAmount().toPlainString(),
                ScenarioDTO.of(result.baseline()),
                ScenarioDTO.of(result.scenario())));
    }

    private static List<BalanceProjectionService.Adjustment> adjustments(JsonNode body, String field) {
        if (!body.has(field)) return List.of();
        if (!body.get(field).isArray()) throw new IllegalArgumentException("O campo " + field + " deve ser uma lista");
        List<BalanceProjectionService.Adjustment> result = new ArrayList<>();
        for (JsonNode item : body.get(field)) {
            if (!item.isObject() || item.size() != 2 || !item.has("envelopeId") || !item.get("envelopeId").isString()
                    || !item.has("amount") || !item.get("amount").isString()
                    || !item.get("amount").asString().matches("^\\d{1,17}\\.\\d{2}$")) {
                throw new IllegalArgumentException("Cada item de " + field + " deve ter envelopeId e amount com duas casas");
            }
            result.add(new BalanceProjectionService.Adjustment(
                    UUID.fromString(item.get("envelopeId").asString()), Money.brl(item.get("amount").asString())));
        }
        return result;
    }

    // Só documentação do contrato (ADR-0037): a leitura continua manual via JsonNode.
    record AdjustmentBody(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID envelopeId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, pattern = "^\\d{1,17}\\.\\d{2}$") String amount) {}
    record ProjectionBody(List<AdjustmentBody> cuts, List<AdjustmentBody> extraContributions) {}

    record ProjectionResponse(String savedAmount, ScenarioDTO baseline, ScenarioDTO scenario) {}

    record ScenarioDTO(String monthlySurplus, String freeAfterContributions, String balance12, String balance24,
                       List<GoalProjectionDTO> goals) {
        static ScenarioDTO of(BalanceProjection.Scenario scenario) {
            return new ScenarioDTO(scenario.monthlySurplus().toPlainString(),
                    scenario.freeAfterContributions().toPlainString(), scenario.balance12().toPlainString(),
                    scenario.balance24().toPlainString(),
                    scenario.goals().stream().map(goal -> new GoalProjectionDTO(goal.envelopeId(), goal.name(),
                            goal.monthlyContribution().toPlainString(), goal.balance12().toPlainString(),
                            goal.balance24().toPlainString(),
                            goal.reachMonth() == null ? null : goal.reachMonth().toString())).toList());
        }
    }

    record GoalProjectionDTO(UUID envelopeId, String name, String monthlyContribution, String balance12,
                             String balance24, @Schema(nullable = true) String reachMonth) {}
}

@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = BalanceProjectionController.class)
class BalanceProjectionExceptionHandler {

    @ExceptionHandler(IncomeRequiredForProjectionException.class)
    ProblemDetail incomeRequired(IncomeRequiredForProjectionException exception) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
        problem.setTitle("Renda não configurada");
        problem.setProperty("code", "projection.income_required");
        return problem;
    }
}
