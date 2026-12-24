package br.com.controlegastos.app

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Tela de relatórios do app (tarefa 6.3). */
@OptIn(ExperimentalTestApi::class)
class ReportsScreenUiTest {

    private val november = YearMonth(2026, 11)

    private class FakeReports(private val failure: Throwable? = null) : ReportGateway {
        val calls = mutableListOf<List<Any>>()
        override suspend fun downloadReport(report: ReportId, from: String, to: String, format: ReportFormat): DownloadedReport {
            calls += listOf(report, from, to, format)
            failure?.let { throw it }
            return DownloadedReport("gastos.${format.extension}", "/cache/gastos.${format.extension}")
        }

        override suspend fun loadLimitSpendingPace(month: String): List<LimitSpendingPaceRow> = emptyList()
    }

    @Test
    fun `baixa o relatorio do mes inteiro e entrega para compartilhar`() = runComposeUiTest {
        val gateway = FakeReports()
        val opened = mutableListOf<DownloadedReport>()
        val notices = mutableListOf<String>()
        setContent {
            VerbasTheme(darkTheme = false) { ReportsScreen(gateway, november, { opened += it }, { notices += it }) }
        }

        onAllNodesWithText("Baixar XLSX")[0].performClick()
        waitForIdle()

        assertEquals(listOf<Any>(ReportId.EXPENSES_BY_PURPOSE, "2026-11-01", "2026-11-30", ReportFormat.XLSX), gateway.calls.single())
        assertEquals("gastos.xlsx", opened.single().fileName)
        assertEquals(listOf("gastos.xlsx pronto para compartilhar."), notices)
    }

    @Test
    fun `periodo de dois meses em CSV vai do primeiro ao ultimo dia`() = runComposeUiTest {
        val gateway = FakeReports()
        setContent {
            VerbasTheme(darkTheme = false) { ReportsScreen(gateway, november, {}, {}) }
        }

        onAllNodesWithContentDescription("Mês anterior")[0].performClick()
        onNodeWithText(ReportFormat.CSV.label).performClick()
        onAllNodesWithText("Baixar CSV")[0].performClick()
        waitForIdle()

        assertEquals(listOf<Any>(ReportId.EXPENSES_BY_PURPOSE, "2026-10-01", "2026-11-30", ReportFormat.CSV), gateway.calls.single())
    }

    @Test
    fun `periodo invertido avisa e bloqueia o download`() = runComposeUiTest {
        val gateway = FakeReports()
        setContent {
            VerbasTheme(darkTheme = false) { ReportsScreen(gateway, november, {}, {}) }
        }

        onAllNodesWithContentDescription("Próximo mês")[0].performClick()

        onNodeWithText("O mês inicial precisa vir antes do final.").assertExists()
        onAllNodesWithText("Baixar XLSX")[0].assertIsNotEnabled()
        assertTrue(gateway.calls.isEmpty())
    }

    @Test
    fun `falha no download nao abre arquivo nem avisa sucesso`() = runComposeUiTest {
        val opened = mutableListOf<DownloadedReport>()
        val notices = mutableListOf<String>()
        setContent {
            VerbasTheme(darkTheme = false) {
                ReportsScreen(FakeReports(IllegalStateException("disco cheio")), november, { opened += it }, { notices += it })
            }
        }

        onAllNodesWithText("Baixar XLSX")[0].performClick()
        waitForIdle()

        assertTrue(opened.isEmpty())
        assertTrue(notices.isEmpty())
    }

    @Test
    fun `falha que nao e da API mostra a mensagem generica`() = runComposeUiTest {
        setContent {
            VerbasTheme(darkTheme = false) { ReportsScreen(FakeReports(IllegalStateException("disco cheio")), november, {}, {}) }
        }

        onAllNodesWithText("Baixar XLSX")[0].performClick()
        waitForIdle()

        onNodeWithText("Não foi possível gerar o relatório.").assertExists()
        onNodeWithText("disco cheio", substring = true).assertDoesNotExist()
    }

    @Test
    fun `sessao expirada pede para entrar novamente`() = runComposeUiTest {
        setContent {
            VerbasTheme(darkTheme = false) { ReportsScreen(FakeReports(ApiException(401, "", "")), november, {}, {}) }
        }

        onAllNodesWithText("Baixar XLSX")[0].performClick()
        waitForIdle()

        onNodeWithText("Sua sessão expirou. Entre novamente.").assertExists()
    }

    @Test
    fun `recusa da API com detalhe mostra o detalhe`() = runComposeUiTest {
        setContent {
            VerbasTheme(darkTheme = false) {
                ReportsScreen(FakeReports(ApiException(400, "INVALID_REQUEST", "Período acima de 12 meses.")), november, {}, {})
            }
        }

        onAllNodesWithText("Baixar XLSX")[0].performClick()
        waitForIdle()

        onNodeWithText("Período acima de 12 meses.").assertExists()
    }

    private val taxNotice = "Este relatório é um apoio à declaração e não substitui os informes de rendimentos do banco, " +
        "da corretora ou da fonte pagadora. Ele contém apenas o que você registrou no app. As vendas só reduzem as posições, " +
        "sem apurar ganho nem imposto. Não inclui imposto retido, CNPJ das fontes nem itens excluídos. Ações, FIIs, Fiagros e Tesouro aparecem pelo custo de compra, " +
        "proventos pelo valor bruto, e os rendimentos de CDB, LCI, LCA e poupança são estimativas."

    @Test
    fun `formatos seguem o tipo escolhido`() = runComposeUiTest {
        setContent { VerbasTheme(darkTheme = false) { ReportsScreen(FakeReports(), november, {}, {}) } }

        onNodeWithText(ReportFormat.CSV.label).assertExists()
        onNodeWithText(ReportFormat.PDF.label).assertDoesNotExist()

        onAllNodesWithText(ReportId.PERIOD_SUMMARY.label)[0].performClick()

        onNodeWithText(ReportFormat.PDF.label).assertExists()
        onNodeWithText(ReportFormat.CSV.label).assertDoesNotExist()
    }

    @Test
    fun `resumo por periodo em PDF e entregue para compartilhar`() = runComposeUiTest {
        val gateway = FakeReports()
        val opened = mutableListOf<DownloadedReport>()
        setContent { VerbasTheme(darkTheme = false) { ReportsScreen(gateway, november, { opened += it }, {}) } }

        onAllNodesWithText(ReportId.PERIOD_SUMMARY.label)[0].performClick()
        onNodeWithText(ReportFormat.PDF.label).performClick()
        onAllNodesWithText("Baixar PDF")[0].performClick()
        waitForIdle()

        assertEquals(listOf<Any>(ReportId.PERIOD_SUMMARY, "2026-11-01", "2026-11-30", ReportFormat.PDF), gateway.calls.single())
        assertTrue(opened.single().fileName.endsWith(".pdf"))
    }

    @Test
    fun `apoio ao IR mostra o aviso antes de gerar e pede o ano`() = runComposeUiTest {
        val gateway = FakeReports()
        setContent { VerbasTheme(darkTheme = false) { ReportsScreen(gateway, november, {}, {}) } }
        onNodeWithText(taxNotice).assertDoesNotExist()

        onAllNodesWithText(ReportId.TAX_SUPPORT.label)[0].performClick()

        onNodeWithText(taxNotice).assertExists()
        assertTrue(gateway.calls.isEmpty())
        onAllNodesWithContentDescription("Ano anterior")[0].performClick()
        onNodeWithText(ReportFormat.PDF.label).performClick()
        onAllNodesWithText("Baixar PDF")[0].performClick()
        waitForIdle()
        assertEquals(listOf<Any>(ReportId.TAX_SUPPORT, "2025-01-01", "2025-12-31", ReportFormat.PDF), gateway.calls.single())
    }

    @Test
    fun `premium negado informa que o relatorio e do plano pago`() = runComposeUiTest {
        setContent {
            VerbasTheme(darkTheme = false) {
                ReportsScreen(FakeReports(ApiException(403, "PREMIUM_REQUIRED", "")), november, {}, {})
            }
        }

        onAllNodesWithText(ReportId.PERIOD_SUMMARY.label)[0].performClick()
        onAllNodesWithText("Baixar XLSX")[0].performClick()
        waitForIdle()

        onNodeWithText("plano pago", substring = true).assertExists()
    }
}
