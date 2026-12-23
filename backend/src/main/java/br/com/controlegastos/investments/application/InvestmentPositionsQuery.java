package br.com.controlegastos.investments.application;

import br.com.controlegastos.identity.application.AuthenticationService;
import br.com.controlegastos.investments.domain.CdbPosition;
import br.com.controlegastos.investments.domain.CdiRates;
import br.com.controlegastos.investments.infrastructure.CdbPositionRepository;
import br.com.controlegastos.investments.infrastructure.CdiRatePeriodRepository;
import br.com.controlegastos.investments.infrastructure.StockLotRepository;
import br.com.controlegastos.shared.money.Money;
import java.time.LocalDate;
import java.util.List;
import org.springframework.modulith.NamedInterface;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Leitura das posições do titular autenticado, consumida só pelos relatórios (ADR-0047). */
@Service
@NamedInterface("positions")
public class InvestmentPositionsQuery {

    private final StockLotRepository lots;
    private final CdbPositionRepository cdbs;
    private final CdiRatePeriodRepository cdiPeriods;
    private final AuthenticationService authentication;

    InvestmentPositionsQuery(StockLotRepository lots, CdbPositionRepository cdbs, CdiRatePeriodRepository cdiPeriods,
                             AuthenticationService authentication) {
        this.lots = lots;
        this.cdbs = cdbs;
        this.cdiPeriods = cdiPeriods;
        this.authentication = authentication;
    }

    public record StockPurchase(String ticker, Money cost, LocalDate purchaseDate) {
    }

    /** Valores brutos estimados nas duas datas pedidas; antes do início, o principal. */
    public record CdbHolding(Money principal, LocalDate startDate, LocalDate maturityDate,
                             Money estimatedAtFrom, Money estimatedAtTo) {
    }

    @Transactional(readOnly = true)
    public List<StockPurchase> stockPurchases() {
        return lots.findListing(authentication.currentUserId()).stream()
                .map(lot -> new StockPurchase(lot.ticker(), lot.acquisitionCost(), lot.purchaseDate()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<CdbHolding> cdbHoldings(LocalDate from, LocalDate to) {
        CdiRates rates = new CdiRates(cdiPeriods.findAll());
        return cdbs.findListing(authentication.currentUserId()).stream()
                .map(position -> holding(position, from, to, rates))
                .toList();
    }

    private static CdbHolding holding(CdbPosition position, LocalDate from, LocalDate to, CdiRates rates) {
        return new CdbHolding(position.principal(), position.startDate(), position.maturityDate(),
                position.estimatedValue(from, rates), position.estimatedValue(to, rates));
    }
}
