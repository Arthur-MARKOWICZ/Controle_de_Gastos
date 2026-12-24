package br.com.controlegastos.investments.application;

import br.com.controlegastos.identity.application.AuthenticationService;
import br.com.controlegastos.investments.domain.AssetType;
import br.com.controlegastos.investments.domain.B3Ticker;
import br.com.controlegastos.investments.domain.StockLot;
import br.com.controlegastos.investments.domain.InsufficientPositionException;
import br.com.controlegastos.investments.domain.StockPosition;
import br.com.controlegastos.investments.domain.StockSale;
import br.com.controlegastos.investments.infrastructure.StockLotRepository;
import br.com.controlegastos.investments.infrastructure.StockQuoteRepository;
import br.com.controlegastos.investments.infrastructure.StockSaleRepository;
import br.com.controlegastos.shared.money.Money;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.stream.Collectors;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Lotes de ativos da B3, sempre do titular autenticado (ADR-0034). */
@Service
public class StockLotService {

    private static final ZoneId SAO_PAULO = ZoneId.of("America/Sao_Paulo");

    private final StockLotRepository lots;
    private final StockQuoteRepository quotes;
    private final AuthenticationService authentication;
    private final Clock clock;
    private final StockSaleRepository sales;

    public StockLotService(StockLotRepository lots, StockQuoteRepository quotes,
                           AuthenticationService authentication, Clock clock, StockSaleRepository sales) {
        this.lots = lots;
        this.quotes = quotes;
        this.authentication = authentication;
        this.clock = clock;
        this.sales = sales;
    }

    public record Command(B3Ticker ticker, long quantity, Money unitPrice, LocalDate purchaseDate,
                          AssetType assetType) {

        public Command(B3Ticker ticker, long quantity, Money unitPrice, LocalDate purchaseDate) {
            this(ticker, quantity, unitPrice, purchaseDate, AssetType.STOCK);
        }
    }

    /** Grava o lote e devolve a cotação já gravada do ticker; nunca consulta o provedor. */
    @Transactional
    public StockLotView register(Command command) {
        LocalDate today = LocalDate.now(clock.withZone(SAO_PAULO));
        StockLot lot = StockLot.register(authentication.currentUserId(), command.ticker(), command.quantity(),
                command.unitPrice(), command.purchaseDate(), today, clock.instant());
        StockLot saved = lots.save(lot.as(command.assetType()));
        return new StockLotView(saved, quotes.findById(saved.ticker()).orElse(null),
                sales.findByOwnerIdAndTicker(saved.ownerId(), saved.ticker()));
    }

    /** Lotes do titular com a última cotação de cada ticker, lidas numa única consulta. */
    @Transactional(readOnly = true)
    public List<StockLotView> list() {
        UUID ownerId = authentication.currentUserId();
        List<StockLot> listing = lots.findListing(ownerId);
        if (listing.isEmpty()) return List.of();
        return StockLotView.of(listing, quotes.findAllById(
                        listing.stream().map(StockLot::ticker).collect(Collectors.toSet())),
                sales.findListing(ownerId));
    }

    /** A classe é do ativo: muda todos os lotes do titular naquele ticker (ADR-0052). */
    @Transactional
    public void changeAssetType(B3Ticker ticker, AssetType assetType) {
        List<StockLot> owned = lots.findByOwnerIdAndTicker(authentication.currentUserId(), ticker.value());
        if (owned.isEmpty()) throw new StockLotNotFoundException();
        owned.forEach(lot -> lot.as(assetType));
    }

    @Transactional
    public void delete(UUID id) {
        UUID ownerId = authentication.currentUserId();
        lots.lockImport(StockSaleService.positionLock(ownerId));
        StockLot lot = lots.findByIdAndOwnerId(id, ownerId).orElseThrow(StockLotNotFoundException::new);
        List<StockSale> sold = sales.findByOwnerIdAndTicker(ownerId, lot.ticker());
        if (!sold.isEmpty()) {
            try {
                StockPosition.replay(lots.findByOwnerIdAndTicker(ownerId, lot.ticker()).stream()
                        .filter(other -> !other.id().equals(id)).toList(), sold);
            } catch (InsufficientPositionException shortfall) {
                throw new LotBackingSaleException();
            }
        }
        lots.delete(lot);
    }
}
