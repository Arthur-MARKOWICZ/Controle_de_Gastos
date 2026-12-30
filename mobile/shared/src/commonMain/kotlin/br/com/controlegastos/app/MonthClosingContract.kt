package br.com.controlegastos.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Tipo de sinal de sobra no ritual de fechamento do mês. */
enum class MonthClosingSignalKind(val api: String) {
    UNALLOCATED_INCOME("UNALLOCATED_INCOME"),
    LIMIT_UNUSED("LIMIT_UNUSED"),
    GOAL_UNDERFUNDED("GOAL_UNDERFUNDED"),
    ;

    companion object {
        fun fromApiOrNull(api: String): MonthClosingSignalKind? =
            entries.firstOrNull { it.api == api }
    }
}

/**
 * Tom visual alinhado à web: accent / success / danger
 * (`DESIGN.md` e tokens `--accent` / `--success` / `--danger`).
 */
enum class MonthClosingSignalTone {
    ACCENT,
    SUCCESS,
    DANGER,
}

/** Rótulo em português além da cor (acessível sem depender só do tom). */
fun MonthClosingSignalKind.labelPt(): String = when (this) {
    MonthClosingSignalKind.UNALLOCATED_INCOME -> "Renda não alocada"
    MonthClosingSignalKind.LIMIT_UNUSED -> "Economia no limite"
    MonthClosingSignalKind.GOAL_UNDERFUNDED -> "Meta abaixo do plano"
}

fun MonthClosingSignalKind.tone(): MonthClosingSignalTone = when (this) {
    MonthClosingSignalKind.UNALLOCATED_INCOME -> MonthClosingSignalTone.ACCENT
    MonthClosingSignalKind.LIMIT_UNUSED -> MonthClosingSignalTone.SUCCESS
    MonthClosingSignalKind.GOAL_UNDERFUNDED -> MonthClosingSignalTone.DANGER
}

data class MonthClosingSummaryView(
    val income: Money,
    val expenses: Money,
    val applied: Money,
    val netBalance: Money,
)

data class MonthClosingSignalView(
    val kind: MonthClosingSignalKind,
    val amount: Money,
    val envelopeId: String? = null,
    val name: String? = null,
) {
    val label: String get() = kind.labelPt()
    val tone: MonthClosingSignalTone get() = kind.tone()
}

data class MonthClosingOverrunView(
    val envelopeId: String,
    val name: String,
    val purpose: String,
    val amount: Money,
)

data class MonthClosingView(
    val month: String,
    val pending: Boolean,
    val summary: MonthClosingSummaryView,
    val signals: List<MonthClosingSignalView>,
    val overruns: List<MonthClosingOverrunView>,
)

data class MonthClosingContributionInput(
    val envelopeId: String,
    val amount: Money,
)

data class MonthClosingBaseAdjustmentInput(
    val envelopeId: String,
    val newBaseAmount: Money,
    val version: Long,
)

data class MonthClosingActionsInput(
    val contributions: List<MonthClosingContributionInput> = emptyList(),
    val baseAdjustments: List<MonthClosingBaseAdjustmentInput> = emptyList(),
)

interface MonthClosingGateway {
    /** Mês nulo → API usa o civil anterior em America/Sao_Paulo. */
    suspend fun loadClosing(month: String? = null): MonthClosingView
    suspend fun acknowledge(month: String)
    suspend fun applyActions(month: String, actions: MonthClosingActionsInput)
}

/** Telas do fechamento: DECISION é a página única (resumo, estouros, sinais e decisão). */
enum class MonthClosingStep {
    DECISION,
    CONTRIBUTE,
    PERMANENT,
}

sealed interface MonthClosingUiState {
    data object Idle : MonthClosingUiState
    data object Loading : MonthClosingUiState
    data class Active(
        val closing: MonthClosingView,
        val step: MonthClosingStep,
        val destinations: List<EnvelopeView> = emptyList(),
        /** Soma das bases das verbas próprias; null se não carregou (mostrada ao lado de “tornar permanente”). */
        val ownedBaseSum: Money? = null,
        val busy: Boolean = false,
        val message: String? = null,
    ) : MonthClosingUiState

    /** Ack feito nesta sessão: não reabre o ritual. */
    data object Dismissed : MonthClosingUiState
}

/**
 * Orquestra o ritual de fechamento: carrega `pending`, navega nos passos e
 * aplica manter / aporte / ajuste permanente.
 */
class MonthClosingController(
    private val closingGateway: MonthClosingGateway,
    private val envelopes: EnvelopeGateway,
) {
    var state: MonthClosingUiState by mutableStateOf(MonthClosingUiState.Idle)
        private set

    val visible: Boolean
        get() = state is MonthClosingUiState.Loading || state is MonthClosingUiState.Active

    /** Verbas próprias que aceitam CONTRIBUTION no fechamento. */
    fun accumulatingOwned(envelopes: List<EnvelopeView>): List<EnvelopeView> =
        envelopes.filter { envelope ->
            envelope.isOwner &&
                EnvelopePurpose.fromApiOrNull(envelope.purpose) in ACCUMULATING
        }

    suspend fun checkPending() {
        if (state is MonthClosingUiState.Dismissed || state is MonthClosingUiState.Active) return
        state = MonthClosingUiState.Loading
        val result = runCatching { closingGateway.loadClosing(null) }
        state = result.fold(
            onSuccess = { closing ->
                if (closing.pending) {
                    val baseSum = runCatching {
                        Money(personalBudget().filter { it.isOwner }.sumOf { it.baseAmount.cents })
                    }.getOrNull()
                    MonthClosingUiState.Active(closing, firstStep(closing), ownedBaseSum = baseSum)
                } else {
                    MonthClosingUiState.Idle
                }
            },
            // Falha de rede não bloqueia o app autenticado.
            onFailure = { MonthClosingUiState.Idle },
        )
    }

    /** Verba do negócio mantida separada não entra no fechamento pessoal. */
    private suspend fun personalBudget(): List<EnvelopeView> =
        envelopes.listEnvelopes(null).inPersonalBudget().filterNot(EnvelopeView::isTravel)

    fun goBack() {
        val active = state as? MonthClosingUiState.Active ?: return
        if (active.step == MonthClosingStep.DECISION) return
        state = active.copy(step = MonthClosingStep.DECISION, message = null)
    }

    suspend fun keepPlan(): Boolean {
        val active = state as? MonthClosingUiState.Active ?: return false
        state = active.copy(busy = true, message = null)
        return runCatching { closingGateway.acknowledge(active.closing.month) }
            .onSuccess { state = MonthClosingUiState.Dismissed }
            .onFailure {
                state = active.copy(
                    busy = false,
                    message = describeFailure(it, "Não foi possível manter o plano agora."),
                )
            }
            .isSuccess
    }

    suspend fun openContribute() {
        val active = state as? MonthClosingUiState.Active ?: return
        state = active.copy(busy = true, message = null)
        val destinations = runCatching {
            accumulatingOwned(personalBudget())
        }.getOrElse {
            state = active.copy(
                busy = false,
                message = describeFailure(it, "Não foi possível carregar as verbas para aporte."),
            )
            return
        }
        state = active.copy(
            step = MonthClosingStep.CONTRIBUTE,
            destinations = destinations,
            busy = false,
            message = null,
        )
    }

    suspend fun openPermanent() {
        val active = state as? MonthClosingUiState.Active ?: return
        state = active.copy(busy = true, message = null)
        val destinations = runCatching {
            personalBudget().filter { it.isOwner }
        }.getOrElse {
            state = active.copy(
                busy = false,
                message = describeFailure(it, "Não foi possível carregar as verbas."),
            )
            return
        }
        state = active.copy(
            step = MonthClosingStep.PERMANENT,
            destinations = destinations,
            busy = false,
            message = null,
        )
    }

    suspend fun contribute(envelopeId: String, amount: Money): Boolean {
        val active = state as? MonthClosingUiState.Active ?: return false
        if (amount.cents <= 0) {
            state = active.copy(message = "Informe um valor maior que zero.")
            return false
        }
        state = active.copy(busy = true, message = null)
        return runCatching {
            closingGateway.applyActions(
                active.closing.month,
                MonthClosingActionsInput(
                    contributions = listOf(MonthClosingContributionInput(envelopeId, amount)),
                ),
            )
        }
            .onSuccess { state = MonthClosingUiState.Dismissed }
            .onFailure {
                state = active.copy(
                    busy = false,
                    message = describeFailure(it, "Não foi possível registrar o aporte."),
                )
            }
            .isSuccess
    }

    suspend fun makePermanent(envelopeId: String, newBaseAmount: Money, version: Long): Boolean {
        val active = state as? MonthClosingUiState.Active ?: return false
        state = active.copy(busy = true, message = null)
        return runCatching {
            closingGateway.applyActions(
                active.closing.month,
                MonthClosingActionsInput(
                    baseAdjustments = listOf(
                        MonthClosingBaseAdjustmentInput(envelopeId, newBaseAmount, version),
                    ),
                ),
            )
        }
            .onSuccess { state = MonthClosingUiState.Dismissed }
            .onFailure {
                state = active.copy(
                    busy = false,
                    message = describeFailure(it, "Não foi possível tornar a mudança permanente."),
                )
            }
            .isSuccess
    }

    private fun firstStep(closing: MonthClosingView) = MonthClosingStep.DECISION

    companion object {
        private val ACCUMULATING = setOf(
            EnvelopePurpose.GOAL,
            EnvelopePurpose.SAVINGS_TARGET,
            EnvelopePurpose.ANNUAL_EXPENSE,
        )

        /** Copy de LIMIT_UNUSED: não afirma carry para o mês seguinte. */
        const val LIMIT_UNUSED_HINT =
            "Quanto do limite não foi gasto neste mês. Isso não fica guardado " +
                "automaticamente — você pode transformar em aporte numa meta."

        const val UNALLOCATED_HINT =
            "Um aporte pontual não reduz a renda não alocada do plano. " +
                "Para reduzir o não alocado mês a mês, use tornar permanente no plano."

        const val PRIMARY_CTA = "Aporte pontual"
        const val SECONDARY_CTA = "Tornar permanente no plano"
        const val KEEP_CTA = "Manter"
        const val TRANSFORM_CTA = "Transformar em aporte"
    }
}
