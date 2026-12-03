package br.com.controlegastos.app

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class MonthClosingScreenUiTest {

    private fun sampleClosing() = MonthClosingView(
        month = "2026-10",
        pending = true,
        summary = MonthClosingSummaryView(
            income = Money.fromApiAmount("5000.00"),
            expenses = Money.fromApiAmount("1200.00"),
            applied = Money.fromApiAmount("800.00"),
            netBalance = Money.fromApiAmount("3000.00"),
        ),
        signals = listOf(
            MonthClosingSignalView(MonthClosingSignalKind.UNALLOCATED_INCOME, Money.fromApiAmount("100.00")),
            MonthClosingSignalView(
                MonthClosingSignalKind.LIMIT_UNUSED,
                Money.fromApiAmount("80.00"),
                envelopeId = "e-limit",
                name = "Lazer",
            ),
            MonthClosingSignalView(
                MonthClosingSignalKind.GOAL_UNDERFUNDED,
                Money.fromApiAmount("150.00"),
                envelopeId = "e-goal",
                name = "Investimentos",
            ),
        ),
        overruns = emptyList(),
    )

    private class ClosingGateway(var closing: MonthClosingView) : MonthClosingGateway {
        val ackMonths = mutableListOf<String>()
        override suspend fun loadClosing(month: String?) = closing
        override suspend fun acknowledge(month: String) {
            ackMonths += month
        }
        override suspend fun applyActions(month: String, actions: MonthClosingActionsInput) = Unit
    }

    private class Envelopes : EnvelopeGateway {
        override suspend fun listEnvelopes(month: YearMonth?) = listOf(
            EnvelopeView(
                id = "g1",
                name = "Investimentos",
                purpose = EnvelopePurpose.GOAL.api,
                baseAmount = Money.fromApiAmount("200.00"),
                available = Money.fromApiAmount("200.00"),
                isNegative = false,
                role = EnvelopeRole.OWNER,
                version = 1,
            ),
        )
        override suspend fun createEnvelope(envelope: NewEnvelope) = error("não usado")
        override suspend fun updateEnvelope(id: String, edit: EnvelopeEdit) = error("não usado")
        override suspend fun archiveEnvelope(id: String) = error("não usado")
    }

    @Test
    fun `three signal kinds show portuguese labels and distinct tones`() = runComposeUiTest {
        val tones = mutableMapOf<MonthClosingSignalKind, Color>()
        setContent {
            VerbasTheme(darkTheme = false) {
                sampleClosing().signals.forEach { signal ->
                    SignalMarker(signal)
                    tones[signal.kind] = signalToneColors(signal.tone).border
                }
            }
        }
        waitForIdle()

        onNodeWithText("Renda não alocada").assertIsDisplayed()
        onNodeWithText("Economia no limite").assertIsDisplayed()
        onNodeWithText("Meta abaixo do plano").assertIsDisplayed()

        assertEquals(3, tones.values.toSet().size)
        assertNotEquals(tones[MonthClosingSignalKind.UNALLOCATED_INCOME], tones[MonthClosingSignalKind.LIMIT_UNUSED])
        assertNotEquals(tones[MonthClosingSignalKind.LIMIT_UNUSED], tones[MonthClosingSignalKind.GOAL_UNDERFUNDED])
        assertNotEquals(tones[MonthClosingSignalKind.UNALLOCATED_INCOME], tones[MonthClosingSignalKind.GOAL_UNDERFUNDED])
    }

    @Test
    fun `decision step shows primary aporte secondary permanente and manter`() = runComposeUiTest {
        val gateway = ClosingGateway(sampleClosing())
        val controller = MonthClosingController(gateway, Envelopes())
        runSuspend { controller.checkPending() }
        runSuspend { controller.goNext() }

        setContent {
            VerbasTheme(darkTheme = false) {
                MonthClosingHost(controller)
            }
        }
        waitForIdle()

        onNodeWithText(MonthClosingController.PRIMARY_CTA).assertIsDisplayed()
        onNodeWithText(MonthClosingController.SECONDARY_CTA).assertIsDisplayed()
        onNodeWithText(MonthClosingController.KEEP_CTA).assertIsDisplayed()
        onNodeWithText(MonthClosingController.TRANSFORM_CTA).assertIsDisplayed()
        onNodeWithText("Renda não alocada").assertIsDisplayed()
        onNodeWithText(MonthClosingController.LIMIT_UNUSED_HINT, substring = true).assertIsDisplayed()
        // Copy proíbe afirmar carry; a dica usa “não fica guardado automaticamente”.
        assertFalse(MonthClosingController.LIMIT_UNUSED_HINT.contains("saldo transferível"))
        assertFalse(MonthClosingController.LIMIT_UNUSED_HINT.contains("próximo mês"))
        assertTrue(MonthClosingController.LIMIT_UNUSED_HINT.contains("não fica guardado automaticamente"))
    }

    @Test
    fun `manter acknowledges without contribution`() = runComposeUiTest {
        val gateway = ClosingGateway(sampleClosing())
        val controller = MonthClosingController(gateway, Envelopes())
        runSuspend { controller.checkPending() }
        runSuspend { controller.goNext() }

        setContent {
            VerbasTheme(darkTheme = false) {
                MonthClosingHost(controller)
            }
        }
        waitForIdle()

        onNodeWithContentDescription(MonthClosingController.KEEP_CTA).performClick()
        waitForIdle()

        assertEquals(listOf("2026-10"), gateway.ackMonths)
        assertTrue(controller.state is MonthClosingUiState.Dismissed)
    }

    @Test
    fun `signal kind labels and tones match the web contract`() {
        assertEquals("Renda não alocada", MonthClosingSignalKind.UNALLOCATED_INCOME.labelPt())
        assertEquals("Economia no limite", MonthClosingSignalKind.LIMIT_UNUSED.labelPt())
        assertEquals("Meta abaixo do plano", MonthClosingSignalKind.GOAL_UNDERFUNDED.labelPt())
        assertEquals(MonthClosingSignalTone.ACCENT, MonthClosingSignalKind.UNALLOCATED_INCOME.tone())
        assertEquals(MonthClosingSignalTone.SUCCESS, MonthClosingSignalKind.LIMIT_UNUSED.tone())
        assertEquals(MonthClosingSignalTone.DANGER, MonthClosingSignalKind.GOAL_UNDERFUNDED.tone())
    }
}
