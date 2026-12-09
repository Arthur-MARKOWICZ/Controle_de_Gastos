package br.com.controlegastos.app

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Diálogo de rendas extras (spec ui-mobile/extra-income). */
@OptIn(ExperimentalTestApi::class)
class ExtraIncomeUiTest {

    private val month = YearMonth(2026, 12)

    private class FakeExtraIncome(initial: List<ExtraIncomeView> = emptyList()) : ExtraIncomeGateway {
        val entries = initial.toMutableList()
        val created = mutableListOf<NewExtraIncome>()
        val deleted = mutableListOf<String>()
        var failCreate = false

        override suspend fun listExtraIncome(month: YearMonth) =
            ExtraIncomeListView(entries.toList(), Money(entries.sumOf { it.amount.cents }))

        override suspend fun createExtraIncome(input: NewExtraIncome): ExtraIncomeView {
            if (failCreate) error("falhou")
            created += input
            return ExtraIncomeView("x-${created.size}", input.amount, input.description, input.date, "2026-12")
                .also { entries += it }
        }

        override suspend fun deleteExtraIncome(id: String) {
            deleted += id
            entries.removeAll { it.id == id }
        }
    }

    @Test
    fun `empty month shows empty state and registering notifies the summary`() = runComposeUiTest {
        val gateway = FakeExtraIncome()
        var changes = 0
        setContent {
            VerbasTheme(darkTheme = false) {
                ExtraIncomeDialog(month, "2026-12-03", gateway, onChanged = { changes++ }, onDismiss = {})
            }
        }

        onNodeWithText("Nenhuma renda extra neste mês. Registre a primeira abaixo.").assertExists()
        onNodeWithText("Descrição").performTextInput("13º salário")
        onNodeWithText("Valor").performTextReplacement("500000")
        onNodeWithText("Data (AAAA-MM-DD)").performTextReplacement("2026-12-20")
        onNodeWithText("Registrar").performClick()
        waitForIdle()

        assertEquals(NewExtraIncome(Money(500_000), "13º salário", "2026-12-20"), gateway.created.single())
        assertEquals(1, changes)
        onNodeWithText("13º salário").assertExists()
    }

    @Test
    fun `invalid form shows a Portuguese error and sends nothing`() = runComposeUiTest {
        val gateway = FakeExtraIncome()
        setContent {
            VerbasTheme(darkTheme = false) { ExtraIncomeDialog(month, "2026-12-03", gateway, {}, {}) }
        }

        onNodeWithText("Registrar").performClick()

        onNodeWithText("Informe um valor positivo").assertExists()
        assertTrue(gateway.created.isEmpty())
    }

    @Test
    fun `failed request keeps the form data and shows a retry message`() = runComposeUiTest {
        val gateway = FakeExtraIncome().apply { failCreate = true }
        setContent {
            VerbasTheme(darkTheme = false) { ExtraIncomeDialog(month, "2026-12-03", gateway, {}, {}) }
        }

        onNodeWithText("Descrição").performTextInput("PLR")
        onNodeWithText("Valor").performTextReplacement("10000")
        onNodeWithText("Registrar").performClick()
        waitForIdle()

        onNodeWithText("Não foi possível registrar a renda extra. Tente novamente.").assertExists()
        onNodeWithText("PLR").assertExists()
    }

    @Test
    fun `removal needs confirmation`() = runComposeUiTest {
        val salary = ExtraIncomeView("x-1", Money(500_000), "13º salário", "2026-12-20", "2026-12")
        val gateway = FakeExtraIncome(listOf(salary))
        setContent {
            VerbasTheme(darkTheme = false) { ExtraIncomeDialog(month, "2026-12-03", gateway, {}, {}) }
        }
        waitForIdle()

        onNodeWithText("Remover").performClick()
        assertTrue(gateway.deleted.isEmpty())
        onNodeWithText("Remover de vez").performClick()
        waitForIdle()

        assertEquals(listOf("x-1"), gateway.deleted)
    }
}
