package br.com.controlegastos.investments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.com.controlegastos.investments.application.QuoteProvider;
import br.com.controlegastos.investments.application.QuoteResult;
import br.com.controlegastos.investments.application.StockQuoteRefresher;
import br.com.controlegastos.support.FixedClockTestConfiguration;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Limite padrão de tickers por rodada: 45, com ações e FIIs juntos (spec investments/stock-quotes). */
@SpringBootTest
@Testcontainers
@ExtendWith(OutputCaptureExtension.class)
@Import(FixedClockTestConfiguration.class)
class StockQuoteBudgetIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:18-alpine");

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("app.investments.quotes.close-cron", () -> "-");
    }

    @MockitoBean QuoteProvider provider;

    @Autowired StockQuoteRefresher refresher;
    @Autowired JdbcTemplate jdbc;

    @Test
    @DisplayName("46 tickers com a configuração padrão: 45 consultados e aviso só com contagens")
    void defaultLimitIsFortyFive(CapturedOutput output) {
        UUID owner = UUID.randomUUID();
        jdbc.update("INSERT INTO user_account (id, email_normalized, password_hash, password_changed_at, "
                + "status, created_at, updated_at) VALUES (?, 'limite@example.com', 'x', now(), 'ACTIVE', now(), now())",
                owner);
        for (int i = 0; i < 46; i++) {
            String ticker = "ZZ" + (char) ('A' + i / 26) + (char) ('A' + i % 26) + "3";
            jdbc.update("INSERT INTO stock_lot (id, owner_id, ticker, quantity, unit_price, purchase_date, "
                    + "created_at, asset_type) VALUES (?, ?, ?, 1, 10.00, '2026-09-01', now(), ?)",
                    UUID.randomUUID(), owner, ticker, i % 2 == 0 ? "STOCK" : "FII");
        }
        when(provider.isConfigured()).thenReturn(true);
        when(provider.dailyTickerLimit()).thenReturn(45);
        when(provider.fetch(any())).thenReturn(new QuoteResult.NotFound());

        refresher.refreshAtClose();

        verify(provider, times(45)).fetch(any());
        assertThat(output.getAll()).contains("quote_budget_exceeded tickers=46 limit=45")
                .doesNotContain("ZZAA3");
    }
}
