package br.com.controlegastos.investments.application;

import br.com.controlegastos.identity.application.AuthenticationService;
import br.com.controlegastos.investments.domain.AssetType;
import br.com.controlegastos.investments.domain.CdbPosition;
import br.com.controlegastos.investments.domain.CdiRates;
import br.com.controlegastos.investments.domain.FixedIncomeProduct;
import br.com.controlegastos.investments.domain.IncomeTaxRules;
import br.com.controlegastos.investments.domain.SavingsRate;
import br.com.controlegastos.investments.domain.SavingsYield;
import br.com.controlegastos.investments.domain.StockLot;
import br.com.controlegastos.investments.domain.StockPosition;
import br.com.controlegastos.investments.domain.StockSale;
import br.com.controlegastos.investments.infrastructure.CdbPositionRepository;
import br.com.controlegastos.investments.infrastructure.CdiRatePeriodRepository;
import br.com.controlegastos.investments.infrastructure.InvestmentIncomeRepository;
import br.com.controlegastos.investments.infrastructure.SavingsDepositRepository;
import br.com.controlegastos.investments.infrastructure.SavingsRateRepository;
import br.com.controlegastos.investments.infrastructure.StockLotRepository;
import br.com.controlegastos.investments.infrastructure.StockSaleRepository;
import br.com.controlegastos.investments.infrastructure.TreasuryPositionRepository;
import br.com.controlegastos.shared.money.Money;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.modulith.NamedInterface;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Leitura das posições do titular autenticado, consumida só pelos relatórios (ADR-0048). */
@Service
@NamedInterface("positions")
public class InvestmentPositionsQuery {

    private final StockLotRepository lots;
    private final CdbPositionRepository cdbs;
    private final CdiRatePeriodRepository cdiPeriods;
    private final TreasuryPositionRepository treasuries;
    private final SavingsDepositRepository savings;
    private final SavingsRateRepository savingsRates;
    private final InvestmentIncomeRepository proceeds;
    private final AuthenticationService authentication;
    private final StockSaleRepository sales;

    InvestmentPositionsQuery(StockLotRepository lots, CdbPositionRepository cdbs, CdiRatePeriodRepository cdiPeriods,
                             TreasuryPositionRepository treasuries, SavingsDepositRepository savings,
                             SavingsRateRepository savingsRates, InvestmentIncomeRepository proceeds,
                             AuthenticationService authentication, StockSaleRepository sales) {
        this.lots = lots;
        this.cdbs = cdbs;
        this.cdiPeriods = cdiPeriods;
        this.treasuries = treasuries;
        this.savings = savings;
        this.savingsRates = savingsRates;
        this.proceeds = proceeds;
        this.authentication = authentication;
        this.sales = sales;
    }

    /** Custo, pelo preço médio, do que ainda estava em carteira na data. */
    public record StockHolding(String ticker, AssetType assetType, Money cost) {
    }

    /**
     * CDB, LCI ou LCA. Valores brutos estimados nas duas datas pedidas; antes do início, o principal.
     * {@code taxExempt} só vale para LCI e LCA.
     */
    public record CdbHolding(String product, boolean taxExempt, Money principal, LocalDate startDate,
                             LocalDate maturityDate, Money estimatedAtFrom, Money estimatedAtTo) {
    }

    /** {@code type}: PREFIXED, SELIC ou IPCA. */
    public record TreasuryPurchase(String type, LocalDate maturityDate, LocalDate purchaseDate, BigDecimal quantity,
                                   Money cost) {
    }

    /** Saldos estimados nas duas datas pedidas; antes do depósito, o valor depositado. */
    public record SavingsHolding(LocalDate depositDate, Money balanceAtFrom, Money balanceAtTo) {
    }

    /** {@code type}: DIVIDEND, JCP, FII_INCOME ou AMORTIZATION. */
    public record Proceed(LocalDate paymentDate, String ticker, String type, Money grossAmount) {
    }

    /** Compras menos vendas até {@code at}, inclusive; posição zerada não aparece. */
    @Transactional(readOnly = true)
    public List<StockHolding> stockHoldings(LocalDate at) {
        UUID ownerId = authentication.currentUserId();
        List<StockLot> listing = lots.findListing(ownerId);
        Map<String, List<StockSale>> sold = sales.findListing(ownerId).stream()
                .collect(Collectors.groupingBy(StockSale::ticker));
        // Ticker com venda fica inteiro na classe do primeiro lote, como no resumo da carteira.
        Map<String, AssetType> firstClass = listing.stream().collect(Collectors.toMap(
                StockLot::ticker, StockLot::assetType, (first, later) -> first));
        return listing.stream()
                .filter(lot -> !lot.purchaseDate().isAfter(at))
                .collect(Collectors.groupingBy(lot -> Map.entry(lot.ticker(),
                        sold.containsKey(lot.ticker()) ? firstClass.get(lot.ticker()) : lot.assetType())))
                .entrySet().stream()
                .map(group -> new StockHolding(group.getKey().getKey(), group.getKey().getValue(),
                        StockPosition.replay(group.getValue(), sold.getOrDefault(group.getKey().getKey(), List.of())
                                .stream().filter(sale -> !sale.saleDate().isAfter(at)).toList()).acquisitionCost()))
                .filter(holding -> holding.cost().compareTo(Money.zero()) > 0)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<CdbHolding> cdbHoldings(LocalDate from, LocalDate to) {
        CdiRates rates = new CdiRates(cdiPeriods.findAll());
        return cdbs.findListing(authentication.currentUserId()).stream()
                .map(position -> holding(position, from, to, rates))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<TreasuryPurchase> treasuryPurchases() {
        return treasuries.findListing(authentication.currentUserId()).stream()
                .map(position -> new TreasuryPurchase(position.type().name(), position.maturityDate(),
                        position.purchaseDate(), position.quantity(), position.cost()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<SavingsHolding> savingsHoldings(LocalDate from, LocalDate to) {
        Map<LocalDate, BigDecimal> byStart = savingsRates.findAll().stream()
                .collect(Collectors.toMap(SavingsRate::startDate, SavingsRate::monthlyPercent));
        return savings.findListing(authentication.currentUserId()).stream()
                .map(d -> new SavingsHolding(d.depositDate(),
                        SavingsYield.balance(d.amount(), d.depositDate(), from, byStart),
                        SavingsYield.balance(d.amount(), d.depositDate(), to, byStart)))
                .toList();
    }

    /** Proventos pagos entre as duas datas, inclusive, em ordem de pagamento. */
    @Transactional(readOnly = true)
    public List<Proceed> proceeds(LocalDate from, LocalDate to) {
        return proceeds.findListing(authentication.currentUserId()).stream()
                .filter(p -> !p.paymentDate().isBefore(from) && !p.paymentDate().isAfter(to))
                .map(p -> new Proceed(p.paymentDate(), p.ticker(), p.type().name(), p.grossAmount()))
                .toList();
    }

    private static CdbHolding holding(CdbPosition position, LocalDate from, LocalDate to, CdiRates rates) {
        return new CdbHolding(position.product().name(),
                position.product() != FixedIncomeProduct.CDB && IncomeTaxRules.lciLcaExempt(position.startDate()),
                position.principal(), position.startDate(), position.maturityDate(),
                position.estimatedValue(from, rates), position.estimatedValue(to, rates));
    }
}
