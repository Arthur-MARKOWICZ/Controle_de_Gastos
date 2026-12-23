package br.com.controlegastos.investments.application;

import br.com.controlegastos.identity.application.AuthenticationService;
import br.com.controlegastos.investments.domain.TreasuryPosition;
import br.com.controlegastos.investments.domain.TreasuryPrice;
import br.com.controlegastos.investments.domain.TreasuryType;
import br.com.controlegastos.investments.infrastructure.TreasuryPositionRepository;
import br.com.controlegastos.investments.infrastructure.TreasuryPriceRepository;
import br.com.controlegastos.shared.money.Money;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Catálogo e posições do Tesouro Direto, sempre do titular autenticado. */
@Service
public class TreasuryPositionService {

    private static final ZoneId SAO_PAULO = ZoneId.of("America/Sao_Paulo");

    private final TreasuryPositionRepository positions;
    private final TreasuryPriceRepository prices;
    private final AuthenticationService authentication;
    private final Clock clock;

    public TreasuryPositionService(TreasuryPositionRepository positions, TreasuryPriceRepository prices,
                                   AuthenticationService authentication, Clock clock) {
        this.positions = positions;
        this.prices = prices;
        this.authentication = authentication;
        this.clock = clock;
    }

    public record Command(TreasuryType type, LocalDate maturityDate, BigDecimal quantity, Money unitPrice,
                          LocalDate purchaseDate) {
    }

    /** Só títulos ainda não vencidos podem ser cadastrados. */
    public List<TreasuryPrice> catalog() {
        LocalDate today = today();
        return prices.findAll().stream().filter(price -> price.maturityDate().isAfter(today)).toList();
    }

    @Transactional
    public TreasuryPositionView register(Command command) {
        TreasuryPrice price = catalog().stream()
                .filter(p -> p.type() == command.type() && p.maturityDate().equals(command.maturityDate()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Título fora do catálogo"));
        TreasuryPosition position = TreasuryPosition.register(authentication.currentUserId(), command.type(),
                command.maturityDate(), command.quantity(), command.unitPrice(), command.purchaseDate(),
                today(), clock.instant());
        return TreasuryPositionView.of(positions.save(position), price, today());
    }

    @Transactional(readOnly = true)
    public List<TreasuryPositionView> list() {
        return list(authentication.currentUserId());
    }

    List<TreasuryPositionView> list(UUID ownerId) {
        List<TreasuryPosition> listing = positions.findListing(ownerId);
        if (listing.isEmpty()) return List.of();
        Map<String, TreasuryPrice> byTitle = prices.findAll().stream()
                .collect(Collectors.toMap(p -> p.type().name() + p.maturityDate(), Function.identity()));
        LocalDate today = today();
        return listing.stream()
                .map(p -> TreasuryPositionView.of(p, byTitle.get(p.type().name() + p.maturityDate()), today))
                .toList();
    }

    @Transactional
    public void delete(UUID id) {
        positions.delete(positions.findByIdAndOwnerId(id, authentication.currentUserId())
                .orElseThrow(InvestmentNotFoundException::new));
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(SAO_PAULO));
    }
}
