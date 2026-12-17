package br.com.controlegastos.investments.application;

import br.com.controlegastos.investments.domain.CdiRatePeriod;
import br.com.controlegastos.investments.infrastructure.CdiRatePeriodRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Insere um período do CDI quando o valor publicado pelo BCB muda (ADR-0039). Consulta desde o
 * início do último período, então dias perdidos não deslocam o início. Em qualquer falha não
 * escreve e o último degrau continua valendo. Os logs levam só contagens e códigos.
 */
@Component
public class CdiRateRefresher {

    private static final Logger LOG = LoggerFactory.getLogger(CdiRateRefresher.class);

    private final CdiRatePeriodRepository periods;
    private final CdiRateProvider provider;
    private final AtomicBoolean running = new AtomicBoolean(false);

    public CdiRateRefresher(CdiRatePeriodRepository periods, CdiRateProvider provider) {
        this.periods = periods;
        this.provider = provider;
    }

    /** "-" no cron desliga o job (perfis de teste). */
    @Scheduled(cron = "${app.investments.cdi.cron}", zone = "America/Sao_Paulo")
    public void refresh() {
        if (!running.compareAndSet(false, true)) {
            LOG.info("cdi_refresh skipped reason=busy");
            return;
        }
        try {
            run();
        } catch (RuntimeException failure) {
            LOG.warn("cdi_refresh failed error={}", failure.getClass().getSimpleName());
        } finally {
            running.set(false);
        }
    }

    private void run() {
        CdiRatePeriod last = periods.findAll().stream()
                .max(Comparator.comparing(CdiRatePeriod::startDate)).orElse(null);
        if (last == null) {
            LOG.warn("cdi_refresh skipped reason=no_seed");
            return;
        }
        switch (provider.fetchSince(last.startDate())) {
            case CdiSeriesResult.Unavailable unavailable ->
                    LOG.warn("cdi_refresh failed code={}", unavailable.code());
            case CdiSeriesResult.Available available -> insertChanges(last, available.rates());
        }
    }

    private void insertChanges(CdiRatePeriod last, List<CdiDailyRate> rates) {
        BigDecimal current = last.dailyPercent();
        int inserted = 0;
        for (CdiDailyRate rate : rates.stream().sorted(Comparator.comparing(CdiDailyRate::date)).toList()) {
            LocalDate date = rate.date();
            if (date.isBefore(last.startDate()) || rate.dailyPercent().signum() <= 0) continue;
            if (rate.dailyPercent().compareTo(current) != 0) {
                inserted += periods.insertIfAbsent(date, rate.dailyPercent());
                current = rate.dailyPercent();
            }
        }
        LOG.info("cdi_refresh read={} inserted={}", rates.size(), inserted);
    }
}
