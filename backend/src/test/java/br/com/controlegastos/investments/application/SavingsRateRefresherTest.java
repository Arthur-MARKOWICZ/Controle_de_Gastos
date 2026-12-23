package br.com.controlegastos.investments.application;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import br.com.controlegastos.investments.infrastructure.SavingsRateRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SavingsRateRefresherTest {

    private static final LocalDate FIRST = LocalDate.parse("2012-05-04");
    private static final LocalDate SECOND_WINDOW = LocalDate.parse("2022-05-04");
    private static final LocalDate TODAY = LocalDate.parse("2026-12-23");

    @Mock SavingsRateRepository rates;
    @Mock SavingsRateProvider provider;

    private SavingsRateRefresher refresher(String cron) {
        return new SavingsRateRefresher(rates, provider,
                Clock.fixed(Instant.parse("2026-12-23T15:00:00Z"), ZoneOffset.UTC), cron);
    }

    private static CdiSeriesResult available(LocalDate date) {
        return new CdiSeriesResult.Available(List.of(new CdiDailyRate(date, new BigDecimal("0.5000"))));
    }

    @Test
    void emptyTableIsFilledInWindowsOfTenYears() {
        when(provider.fetchSavings(FIRST, SECOND_WINDOW.minusDays(1))).thenReturn(available(FIRST));
        when(provider.fetchSavings(SECOND_WINDOW, TODAY)).thenReturn(available(TODAY));

        refresher("x").refresh();

        var order = inOrder(provider, rates);
        order.verify(provider).fetchSavings(FIRST, SECOND_WINDOW.minusDays(1));
        order.verify(rates).insertIfAbsent(FIRST, new BigDecimal("0.5000"));
        order.verify(provider).fetchSavings(SECOND_WINDOW, TODAY);
        order.verify(rates).insertIfAbsent(TODAY, new BigDecimal("0.5000"));
    }

    @Test
    void failureStopsWithoutWritingOrAskingTheNextWindow() {
        when(provider.fetchSavings(any(), any())).thenReturn(new CdiSeriesResult.Unavailable("io"));

        refresher("x").refresh();

        verify(provider, times(1)).fetchSavings(any(), any());
        verify(rates, never()).insertIfAbsent(any(), any());
    }

    @Test
    void retriesWhileTheTableIsEmptyAndStopsAfterwards() {
        when(rates.count()).thenReturn(0L, 0L, 2L);
        when(provider.fetchSavings(any(), any())).thenReturn(
                new CdiSeriesResult.Unavailable("io"), available(FIRST), available(TODAY));
        SavingsRateRefresher refresher = refresher("x");

        refresher.fillWhenEmpty();
        refresher.fillWhenEmpty();
        refresher.fillWhenEmpty();

        verify(provider, times(3)).fetchSavings(any(), any());
        verify(rates).insertIfAbsent(TODAY, new BigDecimal("0.5000"));
    }

    @Test
    void disabledCronNeverFills() {
        refresher("-").fillWhenEmpty();

        verifyNoInteractions(rates, provider);
    }
}
