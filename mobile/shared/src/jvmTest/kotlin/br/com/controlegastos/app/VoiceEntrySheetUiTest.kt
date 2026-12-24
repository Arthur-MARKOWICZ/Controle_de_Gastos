package br.com.controlegastos.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Folha preenchida pela voz (spec ui-mobile/voice-entry). */
@OptIn(ExperimentalTestApi::class)
class VoiceEntrySheetUiTest {

    private val envelopes = listOf("Mercado", "Casa").map {
        EnvelopeView(
            id = it,
            name = it,
            purpose = EnvelopePurpose.LIMIT.api,
            baseAmount = Money(50_000),
            available = Money(10_000),
            isNegative = false,
        )
    }

    private class FakeVoice(var text: String) : VoiceInput {
        var requests = 0

        override fun listen(onText: (String) -> Unit) {
            requests++
            onText(text)
        }
    }

    @Test
    fun `ditado pelo atalho preenche a folha com verba fora do card e nada e enviado antes de confirmar`() =
        runComposeUiTest {
            val voice = FakeVoice("gastei 32 na casa ontem")
            val sent = mutableListOf<Pair<String, NewLedgerEntry>>()
            setContent {
                VerbasTheme(darkTheme = false) {
                    CompositionLocalProvider(LocalVoiceInput provides voice) {
                        VoiceEntrySheet(
                            envelopes = envelopes.take(1),
                            voiceEnvelopes = envelopes,
                            initialEnvelopeId = "Mercado",
                            kind = LedgerKind.EXPENSE,
                            month = YearMonth(2026, 12),
                            today = "2026-12-23",
                            onSubmit = { id, entry, _ -> sent += id to entry },
                            onDismiss = {},
                            startListening = true,
                        )
                    }
                }
            }

            waitForIdle()
            assertEquals(1, voice.requests)
            onNodeWithText("Casa").assertIsSelected()
            onNodeWithText("22/12/2026").assertExists()
            assertTrue(sent.isEmpty())

            onNodeWithText("Registrar").performScrollTo().performClick()

            val (id, entry) = sent.single()
            assertEquals("Casa", id)
            assertEquals(Money(3_200), entry.amount)
        }

    @Test
    fun `novo pedido do atalho com a folha aberta reinicia o estado e ouve de novo`() = runComposeUiTest {
        val voice = FakeVoice("10 na casa")
        val ledger = object : LedgerGateway by UnavailableGateway {
            override suspend fun loadDashboard(month: YearMonth?) =
                FinancialDashboard(null, Money(0), Money(0), 0.0, envelopes)
        }
        val controller = FinanceDashboardController(ledger, YearMonth(2026, 12))
        var requested by mutableStateOf(true)
        setContent {
            VerbasTheme(darkTheme = false) {
                CompositionLocalProvider(LocalVoiceInput provides voice) {
                    MonthWorkspaceScreen(
                        route = Route.Envelopes,
                        controller = controller,
                        sharing = UnavailableGateway,
                        today = "2026-12-23",
                        onOpenEntries = {},
                        onNotify = {},
                        quickExpenseRequested = requested,
                        quickExpenseVoice = true,
                        onQuickExpenseHandled = { requested = false },
                    )
                }
            }
        }
        waitForIdle()
        assertEquals(1, voice.requests)

        voice.text = "20 no mercado"
        requested = true
        waitForIdle()

        assertEquals(2, voice.requests)
    }

    @Test
    fun `valores ditados preenchem a folha e so enviam apos confirmar`() = runComposeUiTest {
        val sent = mutableListOf<Pair<String, NewLedgerEntry>>()
        setContent {
            VerbasTheme(darkTheme = false) {
                EntrySheet(
                    envelopes = envelopes,
                    initialEnvelopeId = "Mercado",
                    kind = LedgerKind.EXPENSE,
                    month = YearMonth(2026, 12),
                    today = "2026-12-23",
                    onSubmit = { id, entry, _ -> sent += id to entry },
                    onDismiss = {},
                    initialAmountDigits = "3200",
                    initialOccurredAt = "2026-12-22",
                    initialDescription = "feira",
                )
            }
        }

        onNodeWithText("Mercado").assertIsSelected()
        onNodeWithText("22/12/2026").assertExists()
        onNodeWithText("feira").assertExists()
        assertTrue(sent.isEmpty())

        onNodeWithText("Registrar").performScrollTo().performClick()

        val (id, entry) = sent.single()
        assertEquals("Mercado", id)
        assertEquals(Money(3_200), entry.amount)
        assertEquals("2026-12-22", entry.occurredAt)
        assertEquals("feira", entry.description)
    }

    @Test
    fun `folha abre no mes da data ditada`() = runComposeUiTest {
        setContent {
            VerbasTheme(darkTheme = false) {
                EntrySheet(
                    envelopes = envelopes,
                    initialEnvelopeId = "Mercado",
                    kind = LedgerKind.EXPENSE,
                    month = YearMonth(2026, 12),
                    today = "2026-12-01",
                    onSubmit = { _, _, _ -> },
                    onDismiss = {},
                    initialOccurredAt = "2026-11-30",
                )
            }
        }

        onNodeWithText("Lançamento em ${YearMonth(2026, 11).label()}").assertExists()
        onNodeWithText("30/11/2026").assertExists()
    }

    @Test
    fun `botao de voz aparece so onde a plataforma oferece ditado`() = runComposeUiTest {
        var requests = 0
        setContent {
            VerbasTheme(darkTheme = false) {
                EntrySheet(
                    envelopes = envelopes,
                    initialEnvelopeId = null,
                    kind = LedgerKind.EXPENSE,
                    month = YearMonth(2026, 12),
                    today = "2026-12-23",
                    onSubmit = { _, _, _ -> },
                    onDismiss = {},
                    onVoiceRequest = { requests++ },
                )
            }
        }

        onNodeWithText("Gasto por voz").performScrollTo().performClick()

        assertEquals(1, requests)
    }

    @Test
    fun `sem ditado na plataforma a folha nao oferece voz`() = runComposeUiTest {
        setContent {
            VerbasTheme(darkTheme = false) {
                EntrySheet(envelopes, null, LedgerKind.EXPENSE, YearMonth(2026, 12), "2026-12-23", { _, _, _ -> }, {})
            }
        }

        onNodeWithText("Gasto por voz").assertDoesNotExist()
    }
}
