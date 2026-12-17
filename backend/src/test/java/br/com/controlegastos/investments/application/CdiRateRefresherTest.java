package br.com.controlegastos.investments.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.com.controlegastos.investments.domain.CdiRatePeriod;
import br.com.controlegastos.investments.infrastructure.CdiRatePeriodRepository;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

/** Atualização diária do CDI (spec investments/cdi-rates, ADR-0039). */
class CdiRateRefresherTest {

    private final TreeMap<LocalDate, BigDecimal> stored = new TreeMap<>();
    private final CdiRatePeriodRepository periods = mock(CdiRatePeriodRepository.class);
    private final CdiRateProvider provider = mock(CdiRateProvider.class);
    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();
    private CdiRateRefresher refresher;

    @BeforeEach
    void setUp() {
        stored.put(LocalDate.parse("2026-09-17"), new BigDecimal("0.050788"));
        when(periods.findAll()).thenAnswer(call -> stored.entrySet().stream()
                .map(e -> new CdiRatePeriod(e.getKey(), e.getValue())).toList());
        when(periods.insertIfAbsent(any(), any())).thenAnswer(call -> {
            LocalDate date = call.getArgument(0);
            return stored.putIfAbsent(date, call.getArgument(1)) == null ? 1 : 0;
        });
        refresher = new CdiRateRefresher(periods, provider);
        logs.start();
        ((Logger) LoggerFactory.getLogger(CdiRateRefresher.class)).addAppender(logs);
    }

    @AfterEach
    void tearDown() {
        ((Logger) LoggerFactory.getLogger(CdiRateRefresher.class)).detachAppender(logs);
    }

    @Test
    @DisplayName("série sem mudança não insere nada")
    void unchangedInsertsNothing() {
        series("2026-09-17", "0.050788", "2026-09-18", "0.050788", "2026-11-05", "0.050788");

        refresher.refresh();

        verify(periods, never()).insertIfAbsent(any(), any());
        assertThat(stored).hasSize(1);
        verify(provider).fetchSince(LocalDate.parse("2026-09-17"));
    }

    @Test
    @DisplayName("valor novo cria período no primeiro dia desse valor")
    void newValueCreatesPeriodAtItsFirstDay() {
        series("2026-11-05", "0.050788", "2026-11-06", "0.049917", "2026-11-09", "0.049917");

        refresher.refresh();

        assertThat(stored).containsOnlyKeys(LocalDate.parse("2026-09-17"), LocalDate.parse("2026-11-06"));
        assertThat(stored.get(LocalDate.parse("2026-11-06"))).isEqualByComparingTo("0.049917");
    }

    @Test
    @DisplayName("dias perdidos não deslocam o início do período")
    void missedDaysDoNotMoveThePeriodStart() {
        series("2026-11-05", "0.050788", "2026-11-06", "0.049917", "2026-11-10", "0.049917",
                "2026-11-12", "0.049917");

        refresher.refresh();

        assertThat(stored).containsKey(LocalDate.parse("2026-11-06")).doesNotContainKey(LocalDate.parse("2026-11-13"));
    }

    @Test
    @DisplayName("duas mudanças viram dois períodos")
    void twoChangesBecomeTwoPeriods() {
        series("2026-11-05", "0.050788", "2026-11-06", "0.049917", "2026-12-11", "0.049917",
                "2026-12-12", "0.049046");

        refresher.refresh();

        assertThat(stored).containsOnlyKeys(LocalDate.parse("2026-09-17"), LocalDate.parse("2026-11-06"),
                LocalDate.parse("2026-12-12"));
    }

    @Test
    @DisplayName("repetir a rodada não duplica nem altera")
    void runningTwiceIsHarmless() {
        series("2026-11-05", "0.050788", "2026-11-06", "0.049917");

        refresher.refresh();
        refresher.refresh();

        assertThat(stored).hasSize(2);
        verify(periods, times(1)).insertIfAbsent(any(), any());
        assertThat(messages()).noneMatch(m -> m.contains("failed"));
    }

    @Test
    @DisplayName("falha do provedor não escreve e loga só o código")
    void failureWritesNothingAndLogsOnlyTheCode() {
        when(provider.fetchSince(any())).thenReturn(new CdiSeriesResult.Unavailable("http_503"));

        refresher.refresh();

        verify(periods, never()).insertIfAbsent(any(), any());
        assertThat(messages()).anyMatch(m -> m.contains("http_503")).noneMatch(m -> m.contains("0.0"));
    }

    @Test
    @DisplayName("valor não positivo é ignorado")
    void nonPositiveValueIsIgnored() {
        series("2026-11-06", "0", "2026-11-09", "-0.05");

        refresher.refresh();

        assertThat(stored).hasSize(1);
    }

    @Test
    @DisplayName("exceção inesperada não vaza e não escreve")
    void unexpectedExceptionIsContained() {
        when(provider.fetchSince(any())).thenThrow(new IllegalStateException("boom 0.049917"));

        refresher.refresh();

        assertThat(stored).hasSize(1);
        assertThat(messages()).noneMatch(m -> m.contains("0.049917"));
    }

    @Test
    @DisplayName("log de sucesso traz só contagens")
    void successLogCarriesOnlyCounts() {
        series("2026-11-06", "0.049917");

        refresher.refresh();

        assertThat(messages()).anyMatch(m -> m.contains("inserted=1"))
                .noneMatch(m -> m.contains("0.049917") || m.contains("2026-11-06"));
    }

    private List<String> messages() {
        return logs.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
    }

    private void series(String... dateAndValue) {
        List<CdiDailyRate> rates = new ArrayList<>();
        for (int i = 0; i < dateAndValue.length; i += 2) {
            rates.add(new CdiDailyRate(LocalDate.parse(dateAndValue[i]), new BigDecimal(dateAndValue[i + 1])));
        }
        when(provider.fetchSince(any())).thenReturn(new CdiSeriesResult.Available(rates));
    }
}
