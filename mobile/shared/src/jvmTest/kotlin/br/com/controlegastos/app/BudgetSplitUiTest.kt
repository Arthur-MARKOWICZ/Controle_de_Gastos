package br.com.controlegastos.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Fluxo "Dividir minha renda" no Android (spec ui-mobile/budget-split). */
@OptIn(ExperimentalTestApi::class)
class BudgetSplitUiTest {

    private class FakeSplit(
        var view: BudgetSplitView = BudgetSplitView(money("5000.00"), money("5000.00"), null),
        var failure: Throwable? = null,
    ) : BudgetSplitGateway {
        val confirmations = mutableListOf<BudgetSplitConfirmation>()

        override suspend fun loadBudgetSplit() = view

        override suspend fun confirmBudgetSplit(confirmation: BudgetSplitConfirmation) {
            failure?.let { throw it }
            confirmations += confirmation
        }
    }

    private var closed = 0
    private var confirmed = 0

    private fun ComposeUiTest.shown(text: String) =
        onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    private fun ComposeUiTest.count(text: String) =
        onAllNodesWithText(text, substring = true).fetchSemanticsNodes().size

    private fun ComposeUiTest.waitFor(text: String) = waitUntil(timeoutMillis = 5_000) { shown(text) }

    private fun ComposeUiTest.tap(text: String) {
        onNodeWithText(text).performScrollTo().performClick()
        waitForIdle()
    }

    private fun ComposeUiTest.field(label: String) = onNode(hasText(label) and hasSetTextAction())

    private fun ComposeUiTest.fill(label: String, value: String) {
        field(label).performScrollTo().performTextReplacement(value)
        waitForIdle()
    }

    private fun ComposeUiTest.fillRow(label: String, index: Int, value: String) {
        onAllNodes(hasText(label) and hasSetTextAction())[index].performScrollTo().performTextReplacement(value)
        waitForIdle()
    }

    private fun ComposeUiTest.show(gateway: FakeSplit, width: Int? = null, income: IncomeGateway = UnavailableGateway) {
        setContent {
            VerbasTheme(darkTheme = false) {
                Box(width?.let { Modifier.width(it.dp) } ?: Modifier) {
                    BudgetSplitScreen(gateway, onClose = { closed++ }, onConfirmed = { confirmed++ }, income = income)
                }
            }
        }
        waitForIdle()
    }

    private fun ComposeUiTest.choose(gateway: FakeSplit, model: String = "60/20/10/10", width: Int? = null) {
        show(gateway, width)
        waitFor(model)
        tap(model)
    }

    @Test
    fun `oferece os tres modelos com o aviso educativo`() = runComposeUiTest {
        show(FakeSplit())
        waitFor("60/20/10/10")

        onNodeWithText("50/30/20").assertExists()
        onNodeWithText("Montar do zero").assertExists()
        assertTrue(shown("pontos de partida educativos, não recomendação financeira"))
    }

    @Test
    fun `exemplo 60 20 10 10 sobre 5000 reais`() = runComposeUiTest {
        choose(FakeSplit())

        assertTrue(shown("Disponível para dividir: R$ 5.000,00"))
        assertTrue(shown("R$ 3.000,00"))
        assertTrue(shown("R$ 1.000,00"))
        assertEquals(2, count("R$ 500,00"))
        assertTrue(shown("Total alocado: R$ 5.000,00"))
        field("Nome da parte 1").assertTextContains("Gastos fixos")
        field("Percentual da parte 1").assertTextContains("60")
    }

    @Test
    fun `sobra do arredondamento aparece como nao alocada`() = runComposeUiTest {
        choose(FakeSplit(BudgetSplitView(money("1000.01"), money("1000.01"), null)), "50/30/20")

        fill("Percentual da parte 1", "33")
        fill("Percentual da parte 2", "33")
        fill("Percentual da parte 3", "34")

        assertEquals(2, count("R$ 330,00"))
        assertTrue(shown("R$ 340,00"))
        assertTrue(shown("Não alocado: R$ 0,01"))
    }

    @Test
    fun `acima de 100 mostra quanto passou e nao avanca`() = runComposeUiTest {
        choose(FakeSplit())

        fill("Percentual da parte 1", "70")

        assertTrue(shown("10% a mais"))
        onNodeWithText("Revisar verbas").assertIsNotEnabled()
    }

    @Test
    fun `abaixo de 100 mostra o restante e permite avancar`() = runComposeUiTest {
        choose(FakeSplit())

        fill("Percentual da parte 1", "50")

        assertTrue(shown("10% não alocados"))
        onNodeWithText("Revisar verbas").assertIsEnabled()
    }

    @Test
    fun `inclui e remove partes a partir do zero`() = runComposeUiTest {
        choose(FakeSplit(), "Montar do zero")

        tap("Incluir parte")
        fill("Nome da parte 2", "Estudos")
        onNodeWithContentDescription("Remover parte 1").performScrollTo().performClick()
        waitForIdle()

        field("Nome da parte 1").assertTextContains("Estudos")
        field("Nome da parte 2").assertDoesNotExist()
    }

    @Test
    fun `abre com a divisao salva`() = runComposeUiTest {
        val saved = SavedSplit(
            BudgetSplitTemplate.FIFTY_THIRTY_TWENTY,
            listOf(
                SplitPart("Necessidades", EnvelopePurpose.FIXED, false, 55),
                SplitPart("Desejos", EnvelopePurpose.LIMIT, false, 25),
                SplitPart("Poupança e investimentos", EnvelopePurpose.GOAL, true, 20),
            ),
        )
        show(FakeSplit(BudgetSplitView(money("5000.00"), money("5000.00"), saved)))
        waitFor("Necessidades")

        field("Percentual da parte 1").assertTextContains("55")
        field("Percentual da parte 2").assertTextContains("25")
        field("Percentual da parte 3").assertTextContains("20")
    }

    @Test
    fun `quebra gastos fixos em tres verbas e confirma o lote`() = runComposeUiTest {
        val gateway = FakeSplit()
        choose(gateway)
        tap("Revisar verbas")
        assertTrue(gateway.confirmations.isEmpty())

        fillRow("Nome da verba", 0, "Aluguel")
        fillRow("Valor da verba", 0, "200000")
        tap("Adicionar verba em Gastos fixos")
        fillRow("Nome da verba", 1, "Luz")
        fillRow("Valor da verba", 1, "30000")
        tap("Adicionar verba em Gastos fixos")
        fillRow("Nome da verba", 2, "Internet")
        fillRow("Valor da verba", 2, "10000")

        assertTrue(shown("R$ 600,00 livres nesta parte"))
        tap("Criar verbas")

        val sent = gateway.confirmations.single()
        assertEquals(BudgetSplitTemplate.SIXTY_TWENTY, sent.template)
        assertEquals(money("5000.00"), sent.expectedAvailable)
        assertEquals(BudgetSplitTemplate.SIXTY_TWENTY.parts, sent.parts)
        assertEquals(
            listOf("Aluguel", "Luz", "Internet", "Investimento", "Reserva de emergência", "Lazer"),
            sent.envelopes.map { it.name },
        )
        assertEquals(SplitEnvelope("Aluguel", EnvelopePurpose.FIXED, false, money("2000.00")), sent.envelopes.first())
        assertEquals(1, confirmed)
    }

    @Test
    fun `verbas acima do disponivel bloqueiam a confirmacao`() = runComposeUiTest {
        choose(FakeSplit())
        tap("Revisar verbas")

        fillRow("Valor da verba", 0, "300001")

        assertTrue(shown("R$ 0,01 acima do disponível"))
        onNodeWithText("Criar verbas").assertIsNotEnabled()
    }

    @Test
    fun `voltar e cancelar a revisao nao criam nada`() = runComposeUiTest {
        val gateway = FakeSplit()
        choose(gateway)
        tap("Revisar verbas")

        tap("Voltar")
        field("Percentual da parte 1").assertTextContains("60")
        tap("Revisar verbas")
        tap("Cancelar")

        assertEquals(1, closed)
        assertEquals(0, confirmed)
        assertTrue(gateway.confirmations.isEmpty())
    }

    @Test
    fun `disponivel desatualizado recarrega mantem percentuais e pede nova revisao`() = runComposeUiTest {
        val gateway = FakeSplit(failure = ApiException(409, "BUDGET_SPLIT_STALE", "O disponível mudou"))
        choose(gateway)
        fill("Percentual da parte 1", "50")
        tap("Revisar verbas")
        gateway.view = BudgetSplitView(money("5000.00"), money("4800.00"), null)

        tap("Criar verbas")

        waitFor("Disponível para dividir: R$ 4.800,00")
        field("Percentual da parte 1").assertTextContains("50")
        onNodeWithText("Criar verbas").assertDoesNotExist()
        assertEquals(0, confirmed)
    }

    @Test
    fun `sem renda leva primeiro ao cadastro`() = runComposeUiTest {
        val gateway = FakeSplit(BudgetSplitView(null, null, null))
        val income = object : IncomeGateway by UnavailableGateway {
            override suspend fun saveIncome(amount: Money): IncomeView {
                gateway.view = BudgetSplitView(amount, amount, null)
                return IncomeView(amount, "2027-02", "2027-02-10T12:00:00Z")
            }
        }
        show(gateway, income = income)
        waitFor("Configurar renda")
        onNodeWithText("60/20/10/10").assertDoesNotExist()

        tap("Configurar renda")
        field("Renda mensal").performTextReplacement("500000")
        onNodeWithText("Salvar renda").performClick()

        waitFor("60/20/10/10")
        assertTrue(gateway.confirmations.isEmpty())
    }

    @Test
    fun `disponivel zero explica e nao deixa confirmar`() = runComposeUiTest {
        show(FakeSplit(BudgetSplitView(money("5000.00"), money("0.00"), null)))
        waitFor("Não há renda livre")

        onNodeWithText("Revisar verbas").assertDoesNotExist()
        onNodeWithText("Criar verbas").assertDoesNotExist()
    }

    @Test
    fun `edicao e revisao cabem em 360 dp com alvo de toque de 48 dp`() = runComposeUiTest {
        choose(FakeSplit(), width = 360)

        onNodeWithContentDescription("Remover parte 1").assertHeightIsAtLeast(48.dp)
        assertTrue(onNodeWithContentDescription("Remover parte 1").getUnclippedBoundsInRoot().right <= 360.dp)
        assertTrue(field("Percentual da parte 1").getUnclippedBoundsInRoot().right <= 360.dp)
        assertTrue(onNodeWithText("Revisar verbas").getUnclippedBoundsInRoot().right <= 360.dp)

        tap("Revisar verbas")

        assertTrue(onNodeWithText("Criar verbas").getUnclippedBoundsInRoot().right <= 360.dp)
        assertTrue(onNodeWithText("Voltar").getUnclippedBoundsInRoot().right <= 360.dp)
    }

    // ------------------------------------------------------------------ entradas

    private fun envelope(name: String, purpose: EnvelopePurpose = EnvelopePurpose.LIMIT, system: Boolean = false,
                         role: EnvelopeRole = EnvelopeRole.OWNER) =
        EnvelopeView(name, name, purpose.api, money("100.00"), money("100.00"), false, system = system, role = role)

    private var opened = 0

    private fun ComposeUiTest.showWorkspace(route: Route, envelopes: List<EnvelopeView>) {
        val ledger = object : LedgerGateway by UnavailableGateway {
            override suspend fun loadDashboard(month: YearMonth?) =
                FinancialDashboard(null, Money(0), Money(0), 0.0, envelopes)
        }
        val income = object : IncomeGateway by UnavailableGateway {
            override suspend fun saveIncome(amount: Money) = IncomeView(amount, "2027-02", "2027-02-10T12:00:00Z")
        }
        setContent {
            VerbasTheme(darkTheme = false) {
                MonthWorkspaceScreen(
                    route = route,
                    controller = FinanceDashboardController(ledger, YearMonth(2027, 2), income = income),
                    sharing = UnavailableGateway,
                    today = "2027-02-10",
                    onOpenEntries = {},
                    onNotify = {},
                    onOpenBudgetSplit = { opened++ },
                )
            }
        }
        waitForIdle()
    }

    private fun ComposeUiTest.saveIncome() {
        waitFor("Configurar renda")
        tap("Configurar renda")
        field("Renda mensal").performTextReplacement("500000")
        onNodeWithText("Salvar renda").performClick()
        waitForIdle()
    }

    @Test
    fun `lista de verbas oferece a divisao sem verbas`() = runComposeUiTest {
        showWorkspace(Route.Envelopes, emptyList())
        waitFor("Dividir minha renda")

        tap("Dividir minha renda")

        assertEquals(1, opened)
    }

    @Test
    fun `lista de verbas oferece a divisao com verbas`() = runComposeUiTest {
        showWorkspace(Route.Envelopes, listOf(envelope("Mercado")))
        waitFor("Dividir minha renda")

        tap("Dividir minha renda")

        assertEquals(1, opened)
    }

    @Test
    fun `convida quem so tem sem categoria viagem ou verba alheia depois de salvar a renda`() = runComposeUiTest {
        showWorkspace(
            Route.Overview,
            listOf(
                envelope("Sem categoria", system = true),
                envelope("Europa", EnvelopePurpose.TRAVEL),
                envelope("Casa", role = EnvelopeRole.PARTICIPANT),
            ),
        )

        saveIncome()

        waitFor("Dividir sua renda?")
        tap("Dividir minha renda")
        assertEquals(1, opened)
    }

    @Test
    fun `convite pode ser recusado`() = runComposeUiTest {
        showWorkspace(Route.Overview, emptyList())
        saveIncome()
        waitFor("Dividir sua renda?")

        onNodeWithText("Agora não").performClick()
        waitForIdle()

        onNodeWithText("Dividir sua renda?").assertDoesNotExist()
        assertEquals(0, opened)
    }

    @Test
    fun `quem tem verbas nao recebe convite`() = runComposeUiTest {
        showWorkspace(Route.Overview, listOf(envelope("Mercado")))

        saveIncome()

        onNodeWithText("Dividir sua renda?").assertDoesNotExist()
    }
}
