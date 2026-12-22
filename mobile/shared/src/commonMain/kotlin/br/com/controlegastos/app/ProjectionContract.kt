package br.com.controlegastos.app

/** Situação do prazo da meta, calculada pelo servidor (ADR-0042). */
enum class DeadlineStatus { OPEN, REACHED, OVERDUE }

data class SavingsDeadlineView(
    val targetMonth: YearMonth,
    val status: DeadlineStatus,
    val monthsLeft: Int,
    /** Nulo quando o prazo venceu sem atingir o alvo. */
    val monthlyRequired: Money?,
)

data class ProjectionAdjustment(val envelopeId: String, val amount: Money)

data class GoalProjectionView(
    val envelopeId: String,
    val name: String,
    val monthlyContribution: Money,
    val balance12: Money,
    val balance24: Money,
    val reachMonth: YearMonth?,
)

data class ScenarioView(
    val monthlySurplus: Money,
    val freeAfterContributions: Money,
    val balance12: Money,
    val balance24: Money,
    val goals: List<GoalProjectionView>,
)

data class ProjectionView(val savedAmount: Money, val baseline: ScenarioView, val scenario: ScenarioView)

interface ProjectionGateway {
    /** `POST /projections`: não grava nada; 409 `projection.income_required` sem renda. */
    suspend fun project(
        cuts: List<ProjectionAdjustment> = emptyList(),
        extraContributions: List<ProjectionAdjustment> = emptyList(),
    ): ProjectionView
}
