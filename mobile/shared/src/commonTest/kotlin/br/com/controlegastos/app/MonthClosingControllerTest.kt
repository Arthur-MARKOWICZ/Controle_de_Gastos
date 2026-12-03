package br.com.controlegastos.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class MonthClosingControllerTest {

    private fun sampleClosing(
        pending: Boolean = true,
        overruns: List<MonthClosingOverrunView> = emptyList(),
        signals: List<MonthClosingSignalView> = listOf(
            MonthClosingSignalView(MonthClosingSignalKind.UNALLOCATED_INCOME, Money.fromApiAmount("100.00")),
        ),
    ) = MonthClosingView(
        month = "2026-10",
        pending = pending,
        summary = MonthClosingSummaryView(
            income = Money.fromApiAmount("5000.00"),
            expenses = Money.fromApiAmount("1000.00"),
            applied = Money.fromApiAmount("500.00"),
            netBalance = Money.fromApiAmount("3500.00"),
        ),
        signals = signals,
        overruns = overruns,
    )

    private class FakeClosing(
        var closing: MonthClosingView = MonthClosingView(
            month = "2026-10",
            pending = true,
            summary = MonthClosingSummaryView(Money(0), Money(0), Money(0), Money(0)),
            signals = emptyList(),
            overruns = emptyList(),
        ),
    ) : MonthClosingGateway {
        var ackMonths = mutableListOf<String>()
        var actions = mutableListOf<Pair<String, MonthClosingActionsInput>>()
        var failing = false
        override suspend fun loadClosing(month: String?): MonthClosingView {
            if (failing) error("rede")
            return closing
        }
        override suspend fun acknowledge(month: String) {
            if (failing) error("rede")
            ackMonths += month
            closing = closing.copy(pending = false)
        }
        override suspend fun applyActions(month: String, actions: MonthClosingActionsInput) {
            if (failing) error("rede")
            this.actions += month to actions
            closing = closing.copy(pending = false)
        }
    }

    private class FakeEnvelopes(var items: List<EnvelopeView> = emptyList()) : EnvelopeGateway {
        var failing = false
        override suspend fun listEnvelopes(month: YearMonth?): List<EnvelopeView> {
            if (failing) error("rede")
            return items
        }
        override suspend fun createEnvelope(envelope: NewEnvelope) = error("não usado")
        override suspend fun updateEnvelope(id: String, edit: EnvelopeEdit) = error("não usado")
        override suspend fun archiveEnvelope(id: String) = error("não usado")
    }

    private fun goal(id: String = "g1", name: String = "Investimentos") = EnvelopeView(
        id = id,
        name = name,
        purpose = EnvelopePurpose.GOAL.api,
        baseAmount = Money.fromApiAmount("200.00"),
        available = Money.fromApiAmount("200.00"),
        isNegative = false,
        role = EnvelopeRole.OWNER,
        version = 1,
    )

    @Test
    fun `pending closing opens the guided flow on summary`() = runSuspend {
        val closing = FakeClosing(sampleClosing(pending = true))
        val controller = MonthClosingController(closing, FakeEnvelopes())

        controller.checkPending()

        val active = assertIs<MonthClosingUiState.Active>(controller.state)
        assertEquals(MonthClosingStep.SUMMARY, active.step)
        assertTrue(controller.visible)
    }

    @Test
    fun `already acknowledged does not show the flow`() = runSuspend {
        val closing = FakeClosing(sampleClosing(pending = false))
        val controller = MonthClosingController(closing, FakeEnvelopes())

        controller.checkPending()

        assertIs<MonthClosingUiState.Idle>(controller.state)
        assertFalse(controller.visible)
    }

    @Test
    fun `manter acknowledges without contribution`() = runSuspend {
        val closing = FakeClosing(sampleClosing())
        val controller = MonthClosingController(closing, FakeEnvelopes())
        controller.checkPending()

        assertTrue(controller.keepPlan())

        assertEquals(listOf("2026-10"), closing.ackMonths)
        assertTrue(closing.actions.isEmpty())
        assertIs<MonthClosingUiState.Dismissed>(controller.state)
    }

    @Test
    fun `after dismiss checkPending does not reopen`() = runSuspend {
        val closing = FakeClosing(sampleClosing())
        val controller = MonthClosingController(closing, FakeEnvelopes())
        controller.checkPending()
        controller.keepPlan()
        closing.closing = sampleClosing(pending = true)

        controller.checkPending()

        assertIs<MonthClosingUiState.Dismissed>(controller.state)
    }

    @Test
    fun `aporte pontual posts contribution and dismisses`() = runSuspend {
        val closing = FakeClosing(sampleClosing())
        val envelopes = FakeEnvelopes(listOf(goal()))
        val controller = MonthClosingController(closing, envelopes)
        controller.checkPending()
        controller.goNext()
        controller.openContribute()

        assertTrue(controller.contribute("g1", Money.fromApiAmount("100.00")))

        val posted = closing.actions.single()
        assertEquals("2026-10", posted.first)
        assertEquals("g1", posted.second.contributions.single().envelopeId)
        assertEquals(Money.fromApiAmount("100.00"), posted.second.contributions.single().amount)
        assertTrue(posted.second.baseAdjustments.isEmpty())
        assertTrue(closing.ackMonths.isEmpty())
        assertIs<MonthClosingUiState.Dismissed>(controller.state)
    }

    @Test
    fun `summary skips overruns when empty and lands on decision`() = runSuspend {
        val closing = FakeClosing(sampleClosing(overruns = emptyList()))
        val controller = MonthClosingController(closing, FakeEnvelopes())
        controller.checkPending()

        controller.goNext()

        val active = assertIs<MonthClosingUiState.Active>(controller.state)
        assertEquals(MonthClosingStep.DECISION, active.step)
    }

    @Test
    fun `summary goes to overruns when present`() = runSuspend {
        val closing = FakeClosing(
            sampleClosing(
                overruns = listOf(
                    MonthClosingOverrunView("e1", "Mercado", "LIMIT", Money.fromApiAmount("-10.00")),
                ),
            ),
        )
        val controller = MonthClosingController(closing, FakeEnvelopes())
        controller.checkPending()

        controller.goNext()

        assertEquals(MonthClosingStep.OVERRUNS, assertIs<MonthClosingUiState.Active>(controller.state).step)
    }

    @Test
    fun `accumulatingOwned keeps only owner GOAL SAVINGS and ANNUAL`() {
        val controller = MonthClosingController(FakeClosing(), FakeEnvelopes())
        val ownedGoal = goal()
        val participantGoal = ownedGoal.copy(id = "p1", role = EnvelopeRole.PARTICIPANT)
        val limit = ownedGoal.copy(id = "l1", purpose = EnvelopePurpose.LIMIT.api)

        val kept = controller.accumulatingOwned(listOf(ownedGoal, participantGoal, limit))

        assertEquals(listOf("g1"), kept.map { it.id })
    }

    private val overrun = MonthClosingOverrunView("e1", "Mercado", "LIMIT", Money.fromApiAmount("-10.00"))

    @Test
    fun `network failure on load leaves the app usable`() = runSuspend {
        val controller = MonthClosingController(FakeClosing().apply { failing = true }, FakeEnvelopes())

        controller.checkPending()

        assertIs<MonthClosingUiState.Idle>(controller.state)
    }

    @Test
    fun `goBack walks the steps in reverse`() = runSuspend {
        val controller = MonthClosingController(FakeClosing(sampleClosing(overruns = listOf(overrun))), FakeEnvelopes(listOf(goal())))
        controller.checkPending()
        controller.goBack() // SUMMARY: sem passo anterior
        controller.goNext()
        controller.goNext()
        assertEquals(MonthClosingStep.DECISION, assertIs<MonthClosingUiState.Active>(controller.state).step)
        controller.goNext() // DECISION: sem próximo
        controller.goBack()
        assertEquals(MonthClosingStep.OVERRUNS, assertIs<MonthClosingUiState.Active>(controller.state).step)
        controller.goBack()
        assertEquals(MonthClosingStep.SUMMARY, assertIs<MonthClosingUiState.Active>(controller.state).step)
        controller.goNext()
        controller.goNext()
        controller.openContribute()
        controller.goBack()
        assertEquals(MonthClosingStep.DECISION, assertIs<MonthClosingUiState.Active>(controller.state).step)
    }

    @Test
    fun `goBack from decision skips overruns when empty`() = runSuspend {
        val controller = MonthClosingController(FakeClosing(sampleClosing()), FakeEnvelopes())
        controller.checkPending()
        controller.goNext()

        controller.goBack()

        assertEquals(MonthClosingStep.SUMMARY, assertIs<MonthClosingUiState.Active>(controller.state).step)
    }

    @Test
    fun `actions are ignored when no closing is active`() = runSuspend {
        val controller = MonthClosingController(FakeClosing(), FakeEnvelopes())

        controller.goNext()
        controller.goBack()
        controller.openContribute()
        controller.openPermanent()

        assertFalse(controller.keepPlan())
        assertFalse(controller.contribute("g1", Money.fromApiAmount("1.00")))
        assertFalse(controller.makePermanent("g1", Money.fromApiAmount("1.00"), 1))
        assertIs<MonthClosingUiState.Idle>(controller.state)
    }

    @Test
    fun `keepPlan failure keeps the flow open with a message`() = runSuspend {
        val closing = FakeClosing(sampleClosing())
        val controller = MonthClosingController(closing, FakeEnvelopes())
        controller.checkPending()
        closing.failing = true

        assertFalse(controller.keepPlan())

        val active = assertIs<MonthClosingUiState.Active>(controller.state)
        assertFalse(active.busy)
        assertEquals("Não foi possível manter o plano agora.", active.message)
    }

    @Test
    fun `openContribute and openPermanent report envelope load failures`() = runSuspend {
        val envelopes = FakeEnvelopes()
        val controller = MonthClosingController(FakeClosing(sampleClosing()), envelopes)
        controller.checkPending()
        envelopes.failing = true

        controller.openContribute()
        assertEquals("Não foi possível carregar as verbas para aporte.", assertIs<MonthClosingUiState.Active>(controller.state).message)
        controller.openPermanent()
        assertEquals("Não foi possível carregar as verbas.", assertIs<MonthClosingUiState.Active>(controller.state).message)
    }

    @Test
    fun `contribute rejects zero and reports gateway failure`() = runSuspend {
        val closing = FakeClosing(sampleClosing())
        val controller = MonthClosingController(closing, FakeEnvelopes(listOf(goal())))
        controller.checkPending()

        assertFalse(controller.contribute("g1", Money(0)))
        assertEquals("Informe um valor maior que zero.", assertIs<MonthClosingUiState.Active>(controller.state).message)

        closing.failing = true
        assertFalse(controller.contribute("g1", Money.fromApiAmount("5.00")))
        assertEquals("Não foi possível registrar o aporte.", assertIs<MonthClosingUiState.Active>(controller.state).message)
    }

    @Test
    fun `tornar permanente posts base adjustment and dismisses`() = runSuspend {
        val closing = FakeClosing(sampleClosing())
        val controller = MonthClosingController(closing, FakeEnvelopes(listOf(goal())))
        controller.checkPending()
        controller.openPermanent()
        assertEquals(listOf("g1"), assertIs<MonthClosingUiState.Active>(controller.state).destinations.map { it.id })

        assertTrue(controller.makePermanent("g1", Money.fromApiAmount("300.00"), 1))

        val adjustment = closing.actions.single().second.baseAdjustments.single()
        assertEquals("g1", adjustment.envelopeId)
        assertEquals(1L, adjustment.version)
        assertIs<MonthClosingUiState.Dismissed>(controller.state)
    }

    @Test
    fun `makePermanent failure keeps the flow open`() = runSuspend {
        val closing = FakeClosing(sampleClosing())
        val controller = MonthClosingController(closing, FakeEnvelopes())
        controller.checkPending()
        closing.failing = true

        assertFalse(controller.makePermanent("g1", Money.fromApiAmount("300.00"), 1))

        assertEquals("Não foi possível tornar a mudança permanente.", assertIs<MonthClosingUiState.Active>(controller.state).message)
    }
}
