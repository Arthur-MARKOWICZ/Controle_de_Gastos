package br.com.controlegastos.app

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Importação da carteira por planilha na tela Compose (spec ui-mobile/carteira). */
@OptIn(ExperimentalTestApi::class)
class CarteiraImportUiTest {

    private val template = DownloadedReport("modelo-carteira.xlsx", "/tmp/modelo-carteira.xlsx")
    private val file = StockImportFile("carteira.xlsx", byteArrayOf(1, 2, 3))

    private fun line(row: Int, ticker: String, status: StockImportStatus, reason: String? = null) = StockImportLine(
        row, status, reason, ticker, 10, Money(3_000), "2026-09-01", AssetType.STOCK,
    )

    private val preview = listOf(
        line(2, "PETR4", StockImportStatus.NEW),
        line(3, "VALE3", StockImportStatus.DUPLICATE),
        line(4, "ITUB4", StockImportStatus.REJECTED, "A data da compra não pode ser futura"),
    )

    private inner class FakeGateway : InvestmentsGateway by UnavailableGateway {
        var lines = preview
        var summaryLoads = 0
        var previewError: Throwable? = null
        var confirmError: Throwable? = null
        val previewed = mutableListOf<StockImportFile>()
        val confirmed = mutableListOf<List<StockImportConfirmLine>>()

        override suspend fun loadSummary(): PortfolioSummaryView {
            summaryLoads++
            return PortfolioSummaryView(true, Money(0), Money(0), Money(0), emptyList(), emptyList())
        }

        override suspend fun listIncomes(): List<InvestmentIncomeView> = emptyList()
        override suspend fun loadEvolution(): List<EvolutionMonthView> = emptyList()
        override suspend fun downloadStockImportTemplate(): DownloadedReport = template

        override suspend fun previewStockImport(file: StockImportFile): List<StockImportLine> {
            previewError?.let { throw it }
            previewed += file
            return lines
        }

        override suspend fun confirmStockImport(lines: List<StockImportConfirmLine>): StockImportResult {
            confirmError?.let { throw it }
            confirmed += lines
            return StockImportResult(created = lines.size, skipped = 0)
        }
    }

    private val notifications = mutableListOf<String>()
    private val opened = mutableListOf<DownloadedReport>()

    private fun ComposeUiTest.open(gateway: InvestmentsGateway, pick: ((StockImportFile) -> Unit) -> Unit = { it(file) }) {
        setContent {
            VerbasTheme(darkTheme = false) {
                CarteiraScreen(
                    gateway,
                    onNotify = { notifications += it },
                    onOpenReport = { opened += it },
                    onPickSpreadsheet = pick,
                )
            }
        }
        waitForIdle()
        // hub e estado vazio: qualquer um dos dois abre o mesmo fluxo
        onAllNodesWithText("Importar")[0].performClick()
        waitForIdle()
    }

    private fun ComposeUiTest.tap(text: String) {
        onNodeWithText(text, substring = true).also { runCatching { it.performScrollTo() } }.performClick()
        waitForIdle()
    }

    /** A linha inteira é o alvo: anuncia posição, valores, situação e marcação. */
    private fun ComposeUiTest.lineToggle(row: Int) =
        onNode(hasText("Linha $row:", substring = true) and isToggleable())

    @Test
    fun `oferece Importar no hub e no estado vazio`() = runComposeUiTest {
        setContent { VerbasTheme(darkTheme = false) { CarteiraScreen(FakeGateway()) } }
        waitForIdle()

        assertEquals(2, onAllNodesWithText("Importar").fetchSemanticsNodes().size)
    }

    @Test
    fun `mostra os passos, o aviso sobre senha, o download e a escolha de arquivo`() = runComposeUiTest {
        open(FakeGateway())

        onNodeWithText("investidor.b3.com.br", substring = true).assertExists()
        onNodeWithText("12 meses", substring = true).assertExists()
        onNodeWithText("senha", substring = true).assertExists()
        onNodeWithText("Baixar modelo").assertExists()
        onNodeWithText("Escolher arquivo").assertExists()
    }

    @Test
    fun `entrega o modelo ao compartilhamento do sistema`() = runComposeUiTest {
        open(FakeGateway())

        tap("Baixar modelo")

        assertEquals(listOf(template), opened)
    }

    @Test
    fun `marca as novas, desmarca duplicadas e mostra o motivo das rejeitadas sem gravar`() = runComposeUiTest {
        val gateway = FakeGateway()
        open(gateway)

        tap("Escolher arquivo")

        assertEquals(listOf(file), gateway.previewed)
        lineToggle(2).assertIsOn()
        lineToggle(3).assertIsOff()
        assertTrue(onAllNodesWithText("uplicad", substring = true).fetchSemanticsNodes().isNotEmpty())
        onNodeWithText("A data da compra não pode ser futura", substring = true).assertExists()
        onNode(hasText("Linha 4", substring = true) and isToggleable()).assertDoesNotExist()
        lineToggle(2).assert(hasText("R$ 30,00", substring = true)).assert(hasText("Nova", substring = true))
        lineToggle(3).assert(hasText("Duplicada", substring = true))
        assertTrue(gateway.confirmed.isEmpty())
    }

    @Test
    fun `confirma as marcadas com aceite so na duplicada, informa e recarrega o resumo`() = runComposeUiTest {
        val gateway = FakeGateway()
        open(gateway)
        tap("Escolher arquivo")
        val loads = gateway.summaryLoads

        lineToggle(3).also { runCatching { it.performScrollTo() } }.performClick()
        waitForIdle()
        tap("Confirmar 2 lotes")

        assertEquals(
            listOf("PETR4" to false, "VALE3" to true),
            gateway.confirmed.single().map { it.ticker to it.acceptDuplicate },
        )
        assertTrue(
            notifications.any { "2 lotes criados" in it } ||
                onAllNodesWithText("2 lotes criados", substring = true).fetchSemanticsNodes().isNotEmpty(),
        )
        assertTrue(gateway.summaryLoads > loads)
    }

    @Test
    fun `duplicada desmarcada vai so para o casamento`() = runComposeUiTest {
        val gateway = FakeGateway().apply {
            lines = listOf(line(2, "PETR4", StockImportStatus.DUPLICATE), line(3, "PETR4", StockImportStatus.NEW))
        }
        open(gateway)
        tap("Escolher arquivo")

        tap("Confirmar 1 lote")

        assertEquals(
            listOf(false to true, false to false),
            gateway.confirmed.single().map { it.acceptDuplicate to it.matchOnly },
        )
    }

    @Test
    fun `sem linha marcada nao permite confirmar`() = runComposeUiTest {
        open(FakeGateway())
        tap("Escolher arquivo")

        lineToggle(2).also { runCatching { it.performScrollTo() } }.performClick()
        waitForIdle()

        onNodeWithText("Confirmar 0 lotes").assertIsNotEnabled()
    }

    @Test
    fun `fechar o seletor sem escolher nao envia nada e mantem o fluxo aberto`() = runComposeUiTest {
        val gateway = FakeGateway()
        open(gateway, pick = {})

        tap("Escolher arquivo")

        assertTrue(gateway.previewed.isEmpty())
        onNodeWithText("Escolher arquivo").assertExists()
    }

    @Test
    fun `arquivo recusado mostra o motivo e permite escolher outro`() = runComposeUiTest {
        val gateway = FakeGateway().apply { previewError = ApiException(400, "IMPORT_INVALID", "Falta a coluna ticker") }
        open(gateway)
        tap("Escolher arquivo")
        onNodeWithText("Falta a coluna ticker", substring = true).assertExists()

        gateway.previewError = null
        tap("Escolher arquivo")

        lineToggle(2).assertIsOn()
        onNodeWithText("Falta a coluna ticker", substring = true).assertDoesNotExist()
    }

    @Test
    fun `falha na confirmacao mantem a previa`() = runComposeUiTest {
        val gateway = FakeGateway().apply { confirmError = ApiException(400, "INVALID_REQUEST", "Quantidade inválida") }
        open(gateway)
        tap("Escolher arquivo")

        tap("Confirmar 1 lote")

        onNodeWithText("Quantidade inválida", substring = true).assertExists()
        lineToggle(2).assertIsOn()
    }
}
