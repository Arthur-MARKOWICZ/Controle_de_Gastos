package br.com.controlegastos.app

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test

/**
 * Telas Android da verba compartilhada avançada (spec ui-mobile/shared-envelope-management).
 * Composables esperados: [IncomeConsentSection], [SettlementSection] e [DependentEnvelopeSection].
 */
@OptIn(ExperimentalTestApi::class)
class SharedEnvelopeManagementUiTest {

    @Test
    fun `consent shows two independent options off by default with the inference notice`() = runComposeUiTest {
        setContent { VerbasTheme { IncomeConsentSection(IncomeConsentView(false, false), onChange = { _, _ -> }) } }

        onNodeWithText("Usar minha renda na divisão").assertExists()
        onNodeWithText("Mostrar o valor da minha renda").assertIsNotEnabled()
        onNodeWithText("pode ser inferida", substring = true).assertExists()
    }

    @Test
    fun `settlement shows who owes whom and the register action to the creditor`() = runComposeUiTest {
        val line = SettlementLine("u-2", "u-1", Money.fromApiAmount("100.00"), "B deve ${Money.fromApiAmount("100.00").toBrl()} a A", true)
        setContent { VerbasTheme { SettlementSection(listOf(line), onRegister = {}) } }

        onNodeWithText("B deve ${Money.fromApiAmount("100.00").toBrl()} a A").assertExists()
        onNodeWithText("Registrar recebimento").assertExists()
    }

    @Test
    fun `dependent sees only own entries pending and the expense form`() = runComposeUiTest {
        setContent {
            VerbasTheme { DependentEnvelopeSection(entries = emptyList(), pending = emptyList(), onRegister = {}) }
        }

        onNodeWithText("Registrar gasto").assertExists()
        onNodeWithText("Participantes").assertDoesNotExist()
        onNodeWithText("Divisão").assertDoesNotExist()
        onNodeWithText("Acerto").assertDoesNotExist()
    }
}
