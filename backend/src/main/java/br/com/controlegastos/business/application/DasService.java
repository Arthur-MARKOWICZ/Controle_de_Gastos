package br.com.controlegastos.business.application;

import br.com.controlegastos.business.domain.BusinessProfile;
import br.com.controlegastos.business.domain.BusinessType;
import br.com.controlegastos.business.infrastructure.DasPayments;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Status mensal do DAS do MEI; não calcula valor nem cria gasto. */
@Service
public class DasService {

    private static final int LISTED_MONTHS = 12;

    public record Competence(YearMonth competence, LocalDate dueDate, boolean paid) {
    }

    private final DasPayments payments;
    private final BusinessProfileService profiles;
    private final Clock clock;

    DasService(DasPayments payments, BusinessProfileService profiles, Clock clock) {
        this.payments = payments;
        this.profiles = profiles;
        this.clock = clock;
    }

    /** Vence no dia 20 do mês seguinte (sem expediente, o banco adia; o app usa o dia 20). */
    static LocalDate dueDate(YearMonth competence) {
        return competence.plusMonths(1).atDay(20);
    }

    /** Da mais recente para a mais antiga. */
    @Transactional(readOnly = true)
    public List<Competence> list() {
        BusinessProfile profile = mei();
        Set<YearMonth> paid = payments.paid(profile.ownerId());
        YearMonth opening = YearMonth.from(profile.openingDate());
        YearMonth current = currentMonth();
        List<Competence> items = new ArrayList<>();
        for (YearMonth month = current; !month.isBefore(opening) && items.size() < LISTED_MONTHS;
                month = month.minusMonths(1)) {
            items.add(new Competence(month, dueDate(month), paid.contains(month)));
        }
        return items;
    }

    @Transactional
    public void setPaid(YearMonth competence, boolean paid) {
        BusinessProfile profile = mei();
        if (competence.isAfter(currentMonth()) || competence.isBefore(YearMonth.from(profile.openingDate()))) {
            throw new IllegalArgumentException("Competência fora do período do MEI");
        }
        if (paid) payments.mark(profile.ownerId(), competence, clock.instant());
        else payments.unmark(profile.ownerId(), competence);
    }

    private BusinessProfile mei() {
        BusinessProfile profile = profiles.active(profiles.requirePremium());
        if (profile.type() != BusinessType.MEI) {
            throw new BusinessConflictException("DAS_REQUIRES_MEI", "O DAS vale só para o MEI");
        }
        return profile;
    }

    private YearMonth currentMonth() {
        return YearMonth.now(clock.withZone(BusinessProfileService.BUSINESS_ZONE));
    }
}
