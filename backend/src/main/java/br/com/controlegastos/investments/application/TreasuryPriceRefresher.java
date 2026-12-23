package br.com.controlegastos.investments.application;

import br.com.controlegastos.investments.infrastructure.TreasuryPriceRepository;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Grava o último preço de cada título. Em qualquer falha o preço anterior continua valendo. */
@Component
public class TreasuryPriceRefresher {

    private static final Logger LOG = LoggerFactory.getLogger(TreasuryPriceRefresher.class);

    private final TreasuryPriceRepository prices;
    private final TreasuryPriceProvider provider;
    private final String cron;
    private final AtomicBoolean running = new AtomicBoolean(false);

    public TreasuryPriceRefresher(TreasuryPriceRepository prices, TreasuryPriceProvider provider,
                                  @Value("${app.investments.treasury.cron}") String cron) {
        this.prices = prices;
        this.provider = provider;
        this.cron = cron;
    }

    /** Instalação nova: preenche já na subida e insiste enquanto a tabela estiver vazia. */
    @Scheduled(fixedDelayString = "PT10M")
    public void fillWhenEmpty() {
        if (!"-".equals(cron) && prices.isEmpty()) refresh();
    }

    @Scheduled(cron = "${app.investments.treasury.cron}", zone = "America/Sao_Paulo")
    public void refresh() {
        if (!running.compareAndSet(false, true)) return;
        try {
            switch (provider.fetchLatest()) {
                case TreasuryPriceResult.Unavailable unavailable ->
                        LOG.warn("treasury_refresh failed code={}", unavailable.code());
                case TreasuryPriceResult.Available available -> {
                    prices.upsert(available.prices());
                    LOG.info("treasury_refresh titles={}", available.prices().size());
                }
            }
        } catch (RuntimeException failure) {
            LOG.warn("treasury_refresh failed error={}", failure.getClass().getSimpleName());
        } finally {
            running.set(false);
        }
    }
}
