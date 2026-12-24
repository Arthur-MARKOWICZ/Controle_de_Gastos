package br.com.controlegastos.investments.web;

import br.com.controlegastos.investments.application.PortfolioCdbPosition;
import br.com.controlegastos.investments.application.PortfolioStockLotDetail;
import br.com.controlegastos.investments.application.PortfolioStockPosition;
import br.com.controlegastos.investments.application.PortfolioSummary;
import br.com.controlegastos.investments.application.PortfolioSummaryService;
import br.com.controlegastos.shared.money.Money;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/investments/summary")
class PortfolioSummaryController {

    private final PortfolioSummaryService service;

    PortfolioSummaryController(PortfolioSummaryService service) {
        this.service = service;
    }

    @GetMapping
    SummaryResponse summarize() {
        return SummaryResponse.from(service.summarize());
    }

    // nome próprio: o SummaryResponse do ledger colidia no springdoc e escondia estes campos
    @Schema(name = "PortfolioSummaryResponse")
    record SummaryResponse(
            boolean complete,
            MoneyJson.Dto totalCost,
            MoneyJson.Dto totalCurrent,
            MoneyJson.Dto totalPnl,
            List<StockResponse> stocks,
            List<CdbResponse> cdbs,
            MoneyJson.Dto totalNet,
            MoneyJson.Dto totalIncome,
            List<StockResponse> fiis,
            List<StockResponse> fiagros,
            List<TreasuryResponse> treasuries,
            List<SavingsResponse> savings) {

        static SummaryResponse from(PortfolioSummary summary) {
            boolean net = summary.totalNet() != null;
            return new SummaryResponse(
                    summary.complete(),
                    MoneyJson.Dto.of(summary.totalCost()),
                    MoneyJson.Dto.of(summary.totalCurrent()),
                    MoneyJson.Dto.of(summary.totalPnl()),
                    stockResponses(summary.stocks(), summary.totalCurrent()),
                    summary.cdbs().stream().map(CdbResponse::from).toList(),
                    JsonFields.moneyOrNull(summary.totalNet()),
                    MoneyJson.Dto.of(summary.totalIncome()),
                    stockResponses(summary.fiis(), summary.totalCurrent()),
                    stockResponses(summary.fiagros(), summary.totalCurrent()),
                    summary.treasuries().stream().map(view -> TreasuryResponse.from(view, net)).toList(),
                    summary.savings().stream().map(view -> SavingsResponse.from(view, net)).toList());
        }
    }

    private static List<StockResponse> stockResponses(List<PortfolioStockPosition> positions, Money totalCurrent) {
        return positions.stream().map(position -> StockResponse.from(position, totalCurrent)).toList();
    }

    record StockResponse(
            String ticker,
            long quantity,
            MoneyJson.Dto averagePrice,
            MoneyJson.Dto acquisitionCost,
            MoneyJson.Dto currentValue,
            MoneyJson.Dto pnl,
            Instant quotedAt,
            List<LotResponse> lots,
            String allocationPct) {

        static StockResponse from(PortfolioStockPosition position, Money totalCurrent) {
            return new StockResponse(
                    position.ticker(),
                    position.quantity(),
                    MoneyJson.Dto.of(position.averagePrice()),
                    MoneyJson.Dto.of(position.acquisitionCost()),
                    moneyOrNull(position.currentValue()),
                    moneyOrNull(position.pnl()),
                    position.quotedAt(),
                    position.lots().stream().map(LotResponse::from).toList(),
                    allocation(position.currentValue(), totalCurrent));
        }
    }

    /** Valor atual do ativo sobre o total atual da carteira, em %. */
    private static String allocation(Money value, Money total) {
        if (value == null || total.compareTo(Money.zero()) == 0) return null;
        return value.amount().movePointRight(2).divide(total.amount(), 2, RoundingMode.HALF_EVEN).toPlainString();
    }

    record LotResponse(
            UUID id,
            long quantity,
            MoneyJson.Dto unitPrice,
            MoneyJson.Dto acquisitionCost,
            String purchaseDate,
            MoneyJson.Dto currentValue,
            MoneyJson.Dto pnl) {

        static LotResponse from(PortfolioStockLotDetail lot) {
            return new LotResponse(
                    lot.id(),
                    lot.quantity(),
                    MoneyJson.Dto.of(lot.unitPrice()),
                    MoneyJson.Dto.of(lot.acquisitionCost()),
                    lot.purchaseDate().toString(),
                    moneyOrNull(lot.currentValue()),
                    moneyOrNull(lot.pnl()));
        }
    }

    record CdbResponse(
            UUID id,
            MoneyJson.Dto principal,
            String indexer,
            String cdiPercent,
            MoneyJson.Dto estimatedValue,
            MoneyJson.Dto pnl,
            String product,
            MoneyJson.Dto iof,
            MoneyJson.Dto incomeTax,
            MoneyJson.Dto netValue) {

        static CdbResponse from(PortfolioCdbPosition position) {
            NetResponse net = NetResponse.of(position.estimatedValue(), position.taxes(), true);
            return new CdbResponse(
                    position.id(),
                    MoneyJson.Dto.of(position.principal()),
                    position.indexer().name(),
                    position.cdiPercent() == null ? null : position.cdiPercent().toPlainString(),
                    MoneyJson.Dto.of(position.estimatedValue()),
                    MoneyJson.Dto.of(position.pnl()),
                    position.product().name(), net.iof(), net.incomeTax(), net.netValue());
        }
    }

    private static MoneyJson.Dto moneyOrNull(Money money) {
        return money == null ? null : MoneyJson.Dto.of(money);
    }
}
