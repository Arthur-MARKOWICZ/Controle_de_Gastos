package br.com.controlegastos.business.application;

import br.com.controlegastos.business.domain.BusinessProfile;
import br.com.controlegastos.business.domain.BusinessRevenue;
import br.com.controlegastos.business.domain.BusinessType;
import br.com.controlegastos.business.domain.MeiLimits;
import br.com.controlegastos.business.events.MeiLimitReached;
import br.com.controlegastos.business.infrastructure.BusinessRevenueRepository;
import br.com.controlegastos.shared.money.Money;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BusinessRevenueService {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    /** {@code limit}, {@code percent} e {@code remaining} são nulos sem limite (autônomo ou antes da abertura). */
    public record Summary(int year, Money revenue, Money limit, BigDecimal percent, Money remaining,
                          String law, LocalDate checkedOn) {
    }

    private final BusinessRevenueRepository revenues;
    private final BusinessProfileService profiles;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    BusinessRevenueService(BusinessRevenueRepository revenues, BusinessProfileService profiles,
                           ApplicationEventPublisher events, Clock clock) {
        this.revenues = revenues;
        this.profiles = profiles;
        this.events = events;
        this.clock = clock;
    }

    @Transactional
    public BusinessRevenue register(Money amount, String description, LocalDate receivedOn) {
        BusinessProfile profile = profiles.active(profiles.requirePremium());
        BusinessRevenue saved = revenues.saveAndFlush(
                new BusinessRevenue(profile.ownerId(), amount, description, receivedOn, clock.instant()));
        publishLimitBand(profile, receivedOn.getYear());
        return saved;
    }

    /** {@code year} nulo usa o ano atual em America/Sao_Paulo. */
    @Transactional(readOnly = true)
    public List<BusinessRevenue> list(Integer year) {
        BusinessProfile profile = profiles.active(profiles.requirePremium());
        return ofYear(profile.ownerId(), year(year));
    }

    @Transactional
    public void remove(UUID id) {
        BusinessProfile profile = profiles.active(profiles.requirePremium());
        revenues.findActiveById(id, profile.ownerId())
                .orElseThrow(() -> new BusinessNotFoundException("BUSINESS_REVENUE_NOT_FOUND",
                        "Receita não encontrada"))
                .remove(clock.instant());
    }

    @Transactional(readOnly = true)
    public Summary summary(Integer year) {
        BusinessProfile profile = profiles.active(profiles.requirePremium());
        return summarize(profile, year(year));
    }

    private Summary summarize(BusinessProfile profile, int year) {
        Money revenue = ofYear(profile.ownerId(), year).stream()
                .map(BusinessRevenue::amount).reduce(Money.zero(), Money::add);
        if (profile.type() != BusinessType.MEI || year < profile.openingDate().getYear()) {
            return new Summary(year, revenue, null, null, null, null, null);
        }
        MeiLimits.Limit source = MeiLimits.forYear(year);
        Money limit = Money.brl(MeiLimits.limitFor(year, profile.openingDate()));
        // Trunca: 79,999% não pode aparecer como 80%.
        BigDecimal percent = revenue.amount().multiply(HUNDRED).divide(limit.amount(), 2, RoundingMode.DOWN);
        Money remaining = limit.compareTo(revenue) > 0 ? limit.subtract(revenue) : Money.zero();
        return new Summary(year, revenue, limit, percent, remaining, source.law(), source.checkedOn());
    }

    /** Só a faixa mais alta atingida; a unicidade por ano e faixa é do alerta. */
    private void publishLimitBand(BusinessProfile profile, int year) {
        Summary summary = summarize(profile, year);
        if (summary.limit() == null) return;
        BigDecimal scaled = summary.revenue().amount().multiply(HUNDRED);
        for (int threshold : new int[] {100, 80}) {
            if (scaled.compareTo(summary.limit().amount().multiply(BigDecimal.valueOf(threshold))) >= 0) {
                events.publishEvent(new MeiLimitReached(profile.ownerId(), year, threshold));
                return;
            }
        }
    }

    private List<BusinessRevenue> ofYear(UUID ownerId, int year) {
        return revenues.findActive(ownerId, LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31));
    }

    private int year(Integer requested) {
        if (requested == null) return LocalDate.now(clock.withZone(BusinessProfileService.BUSINESS_ZONE)).getYear();
        if (requested < 1900 || requested > 9999) throw new IllegalArgumentException("Ano inválido");
        return requested;
    }
}
