package br.com.controlegastos.business.web;

import br.com.controlegastos.business.application.BusinessProfileService;
import br.com.controlegastos.business.application.BusinessRevenueService;
import br.com.controlegastos.business.application.DasService;
import br.com.controlegastos.business.domain.BudgetMode;
import br.com.controlegastos.business.domain.BusinessProfile;
import br.com.controlegastos.business.domain.BusinessRevenue;
import br.com.controlegastos.business.domain.BusinessType;
import br.com.controlegastos.shared.money.Money;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/business")
class BusinessController {

    private final BusinessProfileService profiles;
    private final BusinessRevenueService revenues;
    private final DasService das;

    BusinessController(BusinessProfileService profiles, BusinessRevenueService revenues, DasService das) {
        this.profiles = profiles;
        this.revenues = revenues;
        this.das = das;
    }

    @GetMapping("/profile")
    BusinessProfileResponse profile() {
        return BusinessProfileResponse.from(profiles.current());
    }

    @PutMapping("/profile")
    BusinessProfileResponse save(@RequestBody BusinessProfileRequest request) {
        if (request.type() == null) throw new IllegalArgumentException("Informe o tipo do negócio");
        return BusinessProfileResponse.from(profiles.save(request.type(),
                request.openingDate() == null ? null : date(request.openingDate()), request.budgetMode()));
    }

    @DeleteMapping("/profile")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deactivate() {
        profiles.deactivate();
    }

    @GetMapping("/revenues")
    BusinessRevenueListResponse list(@RequestParam(required = false) Integer year) {
        return new BusinessRevenueListResponse(revenues.list(year).stream().map(BusinessRevenueResponse::from).toList());
    }

    @PostMapping("/revenues")
    @ResponseStatus(HttpStatus.CREATED)
    @ApiResponse(responseCode = "201")
    BusinessRevenueResponse register(@RequestBody BusinessRevenueRequest request) {
        if (request.receivedOn() == null) throw new IllegalArgumentException("Informe a data de recebimento");
        return BusinessRevenueResponse.from(revenues.register(money(request.amount()), request.description(),
                date(request.receivedOn())));
    }

    @DeleteMapping("/revenues/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@PathVariable UUID id) {
        revenues.remove(id);
    }

    @GetMapping("/revenues/summary")
    BusinessSummaryResponse summary(@RequestParam(required = false) Integer year) {
        BusinessRevenueService.Summary summary = revenues.summary(year);
        return new BusinessSummaryResponse(summary.year(), BusinessMoney.of(summary.revenue()),
                BusinessMoney.of(summary.limit()), summary.percent(), BusinessMoney.of(summary.remaining()),
                summary.law(), summary.checkedOn() == null ? null : summary.checkedOn().toString());
    }

    @GetMapping("/das")
    DasListResponse das() {
        return new DasListResponse(das.list().stream()
                .map(item -> new DasItem(item.competence().toString(), item.dueDate().toString(), item.paid()))
                .toList());
    }

    @PutMapping("/das/{competence}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void markPaid(@PathVariable String competence) {
        das.setPaid(month(competence), true);
    }

    @DeleteMapping("/das/{competence}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unmarkPaid(@PathVariable String competence) {
        das.setPaid(month(competence), false);
    }

    private static LocalDate date(String raw) {
        try {
            return LocalDate.parse(raw);
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException("A data deve usar o formato YYYY-MM-DD", exception);
        }
    }

    private static YearMonth month(String raw) {
        try {
            return YearMonth.parse(raw);
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException("A competência deve usar o formato YYYY-MM", exception);
        }
    }

    private static Money money(BusinessMoney money) {
        if (money == null || money.amount() == null || !"BRL".equals(money.currency())
                || !money.amount().matches("^\\d{1,17}\\.\\d{2}$")) {
            throw new IllegalArgumentException("Informe o valor em BRL com duas casas decimais");
        }
        return Money.brl(money.amount());
    }

    record BusinessMoney(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, pattern = "^\\d{1,17}\\.\\d{2}$") String amount,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, allowableValues = "BRL") String currency) {
        static BusinessMoney of(Money money) {
            return money == null ? null : new BusinessMoney(money.toPlainString(), money.currency());
        }
    }

    record BusinessProfileRequest(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BusinessType type,
            @Schema(nullable = true, format = "date") String openingDate,
            @Schema(nullable = true) BudgetMode budgetMode) {
    }

    record BusinessProfileResponse(BusinessType type, @Schema(nullable = true) String openingDate,
                                   BudgetMode budgetMode) {
        static BusinessProfileResponse from(BusinessProfile profile) {
            return new BusinessProfileResponse(profile.type(),
                    profile.openingDate() == null ? null : profile.openingDate().toString(), profile.budgetMode());
        }
    }

    record BusinessRevenueRequest(BusinessMoney amount, String description, String receivedOn) {
    }

    record BusinessRevenueResponse(UUID id, BusinessMoney amount, String description, String receivedOn) {
        static BusinessRevenueResponse from(BusinessRevenue revenue) {
            return new BusinessRevenueResponse(revenue.id(), BusinessMoney.of(revenue.amount()),
                    revenue.description(), revenue.receivedOn().toString());
        }
    }

    record BusinessRevenueListResponse(List<BusinessRevenueResponse> items) {
    }

    record BusinessSummaryResponse(int year, BusinessMoney revenue,
                                   @Schema(nullable = true) BusinessMoney limit,
                                   @Schema(nullable = true) BigDecimal percent,
                                   @Schema(nullable = true) BusinessMoney remaining,
                                   @Schema(nullable = true) String law,
                                   @Schema(nullable = true) String checkedOn) {
    }

    record DasItem(String competence, String dueDate, boolean paid) {
    }

    record DasListResponse(List<DasItem> items) {
    }
}
