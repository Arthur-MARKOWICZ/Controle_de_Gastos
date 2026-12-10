package br.com.controlegastos.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TimelineControllerTest {
    @Test
    fun `primeira carga mostra conteudo e guarda o cursor`() = runSuspend {
        val gateway = FakeTimelineGateway(listOf(page(listOf("a", "b"), next = "c1")))
        val controller = TimelineController(gateway)

        controller.load("2026-12-01", "2026-12-31")

        val state = assertIs<TimelineState.Content>(controller.state)
        assertEquals(listOf("a", "b"), state.items.map { it.id })
        assertEquals("c1", state.nextCursor)
        assertEquals(Triple("2026-12-01", "2026-12-31", null), gateway.calls.single())
    }

    @Test
    fun `estado fica Loading enquanto a primeira pagina chega`() = runSuspend {
        lateinit var controller: TimelineController
        var seen: TimelineState? = null
        val gateway = FakeTimelineGateway(listOf(page(listOf("a")))) { seen = controller.state }
        controller = TimelineController(gateway)

        controller.load("2026-12-01", "2026-12-31")

        assertEquals(TimelineState.Loading, seen)
    }

    @Test
    fun `periodo sem itens vira Empty`() = runSuspend {
        val controller = TimelineController(FakeTimelineGateway(listOf(page(emptyList()))))

        controller.load("2026-12-01", "2026-12-31")

        assertEquals(TimelineState.Empty, controller.state)
    }

    @Test
    fun `falha na primeira carga vira Error e tentar de novo repete o mesmo periodo`() = runSuspend {
        val gateway = FakeTimelineGateway(listOf(page(listOf("a"))))
        gateway.failure = IllegalStateException("x")
        val controller = TimelineController(gateway)

        controller.load("2026-12-01", "2026-12-31")
        val error = assertIs<TimelineState.Error>(controller.state)
        assertEquals("Não foi possível carregar a linha do tempo.", error.message)

        gateway.failure = null
        controller.retry()

        assertIs<TimelineState.Content>(controller.state)
        assertEquals(listOf("2026-12-01" to "2026-12-31", "2026-12-01" to "2026-12-31"), gateway.calls.map { it.first to it.second })
    }

    @Test
    fun `sessao expirada fica em lastFailure`() = runSuspend {
        val gateway = FakeTimelineGateway(emptyList())
        gateway.failure = ApiException(401, "UNAUTHORIZED", "x")
        val controller = TimelineController(gateway)

        controller.load("2026-12-01", "2026-12-31")

        assertTrue(controller.lastFailure!!.isSessionExpired())
    }

    @Test
    fun `carregar mais anexa sem duplicar ids e some o cursor no fim`() = runSuspend {
        val gateway = FakeTimelineGateway(
            listOf(page(listOf("a", "b"), next = "c1"), page(listOf("b", "c"), next = null)),
        )
        val controller = TimelineController(gateway)
        controller.load("2026-12-01", "2026-12-31")

        controller.loadMore()

        val state = assertIs<TimelineState.Content>(controller.state)
        assertEquals(listOf("a", "b", "c"), state.items.map { it.id })
        assertNull(state.nextCursor)
        assertEquals("c1", gateway.calls.last().third)
    }

    @Test
    fun `falha ao carregar mais preserva itens e permite tentar de novo`() = runSuspend {
        val gateway = FakeTimelineGateway(listOf(page(listOf("a"), next = "c1"), page(listOf("b"), next = null)))
        val controller = TimelineController(gateway)
        controller.load("2026-12-01", "2026-12-31")

        gateway.failure = IllegalStateException("x")
        controller.loadMore()

        val failed = assertIs<TimelineState.Content>(controller.state)
        assertEquals(listOf("a"), failed.items.map { it.id })
        assertEquals("c1", failed.nextCursor)
        assertEquals("Não foi possível carregar mais eventos.", failed.loadMoreError)
        assertEquals(false, failed.loadingMore)

        gateway.failure = null
        controller.loadMore()

        val ok = assertIs<TimelineState.Content>(controller.state)
        assertEquals(listOf("a", "b"), ok.items.map { it.id })
        assertNull(ok.loadMoreError)
    }

    @Test
    fun `segundo clique durante a carga nao dispara nova requisicao`() = runSuspend {
        lateinit var controller: TimelineController
        var reentered = false
        val gateway = FakeTimelineGateway(listOf(page(listOf("a"), next = "c1"), page(listOf("b"), next = null))) {
            if (it != null && !reentered) {
                reentered = true
                controller.loadMore()
            }
        }
        controller = TimelineController(gateway)
        controller.load("2026-12-01", "2026-12-31")

        controller.loadMore()

        assertEquals(2, gateway.calls.size)
    }

    @Test
    fun `trocar de periodo descarta cursor e itens`() = runSuspend {
        val gateway = FakeTimelineGateway(
            listOf(page(listOf("a"), next = "c1"), page(listOf("n1"), next = null)),
        )
        val controller = TimelineController(gateway)
        controller.load("2026-12-01", "2026-12-31")

        controller.load("2026-11-01", "2026-11-30")

        val state = assertIs<TimelineState.Content>(controller.state)
        assertEquals(listOf("n1"), state.items.map { it.id })
        assertNull(state.nextCursor)
        assertEquals(Triple("2026-11-01", "2026-11-30", null), gateway.calls.last())
    }

    @Test
    fun `exibe exatamente os itens da API sem filtrar nem reordenar`() = runSuspend {
        val received = listOf(
            timelineItem("z", "EXPENSE", day = "2026-12-01", cents = 100, description = "Casa 1"),
            timelineItem("a", "EXPENSE", day = "2026-12-09", cents = 200, description = "Casa 2"),
            timelineItem("m", "EXPENSE_DELETED", day = "2026-12-05", cents = 300, description = "Casa 3"),
        )
        val controller = TimelineController(FakeTimelineGateway(listOf(TimelinePageView(received, null))))

        controller.load("2026-12-01", "2026-12-31")

        assertEquals(received, assertIs<TimelineState.Content>(controller.state).items)
    }

    @Test
    fun `terceiro sem dados recebe lista vazia e fica em Empty`() = runSuspend {
        val controller = TimelineController(FakeTimelineGateway(listOf(page(emptyList()))))

        controller.load("2026-12-01", "2026-12-31")

        assertEquals(TimelineState.Empty, controller.state)
        assertNull(controller.lastFailure)
    }

    private fun page(ids: List<String>, next: String? = null) =
        TimelinePageView(ids.map { timelineItem(it, cents = 100) }, next)
}

private class FakeTimelineGateway(
    private val pages: List<TimelinePageView>,
    private val onCall: suspend (String?) -> Unit = {},
) : LedgerGateway by UnavailableGateway {
    val calls = mutableListOf<Triple<String, String, String?>>()
    var failure: Throwable? = null
    private var next = 0

    override suspend fun loadTimeline(
        from: String,
        to: String,
        types: List<String>,
        q: String,
        cursor: String?,
        size: Int,
    ): TimelinePageView {
        calls += Triple(from, to, cursor)
        onCall(cursor)
        failure?.let { throw it }
        return pages[next++]
    }
}

