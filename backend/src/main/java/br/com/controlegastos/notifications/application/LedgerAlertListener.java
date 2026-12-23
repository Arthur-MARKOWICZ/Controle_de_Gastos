package br.com.controlegastos.notifications.application;

import br.com.controlegastos.ledger.events.BillDue;
import br.com.controlegastos.ledger.events.EnvelopeBalanceTransitioned;
import br.com.controlegastos.ledger.events.ExpenseRecorded;
import br.com.controlegastos.ledger.events.RecurringPriceIncreased;
import br.com.controlegastos.notifications.domain.AlertType;
import java.time.Clock;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

/**
 * Consome eventos do ledger depois do commit do gasto, em transação própria. O
 * Event Publication Registry guarda o evento até este listener concluir (ADR-0033).
 */
@Component
class LedgerAlertListener {

    private final AlertService alerts;
    private final Clock clock;

    private final NotificationPreferenceService preferences;

    LedgerAlertListener(AlertService alerts, NotificationPreferenceService preferences, Clock clock) {
        this.preferences = preferences;
        this.alerts = alerts;
        this.clock = clock;
    }

    @ApplicationModuleListener
    void on(EnvelopeBalanceTransitioned event) {
        alerts.onBalanceTransition(event.ownerId(), event.envelopeId(), event.envelopeName(),
                event.envelopePurpose(), event.month(), event.wasNegative(), event.isNegative(), clock.instant());
    }

    @ApplicationModuleListener
    void on(ExpenseRecorded event) {
        alerts.onExpenseRecorded(event.ownerId(), event.authorId(), event.envelopeId(), event.envelopeName(),
                event.envelopePurpose(), event.month(), clock.instant());
    }

    @ApplicationModuleListener
    void on(RecurringPriceIncreased event) {
        // Os alertas de assinatura só existem com opt-in (ADR-0043).
        if (!preferences.forUser(event.ownerId()).allows(AlertType.PRICE_INCREASE)) return;
        alerts.onPriceIncrease(event.ownerId(), event.envelopeId(), event.envelopeName(),
                event.envelopePurpose(), event.month(), clock.instant());
    }

    @ApplicationModuleListener
    void on(BillDue event) {
        if (!preferences.forUser(event.ownerId()).allows(AlertType.BILL_DUE)) return;
        alerts.onBillDue(event.ownerId(), event.sourceId(), event.dueDate(), event.envelopeId(),
                event.envelopeName(), event.envelopePurpose(), clock.instant());
    }
}
