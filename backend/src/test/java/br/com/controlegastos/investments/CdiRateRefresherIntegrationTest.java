package br.com.controlegastos.investments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.com.controlegastos.investments.application.CdiDailyRate;
import br.com.controlegastos.investments.application.CdiRateProvider;
import br.com.controlegastos.investments.application.CdiRateRefresher;
import br.com.controlegastos.investments.application.CdiSeriesResult;
import br.com.controlegastos.investments.infrastructure.CdiRatePeriodRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Atualização do CDI contra o PostgreSQL real, com o provedor simulado (ADR-0039): o
 * {@code ON CONFLICT} do repositório, o refresher de ponta a ponta e o guarda de rodada única.
 */
@SpringBootTest
@Testcontainers
@ExtendWith(OutputCaptureExtension.class)
class CdiRateRefresherIntegrationTest {

    private static final LocalDate LAST_SEED = LocalDate.parse("2026-09-17");
    private static final LocalDate CHANGE = LocalDate.parse("2026-12-18");

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:18-alpine");

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("app.auth.cookie-secure", () -> false);
        registry.add("app.auth.cookie-name", () -> "refresh_token");
    }

    @Autowired CdiRatePeriodRepository periods;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void restoreSeed() {
        jdbc.update("DELETE FROM cdi_rate_period WHERE start_date > ?", LAST_SEED);
    }

    @Test
    @DisplayName("insertIfAbsent na mesma data duas vezes insere uma vez e não altera o existente")
    void insertIfAbsentDoesNotDuplicate() {
        assertThat(periods.insertIfAbsent(CHANGE, new BigDecimal("0.049917"))).isEqualTo(1);
        assertThat(periods.insertIfAbsent(CHANGE, new BigDecimal("0.040000"))).isZero();

        assertThat(count(CHANGE)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT daily_percent FROM cdi_rate_period WHERE start_date = ?",
                BigDecimal.class, CHANGE)).isEqualByComparingTo("0.049917");
    }

    @Test
    @DisplayName("refresh insere no primeiro dia do valor novo, repetir não duplica e falha não escreve")
    void refreshAgainstRealPostgres(CapturedOutput output) {
        CdiRateProvider provider = mock(CdiRateProvider.class);
        CdiRateRefresher refresher = new CdiRateRefresher(periods, provider);
        when(provider.fetchSince(any())).thenReturn(new CdiSeriesResult.Available(List.of(
                new CdiDailyRate(LocalDate.parse("2026-12-16"), new BigDecimal("0.050788")),
                new CdiDailyRate(LocalDate.parse("2026-12-17"), new BigDecimal("0.050788")),
                new CdiDailyRate(CHANGE, new BigDecimal("0.049917")),
                new CdiDailyRate(LocalDate.parse("2026-12-21"), new BigDecimal("0.049917")))));

        refresher.refresh();
        assertThat(count(CHANGE)).isEqualTo(1);
        assertThat(output.getOut()).contains("cdi_refresh read=4 inserted=1");

        // 2ª rodada parte do período novo (CHANGE) e a mesma série: nada a inserir, sem falha
        refresher.refresh();

        verify(provider).fetchSince(LAST_SEED);
        verify(provider).fetchSince(CHANGE);
        assertThat(output.getOut()).contains("cdi_refresh read=4 inserted=0").doesNotContain("cdi_refresh failed");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM cdi_rate_period WHERE start_date > ?",
                Integer.class, LAST_SEED)).isEqualTo(1);
        assertThat(count(CHANGE)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT daily_percent FROM cdi_rate_period WHERE start_date = ?",
                BigDecimal.class, CHANGE)).isEqualByComparingTo("0.049917");

        jdbc.update("DELETE FROM cdi_rate_period WHERE start_date > ?", LAST_SEED);
        CdiRateProvider down = mock(CdiRateProvider.class);
        when(down.fetchSince(any())).thenReturn(new CdiSeriesResult.Unavailable("http_503"));
        new CdiRateRefresher(periods, down).refresh();
        assertThat(output.getOut()).contains("cdi_refresh failed code=http_503");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM cdi_rate_period WHERE start_date > ?",
                Integer.class, LAST_SEED)).isZero();
    }

    @Test
    @DisplayName("segunda rodada simultânea é ignorada sem chamar o provedor de novo")
    void concurrentRoundIsSkipped(CapturedOutput output) throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CdiRateProvider blocking = mock(CdiRateProvider.class);
        when(blocking.fetchSince(any())).thenAnswer(call -> {
            entered.countDown();
            release.await(10, TimeUnit.SECONDS);
            return new CdiSeriesResult.Available(List.of());
        });
        CdiRateRefresher refresher = new CdiRateRefresher(periods, blocking);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread first = new Thread(() -> {
            try {
                refresher.refresh();
            } catch (Throwable t) {
                failure.set(t);
            }
        });
        first.start();
        try {
            assertThat(entered.await(10, TimeUnit.SECONDS)).isTrue();

            refresher.refresh(); // rodada simultânea: reason=busy, retorna na hora
        } finally {
            release.countDown();
            first.join(10_000);
        }

        verify(blocking, times(1)).fetchSince(any());
        assertThat(failure.get()).isNull();
        assertThat(output.getOut()).contains("cdi_refresh skipped reason=busy");
    }

    private int count(LocalDate date) {
        return jdbc.queryForObject("SELECT count(*) FROM cdi_rate_period WHERE start_date = ?", Integer.class, date);
    }
}
