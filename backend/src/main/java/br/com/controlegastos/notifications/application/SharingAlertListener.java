package br.com.controlegastos.notifications.application;

import br.com.controlegastos.sharing.events.PendingExpenseCreated;
import java.time.Clock;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

/** Consome eventos do compartilhamento (ADR-0041) e avisa o proprietário, sem valor nem descrição. */
@Component
class SharingAlertListener {

    private final AlertService alerts;
    private final Clock clock;

    SharingAlertListener(AlertService alerts, Clock clock) {
        this.alerts = alerts;
        this.clock = clock;
    }

    @ApplicationModuleListener
    void on(PendingExpenseCreated event) {
        alerts.onExpensePendingApproval(event.ownerId(), event.envelopeId(), event.envelopeName(),
                event.envelopePurpose(), event.month(), clock.instant());
    }
}
