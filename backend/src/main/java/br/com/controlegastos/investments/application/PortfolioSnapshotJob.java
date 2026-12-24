package br.com.controlegastos.investments.application;

import br.com.controlegastos.investments.domain.PortfolioSnapshot;
import br.com.controlegastos.investments.domain.PortfolioSnapshot.Bucket;
import br.com.controlegastos.investments.infrastructure.PortfolioSnapshotRepository;
import br.com.controlegastos.shared.money.Money;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Grava o mês corrente de cada titular com posições; a última gravação do mês vale. */
@Component
public class PortfolioSnapshotJob {

    private static final Logger LOG = LoggerFactory.getLogger(PortfolioSnapshotJob.class);

    private final PortfolioSnapshotRepository snapshots;
    private final PortfolioSummaryService summaries;
    private final Clock clock;

    public PortfolioSnapshotJob(PortfolioSnapshotRepository snapshots, PortfolioSummaryService summaries,
                                Clock clock) {
        this.snapshots = snapshots;
        this.summaries = summaries;
        this.clock = clock;
    }

    @Scheduled(cron = "${app.investments.snapshot.cron}", zone = "America/Sao_Paulo")
    public void run() {
        YearMonth month = YearMonth.now(clock.withZone(ZoneId.of("America/Sao_Paulo")));
        int saved = 0;
        int failed = 0;
        for (UUID owner : snapshots.findOwnersWithPositions(month)) {
            try {
                // Hora tomada antes da leitura: o que for gravado durante ela conta como posterior à foto.
                Instant recordedAt = clock.instant();
                snapshots.upsert(owner, snapshot(month, summaries.summarize(owner), recordedAt));
                saved++;
            } catch (RuntimeException failure) {
                failed++;
                LOG.warn("portfolio_snapshot failed error={}", failure.getClass().getSimpleName());
            }
        }
        LOG.info("portfolio_snapshot saved={} failed={}", saved, failed);
    }

    private static PortfolioSnapshot snapshot(YearMonth month, PortfolioSummary summary, Instant recordedAt) {
        Bucket fixedIncome = Bucket.EMPTY;
        for (PortfolioCdbPosition cdb : summary.cdbs()) {
            fixedIncome = fixedIncome.add(cdb.principal(), cdb.estimatedValue());
        }
        Bucket treasury = Bucket.EMPTY;
        for (TreasuryPositionView view : summary.treasuries()) {
            if (view.currentValue() != null) {
                treasury = treasury.add(view.position().cost(), view.currentValue());
            }
        }
        Bucket savings = Bucket.EMPTY;
        for (SavingsDepositView view : summary.savings()) {
            savings = savings.add(view.deposit().amount(), view.balance());
        }
        return new PortfolioSnapshot(month, summary.complete(), fixedIncome, treasury, savings,
                quoted(summary.stocks()), quoted(summary.fiis()), quoted(summary.fiagros()), recordedAt);
    }

    private static Bucket quoted(List<PortfolioStockPosition> positions) {
        Bucket bucket = Bucket.EMPTY;
        for (PortfolioStockPosition position : positions) {
            Money value = position.currentValue();
            if (value != null) bucket = bucket.add(position.acquisitionCost(), value);
        }
        return bucket;
    }
}
