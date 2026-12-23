package br.com.controlegastos.business.application;

import br.com.controlegastos.business.domain.BusinessProfile;
import br.com.controlegastos.business.domain.BusinessType;
import br.com.controlegastos.business.events.DasDue;
import br.com.controlegastos.business.infrastructure.BusinessProfileRepository;
import br.com.controlegastos.business.infrastructure.DasPayments;
import br.com.controlegastos.identity.application.PremiumAccess;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Do dia 15 ao 20 publica a competência anterior não paga; repetir é seguro, o alerta é único. */
@Component
public class DasReminder {

    private static final Logger LOG = LoggerFactory.getLogger(DasReminder.class);
    private static final LocalTime RUN_AT = LocalTime.of(9, 0);

    private final BusinessProfileRepository profiles;
    private final DasPayments payments;
    private final PremiumAccess premium;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate transactions;
    private final Clock clock;

    DasReminder(BusinessProfileRepository profiles, DasPayments payments, PremiumAccess premium,
                ApplicationEventPublisher events, TransactionTemplate transactions, Clock clock) {
        this.profiles = profiles;
        this.payments = payments;
        this.premium = premium;
        this.events = events;
        this.transactions = transactions;
        this.clock = clock;
    }

    /** Recupera a execução perdida do dia; uma falha aqui não impede a aplicação de subir. */
    @EventListener(ApplicationReadyEvent.class)
    public void publishOnStartup() {
        if (LocalTime.now(clock.withZone(BusinessProfileService.BUSINESS_ZONE)).isBefore(RUN_AT)) return;
        try {
            publishDueReminders();
        } catch (RuntimeException failure) {
            LOG.warn("Lembrete do DAS no arranque falhou ({}); o job diário tentará de novo",
                    failure.getClass().getSimpleName());
        }
    }

    @Scheduled(cron = "0 0 9 * * *", zone = "America/Sao_Paulo")
    public void publishDueReminders() {
        LocalDate today = LocalDate.now(clock.withZone(BusinessProfileService.BUSINESS_ZONE));
        YearMonth competence = YearMonth.from(today).minusMonths(1);
        LocalDate dueDate = DasService.dueDate(competence);
        if (today.getDayOfMonth() < 15 || today.isAfter(dueDate)) return;
        // Os eventos só chegam aos ouvintes se publicados dentro de uma transação.
        transactions.executeWithoutResult(status -> profiles.findByTypeAndActiveTrue(BusinessType.MEI).stream()
                .filter(profile -> !YearMonth.from(profile.openingDate()).isAfter(competence))
                .map(BusinessProfile::ownerId)
                .filter(owner -> premium.isAllowed(owner) && !payments.paid(owner).contains(competence))
                .forEach(owner -> events.publishEvent(new DasDue(owner, competence, dueDate))));
    }
}
