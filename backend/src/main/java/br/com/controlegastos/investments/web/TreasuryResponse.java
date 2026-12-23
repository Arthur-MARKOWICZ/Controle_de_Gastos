package br.com.controlegastos.investments.web;

import br.com.controlegastos.investments.application.TreasuryPositionView;
import br.com.controlegastos.investments.domain.TreasuryPosition;
import java.util.UUID;

record TreasuryResponse(UUID id, String type, String maturityDate, String quantity, MoneyJson.Dto unitPrice,
                        MoneyJson.Dto cost, String purchaseDate, MoneyJson.Dto currentValue, String priceDate,
                        MoneyJson.Dto pnl, MoneyJson.Dto iof, MoneyJson.Dto incomeTax, MoneyJson.Dto netValue) {

    static TreasuryResponse from(TreasuryPositionView view, boolean net) {
        TreasuryPosition position = view.position();
        NetResponse taxes = NetResponse.of(view.currentValue(), view.taxes(), net);
        return new TreasuryResponse(position.id(), position.type().name(), position.maturityDate().toString(),
                position.quantity().toPlainString(), MoneyJson.Dto.of(position.unitPrice()),
                MoneyJson.Dto.of(position.cost()), position.purchaseDate().toString(),
                JsonFields.moneyOrNull(view.currentValue()),
                view.priceDate() == null ? null : view.priceDate().toString(),
                JsonFields.moneyOrNull(view.pnl()), taxes.iof(), taxes.incomeTax(), taxes.netValue());
    }
}
