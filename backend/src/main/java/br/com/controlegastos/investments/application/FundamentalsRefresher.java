package br.com.controlegastos.investments.application;

import br.com.controlegastos.investments.domain.B3Ticker;
import br.com.controlegastos.investments.infrastructure.AssetFundamentalsRepository;
import java.time.Clock;
import java.time.Duration;
import java.util.TreeSet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Rodada de fundamentos, chamada depois da de cotações (ADR-0054): no máximo uma consulta por
 * ticker a cada 7 dias e 50 por rodada. Os logs levam só contagens e códigos.
 */
@Component
public class FundamentalsRefresher {

    private static final Logger LOG = LoggerFactory.getLogger(FundamentalsRefresher.class);
    private static final Duration MAX_AGE = Duration.ofDays(7);
    private static final int MAX_PER_ROUND = 50;
    private static final int MAX_CONSECUTIVE_UNAVAILABLE = 3;

    private final AssetFundamentalsRepository repository;
    private final FundamentalsProvider provider;
    private final Clock clock;

    public FundamentalsRefresher(AssetFundamentalsRepository repository, FundamentalsProvider provider, Clock clock) {
        this.repository = repository;
        this.provider = provider;
        this.clock = clock;
    }

    void refresh() {
        int orphans = repository.deleteOrphans();
        if (!provider.isConfigured()) return;
        var due = repository.findDue(clock.instant().minus(MAX_AGE), MAX_PER_ROUND);
        int updated = 0;
        int notFound = 0;
        int consecutiveUnavailable = 0;
        var failureCodes = new TreeSet<String>();
        String stopped = "none";
        for (var asset : due) {
            switch (provider.fetch(B3Ticker.of(asset.ticker()), asset.assetType())) {
                case FundamentalsResult.Found found -> {
                    repository.save(asset.ticker(), found.fundamentals(), clock.instant());
                    updated++;
                    consecutiveUnavailable = 0;
                }
                case FundamentalsResult.NotFound ignored -> {
                    repository.markChecked(asset.ticker(), clock.instant());
                    notFound++;
                    consecutiveUnavailable = 0;
                }
                case FundamentalsResult.RateLimited ignored -> stopped = "rate_limited";
                case FundamentalsResult.Rejected rejected -> stopped = "rejected_" + rejected.status();
                case FundamentalsResult.Unavailable unavailable -> {
                    failureCodes.add(unavailable.code());
                    if (ofTheTicker(unavailable.code())) {
                        repository.markChecked(asset.ticker(), clock.instant());
                        consecutiveUnavailable = 0;
                    } else {
                        repository.markAttempted(asset.ticker(), clock.instant());
                        if (++consecutiveUnavailable >= MAX_CONSECUTIVE_UNAVAILABLE) stopped = "unavailable";
                    }
                }
            }
            if (!"none".equals(stopped)) break;
        }
        LOG.info("fundamentals_refresh due={} updated={} not_found={} failure_codes={} orphans_removed={} stopped={}",
                due.size(), updated, notFound, failureCodes, orphans, stopped);
    }

    /** Resposta inválida ou 4xx é daquele ticker e repetiria; rede e 5xx são do provedor. */
    private static boolean ofTheTicker(String code) {
        return "bad_payload".equals(code) || code.startsWith("http_4");
    }
}
