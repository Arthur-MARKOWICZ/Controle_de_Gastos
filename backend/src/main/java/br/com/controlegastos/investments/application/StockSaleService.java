package br.com.controlegastos.investments.application;

import br.com.controlegastos.identity.application.AuthenticationService;
import br.com.controlegastos.investments.domain.B3Ticker;
import br.com.controlegastos.investments.domain.StockLot;
import br.com.controlegastos.investments.domain.StockPosition;
import br.com.controlegastos.investments.domain.StockSale;
import br.com.controlegastos.investments.infrastructure.StockLotRepository;
import br.com.controlegastos.investments.infrastructure.StockSaleRepository;
import br.com.controlegastos.shared.money.Money;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Vendas do titular autenticado, com preço médio e resultado calculados na leitura (ADR-0053). */
@Service
public class StockSaleService {

    private final StockLotRepository lots;
    private final StockSaleRepository sales;
    private final AuthenticationService authentication;
    private final Clock clock;

    public StockSaleService(StockLotRepository lots, StockSaleRepository sales,
                            AuthenticationService authentication, Clock clock) {
        this.lots = lots;
        this.sales = sales;
        this.authentication = authentication;
        this.clock = clock;
    }

    public record Command(B3Ticker ticker, long quantity, Money unitPrice, LocalDate saleDate) {
    }

    public record View(StockSale sale, StockPosition.SaleResult result) {
    }

    @Transactional
    public View register(Command command) {
        UUID ownerId = authentication.currentUserId();
        StockSale sale = StockSale.register(ownerId, command.ticker(), command.quantity(), command.unitPrice(),
                command.saleDate(), LocalDate.now(clock.withZone(ZoneId.of("America/Sao_Paulo"))), clock.instant());
        // Serializa com outra venda e com a exclusão de lote do mesmo titular.
        lots.lockImport(positionLock(ownerId));
        List<StockSale> ofTicker = new ArrayList<>(sales.findByOwnerIdAndTicker(ownerId, sale.ticker()));
        ofTicker.add(sale);
        var position = StockPosition.replay(lots.findByOwnerIdAndTicker(ownerId, sale.ticker()), ofTicker);
        return new View(sales.save(sale), position.sales().get(sale.id()));
    }

    @Transactional(readOnly = true)
    public List<View> list() {
        UUID ownerId = authentication.currentUserId();
        List<StockSale> listing = sales.findListing(ownerId);
        if (listing.isEmpty()) return List.of();
        Map<String, List<StockLot>> lotsByTicker = lots.findListing(ownerId).stream()
                .collect(Collectors.groupingBy(StockLot::ticker));
        Map<UUID, StockPosition.SaleResult> results = new HashMap<>();
        listing.stream().collect(Collectors.groupingBy(StockSale::ticker)).forEach((ticker, ofTicker) -> results.putAll(
                StockPosition.replay(lotsByTicker.getOrDefault(ticker, List.of()), ofTicker).sales()));
        return listing.stream().map(sale -> new View(sale, results.get(sale.id()))).toList();
    }

    /** Excluir venda nunca deixa outra sem compra. */
    @Transactional
    public void delete(UUID id) {
        sales.delete(sales.findByIdAndOwnerId(id, authentication.currentUserId())
                .orElseThrow(InvestmentNotFoundException::new));
    }

    static String positionLock(UUID ownerId) {
        return "stock-position:" + ownerId;
    }
}
