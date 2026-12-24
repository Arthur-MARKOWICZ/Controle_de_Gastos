package br.com.controlegastos.app

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Cópia dos dados em "Mais" (spec privacy/data-export). */
@OptIn(ExperimentalTestApi::class)
class DataCopyUiTest {

    private class FakeExport(private val failure: Throwable? = null) : DataExportGateway {
        val calls = mutableListOf<String>()
        override suspend fun downloadDataCopy(today: String): DownloadedReport {
            calls += today
            failure?.let { throw it }
            return DownloadedReport("verbas-meus-dados-$today.json", "/cache/copia.json")
        }
    }

    @Test
    fun `avisa antes e so entrega o arquivo apos confirmar`() = runComposeUiTest {
        val gateway = FakeExport()
        val opened = mutableListOf<DownloadedReport>()
        setContent {
            VerbasTheme(darkTheme = false) { DataCopyCard(gateway, "2026-12-23") { opened += it } }
        }

        onNodeWithText("Baixar cópia dos meus dados").performClick()
        onNodeWithText("dados financeiros", substring = true).assertExists()
        onNodeWithText("restaura", substring = true).assertExists()
        assertTrue(gateway.calls.isEmpty())

        onNodeWithText("Baixar").performClick()
        waitForIdle()

        assertEquals(listOf("2026-12-23"), gateway.calls)
        assertEquals("verbas-meus-dados-2026-12-23.json", opened.single().fileName)
    }

    @Test
    fun `cancelar o aviso nao gera a copia`() = runComposeUiTest {
        val gateway = FakeExport()
        setContent { VerbasTheme(darkTheme = false) { DataCopyCard(gateway, "2026-12-23") {} } }

        onNodeWithText("Baixar cópia dos meus dados").performClick()
        onNodeWithText("Cancelar").performClick()

        assertTrue(gateway.calls.isEmpty())
    }

    @Test
    fun `falha mostra erro e nao entrega arquivo`() = runComposeUiTest {
        val opened = mutableListOf<DownloadedReport>()
        setContent {
            VerbasTheme(darkTheme = false) {
                DataCopyCard(FakeExport(IllegalStateException("x")), "2026-12-23") { opened += it }
            }
        }

        onNodeWithText("Baixar cópia dos meus dados").performClick()
        onNodeWithText("Baixar").performClick()
        waitForIdle()

        onNodeWithText("Não foi possível", substring = true).assertExists()
        assertTrue(opened.isEmpty())
    }
}
