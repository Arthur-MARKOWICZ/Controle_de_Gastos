package br.com.controlegastos.investments.application;

import br.com.controlegastos.identity.application.AuthenticationService;
import br.com.controlegastos.investments.domain.AnnualRate;
import br.com.controlegastos.investments.domain.CdbPosition;
import br.com.controlegastos.investments.domain.CdiPercent;
import br.com.controlegastos.investments.domain.CdiRates;
import br.com.controlegastos.investments.domain.FixedIncomeProduct;
import br.com.controlegastos.investments.domain.Indexer;
import br.com.controlegastos.investments.infrastructure.CdbPositionRepository;
import br.com.controlegastos.investments.infrastructure.CdiRatePeriodRepository;
import br.com.controlegastos.shared.money.Money;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Posições de CDB (prefixado ou % do CDI), sempre do titular autenticado (ADR-0034). */
@Service
public class CdbPositionService {

    private static final ZoneId SAO_PAULO = ZoneId.of("America/Sao_Paulo");

    private final CdbPositionRepository positions;
    private final CdiRatePeriodRepository cdiPeriods;
    private final AuthenticationService authentication;
    private final Clock clock;

    public CdbPositionService(CdbPositionRepository positions, CdiRatePeriodRepository cdiPeriods,
                              AuthenticationService authentication, Clock clock) {
        this.positions = positions;
        this.cdiPeriods = cdiPeriods;
        this.authentication = authentication;
        this.clock = clock;
    }

    /** {@code annualRate} só no PREFIXED; {@code cdiPercent} só no CDI. */
    public record Command(Money principal, Indexer indexer, AnnualRate annualRate, CdiPercent cdiPercent,
                          LocalDate startDate, LocalDate maturityDate, FixedIncomeProduct product) {

        public Command(Money principal, Indexer indexer, AnnualRate annualRate, CdiPercent cdiPercent,
                       LocalDate startDate, LocalDate maturityDate) {
            this(principal, indexer, annualRate, cdiPercent, startDate, maturityDate, FixedIncomeProduct.CDB);
        }
    }

    @Transactional
    public CdbPositionView register(Command command) {
        LocalDate today = todayInSaoPaulo();
        CdiRates rates = loadRates();
        UUID owner = authentication.currentUserId();
        CdbPosition position = command.indexer() == Indexer.CDI
                ? CdbPosition.registerCdi(owner, command.principal(), command.cdiPercent(),
                        command.startDate(), command.maturityDate(), rates, today, clock.instant())
                : CdbPosition.register(owner, command.principal(), command.annualRate(),
                        command.startDate(), command.maturityDate(), today, clock.instant());
        return CdbPositionView.of(positions.save(position.as(command.product())), today, rates);
    }

    @Transactional(readOnly = true)
    public List<CdbPositionView> list() {
        LocalDate today = todayInSaoPaulo();
        CdiRates rates = loadRates();
        return positions.findListing(authentication.currentUserId()).stream()
                .map(position -> CdbPositionView.of(position, today, rates))
                .toList();
    }

    @Transactional
    public void delete(UUID id) {
        CdbPosition position = positions.findByIdAndOwnerId(id, authentication.currentUserId())
                .orElseThrow(CdbPositionNotFoundException::new);
        positions.delete(position);
    }

    private CdiRates loadRates() {
        return new CdiRates(cdiPeriods.findAll());
    }

    private LocalDate todayInSaoPaulo() {
        return LocalDate.now(clock.withZone(SAO_PAULO));
    }
}
