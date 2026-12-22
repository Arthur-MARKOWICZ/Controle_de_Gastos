package br.com.controlegastos.app

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.awaitCancellation

/** Prazo da meta e simulação (spec ui-mobile/balance-projection). */
@OptIn(ExperimentalTestApi::class)
class BalanceProjectionUiTest {

    private fun money(amount: String) = Money.fromApiAmount(amount)

    private fun goal(deadline: SavingsDeadlineView?, role: EnvelopeRole = EnvelopeRole.OWNER) = EnvelopeView(
        id = "v",
        name = "Viagem",
        purpose = EnvelopePurpose.SAVINGS_TARGET.api,
        baseAmount = Money(0),
        available = Money(0),
        isNegative = false,
        targetAmount = money("1000.00"),
        deadline = deadline,
        role = role,
    )

    private val open = SavingsDeadlineView(YearMonth(2027, 2), DeadlineStatus.OPEN, 3, money("333.34"))

    private val market = EnvelopeView(
        id = "m",
        name = "Mercado",
        purpose = EnvelopePurpose.LIMIT.api,
        baseAmount = money("1500.00"),
        available = money("1500.00"),
        isNegative = false,
    )

    private fun scenario(balance12: String, balance24: String, reach: YearMonth) = ScenarioView(
        monthlySurplus = money("1416.66"),
        freeAfterContributions = money("1166.66"),
        balance12 = money(balance12),
        balance24 = money(balance24),
        goals = listOf(GoalProjectionView("v", "Viagem", money("250.00"), money("6000.00"), money("9000.00"), reach)),
    )

    private val current = scenario("19999.92", "36999.84", YearMonth(2027, 11))

    private inner class FakeProjection(private val answer: suspend (calls: Int) -> ProjectionView) : ProjectionGateway {
        val calls = mutableListOf<Pair<List<ProjectionAdjustment>, List<ProjectionAdjustment>>>()
        override suspend fun project(
            cuts: List<ProjectionAdjustment>,
            extraContributions: List<ProjectionAdjustment>,
        ): ProjectionView {
            calls += cuts to extraContributions
            return answer(calls.size)
        }
    }

    private fun ComposeUiTest.showCard(envelope: EnvelopeView) = setContent {
        VerbasTheme(darkTheme = false) { EnvelopeCard(envelope) }
    }

    private fun ComposeUiTest.showSimulation(gateway: ProjectionGateway) = setContent {
        VerbasTheme(darkTheme = false) { SimulationScreen(listOf(market, goal(null)), gateway) }
    }

    private fun ComposeUiTest.assertShows(text: String) {
        onAllNodesWithText(text, substring = true, ignoreCase = true)[0].assertExists()
    }

    @Test
    fun `card shows the monthly amount until the deadline`() = runComposeUiTest {
        showCard(goal(open))

        assertShows("${money("333.34").toBrl()} por mês até fevereiro de 2027")
    }

    @Test
    fun `card shows the overdue situation`() = runComposeUiTest {
        showCard(goal(SavingsDeadlineView(YearMonth(2027, 2), DeadlineStatus.OVERDUE, 0, null)))

        assertShows("Prazo vencido")
    }

    @Test
    fun `owner sets changes and removes the deadline`() = runComposeUiTest {
        val edits = mutableListOf<EnvelopeEdit>()
        setContent {
            VerbasTheme(darkTheme = false) { EnvelopeEditDialog(goal(open), { edit, _ -> edits += edit }, {}) }
        }

        onNodeWithText("Prazo (AAAA-MM)").performTextReplacement("2027-05")
        onNodeWithText("Salvar").performClick()

        assertEquals("2027-05", edits.single().targetMonth)
    }

    @Test
    fun `clearing the deadline sends an empty value`() = runComposeUiTest {
        val edits = mutableListOf<EnvelopeEdit>()
        setContent {
            VerbasTheme(darkTheme = false) { EnvelopeEditDialog(goal(open), { edit, _ -> edits += edit }, {}) }
        }

        onNodeWithText("Prazo (AAAA-MM)").performTextReplacement("")
        onNodeWithText("Salvar").performClick()

        assertEquals("", edits.single().targetMonth)
    }

    @Test
    fun `untouched deadline is not sent`() = runComposeUiTest {
        val edits = mutableListOf<EnvelopeEdit>()
        setContent {
            VerbasTheme(darkTheme = false) { EnvelopeEditDialog(goal(open), { edit, _ -> edits += edit }, {}) }
        }

        onNodeWithText("Salvar").performClick()

        assertEquals(null, edits.single().targetMonth)
    }

    @Test
    fun `participant sees the deadline without edit actions`() {
        val shared = goal(open, EnvelopeRole.PARTICIPANT)

        kotlin.test.assertFalse(EnvelopeAction.EDIT in envelopeCardActions(shared).menu)
        runComposeUiTest {
            showCard(shared)
            assertShows("fevereiro de 2027")
        }
    }

    @Test
    fun `compares current and simulated scenarios with the projection notice`() = runComposeUiTest {
        val gateway = FakeProjection { calls ->
            val simulated = if (calls == 1) current else scenario("22399.92", "41799.84", YearMonth(2027, 5))
            ProjectionView(money("3000.00"), current, simulated)
        }
        showSimulation(gateway)
        waitForIdle()

        onNodeWithText("Corte mensal em Mercado").performScrollTo().performTextInput("20000")
        onNodeWithText("Aporte adicional em Viagem").performScrollTo().performTextInput("25000")
        onNodeWithText("Simular").performScrollTo().performClick()
        waitForIdle()

        assertEquals(
            listOf(ProjectionAdjustment("m", money("200.00"))) to listOf(ProjectionAdjustment("v", money("250.00"))),
            gateway.calls.last(),
        )
        assertShows(money("19999.92").toBrl())
        assertShows(money("22399.92").toBrl())
        assertShows(money("41799.84").toBrl())
        assertShows("novembro de 2027")
        assertShows("maio de 2027")
        assertShows("não é promessa nem recomendação")
    }

    @Test
    fun `system envelope is not offered for cuts`() = runComposeUiTest {
        val uncategorized = market.copy(id = "s", name = "Sem categoria", system = true)
        setContent {
            VerbasTheme(darkTheme = false) {
                SimulationScreen(listOf(market, uncategorized), FakeProjection { ProjectionView(money("0.00"), current, current) })
            }
        }
        waitForIdle()

        onNodeWithText("Corte mensal em Mercado").assertExists()
        onNodeWithText("Corte mensal em Sem categoria").assertDoesNotExist()
    }

    @Test
    fun `shows loading while the api has not answered`() = runComposeUiTest {
        showSimulation(FakeProjection { awaitCancellation() })

        assertShows("Carregando")
    }

    @Test
    fun `missing income asks for it without showing values`() = runComposeUiTest {
        showSimulation(FakeProjection { throw ApiException(409, "projection.income_required", "") })
        waitForIdle()

        assertShows("Informe sua renda")
        onNodeWithText("Simular").assertDoesNotExist()
    }

    @Test
    fun `failure offers a retry that loads the projection`() = runComposeUiTest {
        showSimulation(FakeProjection { calls ->
            if (calls == 1) throw ApiException(500, "unknown", "Falhou")
            ProjectionView(money("3000.00"), current, current)
        })
        waitForIdle()

        onNodeWithText("Tentar novamente").performClick()
        waitForIdle()

        assertShows(money("19999.92").toBrl())
    }
}
