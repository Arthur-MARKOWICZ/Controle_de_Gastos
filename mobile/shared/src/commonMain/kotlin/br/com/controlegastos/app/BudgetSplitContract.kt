package br.com.controlegastos.app

/** Parte da divisão de renda: percentual inteiro sobre o disponível (ADR-0057). */
data class SplitPart(
    val name: String,
    val purpose: EnvelopePurpose,
    val wealthAllocation: Boolean,
    val percentage: Int,
)

/** Pontos de partida da divisão. */
enum class BudgetSplitTemplate(val label: String, val parts: List<SplitPart>) {
    SIXTY_TWENTY(
        "60/20/10/10",
        listOf(
            SplitPart("Gastos fixos", EnvelopePurpose.FIXED, false, 60),
            SplitPart("Investimento", EnvelopePurpose.GOAL, true, 20),
            SplitPart("Reserva de emergência", EnvelopePurpose.GOAL, false, 10),
            SplitPart("Lazer", EnvelopePurpose.LIMIT, false, 10),
        ),
    ),
    FIFTY_THIRTY_TWENTY(
        "50/30/20",
        listOf(
            SplitPart("Necessidades", EnvelopePurpose.FIXED, false, 50),
            SplitPart("Desejos", EnvelopePurpose.LIMIT, false, 30),
            SplitPart("Poupança e investimentos", EnvelopePurpose.GOAL, true, 20),
        ),
    ),
    CUSTOM("Montar do zero", listOf(SplitPart("", EnvelopePurpose.LIMIT, false, 0))),
}

data class SavedSplit(val template: BudgetSplitTemplate, val parts: List<SplitPart>)

/** [income] e [available] são nulos sem renda cadastrada. */
data class BudgetSplitView(val income: Money?, val available: Money?, val split: SavedSplit?)

data class SplitEnvelope(
    val name: String,
    val purpose: EnvelopePurpose,
    val wealthAllocation: Boolean,
    val amount: Money,
)

data class BudgetSplitConfirmation(
    val template: BudgetSplitTemplate,
    val parts: List<SplitPart>,
    val envelopes: List<SplitEnvelope>,
    val expectedAvailable: Money,
)

interface BudgetSplitGateway {
    suspend fun loadBudgetSplit(): BudgetSplitView

    /** Cria todas as verbas ou nenhuma. */
    suspend fun confirmBudgetSplit(confirmation: BudgetSplitConfirmation)
}

/**
 * Disponível × percentual, arredondado para baixo no centavo, em inteiros.
 * A conta é feita em duas parcelas para não estourar o `Long` em valores grandes.
 */
fun splitShare(available: Money, percentage: Int): Money =
    Money(available.cents / 100 * percentage + available.cents % 100 * percentage / 100)
