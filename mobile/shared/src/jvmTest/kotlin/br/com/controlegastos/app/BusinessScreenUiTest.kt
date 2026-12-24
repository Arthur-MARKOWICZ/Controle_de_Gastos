package br.com.controlegastos.app

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Spec ui-mobile/business-profile. */
@OptIn(ExperimentalTestApi::class)
class BusinessScreenUiTest {

    private class Fake(var profile: BusinessProfileView?) : BusinessGateway {
        val paid = mutableListOf<String>()
        var dasLoads = 0

        override suspend fun loadBusinessProfile() = profile
        override suspend fun saveBusinessProfile(profile: BusinessProfileView) = profile.also { this.profile = it }
        override suspend fun deleteBusinessProfile() {
            profile = null
        }
        override suspend fun loadRevenues(year: Int) = listOf(
            BusinessRevenueView("r1", Money.fromApiAmount("93500.00"), "Consultoria", "2027-02-10"),
        )
        override suspend fun createRevenue(amount: Money, description: String, receivedOn: String) = Unit
        override suspend fun deleteRevenue(id: String) = Unit
        override suspend fun loadBusinessSummary(year: Int): BusinessSummaryView {
            val mei = profile?.type == BusinessType.MEI
            return BusinessSummaryView(
                year = year,
                revenue = Money.fromApiAmount("93500.00"),
                limit = if (mei) Money.fromApiAmount("110000.00") else null,
                percent = if (mei) 85.0 else null,
                remaining = if (mei) Money.fromApiAmount("16500.00") else null,
                law = if (mei) "LC 238/2026" else null,
                checkedOn = if (mei) "2026-12-23" else null,
            )
        }
        override suspend fun loadDas(): List<DasView> {
            dasLoads++
            return listOf(DasView("2027-01", "2027-02-20", false))
        }
        override suspend fun setDasPaid(competence: String, paid: Boolean) {
            this.paid += "$competence|$paid"
        }
    }

    private fun ComposeUiTest.show(gateway: BusinessGateway) {
        setContent {
            VerbasTheme(darkTheme = false) { BusinessScreen(gateway, "2027-03-20") }
        }
        waitForIdle()
    }

    private fun ComposeUiTest.assertShown(text: String) =
        onAllNodesWithText(text, substring = true, ignoreCase = true)[0].assertExists()

    private fun ComposeUiTest.assertHidden(text: String) =
        onAllNodesWithText(text, substring = true).assertCountEquals(0)

    @Test
    fun `mei perto do limite ve percentual, restante, aviso, fonte e o contador`() = runComposeUiTest {
        show(Fake(BusinessProfileView(BusinessType.MEI, "2025-01-10", BudgetMode.SEPARATE)))

        listOf("85%", "16.500,00", "perto do limite", "LC 238/2026", "23/12/2026", "não substitui um contador")
            .forEach { assertShown(it) }
    }

    @Test
    fun `autonomo ve receitas, sem limite nem DAS`() = runComposeUiTest {
        val gateway = Fake(BusinessProfileView(BusinessType.AUTONOMOUS, null, BudgetMode.SEPARATE))
        show(gateway)

        assertShown("Consultoria")
        assertShown("não substitui um contador")
        assertHidden("limite")
        assertHidden("DAS")
        assertEquals(0, gateway.dasLoads)
    }

    @Test
    fun `marca o DAS da competencia como pago`() = runComposeUiTest {
        val gateway = Fake(BusinessProfileView(BusinessType.MEI, "2025-01-10", BudgetMode.SEPARATE))
        show(gateway)

        onNodeWithContentDescription("Marcar DAS de 01/2027 como pago").performClick()
        waitForIdle()

        assertEquals(listOf("2027-01|true"), gateway.paid)
    }
}
