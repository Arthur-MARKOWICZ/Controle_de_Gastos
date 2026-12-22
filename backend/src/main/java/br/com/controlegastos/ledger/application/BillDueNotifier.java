package br.com.controlegastos.ledger.application;

import br.com.controlegastos.envelopes.application.EnvelopeService;
import br.com.controlegastos.envelopes.domain.Envelope;
import br.com.controlegastos.identity.application.PremiumAccess;
import br.com.controlegastos.ledger.domain.LedgerKind;
import br.com.controlegastos.ledger.domain.RecurringEntry;
import br.com.controlegastos.ledger.events.BillDue;
import br.com.controlegastos.ledger.infrastructure.RecurringEntryRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Publica as contas que vencem amanhã; repetir é seguro, o alerta é único por vencimento (ADR-0043). */
@Component
public class BillDueNotifier {

    private static final Logger LOG = LoggerFactory.getLogger(BillDueNotifier.class);
    private static final LocalTime RUN_AT = LocalTime.of(9, 0);

    private final RecurringEntryRepository entries;
    private final EnvelopeService envelopes;
    private final PremiumAccess premium;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public BillDueNotifier(RecurringEntryRepository entries, EnvelopeService envelopes, PremiumAccess premium,
                           ApplicationEventPublisher events, TransactionTemplate transactions, Clock clock) {
        this.entries = entries;
        this.envelopes = envelopes;
        this.premium = premium;
        this.events = events;
        this.transactions = transactions;
        this.clock = clock;
    }

    /** Recupera a execução perdida do dia; uma falha aqui não impede a aplicação de subir. */
    @EventListener(ApplicationReadyEvent.class)
    public void publishOnStartup() {
        if (LocalTime.now(clock.withZone(LedgerService.BUSINESS_ZONE)).isBefore(RUN_AT)) return;
        try {
            publishDueBills();
        } catch (RuntimeException failure) {
            LOG.warn("Aviso de vencimentos no arranque falhou ({}); o job diário tentará de novo",
                    failure.getClass().getSimpleName());
        }
    }

    @Scheduled(cron = "0 0 9 * * *", zone = "America/Sao_Paulo")
    public void publishDueBills() {
        LocalDate tomorrow = LocalDate.now(clock.withZone(LedgerService.BUSINESS_ZONE)).plusDays(1);
        // Os eventos só chegam aos ouvintes se publicados dentro de uma transação.
        transactions.executeWithoutResult(status -> {
            publishRecurrences(tomorrow);
            envelopes.listAllActiveAnnualExpenses().stream()
                    .filter(envelope -> envelope.annualExpensePlan().nextDueDate(tomorrow).equals(tomorrow))
                    .forEach(envelope -> publish(envelope, envelope.id(), tomorrow));
        });
    }

    private void publishRecurrences(LocalDate tomorrow) {
        YearMonth month = YearMonth.from(tomorrow);
        List<RecurringEntry> due = entries.findGenerationCandidates(month.atDay(1)).stream()
                .filter(entry -> entry.kind() == LedgerKind.EXPENSE)
                .filter(entry -> entry.schedule().dueDate(month).equals(tomorrow))
                .toList();
        Map<UUID, Envelope> byId = envelopes.listByIds(due.stream().map(RecurringEntry::envelopeId).toList())
                .stream().collect(Collectors.toMap(Envelope::id, Function.identity()));
        due.forEach(entry -> publish(byId.get(entry.envelopeId()), entry.id(), tomorrow));
    }

    private void publish(Envelope envelope, UUID sourceId, LocalDate dueDate) {
        if (!premium.isAllowed(envelope.ownerId())) return;
        events.publishEvent(new BillDue(envelope.ownerId(), sourceId, dueDate, envelope.id(), envelope.name(),
                envelope.purpose().name()));
    }
}
