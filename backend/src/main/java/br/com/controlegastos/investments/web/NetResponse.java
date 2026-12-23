package br.com.controlegastos.investments.web;

import br.com.controlegastos.investments.domain.IncomeTaxRules.Taxes;
import br.com.controlegastos.shared.money.Money;

/** IOF, IR e líquido de um valor; tudo nulo sem premium ou sem valor atual. */
record NetResponse(MoneyJson.Dto iof, MoneyJson.Dto incomeTax, MoneyJson.Dto netValue) {

    static NetResponse of(Money value, Taxes taxes, boolean allowed) {
        if (!allowed || value == null || taxes == null) return new NetResponse(null, null, null);
        return new NetResponse(MoneyJson.Dto.of(taxes.iof()), MoneyJson.Dto.of(taxes.incomeTax()),
                MoneyJson.Dto.of(value.subtract(taxes.total())));
    }
}
