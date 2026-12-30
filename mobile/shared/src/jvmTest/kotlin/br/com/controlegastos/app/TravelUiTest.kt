package br.com.controlegastos.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Telas Android da viagem (specs ui-mobile/cartao-de-verba e ui-mobile/shared-envelope-management). */
@OptIn(ExperimentalTestApi::class)
class TravelUiTest {

    private fun ComposeUiTest.shown(text: String) =
        onAllNodesWithText(text, substring = true, ignoreCase = true).fetchSemanticsNodes().isNotEmpty()

    private fun ComposeUiTest.waitFor(text: String) = waitUntil(timeoutMillis = 5_000) { shown(text) }

    private fun ComposeUiTest.planned() =
        onNode(hasText("planejado", substring = true, ignoreCase = true) and hasSetTextAction())

    private fun ComposeUiTest.currency(code: String) = onNode(hasText(code, substring = true) and hasClickAction())

    private val market = EnvelopeView("market", "Mercado", EnvelopePurpose.LIMIT.api, money("400.00"), money("100.00"), false)

    // --- Formulário

    private fun ComposeUiTest.showForm(submitted: MutableList<NewEnvelope>, reply: String? = null) = setContent {
        VerbasTheme(darkTheme = false) {
            EnvelopeFormDialog(
                EnvelopePurpose.TRAVEL,
                listOf(EnvelopePurpose.TRAVEL),
                { envelope, done -> submitted += envelope; done(reply) },
                {},
            )
        }
    }

    @Test
    fun `cria viagem so com o nome em BRL e sem planejado`() = runComposeUiTest {
        val submitted = mutableListOf<NewEnvelope>()
        showForm(submitted)
        assertTrue(shown("renda mensal"))
        assertTrue(shown("primeiro gasto"))

        onNodeWithText("Nome").performTextInput("Bahia")
        onNodeWithText("Criar", substring = true).performClick()
        waitForIdle()

        val travel = submitted.single()
        assertEquals("Bahia", travel.name)
        assertEquals(EnvelopePurpose.TRAVEL, travel.purpose)
        assertEquals(EnvelopeCurrency.BRL, travel.currency)
        assertNull(travel.plannedAmount)
        assertNull(travel.startDate)
        assertNull(travel.endDate)
        assertFalse(travel.wealthAllocation)
    }

    @Test
    fun `falha ao salvar mostra a mensagem e mantem moeda planejado e nome digitados`() = runComposeUiTest {
        val submitted = mutableListOf<NewEnvelope>()
        showForm(submitted, reply = "Sem conexão. Tente de novo.")

        onNodeWithText("Nome").performTextInput("Europa")
        currency("EUR").performScrollTo().performClick()
        planned().performScrollTo().performTextReplacement("150000")
        onNodeWithText("Criar", substring = true).performClick()
        waitForIdle()

        assertEquals(EnvelopeCurrency.EUR, submitted.single().currency)
        assertEquals(money("1500.00"), submitted.single().plannedAmount)
        onNodeWithText("Sem conexão. Tente de novo.").assertExists()
        onNodeWithText("Europa").assertExists()
        planned().assertTextContains("€ 1.500,00")
    }

    @Test
    fun `com gastos a moeda fica desabilitada com o motivo e apagar o planejado o remove`() = runComposeUiTest {
        val edits = mutableListOf<EnvelopeEdit>()
        setContent {
            VerbasTheme(darkTheme = false) {
                EnvelopeEditDialog(travelEnvelope(), { edit, done -> edits += edit; done(null) }, {})
            }
        }

        currency("EUR").assertIsNotEnabled()
        assertTrue(shown("primeiro gasto"))
        assertTrue(shown("renda mensal"))
        planned().performScrollTo().performTextReplacement("")
        onNodeWithText("Salvar").performClick()
        waitForIdle()

        val edit = edits.single()
        assertEquals(3, edit.version)
        assertTrue(edit.removePlannedAmount)
        assertNull(edit.plannedAmount)
        assertNull(edit.currency)
        assertNull(edit.baseAmount)
    }

    // --- Card

    @Test
    fun `card acima do planejado cabe em 360 dp e continua oferecendo Registrar`() = runComposeUiTest {
        var registered = 0
        setContent {
            VerbasTheme(darkTheme = false) {
                Box(Modifier.width(360.dp)) { EnvelopeCard(travelEnvelope(), onRegister = { registered++ }, onEdit = {}, onArchive = {}) }
            }
        }

        listOf("Viagem", "€ 1.720,00", "€ 1.500,00", "Passou € 220,00 do planejado", "20/01/2027", "05/02/2027").forEach {
            assertTrue(shown(it), "faltou $it")
        }
        assertFalse(shown("R$"))
        assertTrue(onNodeWithText("Registrar").getUnclippedBoundsInRoot().right <= 360.dp)
        assertTrue(onNodeWithContentDescription("Mais ações em Europa").getUnclippedBoundsInRoot().right <= 360.dp)
        onNodeWithText("Registrar").performClick()
        assertEquals(1, registered)
    }

    @Test
    fun `card sem planejado mostra so o total gasto e nenhuma barra`() = runComposeUiTest {
        val trip = travelEnvelope(
            spent = "2300.00", planned = null, remaining = null, exceeded = null, available = "0.00",
            startDate = null, endDate = null,
        )
        setContent { VerbasTheme(darkTheme = false) { EnvelopeCard(trip, onRegister = {}) } }

        assertTrue(shown("€ 2.300,00"))
        listOf("€ 0,00", "Passou", "Resta", "planejado").forEach { assertFalse(shown(it), "não devia mostrar $it") }
        onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)).assertCountEquals(0)
    }

    @Test
    fun `participante nao encontra editar encerrar nem participantes em Mais`() = runComposeUiTest {
        setContent {
            VerbasTheme(darkTheme = false) {
                EnvelopeCard(
                    travelEnvelope(role = EnvelopeRole.PARTICIPANT),
                    onRegister = {}, onEdit = {}, onArchive = {}, onOpenEntries = {}, onParticipants = {},
                )
            }
        }

        onNodeWithContentDescription("Mais ações em Europa").performClick()

        onNodeWithText("Lançamentos").assertExists()
        listOf("Editar", "Encerrar", "Participantes").forEach { onNodeWithText(it).assertDoesNotExist() }
    }

    @Test
    fun `alerta de viagem diz que passou do planejado sem mes nem saldo negativo`() = runComposeUiTest {
        setContent {
            VerbasTheme(darkTheme = false) {
                PersistentNegativeAlerts(
                    listOf(
                        InAppAlertView(
                            "a-trip", "NEGATIVE_BALANCE", "trip", "Europa", "2026-12",
                            "2027-02-03T12:00:00Z", envelopePurpose = "TRAVEL",
                        ),
                    ),
                    onDismiss = {},
                )
            }
        }

        onNodeWithText("A viagem Europa passou do planejado", substring = true).assertExists()
        onNodeWithText("O registro do gasto não foi bloqueado", substring = true).assertExists()
        onNodeWithText("2026-12", substring = true).assertDoesNotExist()
        onNodeWithText("saldo negativo", substring = true).assertDoesNotExist()
        onNodeWithText("negativa", substring = true).assertDoesNotExist()
    }

    // --- Folha de lançamento

    @Test
    fun `trocar para a viagem mantem o numero muda o simbolo e envia em EUR`() = runComposeUiTest {
        val sent = mutableListOf<Pair<String, NewLedgerEntry>>()
        val trip = travelEnvelope(spent = "1450.00", remaining = "50.00", exceeded = "0.00", available = "50.00")
        setContent {
            VerbasTheme(darkTheme = false) {
                EntrySheet(
                    envelopes = listOf(market, trip),
                    initialEnvelopeId = "market",
                    kind = LedgerKind.EXPENSE,
                    month = YearMonth(2027, 2),
                    today = "2027-02-10",
                    onSubmit = { id, entry, _ -> sent += id to entry },
                    onDismiss = {},
                )
            }
        }
        val amount = onNode(hasText("Valor do gasto") and hasSetTextAction())
        amount.performScrollTo().performTextReplacement("4000")
        amount.assertTextContains("R$ 40,00")
        onNodeWithText("Europa").assertIsNotSelected()

        onNodeWithText("Europa").performScrollTo().performClick()

        amount.assertTextContains("€ 40,00")
        onNodeWithText("Restante do planejado após o gasto: € 10,00").assertExists()
        onNodeWithText("Saldo após o gasto", substring = true).assertDoesNotExist()
        onNodeWithText("Registrar").performScrollTo().performClick()
        val (id, entry) = sent.single()
        assertEquals("trip", id)
        assertEquals(money("40.00"), entry.amount)
        assertEquals(EnvelopeCurrency.EUR, entry.currency)
    }

    @Test
    fun `viagem sem planejado nao mostra previa de saldo`() = runComposeUiTest {
        val trip = travelEnvelope(planned = null, remaining = null, exceeded = null, available = "0.00")
        setContent {
            VerbasTheme(darkTheme = false) {
                EntrySheet(
                    listOf(trip), "trip", LedgerKind.EXPENSE, YearMonth(2027, 2), "2027-02-10", { _, _, _ -> }, {},
                    initialAmountDigits = "4000",
                )
            }
        }

        assertTrue(shown("€ 40,00"))
        assertFalse(shown("Saldo após o gasto"))
    }

    // --- Lista de verbas e encerramento

    private fun ComposeUiTest.showEnvelopes(trip: EnvelopeView) {
        val ledger = object : LedgerGateway by UnavailableGateway {
            override suspend fun loadDashboard(month: YearMonth?) =
                FinancialDashboard(null, Money(0), Money(0), 0.0, listOf(trip))
        }
        setContent {
            VerbasTheme(darkTheme = false) {
                MonthWorkspaceScreen(
                    route = Route.Envelopes,
                    controller = FinanceDashboardController(ledger, YearMonth(2027, 2)),
                    sharing = UnavailableGateway,
                    today = "2027-02-10",
                    onOpenEntries = {},
                    onNotify = {},
                )
            }
        }
        waitFor("Europa")
    }

    private fun ComposeUiTest.askToArchive() {
        onNodeWithContentDescription("Mais ações em Europa").performScrollTo().performClick()
        onNodeWithText("Encerrar").performClick()
        waitFor("Encerrar Europa?")
    }

    @Test
    fun `lista de verbas tem a secao Viagens e encerrar viagem compartilhada avisa do acerto`() = runComposeUiTest {
        showEnvelopes(travelEnvelope(shared = true))
        onAllNodesWithText("Viagens").onFirst().assertExists()

        askToArchive()

        assertTrue(shown("acerto"))
    }

    @Test
    fun `encerrar viagem sem participantes nao fala em acerto`() = runComposeUiTest {
        showEnvelopes(travelEnvelope())

        askToArchive()

        assertFalse(shown("acerto"))
    }

    // --- Compartilhamento

    private class TravelSharingGateway : SharedEnvelopeGateway by UnavailableGateway {
        val periods = mutableListOf<Pair<String?, String?>>()
        var incomeCalls = 0

        override suspend fun getSharingRules(envelopeId: String) = SharingRulesView(SplitMode.EQUAL, money("100.00"))
        override suspend fun getIncomeConsent(envelopeId: String): IncomeConsentView {
            incomeCalls++
            return IncomeConsentView(useInSplit = false, showAmount = false)
        }
        override suspend fun getSplit(envelopeId: String, month: String): SplitView {
            incomeCalls++
            return SplitView(null, emptyList())
        }
        override suspend fun getSettlement(envelopeId: String, from: String?, to: String?): SettlementView {
            periods += from to to
            return SettlementView(emptyList(), listOf(TransferView("u-2", "me", money("50.00"))), EnvelopeCurrency.EUR)
        }
        override suspend fun listApprovals(envelopeId: String) = listOf(
            PendingExpenseView(
                "p-1", "u-2", money("150.00"), "Show", "2027-02-03", PendingStatus.PENDING, EnvelopeCurrency.EUR,
            ),
        )
    }

    private object Friends : SharingGateway by UnavailableGateway {
        override suspend fun listParticipants(envelopeId: String) =
            listOf(ParticipantView("u-2", "b@example.com", "2027-01-06T00:00:00Z"))
    }

    @Test
    fun `regras da viagem mostram partes iguais limite em euro e acerto da viagem inteira sem renda`() = runComposeUiTest {
        val gateway = TravelSharingGateway()
        setContent {
            VerbasTheme(darkTheme = false) {
                SharedEnvelopeDialog(
                    envelope = travelEnvelope(shared = true), gateway = gateway, sharing = Friends, currentUserId = "me",
                    month = "2027-02", from = "2027-02-01", to = "2027-02-28", onRegisterExpense = {}, onDismiss = {},
                )
            }
        }
        waitFor("deve € 50,00 a Você")
        waitFor("€ 150,00")

        assertTrue(shown("partes iguais"))
        assertTrue(shown("€ 100,00"))
        assertTrue(shown("Registrar recebimento"))
        listOf("Proporcional", "Minha renda", "Divisão do aporte", "R$").forEach { assertFalse(shown(it), "não devia mostrar $it") }
        assertEquals(0, gateway.incomeCalls)
        assertTrue(gateway.periods.all { it == null to null }, "período enviado: ${gateway.periods}")
    }

    // --- Histórico

    @Test
    fun `historico mostra o gasto em euro e o subtotal separado do total em reais`() = runComposeUiTest {
        val ledger = object : LedgerGateway by UnavailableGateway {
            private val foreign = listOf(CurrencyTotalView(EnvelopeCurrency.EUR, money("200.00")))

            override suspend fun loadHistory(
                from: String, to: String, page: Int, includeDeleted: Boolean, filter: HistoryFilter, size: Int,
            ) = HistoryPageView(
                items = listOf(
                    HistoryItemView(
                        LedgerEntryView(
                            "e1", "trip", LedgerKind.EXPENSE, money("150.00"), "2027-02-03", "Hotel",
                            currency = EnvelopeCurrency.EUR,
                        ),
                        "Europa", EnvelopePurpose.TRAVEL.api, EnvelopeRole.OWNER,
                    ),
                ),
                page = 0, hasNext = false, matchedTotal = money("1000.00"), foreignTotals = foreign,
            )

            override suspend fun loadHistorySummary(from: String, to: String) = HistorySummaryView(
                income = money("5000.00"), expenses = money("1000.00"), applied = Money(0), netBalance = money("4000.00"),
                accumulatedBalance = Money(0), monthlyTotals = emptyList(), purposeTotals = emptyList(), foreignTotals = foreign,
            )
        }
        val envelopes = object : EnvelopeGateway by UnavailableGateway {
            override suspend fun listEnvelopes(month: YearMonth?) = listOf(market, travelEnvelope())
        }
        setContent {
            VerbasTheme(darkTheme = false) {
                HistoryScreen(
                    controller = HistoryController(ledger, YearMonth(2027, 2)),
                    envelopeGateway = envelopes,
                    today = "2027-02-10",
                )
            }
        }

        waitFor("€ 150,00")
        assertTrue(shown("€ 200,00"))
        assertTrue(shown("R$ 1.000,00"))
        assertFalse(shown("1.200,00"))
    }

    @Test
    fun `moeda segue currencyLocked da API e nao o total gasto`() = runComposeUiTest {
        // Total zero com a moeda travada: o único gasto foi excluído ou está pendente.
        val trip = travelEnvelope(spent = "0.00", remaining = "1500.00", exceeded = "0.00", available = "1500.00")
        setContent { VerbasTheme(darkTheme = false) { EnvelopeEditDialog(trip, { _, _ -> }, {}) } }

        currency("EUR").assertIsNotEnabled()
        onNode(hasText("GBP") and hasClickAction()).assertDoesNotExist()
    }

    @Test
    fun `sem lancamentos a moeda pode ser trocada`() = runComposeUiTest {
        val edits = mutableListOf<EnvelopeEdit>()
        val trip = travelEnvelope(spent = "0.00", remaining = "1500.00", exceeded = "0.00", available = "1500.00", currencyLocked = false)
        setContent { VerbasTheme(darkTheme = false) { EnvelopeEditDialog(trip, { edit, _ -> edits += edit }, {}) } }

        currency("GBP").performScrollTo().performClick()
        onNodeWithText("Salvar").performClick()

        assertEquals(EnvelopeCurrency.GBP, edits.single().currency)
        assertEquals(money("1500.00"), edits.single().plannedAmount)
    }
}
