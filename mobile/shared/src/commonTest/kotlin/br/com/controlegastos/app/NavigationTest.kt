package br.com.controlegastos.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NavigationTest {
    private val start: BackStack = listOf(Route.Overview)

    @Test
    fun `starts on the overview with nowhere to go back to`() {
        assertEquals(Route.Overview, start.current)
        assertFalse(start.canGoBack)
    }

    @Test
    fun `pushes a detail and comes back to where it started`() {
        val opened = start.push(Route.EnvelopeEntries("e-1", "Combustível"))

        assertEquals(Route.EnvelopeEntries("e-1", "Combustível"), opened.current)
        assertTrue(opened.canGoBack)
        assertEquals(Route.Overview, opened.pop().current)
    }

    @Test
    fun `ignores pushing the destination already on screen`() {
        val opened = start.push(Route.Reports)

        assertEquals(opened, opened.push(Route.Reports))
    }

    @Test
    fun `restarts the stack when a bottom bar destination is chosen`() {
        val deep = start.push(Route.More).push(Route.Reports)

        val switched = deep.selectTopLevel(Route.History)

        assertEquals(Route.History, switched.current)
        assertEquals(Route.History, switched.topLevel)
        assertFalse(switched.canGoBack)
    }

    @Test
    fun `keeps the bottom bar on the destination that started the stack`() {
        val deep = listOf<Route>(Route.More).push(Route.Reports)

        assertEquals(Route.More, deep.topLevel)
    }

    @Test
    fun `stays put when there is nothing to pop`() {
        assertEquals(start, start.pop())
    }

    @Test
    fun `labels the bottom bar with words that fit a narrow phone`() {
        assertEquals(
            listOf("Início", "Verbas", "Gastos", "Mais"),
            TOP_LEVEL_ROUTES.map { it.label },
        )
    }

    @Test
    fun `keeps the screen title apart from the bottom bar label`() {
        assertEquals("Início", Route.Overview.label)
        assertEquals("Visão geral", Route.Overview.title)
    }

    @Test
    fun `titles match the current screen including stacked routes`() {
        assertEquals("Visão geral", Route.Overview.title)
        assertEquals("Verbas", Route.Envelopes.title)
        assertEquals("Metas", Route.Goals.title)
        assertEquals("Gastos", Route.History.title)
        assertEquals("Mais", Route.More.title)
        assertEquals("Gastos anuais", Route.AnnualExpenses.title)
        assertEquals("Relatórios", Route.Reports.title)
        assertEquals("Segurança", Route.Security.title)
        assertEquals("Histórico de renda", Route.IncomeHistory.title)
        assertEquals("Carteira", Route.Carteira.title)
        assertEquals("Combustível", Route.EnvelopeEntries("e-1", "Combustível").title)
    }

    @Test
    fun `pushes Carteira from More while keeping bottom bar with 4 items`() {
        val opened = listOf<Route>(Route.More).push(Route.Carteira)

        assertEquals(Route.Carteira, opened.current)
        assertEquals(Route.More, opened.topLevel)
        assertTrue(opened.canGoBack)
        assertEquals(4, TOP_LEVEL_ROUTES.size)
        assertEquals(Route.More, opened.pop().current)
    }

    @Test
    fun `pushes Goals from More while keeping bottom bar on Mais`() {
        val opened = listOf<Route>(Route.More).push(Route.Goals)

        assertEquals(Route.Goals, opened.current)
        assertEquals(Route.More, opened.topLevel)
        assertTrue(opened.canGoBack)
        assertEquals(4, TOP_LEVEL_ROUTES.size)
        assertEquals(Route.More, opened.pop().current)
    }

    @Test
    fun `simulation is stacked over goals with its own title`() {
        val stack = listOf<Route>(Route.More).push(Route.Goals).push(Route.Simulation)

        assertEquals("Simulação", stack.current.title)
        assertEquals(Route.Goals, stack.pop().current)
    }

    @Test
    fun `pushes Assinaturas from More keeping the bottom bar on Mais`() {
        val opened = listOf<Route>(Route.More).push(Route.Subscriptions)

        assertEquals("Assinaturas", opened.current.title)
        assertEquals(Route.More, opened.topLevel)
        assertEquals(Route.More, opened.pop().current)
    }

    @Test
    fun `budget split is a stacked screen with its own title`() {
        val opened = start.selectTopLevel(Route.Envelopes).push(Route.BudgetSplit)

        assertEquals("Dividir minha renda", opened.current.title)
        assertEquals(Route.Envelopes, opened.pop().current)
    }
}
