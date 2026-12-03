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
        override suspend fun loadClosing(month: String?) = closing
        override suspend fun acknowledge(month: String) {
            ackMonths += month
            closing = closing.copy(pending = false)
        }
        override suspend fun applyActions(month: String, actions: MonthClosingActionsInput) {
            this.actions += month to actions
            closing = closing.copy(pending = false)
        }
    }

    private class FakeEnvelopes(var items: List<EnvelopeView> = emptyList()) : EnvelopeGateway {
        override suspend fun listEnvelopes(month: YearMonth?) = items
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
}
