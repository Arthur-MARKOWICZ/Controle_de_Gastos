package br.com.controlegastos.notifications.application;

import br.com.controlegastos.business.events.DasDue;
import br.com.controlegastos.business.events.MeiLimitReached;
import br.com.controlegastos.notifications.domain.AlertType;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

/** Alertas do negócio, só com opt-in (ADR-0048). */
@Component
class BusinessAlertListener {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Sao_Paulo");

    private final AlertService alerts;
    private final NotificationPreferenceService preferences;
    private final Clock clock;

    BusinessAlertListener(AlertService alerts, NotificationPreferenceService preferences, Clock clock) {
        this.alerts = alerts;
        this.preferences = preferences;
        this.clock = clock;
    }

    @ApplicationModuleListener
    void on(MeiLimitReached event) {
        if (!preferences.forUser(event.ownerId()).allows(AlertType.MEI_LIMIT)) return;
        LocalDate today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
        alerts.onBusiness(event.ownerId(), AlertType.MEI_LIMIT, today.withDayOfMonth(1),
                LocalDate.of(event.year(), 1, 1), event.threshold(), clock.instant());
    }

    @ApplicationModuleListener
    void on(DasDue event) {
        if (!preferences.forUser(event.ownerId()).allows(AlertType.DAS_DUE)) return;
        alerts.onBusiness(event.ownerId(), AlertType.DAS_DUE, event.competence().atDay(1), event.dueDate(),
                null, clock.instant());
    }
}
