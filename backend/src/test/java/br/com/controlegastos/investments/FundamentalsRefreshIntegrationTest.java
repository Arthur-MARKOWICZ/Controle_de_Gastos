package br.com.controlegastos.investments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.com.controlegastos.investments.application.Fundamentals;
import br.com.controlegastos.investments.application.FundamentalsProvider;
import br.com.controlegastos.investments.application.FundamentalsResult;
import br.com.controlegastos.investments.application.QuoteProvider;
import br.com.controlegastos.investments.application.QuoteResult;
import br.com.controlegastos.investments.application.StockQuoteRefresher;
import br.com.controlegastos.investments.domain.AssetType;
import br.com.controlegastos.investments.domain.B3Ticker;
import br.com.controlegastos.support.FixedClockTestConfiguration;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.containers.PostgreSQLContainer;

/** investments/asset-fundamentals: rodada semanal, junto da rodada de cotações (design D4). */
@SpringBootTest
@Testcontainers
@Import(FixedClockTestConfiguration.class)
class FundamentalsRefreshIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:18-alpine");

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("app.investments.quotes.close-cron", () -> "-");
    }

    @MockitoBean QuoteProvider quoteProvider;
    @MockitoBean FundamentalsProvider fundamentals;

    @Autowired StockQuoteRefresher refresher;
    @Autowired JdbcTemplate jdbc;

    private UUID owner;

    @BeforeEach
    void reset() {
        jdbc.update("DELETE FROM asset_fundamentals");
        jdbc.update("DELETE FROM stock_sale");
        jdbc.update("DELETE FROM stock_lot");
        jdbc.update("DELETE FROM user_account");
        owner = UUID.randomUUID();
        jdbc.update("INSERT INTO user_account (id, email_normalized, password_hash, password_changed_at, status, "
                + "created_at, updated_at) VALUES (?, 'fund@example.com', 'x', now(), 'ACTIVE', now(), now())", owner);
        when(quoteProvider.isConfigured()).thenReturn(true);
        when(quoteProvider.dailyTickerLimit()).thenReturn(150);
        when(quoteProvider.fetch(any())).thenReturn(new QuoteResult.NotFound());
        when(fundamentals.isConfigured()).thenReturn(true);
        when(fundamentals.fetch(any(), any())).thenReturn(found("8.00"));
    }

    @Test
    @DisplayName("grava o dado; ações e fundos pedem o tipo certo")
    void storesByAssetType() {
        lot("FUNA3", "STOCK");
        lot("FUNB11", "FII");
        lot("FUNC11", "FIAGRO");

        refresher.refreshAtClose();

        verify(fundamentals).fetch(B3Ticker.of("FUNA3"), AssetType.STOCK);
        verify(fundamentals).fetch(B3Ticker.of("FUNB11"), AssetType.FII);
        verify(fundamentals).fetch(B3Ticker.of("FUNC11"), AssetType.FIAGRO);
        assertThat(lpa("FUNA3")).isEqualByComparingTo("8.00");
    }

    @Test
    @DisplayName("dado com 3 dias não é buscado; com 8 dias é atualizado")
    void weekly() {
        lot("FUNA3", "STOCK");
        lot("FUND3", "STOCK");
        stored("FUNA3", 3);
        stored("FUND3", 8);

        refresher.refreshAtClose();

        verify(fundamentals, never()).fetch(B3Ticker.of("FUNA3"), AssetType.STOCK);
        assertThat(lpa("FUND3")).isEqualByComparingTo("8.00");
    }

    @Test
    @DisplayName("no máximo 50 por rodada, os mais antigos primeiro")
    void capOfFifty() {
        for (int i = 0; i < 50; i++) {
            String ticker = "ZZ" + (char) ('A' + i / 26) + (char) ('A' + i % 26) + "3";
            lot(ticker, "STOCK");
            stored(ticker, 30);
        }
        lot("AAAA3", "STOCK");
        stored("AAAA3", 8);

        refresher.refreshAtClose();

        verify(fundamentals, times(50)).fetch(any(), any());
        verify(fundamentals, never()).fetch(B3Ticker.of("AAAA3"), AssetType.STOCK);
    }

    @Test
    @DisplayName("limite excedido para a rodada")
    void rateLimitStops() {
        lot("FUNA3", "STOCK");
        lot("FUND3", "STOCK");
        when(fundamentals.fetch(any(), any())).thenReturn(new FundamentalsResult.RateLimited());

        refresher.refreshAtClose();

        verify(fundamentals, times(1)).fetch(any(), any());
    }

    @Test
    @DisplayName("falha mantém o dado anterior")
    void failureKeepsPreviousData() {
        lot("FUNA3", "STOCK");
        stored("FUNA3", 8);
        when(fundamentals.fetch(any(), any())).thenReturn(new FundamentalsResult.Unavailable("io"));

        refresher.refreshAtClose();

        assertThat(lpa("FUNA3")).isEqualByComparingTo("1.00");
    }

    @Test
    @DisplayName("falha do próprio ticker conta como consulta da semana e não apaga o dado")
    void tickerFailureIsNotRetriedTheSameWeek() {
        lot("FUNA3", "STOCK");
        stored("FUNA3", 8);
        lot("FUND3", "STOCK");
        when(fundamentals.fetch(B3Ticker.of("FUNA3"), AssetType.STOCK))
                .thenReturn(new FundamentalsResult.Unavailable("bad_payload"));
        when(fundamentals.fetch(B3Ticker.of("FUND3"), AssetType.STOCK))
                .thenReturn(new FundamentalsResult.Unavailable("http_400"));

        refresher.refreshAtClose();
        refresher.refreshAtClose();

        verify(fundamentals, times(2)).fetch(any(), any());
        assertThat(lpa("FUNA3")).isEqualByComparingTo("1.00");
    }

    @Test
    @DisplayName("três falhas de rede param a rodada, e os mesmos tickers vão para o fim da fila")
    void networkFailuresDoNotBlockTheQueue() {
        for (String ticker : new String[] {"FUNA3", "FUNB3", "FUNC3", "FUND3"}) lot(ticker, "STOCK");
        when(fundamentals.fetch(any(), any())).thenReturn(new FundamentalsResult.Unavailable("io"));
        when(fundamentals.fetch(B3Ticker.of("FUND3"), AssetType.STOCK)).thenReturn(found("8.00"));

        refresher.refreshAtClose();
        verify(fundamentals, never()).fetch(B3Ticker.of("FUND3"), AssetType.STOCK);

        refresher.refreshAtClose();
        assertThat(lpa("FUND3")).isEqualByComparingTo("8.00");
    }

    @Test
    @DisplayName("404 grava linha vazia e não repete antes de 7 dias")
    void notFoundIsRemembered() {
        lot("FUNE11", "STOCK");
        when(fundamentals.fetch(any(), any())).thenReturn(new FundamentalsResult.NotFound());

        refresher.refreshAtClose();
        refresher.refreshAtClose();

        verify(fundamentals, times(1)).fetch(any(), any());
        assertThat(lpa("FUNE11")).isNull();
    }

    @Test
    @DisplayName("sem chave da bolsai não há consulta de fundamentos e a cotação segue")
    void withoutBolsaiKey() {
        lot("FUNA3", "STOCK");
        when(fundamentals.isConfigured()).thenReturn(false);

        refresher.refreshAtClose();

        verify(fundamentals, never()).fetch(any(), any());
        verify(quoteProvider).fetch(B3Ticker.of("FUNA3"));
    }

    @Test
    @DisplayName("ticker sem posição tem o fundamento apagado")
    void orphansAreDeleted() {
        stored("GONE3", 1);

        refresher.refreshAtClose();

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM asset_fundamentals", Integer.class)).isZero();
    }

    private static FundamentalsResult found(String lpa) {
        return new FundamentalsResult.Found(new Fundamentals(LocalDate.parse("2026-06-30"), new BigDecimal("40.00"),
                new BigDecimal(lpa), null, null, null, null, null, null, null, null, null, null, null));
    }

    private void lot(String ticker, String type) {
        jdbc.update("INSERT INTO stock_lot (id, owner_id, ticker, quantity, unit_price, purchase_date, created_at, "
                + "asset_type) VALUES (?, ?, ?, 1, 10.00, '2026-09-01', now(), ?)",
                UUID.randomUUID(), owner, ticker, type);
    }

    private void stored(String ticker, int daysAgo) {
        jdbc.update("INSERT INTO asset_fundamentals (ticker, lpa, fetched_at) VALUES (?, 1.00, ?)",
                ticker, Timestamp.from(FixedClockTestConfiguration.NOW.minus(Duration.ofDays(daysAgo))));
    }

    private BigDecimal lpa(String ticker) {
        return jdbc.queryForObject("SELECT lpa FROM asset_fundamentals WHERE ticker = ?", BigDecimal.class, ticker);
    }
}
