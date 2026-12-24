package br.com.controlegastos.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Tela Compose da Carteira (tarefas 3.3 e 3.4). */
@OptIn(ExperimentalTestApi::class)
class CarteiraScreenUiTest {

    private class FakeInvestmentsGateway(
        initialSummary: PortfolioSummaryView = emptyPortfolioSummary(),
    ) : InvestmentsGateway {
        var summary: PortfolioSummaryView = initialSummary
        val registeredStocks = mutableListOf<NewStockLot>()
        val deletedStockIds = mutableListOf<String>()
        val registeredCdbs = mutableListOf<NewCdbPosition>()
        val deletedCdbIds = mutableListOf<String>()
        var registerError: Throwable? = null
        var changeError: Throwable? = null
        var evolution: List<EvolutionMonthView> = emptyList()
        val classChanges = mutableListOf<Pair<String, AssetType>>()

        override suspend fun changeStockAssetType(ticker: String, assetType: AssetType) {
            changeError?.let { throw it }
            classChanges += ticker to assetType
            val all = summary.stocks + summary.fiis + summary.fiagros
            val moved = all.single { it.ticker == ticker }
            fun group(type: AssetType, current: List<PortfolioStockPositionView>) =
                current.filter { it.ticker != ticker } + if (type == assetType) listOf(moved) else emptyList()
            summary = summary.copy(
                stocks = group(AssetType.STOCK, summary.stocks),
                fiis = group(AssetType.FII, summary.fiis),
                fiagros = group(AssetType.FIAGRO, summary.fiagros),
            )
        }

        override suspend fun loadSummary(): PortfolioSummaryView = summary

        override suspend fun registerStockLot(input: NewStockLot): StockLotView {
            registerError?.let { throw it }
            registeredStocks += input
            val cost = Money(input.unitPrice.cents * input.quantity)
            summary = PortfolioSummaryView(
                complete = true,
                totalCost = cost,
                totalCurrent = cost,
                totalPnl = Money(0),
                stocks = listOf(
                    PortfolioStockPositionView(
                        ticker = input.ticker,
                        quantity = input.quantity,
                        averagePrice = input.unitPrice,
                        acquisitionCost = cost,
                        currentValue = cost,
                        pnl = Money(0),
                        lots = listOf(
                            PortfolioStockLotDetailView(
                                id = "lot-new",
                                quantity = input.quantity,
                                unitPrice = input.unitPrice,
                                acquisitionCost = cost,
                                purchaseDate = input.purchaseDate,
                                currentValue = cost,
                                pnl = Money(0),
                            ),
                        ),
                    ),
                ),
                cdbs = summary.cdbs,
            )
            return StockLotView("lot-new", input.ticker, input.quantity, input.unitPrice, cost, input.purchaseDate, "2026-01-15T12:00:00Z", cost)
        }

        override suspend fun deleteStockLot(id: String) {
            deletedStockIds += id
            summary = emptyPortfolioSummary()
        }

        override suspend fun registerCdb(input: NewCdbPosition): CdbPositionView {
            registerError?.let { throw it }
            registeredCdbs += input
            val estimated = Money(input.principal.cents + 125_000)
            summary = PortfolioSummaryView(
                complete = true,
                totalCost = input.principal,
                totalCurrent = estimated,
                totalPnl = Money(125_000),
                stocks = summary.stocks,
                cdbs = listOf(
                    PortfolioCdbPositionView("cdb-new", input.principal, input.indexer, input.cdiPercent, estimated, Money(125_000)),
                ),
            )
            return CdbPositionView(
                "cdb-new", input.principal, input.indexer, input.annualRate, input.cdiPercent,
                input.startDate, input.maturityDate, estimated, "2026-01-01T12:00:00Z",
            )
        }

        override suspend fun deleteCdb(id: String) {
            deletedCdbIds += id
            summary = emptyPortfolioSummary()
        }

        // Produtos da carteira ampliada: fora do escopo destes testes (ver CarteiraExpandedScreenUiTest).
        override suspend fun listTreasuryBonds(): List<TreasuryBondView> = emptyList()
        override suspend fun registerTreasuryPosition(input: NewTreasuryPosition): Unit = error("não usado")
        override suspend fun deleteTreasuryPosition(id: String): Unit = error("não usado")
        override suspend fun registerSavingsDeposit(input: NewSavingsDeposit): Unit = error("não usado")
        override suspend fun deleteSavingsDeposit(id: String): Unit = error("não usado")
        override suspend fun listIncomes(): List<InvestmentIncomeView> = emptyList()
        override suspend fun registerIncome(input: NewInvestmentIncome): Unit = error("não usado")
        override suspend fun deleteIncome(id: String): Unit = error("não usado")
        override suspend fun compare(input: ComparisonRequest): List<ComparisonResultView> = emptyList()
        override suspend fun downloadStockImportTemplate(): DownloadedReport = error("não usado")
        override suspend fun previewStockImport(file: StockImportFile): List<StockImportLine> = error("não usado")
        override suspend fun confirmStockImport(lines: List<StockImportConfirmLine>): StockImportResult =
            error("não usado")
        override suspend fun loadEvolution(): List<EvolutionMonthView> = evolution
    }

    @Test
    fun `exibe empty state com acoes para cadastrar acao e CDB quando carteira esta vazia`() = runComposeUiTest {
        val gateway = FakeInvestmentsGateway(emptyPortfolioSummary())
        setContent { VerbasTheme(darkTheme = false) { CarteiraScreen(gateway) } }
        waitForIdle()

        onNodeWithText("Ainda não há posições cadastradas", substring = true).assertExists()
        assertTrue(onAllNodesWithText("Cadastrar ação").fetchSemanticsNodes().isNotEmpty())
        assertTrue(onAllNodesWithText("Cadastrar CDB").fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun `exibe totais, acao e CDB rotulado como estimado`() = runComposeUiTest {
        val gateway = FakeInvestmentsGateway(
            PortfolioSummaryView(
                complete = true,
                totalCost = Money(1_150_000),
                totalCurrent = Money(1_290_000),
                totalPnl = Money(140_000),
                stocks = listOf(
                    PortfolioStockPositionView(
                        ticker = "PETR4",
                        quantity = 100,
                        averagePrice = Money(1_500),
                        acquisitionCost = Money(150_000),
                        currentValue = Money(165_000),
                        pnl = Money(15_000),
                        lots = listOf(
                            PortfolioStockLotDetailView("lot-1", 100, Money(1_500), Money(150_000), "2026-01-15", Money(165_000), Money(15_000)),
                        ),
                    ),
                ),
                cdbs = listOf(
                    PortfolioCdbPositionView("cdb-1", Money(1_000_000), CdbIndexer.PREFIXED, null, Money(1_125_000), Money(125_000)),
                ),
            ),
        )

        setContent { VerbasTheme(darkTheme = false) { CarteiraScreen(gateway) } }
        waitForIdle()

        onNodeWithText("R$ 12.900,00", substring = true).assertExists()
        onNodeWithText("PETR4").assertExists()
        onNodeWithText("R$ 11.250,00", substring = true).assertExists()
        assertTrue(onAllNodesWithText("Estimado", substring = true, ignoreCase = true).fetchSemanticsNodes().isNotEmpty())
        onNodeWithText("líquido de IR", substring = true, ignoreCase = true).assertDoesNotExist()
        onNodeWithText("CDB Prefixado").assertExists()
    }

    @Test
    fun `item de CDB CDI mostra 110 por cento do CDI rotulado como estimado`() = runComposeUiTest {
        val gateway = FakeInvestmentsGateway(
            PortfolioSummaryView(
                complete = true,
                totalCost = Money(1_000_000),
                totalCurrent = Money(1_026_598),
                totalPnl = Money(26_598),
                stocks = emptyList(),
                cdbs = listOf(
                    PortfolioCdbPositionView("cdb-2", Money(1_000_000), CdbIndexer.CDI, "110.00", Money(1_026_598), Money(26_598)),
                ),
            ),
        )
        setContent { VerbasTheme(darkTheme = false) { CarteiraScreen(gateway) } }
        waitForIdle()

        onNodeWithText("CDB 110% do CDI").assertExists()
        assertTrue(onAllNodesWithText("R$ 10.265,98", substring = true).fetchSemanticsNodes().isNotEmpty())
        assertTrue(onAllNodesWithText("Estimado", substring = true, ignoreCase = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun `cadastra CDB CDI enviando cdiPercent 110 ponto 00 sem taxa anual`() = runComposeUiTest {
        val gateway = FakeInvestmentsGateway(emptyPortfolioSummary())
        setContent { VerbasTheme(darkTheme = false) { CarteiraScreen(gateway) } }
        waitForIdle()

        onAllNodesWithText("Cadastrar CDB")[0].performClick()
        waitForIdle()
        onNodeWithText("Indexado ao CDI").performClick()
        waitForIdle()

        onNodeWithText("Taxa anual (% a.a.)").assertDoesNotExist()
        onNodeWithText("Valor aplicado").performTextReplacement("1000000")
        onNodeWithText("% do CDI").performTextInput("110")
        onNodeWithText("Data de início").performTextInput("2026-09-17")
        onNodeWithText("Data de vencimento").performTextInput("2027-09-17")
        onNodeWithText("Salvar CDB").performClick()
        waitForIdle()

        assertEquals(
            NewCdbPosition(
                Money(1_000_000), CdbIndexer.CDI, annualRate = null, cdiPercent = "110.00",
                startDate = "2026-09-17", maturityDate = "2027-09-17",
            ),
            gateway.registeredCdbs.single(),
        )
        assertTrue(onAllNodesWithText("Estimado", substring = true, ignoreCase = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun `percentual do CDI invalido mostra erro e nao envia o cadastro`() = runComposeUiTest {
        val gateway = FakeInvestmentsGateway(emptyPortfolioSummary())
        setContent { VerbasTheme(darkTheme = false) { CarteiraScreen(gateway) } }
        waitForIdle()

        onAllNodesWithText("Cadastrar CDB")[0].performClick()
        waitForIdle()
        onNodeWithText("Indexado ao CDI").performClick()
        waitForIdle()
        onNodeWithText("Valor aplicado").performTextReplacement("1000000")
        onNodeWithText("% do CDI").performTextInput("301")
        onNodeWithText("Data de início").performTextInput("2026-09-17")
        onNodeWithText("Data de vencimento").performTextInput("2027-09-17")
        onNodeWithText("Salvar CDB").performClick()
        waitForIdle()

        onNodeWithText("percentual do CDI válido", substring = true).assertExists()
        assertTrue(gateway.registeredCdbs.isEmpty())
    }

    @Test
    fun `indica resumo parcial quando complete e false e mostra Sem cotacao`() = runComposeUiTest {
        val gateway = FakeInvestmentsGateway(
            PortfolioSummaryView(
                complete = false,
                totalCost = Money(100_000),
                totalCurrent = Money(0),
                totalPnl = Money(0),
                stocks = listOf(
                    PortfolioStockPositionView(
                        ticker = "VALE3",
                        quantity = 10,
                        averagePrice = Money(10_000),
                        acquisitionCost = Money(100_000),
                        currentValue = null,
                        pnl = null,
                        lots = listOf(
                            PortfolioStockLotDetailView("lot-2", 10, Money(10_000), Money(100_000), "2026-02-01", null, null),
                        ),
                    ),
                ),
                cdbs = emptyList(),
            ),
        )

        setContent { VerbasTheme(darkTheme = false) { CarteiraScreen(gateway) } }
        waitForIdle()

        onNodeWithText("Resumo parcial", substring = true, ignoreCase = true).assertExists()
        onNodeWithText("VALE3").assertExists()
        assertTrue(onAllNodesWithText("Sem cotação", substring = true, ignoreCase = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun `cadastra acao pelo dialogo e atualiza o resumo`() = runComposeUiTest {
        val gateway = FakeInvestmentsGateway(emptyPortfolioSummary())
        val notices = mutableListOf<String>()
        setContent { VerbasTheme(darkTheme = false) { CarteiraScreen(gateway, onNotify = { notices += it }) } }
        waitForIdle()

        onAllNodesWithText("Cadastrar ação")[0].performClick()
        waitForIdle()

        onNodeWithText("Ticker B3").performTextInput("PETR4")
        onNodeWithText("Quantidade").performTextInput("100")
        onNodeWithText("Preço unitário").performTextReplacement("1000")
        onNodeWithText("Data de compra").performTextInput("2026-01-15")
        onNodeWithText("Salvar ação").performClick()
        waitForIdle()

        assertEquals(NewStockLot("PETR4", 100, Money(1_000), "2026-01-15"), gateway.registeredStocks.single())
        onNodeWithText("PETR4").assertExists()
        assertTrue(notices.isNotEmpty())
    }

    @Test
    fun `cadastra CDB pelo dialogo e exibe valor rotulado como estimado`() = runComposeUiTest {
        val gateway = FakeInvestmentsGateway(emptyPortfolioSummary())
        setContent { VerbasTheme(darkTheme = false) { CarteiraScreen(gateway) } }
        waitForIdle()

        onAllNodesWithText("Cadastrar CDB")[0].performClick()
        waitForIdle()

        onNodeWithText("Valor aplicado").performTextReplacement("1000000")
        onNodeWithText("Taxa anual (% a.a.)").performTextInput("12,50")
        onNodeWithText("Data de início").performTextInput("2026-01-01")
        onNodeWithText("Data de vencimento").performTextInput("2027-01-01")
        onNodeWithText("Salvar CDB").performClick()
        waitForIdle()

        assertEquals(NewCdbPosition(Money(1_000_000), annualRate = "0.1250", startDate = "2026-01-01", maturityDate = "2027-01-01"), gateway.registeredCdbs.single())
        assertTrue(onAllNodesWithText("Estimado", substring = true, ignoreCase = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun `exclui CDB apos confirmacao de risco e atualiza a tela`() = runComposeUiTest {
        val gateway = FakeInvestmentsGateway(
            PortfolioSummaryView(
                complete = true,
                totalCost = Money(1_000_000),
                totalCurrent = Money(1_125_000),
                totalPnl = Money(125_000),
                stocks = emptyList(),
                cdbs = listOf(PortfolioCdbPositionView("cdb-1", Money(1_000_000), CdbIndexer.PREFIXED, null, Money(1_125_000), Money(125_000))),
            ),
        )
        setContent { VerbasTheme(darkTheme = false) { CarteiraScreen(gateway) } }
        waitForIdle()

        onNodeWithText("Excluir CDB").performClick()
        waitForIdle()
        onNodeWithText("Excluir").performClick()
        waitForIdle()

        assertEquals(listOf("cdb-1"), gateway.deletedCdbIds)
        onNodeWithText("Ainda não há posições cadastradas", substring = true).assertExists()
    }

    @Test
    fun `cancelar exclusao de lote nao chama DELETE e mantem a posicao`() = runComposeUiTest {
        val gateway = FakeInvestmentsGateway(
            PortfolioSummaryView(
                complete = true,
                totalCost = Money(150_000),
                totalCurrent = Money(165_000),
                totalPnl = Money(15_000),
                stocks = listOf(
                    PortfolioStockPositionView(
                        ticker = "PETR4",
                        quantity = 100,
                        averagePrice = Money(1_500),
                        acquisitionCost = Money(150_000),
                        currentValue = Money(165_000),
                        pnl = Money(15_000),
                        lots = listOf(
                            PortfolioStockLotDetailView("lot-1", 100, Money(1_500), Money(150_000), "2026-01-15", Money(165_000), Money(15_000)),
                        ),
                    ),
                ),
                cdbs = emptyList(),
            ),
        )
        setContent { VerbasTheme(darkTheme = false) { CarteiraScreen(gateway) } }
        waitForIdle()

        onNodeWithText("Excluir lote").performClick()
        waitForIdle()
        onNodeWithText("Cancelar").performClick()
        waitForIdle()

        assertTrue(gateway.deletedStockIds.isEmpty())
        onNodeWithText("PETR4").assertExists()
    }

    @Test
    fun `participante de verba alheia gerencia a propria carteira vazia sem seletor de titular`() = runComposeUiTest {
        val gateway = FakeInvestmentsGateway(emptyPortfolioSummary())
        setContent { VerbasTheme(darkTheme = false) { CarteiraScreen(gateway) } }
        waitForIdle()

        // Não oferece carteira de outro titular ou seletor de dono de verba
        onNodeWithText("dono", substring = true, ignoreCase = true).assertDoesNotExist()
        onNodeWithText("participante", substring = true, ignoreCase = true).assertDoesNotExist()

        onAllNodesWithText("Cadastrar ação")[0].performClick()
        waitForIdle()

        onNodeWithText("Ticker B3").performTextInput("ITUB4")
        onNodeWithText("Quantidade").performTextInput("20")
        onNodeWithText("Preço unitário").performTextReplacement("3000")
        onNodeWithText("Data de compra").performTextInput("2026-03-01")
        onNodeWithText("Salvar ação").performClick()
        waitForIdle()

        assertEquals("ITUB4", gateway.registeredStocks.single().ticker)
        onNodeWithText("ITUB4").assertExists()
    }

    private fun position(ticker: String) = PortfolioStockPositionView(
        ticker = ticker, quantity = 10, averagePrice = Money(1_000), acquisitionCost = Money(10_000),
        currentValue = Money(11_000), pnl = Money(1_000),
        lots = listOf(
            PortfolioStockLotDetailView("$ticker-1", 10, Money(1_000), Money(10_000), "2026-01-05", Money(11_000), Money(1_000)),
        ),
    )

    // altura sem limite: a LazyColumn compõe todos os grupos e a posição vertical diz o grupo de cada ticker
    private fun ComposeUiTest.showTall(gateway: InvestmentsGateway) {
        setContent {
            VerbasTheme(darkTheme = false) {
                Box(Modifier.wrapContentHeight(Alignment.Top, unbounded = true).height(4000.dp)) { CarteiraScreen(gateway) }
            }
        }
        waitForIdle()
    }

    private fun ComposeUiTest.top(text: String) = onNodeWithText(text).fetchSemanticsNode().positionInRoot.y

    private fun ComposeUiTest.press(node: SemanticsNodeInteraction) {
        node.performSemanticsAction(SemanticsActions.OnClick)
        waitForIdle()
    }

    private fun ComposeUiTest.assertInGroup(ticker: String, group: String) {
        val titles = listOf("Ações", "FIIs", "Fiagros")
            .filter { onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(group, titles.filter { top(it) < top(ticker) }.maxByOrNull { top(it) }, "grupo de $ticker")
    }

    @Test
    fun `separa acoes, FIIs e Fiagros em grupos rotulados`() = runComposeUiTest {
        showTall(
            FakeInvestmentsGateway(
                emptyPortfolioSummary().copy(
                    stocks = listOf(position("PETR4")),
                    fiis = listOf(position("HGLG11")),
                    fiagros = listOf(position("SNAG11")),
                ),
            ),
        )

        assertInGroup("PETR4", "Ações")
        assertInGroup("HGLG11", "FIIs")
        assertInGroup("SNAG11", "Fiagros")
    }

    @Test
    fun `carteira so com Fiagro nao mostra estado vazio nem grupos vazios`() = runComposeUiTest {
        showTall(FakeInvestmentsGateway(emptyPortfolioSummary().copy(fiagros = listOf(position("SNAG11")))))

        onNodeWithText("Ainda não há posições cadastradas", substring = true).assertDoesNotExist()
        onNodeWithText("Ações").assertDoesNotExist()
        onNodeWithText("FIIs").assertDoesNotExist()
        assertInGroup("SNAG11", "Fiagros")
    }

    @Test
    fun `cadastra lote de Fiagro`() = runComposeUiTest {
        val gateway = FakeInvestmentsGateway()
        setContent { VerbasTheme(darkTheme = false) { CarteiraScreen(gateway) } }
        waitForIdle()

        onAllNodesWithText("Cadastrar ação")[0].performClick()
        waitForIdle()
        onNodeWithText("Fiagro").performClick()
        onNodeWithText("Ticker B3").performTextInput("SNAG11")
        onNodeWithText("Quantidade").performTextInput("10")
        onNodeWithText("Preço unitário").performTextReplacement("1000")
        onNodeWithText("Data de compra").performTextInput("2026-01-05")
        onNodeWithText("Salvar ação").performClick()
        waitForIdle()

        assertEquals(AssetType.FIAGRO, gateway.registeredStocks.single().assetType)
    }

    @Test
    fun `altera a classe e a posicao passa para o novo grupo`() = runComposeUiTest {
        val gateway = FakeInvestmentsGateway(emptyPortfolioSummary().copy(stocks = listOf(position("MXRF11"))))
        showTall(gateway)

        press(onNodeWithContentDescription("Alterar classe de MXRF11"))
        press(onNodeWithText("FII"))
        press(onNodeWithText("Salvar classe"))

        assertEquals(listOf("MXRF11" to AssetType.FII), gateway.classChanges)
        assertInGroup("MXRF11", "FIIs")
    }

    @Test
    fun `falha ao alterar a classe mostra o erro e mantem o grupo`() = runComposeUiTest {
        val gateway = FakeInvestmentsGateway(emptyPortfolioSummary().copy(stocks = listOf(position("MXRF11"))))
        gateway.changeError = ApiException(400, "INVALID_REQUEST", "Classe recusada")
        showTall(gateway)

        press(onNodeWithContentDescription("Alterar classe de MXRF11"))
        press(onNodeWithText("Fiagro"))
        press(onNodeWithText("Salvar classe"))

        assertTrue(
            onAllNodesWithText("Classe recusada", substring = true).fetchSemanticsNodes().isNotEmpty() ||
                onAllNodesWithText("Não foi possível", substring = true).fetchSemanticsNodes().isNotEmpty(),
        )
        onNodeWithText("Fiagros").assertDoesNotExist()
        onNodeWithText("Ações").assertExists()
    }

    @Test
    fun `evolucao inclui Fiagros e o provento cita Fiagro`() = runComposeUiTest {
        val gateway = FakeInvestmentsGateway()
        val zero = ClassValue(Money(0), Money(0))
        gateway.evolution = listOf(
            EvolutionMonthView("2026-11", true, zero, zero, zero, zero, zero, fiagros = ClassValue(Money(600), Money(600))),
        )
        showTall(gateway)

        assertTrue(onAllNodesWithText("Fiagros", substring = true).fetchSemanticsNodes().isNotEmpty())
        assertEquals("Rendimento de FII/Fiagro", IncomeType.FII_INCOME.label)
    }
}

private fun emptyPortfolioSummary() = PortfolioSummaryView(
    complete = true,
    totalCost = Money(0),
    totalCurrent = Money(0),
    totalPnl = Money(0),
    stocks = emptyList(),
    cdbs = emptyList(),
)
