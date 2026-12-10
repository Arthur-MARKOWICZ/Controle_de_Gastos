package br.com.controlegastos.app

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred

@OptIn(ExperimentalTestApi::class)
class TimelineScreenUiTest {

    private fun ComposeUiTest.show(
        gateway: TimelineUiGateway,
        onSessionExpired: () -> Unit = {},
    ) {
        val controller = HistoryController(gateway, YearMonth(2026, 12))
        setContent {
            VerbasTheme(darkTheme = false) {
                HistoryScreen(
                    controller = controller,
                    envelopeGateway = TimelineUiEnvelopes,
                    today = "2026-12-10",
                    timeline = TimelineController(gateway),
                    onSessionExpired = onSessionExpired,
                )
            }
        }
        waitUntil(timeoutMillis = 5_000) { runCatching { onNodeWithText("Linha do tempo").assertExists(); true }.getOrDefault(false) }
    }

    private fun ComposeUiTest.waitForText(text: String) =
        waitUntil(timeoutMillis = 5_000) { runCatching { onNodeWithText(text).assertExists(); true }.getOrDefault(false) }

    @Test
    fun `alterna para a linha do tempo, mostra dias, tipos e valores com sinal`() = runComposeUiTest {
        val gateway = TimelineUiGateway(
            pages = mutableListOf(
                TimelinePageView(
                    listOf(
                        timelineItem("1", "EXPENSE", "2026-12-10", 8640, "Mercado"),
                        timelineItem("2", "INCOME", "2026-12-09", 120000, "13º salário"),
                        timelineItem("3", "MONTH_CLOSING", "2026-12-09", null, null, "Novembro fechado"),
                    ),
                    null,
                ),
            ),
        )
        show(gateway)
        onNodeWithText("Lista").assertIsSelected()
        onNodeWithText("Linha do tempo").assertIsNotSelected()

        onNodeWithText("Linha do tempo").performClick()
        waitForText("Hoje · 10/12/2026")

        onNodeWithText("Linha do tempo").assertIsSelected()
        onNodeWithText("Lista").assertIsNotSelected()
        onNodeWithText("Ontem · 09/12/2026").assertExists()
        onNodeWithText("Mercado").assertExists()
        onNodeWithText("Gasto").assertExists()
        // Total do dia e valor do item repetem o mesmo texto.
        assertEquals(2, onAllNodesWithTextCount("− R$ 86,40"))
        onNodeWithText("Renda extra").assertExists()
        onNodeWithText("Mês fechado").assertExists()
        onNodeWithText("Novembro fechado").assertExists()
        assertEquals("2026-12-01" to "2026-12-31", gateway.calls.first().let { it.from to it.to })
        // Busca e filtros da lista não aparecem aqui.
        onNodeWithText("Filtros").assertDoesNotExist()

        onNodeWithText("Lista").performClick()
        waitForText("Lançamentos")
        onNodeWithText("Lista").assertIsSelected()
        onNodeWithText("Linha do tempo").assertIsNotSelected()
    }

    @Test
    fun `trocar de mes recarrega o feed pela primeira pagina`() = runComposeUiTest {
        val gateway = TimelineUiGateway(
            pages = mutableListOf(
                TimelinePageView(listOf(timelineItem("1", day = "2026-12-10", cents = 100, description = "Dez")), null),
                TimelinePageView(listOf(timelineItem("2", day = "2026-11-20", cents = 100, description = "Nov")), null),
            ),
        )
        show(gateway)
        onNodeWithText("Linha do tempo").performClick()
        waitForText("Dez")

        onNodeWithText("Anterior").performClick()
        waitForText("Nov")

        val last = gateway.calls.last()
        assertEquals("2026-11-01" to "2026-11-30", last.from to last.to)
        assertEquals(null, last.cursor)
    }

    @Test
    fun `carregar mais anexa a segunda pagina e o botao some no fim`() = runComposeUiTest {
        val gateway = TimelineUiGateway(
            pages = mutableListOf(
                TimelinePageView(listOf(timelineItem("1", day = "2026-12-10", cents = 100, description = "Primeiro")), "c1"),
                TimelinePageView(listOf(timelineItem("2", day = "2026-12-10", cents = 100, description = "Segundo")), null),
            ),
        )
        show(gateway)
        onNodeWithText("Linha do tempo").performClick()
        waitForText("Carregar mais")

        onNodeWithText("Carregar mais").performClick()
        waitForText("Segundo")

        onNodeWithText("Primeiro").assertExists()
        onNodeWithText("Carregar mais").assertDoesNotExist()
        assertEquals("c1", gateway.calls.last().cursor)
    }

    @Test
    fun `periodo sem itens mostra o estado vazio`() = runComposeUiTest {
        show(TimelineUiGateway(pages = mutableListOf(TimelinePageView(emptyList(), null))))
        onNodeWithText("Linha do tempo").performClick()
        waitForText("Nenhum evento neste período.")
        onNodeWithText("Carregar mais").assertDoesNotExist()
    }

    @Test
    fun `falha na primeira carga mostra erro e tentar de novo repete o periodo`() = runComposeUiTest {
        val gateway = TimelineUiGateway(
            pages = mutableListOf(TimelinePageView(listOf(timelineItem("1", day = "2026-12-10", cents = 100, description = "Ok")), null)),
        )
        gateway.failure = IllegalStateException("x")
        show(gateway)
        onNodeWithText("Linha do tempo").performClick()
        waitForText("Não foi possível carregar a linha do tempo.")

        gateway.failure = null
        onNodeWithText("Tentar de novo").performClick()
        waitForText("Ok")

        assertEquals(2, gateway.calls.size)
        assertEquals(gateway.calls[0].from to gateway.calls[0].to, gateway.calls[1].from to gateway.calls[1].to)
    }

    @Test
    fun `sessao expirada na linha do tempo aciona o fluxo de sessao expirada`() = runComposeUiTest {
        val gateway = TimelineUiGateway(pages = mutableListOf())
        gateway.failure = ApiException(401, "UNAUTHORIZED", "x")
        var expired = 0
        show(gateway) { expired++ }
        onNodeWithText("Linha do tempo").performClick()
        waitUntil(timeoutMillis = 5_000) { expired > 0 }
        assertTrue(expired > 0)
    }

    @Test
    fun `segundo toque em Carregar mais durante a carga nao faz nova chamada`() = runComposeUiTest {
        val gateway = TimelineUiGateway(
            pages = mutableListOf(
                TimelinePageView(listOf(timelineItem("1", day = "2026-12-10", cents = 100, description = "Primeiro")), "c1"),
                TimelinePageView(listOf(timelineItem("2", day = "2026-12-10", cents = 100, description = "Segundo")), null),
            ),
        )
        show(gateway)
        onNodeWithText("Linha do tempo").performClick()
        waitForText("Carregar mais")
        val gate = CompletableDeferred<Unit>()
        gateway.gate = gate

        onNodeWithText("Carregar mais").performClick()
        // O botão dá lugar ao indicador; um segundo toque não tem onde cair (e o controller também ignora).
        runCatching { onNodeWithText("Carregar mais").performClick() }
        gate.complete(Unit)
        waitForText("Segundo")

        assertEquals(1, gateway.calls.count { it.cursor == "c1" })
        assertEquals(2, gateway.calls.size)
    }

    @Test
    fun `falha ao carregar mais mantem itens, avisa e tentar de novo repete a chamada`() = runComposeUiTest {
        val gateway = TimelineUiGateway(
            pages = mutableListOf(
                TimelinePageView(listOf(timelineItem("1", day = "2026-12-10", cents = 100, description = "Primeiro")), "c1"),
                TimelinePageView(listOf(timelineItem("2", day = "2026-12-10", cents = 100, description = "Segundo")), null),
            ),
        )
        show(gateway)
        onNodeWithText("Linha do tempo").performClick()
        waitForText("Carregar mais")

        gateway.failure = IllegalStateException("x")
        onNodeWithText("Carregar mais").performClick()
        waitForText("Não foi possível carregar mais eventos.")
        onNodeWithText("Primeiro").assertExists()

        gateway.failure = null
        onNodeWithText("Tentar de novo").performClick()
        waitForText("Segundo")

        onNodeWithText("Primeiro").assertExists()
        assertEquals(listOf(null, "c1", "c1"), gateway.calls.map { it.cursor })
    }

    @Test
    fun `chip Mes passado com a linha do tempo aberta recarrega da primeira pagina`() = runComposeUiTest {
        val gateway = TimelineUiGateway(
            pages = mutableListOf(
                TimelinePageView(listOf(timelineItem("1", day = "2026-12-10", cents = 100, description = "Dez")), "c1"),
                TimelinePageView(listOf(timelineItem("2", day = "2026-11-20", cents = 100, description = "Nov")), null),
            ),
        )
        show(gateway)
        onNodeWithText("Linha do tempo").performClick()
        waitForText("Dez")

        onNodeWithText("Mês passado").performClick()
        waitForText("Nov")

        val last = gateway.calls.last()
        assertEquals(Triple("2026-11-01", "2026-11-30", null), Triple(last.from, last.to, last.cursor))
        onNodeWithText("Dez").assertDoesNotExist()
    }

    private fun ComposeUiTest.onAllNodesWithTextCount(text: String) =
        onAllNodesWithText(text).fetchSemanticsNodes().size
}

private data class TimelineCall(val from: String, val to: String, val cursor: String?)

private object TimelineUiEnvelopes : EnvelopeGateway by UnavailableGateway {
    override suspend fun listEnvelopes(month: YearMonth?): List<EnvelopeView> = emptyList()
}

private class TimelineUiGateway(val pages: MutableList<TimelinePageView>) : LedgerGateway by UnavailableGateway {
    val calls = mutableListOf<TimelineCall>()
    var failure: Throwable? = null
    var gate: CompletableDeferred<Unit>? = null

    override suspend fun loadHistory(
        from: String,
        to: String,
        page: Int,
        includeDeleted: Boolean,
        filter: HistoryFilter,
        size: Int,
    ) = HistoryPageView(emptyList(), 0, false)

    override suspend fun loadHistorySummary(from: String, to: String) =
        HistorySummaryView(Money(0), Money(0), Money(0), Money(0), Money(0), emptyList(), emptyList())

    override suspend fun loadTimeline(
        from: String,
        to: String,
        types: List<String>,
        q: String,
        cursor: String?,
        size: Int,
    ): TimelinePageView {
        calls += TimelineCall(from, to, cursor)
        failure?.let { throw it }
        if (cursor != null) gate?.await()
        return pages.removeAt(0)
    }
}
