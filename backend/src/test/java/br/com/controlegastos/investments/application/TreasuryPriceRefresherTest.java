package br.com.controlegastos.investments.application;

import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import br.com.controlegastos.investments.infrastructure.TreasuryPriceRepository;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TreasuryPriceRefresherTest {

    @Mock TreasuryPriceRepository prices;
    @Mock TreasuryPriceProvider provider;

    @Test
    void retriesWhileTheTableIsEmptyAndStopsAfterwards() {
        when(prices.isEmpty()).thenReturn(true, true, false);
        when(provider.fetchLatest()).thenReturn(new TreasuryPriceResult.Unavailable("io"),
                new TreasuryPriceResult.Available(List.of()));
        var refresher = new TreasuryPriceRefresher(prices, provider, "x");

        refresher.fillWhenEmpty();
        refresher.fillWhenEmpty();
        refresher.fillWhenEmpty();

        verify(provider, times(2)).fetchLatest();
        verify(prices).upsert(List.of());
    }

    @Test
    void disabledCronNeverFills() {
        new TreasuryPriceRefresher(prices, provider, "-").fillWhenEmpty();

        verifyNoInteractions(prices, provider);
    }
}
