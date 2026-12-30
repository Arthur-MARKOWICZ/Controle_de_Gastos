package br.com.controlegastos.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runComposeUiTest
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import kotlinx.coroutines.CompletableDeferred
import kotlin.test.Test
import kotlin.test.assertEquals

/** Voltar da rota "Dividir minha renda" pelo aplicativo: seta do topo e voltar do sistema. */
@OptIn(ExperimentalTestApi::class)
class BudgetSplitBackUiTest {

    private var dashboardLoads = 0
    private val confirmation = CompletableDeferred<Unit>()
    private val systemBack = DirectNavigationEventInput()

    private val gateways = VerbasGateways.Unavailable.copy(
        auth = object : AuthGateway by UnavailableAuthGateway {
            override suspend fun restore() = AuthUser("1", "ana@example.com", true)
        },
        ledger = object : LedgerGateway by UnavailableGateway {
            override suspend fun loadDashboard(month: YearMonth?): FinancialDashboard {
                dashboardLoads++
                return FinancialDashboard(null, Money(0), Money(0), 0.0, emptyList())
            }
        },
        budgetSplit = object : BudgetSplitGateway {
            override suspend fun loadBudgetSplit() = BudgetSplitView(Money(500_000), Money(500_000), null)
            override suspend fun confirmBudgetSplit(confirmation: BudgetSplitConfirmation) =
                this@BudgetSplitBackUiTest.confirmation.await()
        },
    )

    private fun ComposeUiTest.waitFor(text: String) = waitUntil(timeoutMillis = 5_000) {
        onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }

    private fun ComposeUiTest.tap(text: String) {
        onNodeWithText(text).performScrollTo().performClick()
        waitForIdle()
    }

    private fun ComposeUiTest.openBudgetSplit() {
        val owner = object : NavigationEventDispatcherOwner {
            override val navigationEventDispatcher = NavigationEventDispatcher()
        }
        owner.navigationEventDispatcher.addInput(systemBack)
        setContent {
            CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides owner) {
                VerbasApp(gateways, currentMonth = YearMonth(2027, 2), today = "2027-02-10")
            }
        }
        waitFor("Verbas")
        onNodeWithText("Verbas").performClick()
        waitFor("Dividir minha renda")
        tap("Dividir minha renda")
        waitFor("60/20/10/10")
    }

    private fun ComposeUiTest.pressArrow() {
        onNodeWithContentDescription("Voltar").performClick()
        waitForIdle()
    }

    private fun ComposeUiTest.pressSystemBack() {
        runOnIdle { systemBack.backCompleted() }
        waitForIdle()
    }

    private fun ComposeUiTest.assertBackReloads(back: ComposeUiTest.() -> Unit) {
        openBudgetSplit()
        val before = dashboardLoads

        back()

        waitFor("Suas verbas")
        assertEquals(before + 1, dashboardLoads)
    }

    private fun ComposeUiTest.assertBackBlockedWhileConfirming(back: ComposeUiTest.() -> Unit) {
        openBudgetSplit()
        tap("60/20/10/10")
        tap("Revisar verbas")
        tap("Criar verbas")
        val before = dashboardLoads

        back()

        onNodeWithText("Revise as verbas").assertExists()
        assertEquals(before, dashboardLoads)

        confirmation.complete(Unit)
        waitFor("Suas verbas")
        assertEquals(before + 1, dashboardLoads)
    }

    @Test
    fun `seta do topo recarrega o painel`() = runComposeUiTest { assertBackReloads { pressArrow() } }

    @Test
    fun `voltar do sistema recarrega o painel`() = runComposeUiTest { assertBackReloads { pressSystemBack() } }

    @Test
    fun `seta do topo fica bloqueada durante a confirmacao`() =
        runComposeUiTest { assertBackBlockedWhileConfirming { pressArrow() } }

    @Test
    fun `voltar do sistema fica bloqueado durante a confirmacao`() =
        runComposeUiTest { assertBackBlockedWhileConfirming { pressSystemBack() } }
}
