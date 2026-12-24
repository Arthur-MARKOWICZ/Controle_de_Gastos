package br.com.controlegastos.app

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred

/** Carteira ampliada no Android (spec ui-mobile/carteira). */
@OptIn(ExperimentalTestApi::class)
class CarteiraExpandedScreenUiTest {

    private val bond = TreasuryBondView(TreasuryType.SELIC, "2031-03-01", Money(1_050_000), "2026-11-25")

    private val treasury = TreasuryPositionView(
        id = "t-1", type = TreasuryType.SELIC, maturityDate = "2031-03-01", quantity = "2.00",
        unitPrice = Money(1_000_000), cost = Money(2_000_000), purchaseDate = "2025-11-26",
        currentValue = Money(2_100_000), priceDate = "2026-11-25", pnl = Money(100_000),
        net = NetEstimate(Money(0), Money(17_500), Money(2_082_500)),
    )

    private fun value(cents: Long) = ClassValue(Money(cents), Money(cents))

    private val november = EvolutionMonthView(
        "2026-11", true, value(100), value(200), value(300), value(400), value(500), value(0),
    )

    private fun summary(
        treasuries: List<TreasuryPositionView> = emptyList(),
        totalNet: Money? = Money(0),
    ) = PortfolioSummaryView(
        complete = true, totalCost = Money(0), totalCurrent = Money(0), totalPnl = Money(0),
        stocks = emptyList(), cdbs = emptyList(), treasuries = treasuries, totalNet = totalNet,
    )

    private inner class Fake(
        var current: PortfolioSummaryView = summary(),
        var saveError: Throwable? = null,
        var premiumError: Throwable? = null,
        /** Segura proventos e evolução para observar o carregamento. */
        val gate: CompletableDeferred<Unit>? = null,
    ) : InvestmentsGateway {
        val treasuries = mutableListOf<NewTreasuryPosition>()
        val deposits = mutableListOf<NewSavingsDeposit>()
        val incomes = mutableListOf<NewInvestmentIncome>()
        val lots = mutableListOf<NewStockLot>()
        val cdbs = mutableListOf<NewCdbPosition>()
        val comparisons = mutableListOf<ComparisonRequest>()

        override suspend fun loadSummary() = current

        override suspend fun listTreasuryBonds() = listOf(bond)

        override suspend fun registerTreasuryPosition(input: NewTreasuryPosition) {
            saveError?.let { throw it }
            treasuries += input
            current = summary(treasuries = listOf(treasury))
        }

        override suspend fun registerSavingsDeposit(input: NewSavingsDeposit) {
            saveError?.let { throw it }
            deposits += input
        }

        override suspend fun listIncomes(): List<InvestmentIncomeView> {
            gate?.await()
            return emptyList()
        }

        override suspend fun registerIncome(input: NewInvestmentIncome) {
            incomes += input
        }

        override suspend fun registerStockLot(input: NewStockLot): StockLotView {
            lots += input
            return StockLotView(
                "l", input.ticker, input.quantity, input.unitPrice, input.unitPrice, input.purchaseDate,
                "2026-01-05T12:00:00Z", null,
            )
        }

        override suspend fun registerCdb(input: NewCdbPosition): CdbPositionView {
            cdbs += input
            return CdbPositionView(
                "c", input.principal, input.indexer, input.annualRate, input.cdiPercent, input.startDate,
                input.maturityDate, input.principal, "2026-01-05T12:00:00Z",
            )
        }

        override suspend fun compare(input: ComparisonRequest): List<ComparisonResultView> {
            premiumError?.let { throw it }
            comparisons += input
            return listOf(
                ComparisonResultView(
                    ComparisonProduct.CDB, Money(1_125_000), Money(0), Money(21_875), Money(1_103_125),
                ),
            )
        }

        override suspend fun downloadStockImportTemplate(): DownloadedReport = error("não usado")
        override suspend fun previewStockImport(file: StockImportFile): List<StockImportLine> = error("não usado")
        override suspend fun confirmStockImport(lines: List<StockImportConfirmLine>): StockImportResult =
            error("não usado")
        override suspend fun loadEvolution(): List<EvolutionMonthView> {
            gate?.await()
            premiumError?.let { throw it }
            return listOf(november)
        }

        override suspend fun deleteTreasuryPosition(id: String) = Unit
        override suspend fun deleteSavingsDeposit(id: String) = Unit
        override suspend fun deleteIncome(id: String) = Unit
        override suspend fun deleteStockLot(id: String) = Unit
        override suspend fun deleteCdb(id: String) = Unit
        override suspend fun changeStockAssetType(ticker: String, assetType: AssetType): Unit = error("não usado")
    }

    private fun ComposeUiTest.show(gateway: Fake) {
        setContent { VerbasTheme(darkTheme = false) { CarteiraScreen(gateway) } }
        waitForIdle()
    }

    private fun ComposeUiTest.scrollTo(text: String) {
        onAllNodes(hasScrollToNodeAction())[0].performScrollToNode(hasText(text, substring = true))
        waitForIdle()
    }

    private fun ComposeUiTest.click(text: String) {
        onNodeWithText(text).performClick()
        waitForIdle()
    }

    private fun ComposeUiTest.open(button: String) {
        scrollTo(button)
        click(button)
    }

    private fun ComposeUiTest.fill(label: String, value: String) = onNodeWithText(label).performTextReplacement(value)

    private fun ComposeUiTest.assertShown(text: String) =
        assertTrue(onAllNodesWithText(text, substring = true, ignoreCase = true).fetchSemanticsNodes().isNotEmpty())

    @Test
    fun `cadastra Tesouro pelo catalogo e mostra valor atual e data do preco`() = runComposeUiTest {
        val gateway = Fake()
        show(gateway)

        open("Cadastrar Tesouro")
        onNodeWithText("Tesouro Selic 2031", substring = true).performClick()
        fill("Quantidade", "2,00")
        fill("Preço unitário pago", "1000000")
        onNodeWithText("Data de compra").performTextInput("2025-11-26")
        click("Salvar título")

        assertEquals(
            NewTreasuryPosition(TreasuryType.SELIC, "2031-03-01", "2.00", Money(1_000_000), "2025-11-26"),
            gateway.treasuries.single(),
        )
        scrollTo("25/11/2026")
        assertShown("R$ 21.000,00")
        assertShown("R$ 20.825,00")
        assertShown("estimad")
    }

    @Test
    fun `falha ao salvar mostra o erro e mantem o que foi digitado`() = runComposeUiTest {
        show(Fake(saveError = ApiException(400, "INVALID_REQUEST", "Data anterior a 04/05/2012")))

        open("Cadastrar poupança")
        fill("Valor do depósito", "100000")
        onNodeWithText("Data do depósito").performTextInput("2012-05-03")
        click("Salvar depósito")

        onNodeWithText("Salvar depósito").assertExists()
        assertShown("2012-05-03")
        assertShown("1.000,00")
        assertTrue(
            onAllNodesWithText("Não foi possível", substring = true).fetchSemanticsNodes().isNotEmpty() ||
                onAllNodesWithText("04/05/2012", substring = true).fetchSemanticsNodes().isNotEmpty(),
        )
    }

    @Test
    fun `cadastra provento`() = runComposeUiTest {
        val gateway = Fake()
        show(gateway)

        open("Cadastrar provento")
        fill("Ticker B3", "ITUB4")
        click("JCP")
        onNodeWithText("Data de pagamento").performTextInput("2026-01-05")
        fill("Valor bruto", "10000")
        click("Salvar provento")

        assertEquals(NewInvestmentIncome("ITUB4", IncomeType.JCP, "2026-01-05", Money(10_000)), gateway.incomes.single())
    }

    @Test
    fun `cadastra lote de FII`() = runComposeUiTest {
        val gateway = Fake()
        show(gateway)

        open("Cadastrar ação")
        click("FII")
        fill("Ticker B3", "MXRF11")
        fill("Quantidade", "10")
        fill("Preço unitário", "1000")
        onNodeWithText("Data de compra").performTextInput("2026-01-05")
        click("Salvar ação")

        assertEquals(AssetType.FII, gateway.lots.single().assetType)
    }

    @Test
    fun `cadastra LCA pelo formulario de renda fixa`() = runComposeUiTest {
        val gateway = Fake()
        show(gateway)

        open("Cadastrar CDB")
        click("LCA")
        fill("Valor aplicado", "1000000")
        onNodeWithText("Taxa anual (% a.a.)").performTextInput("10,00")
        onNodeWithText("Data de início").performTextInput("2026-01-05")
        onNodeWithText("Data de vencimento").performTextInput("2027-01-05")
        click("Salvar CDB")

        assertEquals(FixedIncomeProduct.LCA, gateway.cdbs.single().product)
    }

    @Test
    fun `compara sem recomendar`() = runComposeUiTest {
        val gateway = Fake()
        show(gateway)

        scrollTo("Valor a aplicar")
        fill("Valor a aplicar", "1000000")
        scrollTo("Prazo (dias)")
        fill("Prazo (dias)", "365")
        scrollTo("Taxa anual (% a.a.)")
        fill("Taxa anual (% a.a.)", "12,50")
        open("Comparar")

        assertEquals(
            ComparisonRequest(
                Money(1_000_000), 365,
                listOf(ComparisonItem(ComparisonProduct.CDB, CdbIndexer.PREFIXED, annualRate = "0.1250")),
            ),
            gateway.comparisons.single(),
        )
        scrollTo("11.031,25")
        onNodeWithText("melhor", substring = true, ignoreCase = true).assertDoesNotExist()
        onNodeWithText("recomend", substring = true, ignoreCase = true).assertDoesNotExist()
    }

    @Test
    fun `evolucao em texto explica que o historico comeca na implantacao`() = runComposeUiTest {
        show(Fake())

        scrollTo("11/2026")
        assertShown("histórico começa")
    }

    @Test
    fun `proventos e evolucao mostram carregamento ate a resposta`() = runComposeUiTest {
        val gate = CompletableDeferred<Unit>()
        show(Fake(gate = gate))

        listOf("Carregando proventos", "Carregando evolução").forEach { label ->
            onAllNodes(hasScrollToNodeAction())[0].performScrollToNode(hasContentDescription(label))
            onNodeWithContentDescription(label).assertExists()
        }

        gate.complete(Unit)
        waitForIdle()
        scrollTo("11/2026")
        onNodeWithContentDescription("Carregando evolução").assertDoesNotExist()
    }

    @Test
    fun `premium negado mantem o bruto e informa a indisponibilidade`() = runComposeUiTest {
        show(
            Fake(
                current = summary(treasuries = listOf(treasury.copy(net = null)), totalNet = null),
                premiumError = ApiException(403, "PREMIUM_REQUIRED", ""),
            ),
        )

        scrollTo("R$ 21.000,00")
        scrollTo("premium")
        assertShown("premium")
    }
}
