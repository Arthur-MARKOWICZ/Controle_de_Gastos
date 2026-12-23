package br.com.controlegastos.investments.application;

import br.com.controlegastos.investments.domain.SavingsDeposit;
import br.com.controlegastos.investments.domain.SavingsRate;
import br.com.controlegastos.investments.infrastructure.SavingsRateRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Completa a série 195 desde o último período gravado, em janelas de 10 anos (limite do BCB). */
@Component
public class SavingsRateRefresher {

    private static final Logger LOG = LoggerFactory.getLogger(SavingsRateRefresher.class);

    private final SavingsRateRepository rates;
    private final SavingsRateProvider provider;
    private final Clock clock;
    private final String cron;
    private final AtomicBoolean running = new AtomicBoolean(false);

    public SavingsRateRefresher(SavingsRateRepository rates, SavingsRateProvider provider, Clock clock,
                                @Value("${app.investments.savings.cron}") String cron) {
        this.rates = rates;
        this.provider = provider;
        this.clock = clock;
        this.cron = cron;
    }

    /** Instalação nova: preenche já na subida e insiste enquanto a tabela estiver vazia. */
    @Scheduled(fixedDelayString = "PT10M")
    public void fillWhenEmpty() {
        if (!"-".equals(cron) && rates.count() == 0) refresh();
    }

    @Scheduled(cron = "${app.investments.savings.cron}", zone = "America/Sao_Paulo")
    public void refresh() {
        if (!running.compareAndSet(false, true)) return;
        try {
            run();
        } catch (RuntimeException failure) {
            LOG.warn("savings_refresh failed error={}", failure.getClass().getSimpleName());
        } finally {
            running.set(false);
        }
    }

    private void run() {
        LocalDate today = LocalDate.now(clock.withZone(ZoneId.of("America/Sao_Paulo")));
        LocalDate from = rates.findAll().stream().map(SavingsRate::startDate)
                .max(Comparator.naturalOrder()).orElse(SavingsDeposit.firstDate());
        int inserted = 0;
        while (!from.isAfter(today)) {
            LocalDate end = from.plusYears(10).minusDays(1);
            LocalDate to = end.isBefore(today) ? end : today;
            switch (provider.fetchSavings(from, to)) {
                case CdiSeriesResult.Unavailable unavailable -> {
                    LOG.warn("savings_refresh failed code={}", unavailable.code());
                    return;
                }
                case CdiSeriesResult.Available available -> {
                    for (CdiDailyRate rate : available.rates()) {
                        inserted += rates.insertIfAbsent(rate.date(), rate.dailyPercent());
                    }
                }
            }
            from = to.plusDays(1);
        }
        LOG.info("savings_refresh inserted={}", inserted);
    }
}
