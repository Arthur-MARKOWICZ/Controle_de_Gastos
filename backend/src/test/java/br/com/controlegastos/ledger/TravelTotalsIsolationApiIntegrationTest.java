package br.com.controlegastos.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.controlegastos.support.AbstractTravelApiTest;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** Nenhum total que atravessa verbas soma moedas diferentes: histórico, linha do tempo e fechamento. */
class TravelTotalsIsolationApiIntegrationTest extends AbstractTravelApiTest {

    private static final String PERIOD = "from=2027-01-01&to=2027-02-28";

    private JsonNode get(String token, String url) throws Exception {
        return json(getAs(token, url).andExpect(status().isOk()).andReturn());
    }

    private static List<String> totals(JsonNode list) {
        return list.valueStream().map(TravelTotalsIsolationApiIntegrationTest::text).toList();
    }

    private static String text(JsonNode money) {
        return money.get("currency").asString() + " " + money.get("amount").asString();
    }

    private void assertMoney(JsonNode money, String amount, String currency) {
        assertThat(money.get("amount").asString()).isEqualTo(amount);
        assertThat(money.get("currency").asString()).isEqualTo(currency);
    }

    @Test
    @DisplayName("resumo do período: BRL no total e EUR e USD em foreignTotals, em ordem de código")
    void resumoComTresMoedas() throws Exception {
        String owner = token("iso-resumo@example.com");
        String usd = createTravel(owner, "Miami", "USD", null);
        String eur = createTravel(owner, "Europa", "EUR", null);
        String brl = createTravel(owner, "Bahia", "BRL", null);
        spent(owner, createEnvelope(owner, "Mercado"), "1000.00", "BRL", JANUARY, "Compras");
        spent(owner, brl, "800.00", "BRL", FEBRUARY, "Hotel");
        spent(owner, usd, "90.00", "USD", FEBRUARY, "Uber");
        spent(owner, eur, "150.00", "EUR", JANUARY, "Trem");
        spent(owner, eur, "50.00", "EUR", FEBRUARY, "Museu");

        JsonNode summary = get(owner, "/api/v1/history/summary?" + PERIOD);

        assertMoney(summary.get("expenses"), "1800.00", "BRL");
        assertMoney(summary.get("netBalance"), "-1800.00", "BRL");
        assertThat(totals(summary.get("foreignTotals"))).containsExactly("EUR 200.00", "USD 90.00");
        assertThat(summary.get("monthlyTotals").valueStream().map(month -> text(month.get("amount"))))
                .containsExactly("BRL 1000.00", "BRL 800.00");
        assertThat(summary.get("purposeTotals").valueStream()
                .filter(total -> total.get("purpose").asString().equals("TRAVEL")).map(total -> text(total.get("amount"))))
                .containsExactly("BRL 800.00");
    }

    @Test
    @DisplayName("foreignTotals é lista vazia quando não há moeda estrangeira ou o gasto foi excluído")
    void semMoedaEstrangeira() throws Exception {
        String owner = token("iso-vazio@example.com");
        String eur = createTravel(owner, "Europa", "EUR", null);
        String removed = spent(owner, eur, "40.00", "EUR", FEBRUARY, "Engano");
        deleteAs(owner, "/api/v1/ledger/entries/" + removed).andExpect(status().isNoContent());

        assertThat(totals(get(owner, "/api/v1/history/summary?" + PERIOD).get("foreignTotals"))).isEmpty();
        assertThat(totals(get(owner, "/api/v1/history?includeDeleted=true&" + PERIOD).get("foreignTotals"))).isEmpty();
        assertThat(totals(get(owner, "/api/v1/timeline?" + PERIOD).at("/totals/foreignExpenses"))).isEmpty();
    }

    @Test
    @DisplayName("viagens ficam fora do saldo acumulado, com ou sem planejado, em qualquer moeda")
    void saldoAcumulado() throws Exception {
        String owner = token("iso-acumulado@example.com");
        spent(owner, createTravel(owner, "Bahia", "BRL", "3000.00"), "800.00", "BRL", FEBRUARY, "Hotel");
        spent(owner, createTravel(owner, "Europa", "EUR", null), "100.00", "EUR", FEBRUARY, "Trem");

        assertMoney(get(owner, "/api/v1/history/summary?" + PERIOD).get("accumulatedBalance"), "0.00", "BRL");
    }

    @Test
    @DisplayName("busca no histórico: cada gasto na sua moeda, matchedTotal em BRL e subtotal em EUR com o mesmo filtro")
    void buscaComDuasMoedas() throws Exception {
        String owner = token("iso-busca@example.com");
        String eur = createTravel(owner, "Europa", "EUR", null);
        spent(owner, createEnvelope(owner, "Mercado"), "100.00", "BRL", FEBRUARY, "Jantar");
        spent(owner, eur, "40.00", "EUR", FEBRUARY, "Jantar");
        spent(owner, eur, "9.00", "EUR", FEBRUARY, "Metrô");

        JsonNode page = get(owner, "/api/v1/history?q=jantar&size=1&" + PERIOD);
        JsonNode all = get(owner, "/api/v1/history?q=jantar&" + PERIOD);

        assertThat(all.get("items").valueStream().map(item -> item.at("/entry/amount/currency").asString()))
                .containsExactlyInAnyOrder("BRL", "EUR");
        // O subtotal vale para todas as páginas, não só para a atual.
        assertThat(List.of(page, all)).allSatisfy(result -> {
            assertMoney(result.get("matchedTotal"), "100.00", "BRL");
            assertThat(totals(result.get("foreignTotals"))).containsExactly("EUR 40.00");
        });
    }

    @Test
    @DisplayName("filtro pela viagem em EUR: matchedTotal zero e subtotal em EUR")
    void filtroPorViagem() throws Exception {
        String owner = token("iso-filtro@example.com");
        String eur = createTravel(owner, "Europa", "EUR", null);
        spent(owner, eur, "300.00", "EUR", FEBRUARY, "Hotel");
        spent(owner, createEnvelope(owner, "Mercado"), "10.00", "BRL", FEBRUARY, "Pão");

        JsonNode page = get(owner, "/api/v1/history?envelopeId=" + eur + "&" + PERIOD);

        assertMoney(page.get("matchedTotal"), "0.00", "BRL");
        assertThat(totals(page.get("foreignTotals"))).containsExactly("EUR 300.00");
    }

    @Test
    @DisplayName("linha do tempo: itens na própria moeda, foreignExpenses separado e saldo só em BRL")
    void linhaDoTempo() throws Exception {
        String owner = token("iso-timeline@example.com");
        spent(owner, createEnvelope(owner, "Mercado"), "86.40", "BRL", FEBRUARY, "Mercado");
        spent(owner, createTravel(owner, "Londres", "GBP", null), "10.00", "GBP", FEBRUARY, "Metrô");

        JsonNode timeline = get(owner, "/api/v1/timeline?" + PERIOD);

        assertThat(timeline.get("items").valueStream().map(item -> text(item.get("amount"))))
                .containsExactlyInAnyOrder("BRL 86.40", "GBP 10.00");
        assertMoney(timeline.at("/totals/expenses"), "86.40", "BRL");
        assertMoney(timeline.at("/totals/balance"), "-86.40", "BRL");
        assertThat(totals(timeline.at("/totals/foreignExpenses"))).containsExactly("GBP 10.00");
        assertThat(totals(get(owner, "/api/v1/timeline?q=mercado&" + PERIOD).at("/totals/foreignExpenses"))).isEmpty();
        assertThat(totals(get(owner, "/api/v1/timeline?types=INCOME&" + PERIOD).at("/totals/foreignExpenses")))
                .isEmpty();
    }

    @Test
    @DisplayName("quem não tem relação com a viagem não vê itens nem subtotais em outra moeda")
    void terceiro() throws Exception {
        String owner = token("iso-ter-dono@example.com");
        String stranger = token("iso-ter@example.com");
        spent(owner, createTravel(owner, "Londres", "GBP", null), "10.00", "GBP", FEBRUARY, "Metrô");

        JsonNode timeline = get(stranger, "/api/v1/timeline?" + PERIOD);
        assertThat(timeline.get("items").size()).isZero();
        assertThat(totals(timeline.at("/totals/foreignExpenses"))).isEmpty();
        assertThat(totals(get(stranger, "/api/v1/history/summary?" + PERIOD).get("foreignTotals"))).isEmpty();
        assertThat(totals(get(stranger, "/api/v1/history?" + PERIOD).get("foreignTotals"))).isEmpty();
    }

    @Test
    @DisplayName("dependente não descobre pelos subtotais quanto os outros gastaram na viagem")
    void dependente() throws Exception {
        String owner = token("iso-dep-dono@example.com");
        String dependent = token("iso-dep@example.com");
        String trip = createTravel(owner, "Londres", "GBP", null);
        share(trip, "iso-dep-dono@example.com", "iso-dep@example.com", "DEPENDENT");
        spent(owner, trip, "500.00", "GBP", FEBRUARY, "Hotel");
        spent(dependent, trip, "10.00", "GBP", FEBRUARY, "Metrô");

        assertThat(totals(get(dependent, "/api/v1/timeline?" + PERIOD).at("/totals/foreignExpenses")))
                .containsExactly("GBP 10.00");
        assertThat(totals(get(dependent, "/api/v1/history?" + PERIOD).get("foreignTotals")))
                .containsExactly("GBP 10.00");
        assertThat(totals(get(dependent, "/api/v1/history/summary?" + PERIOD).get("foreignTotals")))
                .containsExactly("GBP 10.00");
    }

    @Test
    @DisplayName("edição e exclusão em viagem em EUR usam o símbolo do euro e a moeda da verba")
    void eventosEmEuro() throws Exception {
        String owner = token("iso-eventos@example.com");
        String trip = createTravel(owner, "Europa", "EUR", null);
        String entry = spent(owner, trip, "18.00", "EUR", FEBRUARY, "Museu");
        editEntry(owner, entry, trip, "20.00", "EUR", "Museu").andExpect(status().isOk());

        getAs(owner, "/api/v1/timeline?types=EXPENSE_EDITED&" + PERIOD)
                .andExpect(jsonPath("$.items[0].summary").value("Valor: € 18,00 → € 20,00"))
                .andExpect(jsonPath("$.items[0].amount.amount").value("20.00"))
                .andExpect(jsonPath("$.items[0].amount.currency").value("EUR"));

        deleteAs(owner, "/api/v1/ledger/entries/" + entry).andExpect(status().isNoContent());
        getAs(owner, "/api/v1/timeline?types=EXPENSE_DELETED&" + PERIOD)
                .andExpect(jsonPath("$.items[0].amount.currency").value("EUR"));
    }

    /** Viagem criada em janeiro (mês que será fechado), com o relógio de volta a fevereiro. */
    private String januaryTrip(String email, String name, String currency, String planned) throws Exception {
        clock.setDay("2027-01-05");
        String id = createTravel(login(email), name, currency, planned);
        clock.setDay(TODAY);
        return id;
    }

    @Test
    @DisplayName("fechamento: viagem estourada não gera sinal, estouro nem reduz a renda sem destino")
    void fechamentoSemSinais() throws Exception {
        String email = "iso-fecha@example.com";
        token(email);
        insertMonthlyIncome(userId(email), "2027-01-01", "5000.00");
        String trip = januaryTrip(email, "Bahia", "BRL", "1000.00");
        String owner = login(email);
        spent(owner, trip, "1200.00", "BRL", JANUARY, "Hotel");

        JsonNode closing = get(owner, "/api/v1/month-closing?month=2027-01");

        assertThat(closing.get("overruns").size()).isZero();
        assertThat(closing.get("signals").size()).isEqualTo(1);
        assertThat(closing.at("/signals/0/kind").asString()).isEqualTo("UNALLOCATED_INCOME");
        assertThat(closing.at("/signals/0/amount").asString()).isEqualTo("5000.00");
    }

    @Test
    @DisplayName("fechamento: despesas somam viagem em BRL e ignoram a em EUR em todos os valores")
    void fechamentoSoEmReais() throws Exception {
        String email = "iso-fecha-moeda@example.com";
        token(email);
        UUID common = insertEnvelope(userId(email), "Mercado", false);
        String brl = januaryTrip(email, "Bahia", "BRL", null);
        String eur = januaryTrip(email, "Europa", "EUR", null);
        String owner = login(email);
        spent(owner, common.toString(), "1200.00", "BRL", JANUARY, "Compras");
        spent(owner, brl, "300.00", "BRL", JANUARY, "Hotel");
        spent(owner, eur, "500.00", "EUR", JANUARY, "Trem");

        JsonNode summary = get(owner, "/api/v1/month-closing?month=2027-01").get("summary");

        assertThat(summary.get("expenses").asString()).isEqualTo("1500.00");
        assertThat(summary.get("applied").asString()).isEqualTo("0.00");
        assertThat(summary.get("netBalance").asString()).isEqualTo("-1500.00");
    }

    @Test
    @DisplayName("aporte do fechamento em viagem responde 400 e nada é criado")
    void aporteDoFechamento() throws Exception {
        String owner = token("iso-fecha-aporte@example.com");
        String trip = createTravel(owner, "Bahia", "BRL", "1000.00");

        postAs(owner, "/api/v1/month-closing/2027-01/actions",
                Map.of("contributions", List.of(Map.of("envelopeId", trip, "amount", "100.00"))))
                .andExpect(status().isBadRequest());

        assertThat(entryCount(trip)).isZero();
    }
}
