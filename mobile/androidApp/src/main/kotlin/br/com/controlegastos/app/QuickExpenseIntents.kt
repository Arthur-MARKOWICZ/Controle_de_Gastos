package br.com.controlegastos.app

import android.content.Context
import android.content.Intent
import android.net.Uri

/** Payload do deep link (testável sem Context/Robolectric). */
data class QuickExpenseDeepLink(
    val quickExpense: Boolean = true,
    val envelopeId: String? = null,
    val voice: Boolean = false,
) {
    companion object {
        fun forEnvelope(envelopeId: String?) =
            QuickExpenseDeepLink(envelopeId = envelopeId?.takeIf { it.isNotBlank() })

        fun generic() = QuickExpenseDeepLink()
    }
}

data class QuickExpenseShortcut(val id: String, val label: String, val link: QuickExpenseDeepLink)

/** Atalhos do toque longo no ícone. */
object QuickExpenseShortcuts {
    val specs = listOf(
        QuickExpenseShortcut("novo-gasto", "Novo gasto", QuickExpenseDeepLink.generic()),
        QuickExpenseShortcut("gasto-por-voz", "Gasto por voz", QuickExpenseDeepLink(voice = true)),
    )
}

/** Montagem dos deep links do widget, do tile e dos atalhos (sem depender de Glance no teste). */
object QuickExpenseIntents {

    fun openQuickExpense(context: Context, envelopeId: String? = null): Intent =
        intentFor(context, QuickExpenseDeepLink.forEnvelope(envelopeId))

    fun intentFor(context: Context, link: QuickExpenseDeepLink): Intent =
        Intent(context, MainActivity::class.java).apply {
            // Atalho de ícone exige ação.
            action = Intent.ACTION_VIEW
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            // Sem um dado distinto, o PendingIntent do widget reaproveitaria o extra de outra verba.
            data = Uri.parse("verbas://lancamento/${link.envelopeId.orEmpty()}")
            putExtra(MainActivity.EXTRA_QUICK_EXPENSE, link.quickExpense)
            putExtra(MainActivity.EXTRA_VOICE, link.voice)
            link.envelopeId?.let { putExtra(MainActivity.EXTRA_ENVELOPE_ID, it) }
        }
}

/** Estado apresentado pelo widget após consultar a API (ou falhar). */
sealed interface WidgetSuggestionState {
    data object SignedOut : WidgetSuggestionState
    data class Ready(val items: List<ExpenseSuggestionItem>) : WidgetSuggestionState
}

object WidgetSuggestionLogic {
    fun stateFor(authenticated: Boolean, suggestions: ExpenseSuggestions?): WidgetSuggestionState {
        if (!authenticated) return WidgetSuggestionState.SignedOut
        return WidgetSuggestionState.Ready(suggestions?.items.orEmpty().take(3))
    }
}
