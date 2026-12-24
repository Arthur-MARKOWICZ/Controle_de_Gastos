package br.com.controlegastos.app

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

/** Estado do widget de saldo; nada dele é persistido (ADR-0050). */
sealed interface BalanceWidgetState {
    data object SignedOut : BalanceWidgetState
    data object Unavailable : BalanceWidgetState
    data class Ready(val items: List<EnvelopeView>) : BalanceWidgetState
}

object BalanceWidgetLogic {
    /** O saldo vem do resumo do ledger: `GET /envelopes` devolve a base como disponível. */
    suspend fun fetch(ledger: LedgerGateway): List<EnvelopeView>? =
        runCatching { ledger.loadDashboard(null).envelopes }.getOrNull()

    /** [envelopes] nulo é consulta que falhou. */
    fun stateFor(authenticated: Boolean, envelopes: List<EnvelopeView>?): BalanceWidgetState = when {
        !authenticated -> BalanceWidgetState.SignedOut
        envelopes == null -> BalanceWidgetState.Unavailable
        else -> BalanceWidgetState.Ready(
            envelopes.filter { it.purpose == EnvelopePurpose.LIMIT.api && !it.system }.take(4),
        )
    }
}

/**
 * Atualiza os dois widgets. A sessão do Glance viva não repete o `provideGlance`, então os dados
 * são relidos dentro da composição a cada mudança de [version].
 */
object VerbasWidgets {
    val version = MutableStateFlow(0)

    suspend fun refresh(context: Context) {
        version.value++
        ExpenseSuggestionsWidget().updateAll(context)
        BalanceWidget().updateAll(context)
    }
}

class BalanceWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initialVersion = VerbasWidgets.version.value
        val initial = load(context)
        provideContent {
            val version by VerbasWidgets.version.collectAsState()
            val state by produceState(initial, version) {
                if (version != initialVersion) value = load(context)
            }
            GlanceTheme { BalanceContent(context, state) }
        }
    }

    private suspend fun load(context: Context): BalanceWidgetState = withContext(Dispatchers.IO) {
        val client = SharedApiClient.get(context.applicationContext)
        if (!client.hasStoredSession) return@withContext BalanceWidgetState.SignedOut
        val gateway = AndroidApiGateway(client, context.applicationContext.cacheDir)
        val envelopes = BalanceWidgetLogic.fetch(gateway)
        // Refresh recusado limpa a sessão: aí o widget pede para entrar.
        BalanceWidgetLogic.stateFor(client.hasStoredSession, envelopes)
    }
}

@Composable
private fun BalanceContent(context: Context, state: BalanceWidgetState) {
    val colors = GlanceTheme.colors
    val body = TextStyle(color = colors.onSurface)
    val open = actionStartActivity(QuickExpenseIntents.openQuickExpense(context))
    Column(
        modifier = GlanceModifier.fillMaxSize().appWidgetBackground().background(colors.widgetBackground)
            .padding(12.dp),
    ) {
        Text("Saldo das verbas", style = TextStyle(color = colors.onSurface, fontWeight = FontWeight.Bold, fontSize = 16.sp))
        val message = when (state) {
            BalanceWidgetState.SignedOut -> "Abra o app e entre para ver os saldos."
            BalanceWidgetState.Unavailable -> "Não foi possível atualizar."
            is BalanceWidgetState.Ready -> if (state.items.isEmpty()) "Nenhuma verba de limite neste mês." else null
        }
        if (message != null) {
            Text(message, style = body, modifier = GlanceModifier.padding(top = 8.dp).clickable(open))
        } else if (state is BalanceWidgetState.Ready) {
            state.items.forEach { envelope ->
                Row(
                    modifier = GlanceModifier.fillMaxWidth().padding(vertical = 4.dp).clickable(
                        actionStartActivity(QuickExpenseIntents.openQuickExpense(context, envelope.id)),
                    ),
                ) {
                    Text(envelope.name, style = body, maxLines = 1, modifier = GlanceModifier.defaultWeight())
                    Text(
                        envelope.available.toBrl(),
                        style = TextStyle(color = if (envelope.isNegative) colors.error else colors.onSurface),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

class BalanceWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = BalanceWidget()
}
