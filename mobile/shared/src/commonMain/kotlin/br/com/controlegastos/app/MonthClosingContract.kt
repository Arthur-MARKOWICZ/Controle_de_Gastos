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

/** Passos do fluxo guiado pós-auth. */
enum class MonthClosingStep {
    SUMMARY,
    OVERRUNS,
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
                    MonthClosingUiState.Active(closing, firstStep(closing))
                } else {
                    MonthClosingUiState.Idle
                }
            },
            // Falha de rede não bloqueia o app autenticado.
            onFailure = { MonthClosingUiState.Idle },
        )
    }

    fun goNext() {
        val active = state as? MonthClosingUiState.Active ?: return
        val next = when (active.step) {
            MonthClosingStep.SUMMARY ->
                if (active.closing.overruns.isNotEmpty()) MonthClosingStep.OVERRUNS
                else MonthClosingStep.DECISION
            MonthClosingStep.OVERRUNS -> MonthClosingStep.DECISION
            else -> return
        }
        state = active.copy(step = next, message = null)
    }

    fun goBack() {
        val active = state as? MonthClosingUiState.Active ?: return
        val previous = when (active.step) {
            MonthClosingStep.OVERRUNS -> MonthClosingStep.SUMMARY
            MonthClosingStep.DECISION ->
                if (active.closing.overruns.isNotEmpty()) MonthClosingStep.OVERRUNS
                else MonthClosingStep.SUMMARY
            MonthClosingStep.CONTRIBUTE, MonthClosingStep.PERMANENT -> MonthClosingStep.DECISION
            else -> return
        }
        state = active.copy(step = previous, message = null)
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
            accumulatingOwned(envelopes.listEnvelopes(null))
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
            envelopes.listEnvelopes(null).filter { it.isOwner }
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

    private fun firstStep(closing: MonthClosingView) = MonthClosingStep.SUMMARY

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
