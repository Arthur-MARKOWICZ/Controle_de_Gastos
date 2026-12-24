package br.com.controlegastos.investments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.investments.application.PortfolioSnapshotJob;
import br.com.controlegastos.investments.application.QuoteProvider;
import br.com.controlegastos.investments.application.QuoteResult;
import br.com.controlegastos.investments.application.StockQuoteRefresher;
import br.com.controlegastos.investments.domain.B3Ticker;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** investments/stock-sales, stock-lots, portfolio-summary e stock-quotes: vendas e posição líquida. */
class StockSaleApiIntegrationTest extends AbstractInvestmentsApiTest {

    private static final String SALES = API + "/sales";
    private static final String STOCKS = API + "/stocks";
    private static final String SUMMARY = API + "/summary";

    @MockitoBean QuoteProvider provider;

    @Autowired StockQuoteRefresher refresher;
    @Autowired PortfolioSnapshotJob snapshotJob;

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    @DisplayName("venda válida responde 201, é listada, não vira lançamento e não vaza no log")
    void validSale(CapturedOutput output) throws Exception {
        String titular = token("venda-ok@example.com");
        create(titular, STOCKS, lot("VNDA3", 100, "30.00", "2026-01-05"));

        postAs(titular, SALES, sale("VNDA3", 40, "35.00", "2026-02-05"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.ticker").value("VNDA3"))
                .andExpect(jsonPath("$.quantity").value(40))
                .andExpect(jsonPath("$.unitPrice.amount").value("35.00"))
                .andExpect(jsonPath("$.saleDate").value("2026-02-05"))
                .andExpect(jsonPath("$.averagePrice.amount").value("30.00"))
                .andExpect(jsonPath("$.realizedResult.amount").value("200.00"));

        getAs(titular, SALES)
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].realizedResult.amount").value("200.00"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ledger_entry WHERE owner_id = ?", Integer.class,
                userId("venda-ok@example.com"))).isZero();
        assertThat(output.getAll()).doesNotContain("VNDA3");
    }

    @Test
    @DisplayName("valores inválidos, venda antes da compra e excesso respondem 400 sem gravar")
    void invalidSales() throws Exception {
        String titular = token("venda-invalida@example.com");
        create(titular, STOCKS, lot("VNDB3", 10, "30.00", "2026-03-10"));

        for (Map<String, Object> body : java.util.List.of(
                sale("VNDB3", 0, "35.00", "2026-04-01"),
                sale("VNDB3", -1, "35.00", "2026-04-01"),
                sale("VNDB3", 1, "0.00", "2026-04-01"),
                sale("VNDB3", 1, "35.00", "2999-01-01"),
                sale("V3", 1, "35.00", "2026-04-01"),
                sale("VNDB3", 1, "35.00", "2026-03-09"),
                sale("VNDB3", 11, "35.00", "2026-04-01"),
                sale("SEMC3", 1, "35.00", "2026-04-01"))) {
            postAs(titular, SALES, body).andExpect(status().isBadRequest());
        }

        getAs(titular, SALES).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    @DisplayName("terceiro não vê nem exclui a venda; sem autenticação é 401")
    void privacyOfSales() throws Exception {
        String titular = token("venda-dono@example.com");
        String outro = token("venda-terceiro@example.com");
        create(titular, STOCKS, lot("VNDC3", 10, "30.00", "2026-01-05"));
        String id = create(titular, SALES, sale("VNDC3", 1, "35.00", "2026-02-05")).get("id").asString();

        getAs(outro, SALES).andExpect(jsonPath("$.length()").value(0));
        deleteAs(outro, SALES + "/" + id).andExpect(status().isNotFound());
        getAs(titular, SALES).andExpect(jsonPath("$.length()").value(1));
        mockMvc.perform(get(SALES)).andExpect(status().isUnauthorized());
        mockMvc.perform(post(SALES).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(delete(SALES + "/" + id)).andExpect(status().isUnauthorized());

        deleteAs(titular, SALES + "/" + id).andExpect(status().isNoContent());
        getAs(titular, SUMMARY).andExpect(jsonPath("$.stocks[0].quantity").value(10));
    }

    @Test
    @DisplayName("resumo e listagem de lotes usam a posição líquida")
    void netPosition() throws Exception {
        String titular = token("venda-liquida@example.com");
        create(titular, STOCKS, lot("VNDD3", 100, "30.00", "2026-01-05"));
        create(titular, SALES, sale("VNDD3", 40, "35.00", "2026-02-05"));
        quote("VNDD3", "35.00");

        getAs(titular, SUMMARY)
                .andExpect(jsonPath("$.stocks[0].quantity").value(60))
                .andExpect(jsonPath("$.stocks[0].averagePrice.amount").value("30.00"))
                .andExpect(jsonPath("$.stocks[0].acquisitionCost.amount").value("1800.00"))
                .andExpect(jsonPath("$.stocks[0].currentValue.amount").value("2100.00"))
                .andExpect(jsonPath("$.stocks[0].pnl.amount").value("300.00"))
                .andExpect(jsonPath("$.stocks[0].lots[0].quantity").value(100))
                .andExpect(jsonPath("$.stocks[0].lots[0].currentValue").value(nullValue()))
                .andExpect(jsonPath("$.stocks[0].lots[0].pnl").value(nullValue()))
                .andExpect(jsonPath("$.totalCost.amount").value("1800.00"))
                .andExpect(jsonPath("$.totalCurrent.amount").value("2100.00"));
        getAs(titular, STOCKS)
                .andExpect(jsonPath("$[0].quantity").value(100))
                .andExpect(jsonPath("$[0].currentValue").value(nullValue()));
    }

    @Test
    @DisplayName("posição zerada some do resumo")
    void soldOutDisappears() throws Exception {
        String titular = token("venda-zerada@example.com");
        create(titular, STOCKS, lot("VNDE3", 10, "30.00", "2026-01-05"));
        create(titular, SALES, sale("VNDE3", 10, "35.00", "2026-02-05"));

        getAs(titular, SUMMARY)
                .andExpect(jsonPath("$.stocks.length()").value(0))
                .andExpect(jsonPath("$.complete").value(true))
                .andExpect(jsonPath("$.totalCost.amount").value("0.00"));
    }

    @Test
    @DisplayName("allocationPct é o valor do ativo sobre totalCurrent; sem cotação é null")
    void allocation() throws Exception {
        String titular = token("venda-alocacao@example.com");
        create(titular, STOCKS, lot("ALOA3", 50, "8.00", "2026-01-05"));
        create(titular, STOCKS, lot("ALOB11", 50, "8.00", "2026-01-05", "FII"));
        create(titular, STOCKS, lot("ALOC3", 1, "8.00", "2026-01-05"));
        quote("ALOA3", "10.00");
        quote("ALOB11", "10.00");

        getAs(titular, SUMMARY)
                .andExpect(jsonPath("$.stocks[0].allocationPct").value("50.00"))
                .andExpect(jsonPath("$.fiis[0].allocationPct").value("50.00"))
                .andExpect(jsonPath("$.stocks[1].allocationPct").value(nullValue()));
    }

    @Test
    @DisplayName("lote que sustenta uma venda não pode ser excluído (409)")
    void lotBackingASale() throws Exception {
        String titular = token("venda-lote@example.com");
        String sold = create(titular, STOCKS, lot("VNDF3", 100, "30.00", "2026-01-05")).get("id").asString();
        create(titular, SALES, sale("VNDF3", 40, "35.00", "2026-02-05"));
        String later = create(titular, STOCKS, lot("VNDF3", 100, "30.00", "2026-03-05")).get("id").asString();

        deleteAs(titular, STOCKS + "/" + sold).andExpect(status().isConflict());
        getAs(titular, STOCKS).andExpect(jsonPath("$.length()").value(2));
        deleteAs(titular, STOCKS + "/" + later).andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("o snapshot mensal usa a posição líquida")
    void snapshotIsNet() throws Exception {
        String titular = token("venda-snapshot@example.com");
        create(titular, STOCKS, lot("VNDG3", 100, "10.00", "2026-01-05"));
        create(titular, SALES, sale("VNDG3", 40, "11.00", "2026-02-05"));
        quote("VNDG3", "12.00");

        snapshotJob.run();
        snapshotJob.run(); // a segunda gravação do mês atualiza a hora da foto

        assertThat(jdbc.queryForObject("SELECT recorded_at IS NOT NULL FROM portfolio_snapshot WHERE owner_id = ?",
                Boolean.class, userId("venda-snapshot@example.com"))).isTrue();

        getAs(titular, API + "/evolution")
                .andExpect(jsonPath("$[0].stocks.cost.amount").value("600.00"))
                .andExpect(jsonPath("$[0].stocks.current.amount").value("720.00"));
    }

    @Test
    @DisplayName("ticker vendido por todos os titulares não é consultado")
    void soldOutTickerIsNotQueried() throws Exception {
        String titular = token("venda-cota@example.com");
        create(titular, STOCKS, lot("VNDH3", 10, "10.00", "2026-01-05"));
        create(titular, SALES, sale("VNDH3", 10, "11.00", "2026-02-05"));
        create(titular, STOCKS, lot("VNDI3", 10, "10.00", "2026-01-05"));
        when(provider.isConfigured()).thenReturn(true);
        when(provider.dailyTickerLimit()).thenReturn(1000);
        when(provider.fetch(any())).thenReturn(new QuoteResult.NotFound());

        refresher.refreshAtClose();

        verify(provider).fetch(B3Ticker.of("VNDI3"));
        verify(provider, never()).fetch(B3Ticker.of("VNDH3"));
    }

    @Test
    @DisplayName("vendas entram na exportação e são apagadas com a conta")
    void exportAndErasure() throws Exception {
        String titular = token("venda-lgpd@example.com");
        UUID owner = userId("venda-lgpd@example.com");
        create(titular, STOCKS, lot("VNDJ3", 10, "30.00", "2026-01-05"));
        create(titular, SALES, sale("VNDJ3", 4, "35.00", "2026-02-05"));

        getAs(titular, "/api/v1/privacy/export")
                .andExpect(jsonPath("$.stockSales.length()").value(1))
                .andExpect(jsonPath("$.stockSales[0].ticker").value("VNDJ3"))
                .andExpect(jsonPath("$.stockSales[0].quantity").value(4))
                .andExpect(jsonPath("$.stockSales[0].unitPrice").value("35.00"))
                .andExpect(jsonPath("$.stockSales[0].currency").value("BRL"))
                .andExpect(jsonPath("$.stockSales[0].saleDate").value("2026-02-05"))
                .andExpect(jsonPath("$.stockSales[0].createdAt").isNotEmpty());

        mockMvc.perform(delete("/api/v1/privacy/account").header("Authorization", "Bearer " + titular)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("password", PASSWORD))))
                .andExpect(status().isNoContent());

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM stock_sale WHERE owner_id = ?", Integer.class, owner))
                .isZero();
    }

    private UUID userId(String email) {
        return jdbc.queryForObject("SELECT id FROM user_account WHERE email_normalized = ?", UUID.class, email);
    }

    private static Map<String, Object> lot(String ticker, long quantity, String price, String date) {
        return lot(ticker, quantity, price, date, "STOCK");
    }

    private static Map<String, Object> lot(String ticker, long quantity, String price, String date, String type) {
        return Map.of("ticker", ticker, "quantity", quantity, "unitPrice", money(price), "purchaseDate", date,
                "assetType", type);
    }

    private static Map<String, Object> sale(String ticker, long quantity, String price, String date) {
        var body = new LinkedHashMap<String, Object>();
        body.put("ticker", ticker);
        body.put("quantity", quantity);
        body.put("unitPrice", money(price));
        body.put("saleDate", date);
        return body;
    }
}
