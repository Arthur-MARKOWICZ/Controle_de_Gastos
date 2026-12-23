package br.com.controlegastos.investments.web;

import br.com.controlegastos.investments.application.SavingsDepositView;
import br.com.controlegastos.investments.domain.IncomeTaxRules.Taxes;
import br.com.controlegastos.investments.domain.SavingsDeposit;
import java.util.UUID;

record SavingsResponse(UUID id, MoneyJson.Dto amount, String depositDate, MoneyJson.Dto balance,
                       MoneyJson.Dto iof, MoneyJson.Dto incomeTax, MoneyJson.Dto netValue) {

    static SavingsResponse from(SavingsDepositView view, boolean net) {
        SavingsDeposit deposit = view.deposit();
        NetResponse taxes = NetResponse.of(view.balance(), Taxes.NONE, net);
        return new SavingsResponse(deposit.id(), MoneyJson.Dto.of(deposit.amount()),
                deposit.depositDate().toString(), MoneyJson.Dto.of(view.balance()),
                taxes.iof(), taxes.incomeTax(), taxes.netValue());
    }
}
