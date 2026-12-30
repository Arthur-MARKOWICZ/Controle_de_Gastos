package br.com.controlegastos.sharing.web;

import br.com.controlegastos.envelopes.application.EnvelopeForbiddenException;
import br.com.controlegastos.envelopes.application.EnvelopeService;
import br.com.controlegastos.envelopes.domain.EnvelopeCurrency;
import br.com.controlegastos.envelopes.domain.SplitMode;
import br.com.controlegastos.shared.money.Money;
import br.com.controlegastos.sharing.application.ExpenseApprovalService;
import br.com.controlegastos.sharing.application.SharingRulesService;
import br.com.controlegastos.sharing.application.SplitService;
import br.com.controlegastos.sharing.domain.PendingExpense;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

/** Regras, consentimento, divisão, acerto e aprovação de gastos das verbas compartilhadas (ADR-0041). */
@RestController
@RequestMapping("/api/v1/envelopes/{envelopeId}")
class SharedEnvelopeController {

    private final SharingRulesService rules;
    private final SplitService split;
    private final ExpenseApprovalService approvals;
    private final EnvelopeService envelopes;

    SharedEnvelopeController(SharingRulesService rules, SplitService split, ExpenseApprovalService approvals,
                             EnvelopeService envelopes) {
        this.envelopes = envelopes;
        this.rules = rules;
        this.split = split;
        this.approvals = approvals;
    }

    @GetMapping("/sharing-rules")
    RulesResponse getRules(@PathVariable UUID envelopeId) {
        return RulesResponse.from(rules.rules(envelopeId));
    }

    @PutMapping("/sharing-rules")
    RulesResponse putRules(@PathVariable UUID envelopeId, @RequestBody JsonNode body) {
        if (body == null || !body.has("splitMode") || !body.get("splitMode").isString()) {
            throw new IllegalArgumentException("Informe o modo de divisão");
        }
        SplitMode mode = SplitMode.valueOf(body.get("splitMode").asString());
        return RulesResponse.from(rules.update(envelopeId, mode, SharingJson.optionalDecimal(body, "approvalThreshold")));
    }

    @GetMapping("/participants/me/income-consent")
    ConsentResponse getConsent(@PathVariable UUID envelopeId) {
        var consent = rules.consent(envelopeId);
        return new ConsentResponse(consent.useInSplit(), consent.showAmount());
    }

    @PutMapping("/participants/me/income-consent")
    ConsentResponse putConsent(@PathVariable UUID envelopeId, @RequestBody JsonNode body) {
        var consent = rules.updateConsent(envelopeId, flag(body, "useInSplit"), flag(body, "showAmount"));
        return new ConsentResponse(consent.useInSplit(), consent.showAmount());
    }

    /** Ninguém consente pela renda de outra pessoa: o caminho existe só para responder 403 explícito. */
    @PutMapping("/participants/{userId}/income-consent")
    void consentOnBehalf(@PathVariable UUID envelopeId, @PathVariable UUID userId) {
        throw new EnvelopeForbiddenException("Somente o próprio titular consente o uso da própria renda");
    }

    @GetMapping("/split")
    SplitResponse getSplit(@PathVariable UUID envelopeId, @RequestParam String month) {
        SplitService.SplitView view = split.split(envelopeId, YearMonth.parse(month));
        return new SplitResponse(view.percentage(), view.shares().stream()
                .map(share -> new ShareResponse(share.userId(), SharingJson.text(share.share()),
                        SharingJson.text(share.income())))
                .toList());
    }

    @GetMapping("/settlement")
    SettlementResponse getSettlement(
            @PathVariable UUID envelopeId,
            @Parameter(description = "Opcional só em viagem: sem from e to, o acerto cobre a viagem inteira")
            @RequestParam(required = false) String from,
            @Parameter(description = "Opcional só em viagem, junto com from")
            @RequestParam(required = false) String to) {
        SplitService.SettlementView view = split.settlement(envelopeId,
                from == null ? null : LocalDate.parse(from), to == null ? null : LocalDate.parse(to));
        return new SettlementResponse(view.currency(),
                view.balances().stream().map(balance -> new BalanceResponse(balance.userId(),
                        balance.paid().toPlainString(), balance.fairShare().toPlainString(),
                        balance.balance().toPlainString())).toList(),
                view.transfers().stream().map(transfer -> new TransferResponse(transfer.from(), transfer.to(),
                        transfer.amount().toPlainString())).toList());
    }

    @PostMapping("/settlement/payments")
    @ResponseStatus(HttpStatus.CREATED)
    @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @io.swagger.v3.oas.annotations.media.Content(
            schema = @Schema(implementation = PaymentBody.class)))
    PaymentResponse postPayment(@PathVariable UUID envelopeId, @RequestBody JsonNode body) {
        if (body == null || !body.has("payerId") || !body.get("payerId").isString()) {
            throw new IllegalArgumentException("Informe o pagador");
        }
        UUID payerId = UUID.fromString(body.get("payerId").asString());
        Money amount = SharingJson.requiredDecimal(body, "amount");
        EnvelopeCurrency currency = split.registerPayment(envelopeId, payerId, amount, optionalDate(body, "from"),
                optionalDate(body, "to"));
        return new PaymentResponse(payerId, amount.toPlainString(), currency);
    }

    @GetMapping("/approvals")
    ApprovalListResponse listApprovals(@PathVariable UUID envelopeId) {
        List<PendingExpense> items = approvals.list(envelopeId);
        EnvelopeCurrency currency = envelopes.currencyOf(envelopeId);
        return new ApprovalListResponse(items.stream().map(item -> ApprovalResponse.from(item, currency)).toList());
    }

    @PostMapping("/approvals/{id}/approve")
    ApprovalResponse approveExpense(@PathVariable UUID envelopeId, @PathVariable UUID id) {
        return ApprovalResponse.from(approvals.approve(envelopeId, id), envelopes.currencyOf(envelopeId));
    }

    @PostMapping("/approvals/{id}/reject")
    ApprovalResponse rejectExpense(@PathVariable UUID envelopeId, @PathVariable UUID id) {
        return ApprovalResponse.from(approvals.reject(envelopeId, id), envelopes.currencyOf(envelopeId));
    }

    private static LocalDate optionalDate(JsonNode body, String field) {
        if (!body.has(field) || body.get(field).isNull()) return null;
        if (!body.get(field).isString()) throw new IllegalArgumentException("O campo " + field + " deve ser uma data");
        return LocalDate.parse(body.get(field).asString());
    }

    private static boolean flag(JsonNode body, String field) {
        if (body == null || !body.has(field) || !body.get(field).isBoolean()) {
            throw new IllegalArgumentException("O campo " + field + " é obrigatório");
        }
        return body.get(field).asBoolean();
    }

    private static final String DECIMAL = "^\\d{1,17}\\.\\d{2}$";

    record RulesResponse(@Schema(allowableValues = {"EQUAL", "INCOME_PROPORTIONAL"}) String splitMode,
                         @Schema(nullable = true, pattern = DECIMAL) String approvalThreshold) {
        static RulesResponse from(SharingRulesService.Rules view) {
            return new RulesResponse(view.splitMode().name(), SharingJson.text(view.approvalThreshold()));
        }
    }

    record ConsentResponse(boolean useInSplit, boolean showAmount) {
    }

    record ShareResponse(UUID userId, @Schema(pattern = DECIMAL) String share,
                         @Schema(nullable = true, pattern = DECIMAL) String income) {
    }

    record SplitResponse(@Schema(nullable = true) String percentage, List<ShareResponse> shares) {
    }

    record BalanceResponse(UUID userId, @Schema(pattern = DECIMAL) String paid,
                           @Schema(pattern = DECIMAL) String fairShare, String balance) {
    }

    record TransferResponse(UUID from, UUID to, @Schema(pattern = DECIMAL) String amount) {
    }

    record SettlementResponse(EnvelopeCurrency currency, List<BalanceResponse> balances, List<TransferResponse> transfers) {
    }

    // Só documentação do contrato (ADR-0037): a leitura continua manual via JsonNode.
    record PaymentBody(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID payerId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, pattern = DECIMAL) String amount,
            @Schema(nullable = true, format = "date", description = "Início do período; padrão: mês corrente ou, em viagem, a viagem inteira") String from,
            @Schema(nullable = true, format = "date", description = "Fim do período; padrão: mês corrente ou, em viagem, a viagem inteira") String to) {}

    record PaymentResponse(UUID payerId, @Schema(pattern = DECIMAL) String amount, EnvelopeCurrency currency) {
    }

    record MoneyDto(@Schema(pattern = DECIMAL) String amount, EnvelopeCurrency currency) {
    }

    record ApprovalResponse(UUID id, UUID requesterId, MoneyDto amount, @Schema(nullable = true) String description,
                            String occurredAt,
                            @Schema(allowableValues = {"PENDING", "APPROVED", "REJECTED"}) String status) {
        static ApprovalResponse from(PendingExpense pending, EnvelopeCurrency currency) {
            return new ApprovalResponse(pending.id(), pending.requesterId(),
                    new MoneyDto(pending.amount().toPlainString(), currency),
                    pending.description(), pending.occurredAt().toString(), pending.status().name());
        }
    }

    record ApprovalListResponse(List<ApprovalResponse> items) {
    }
}
