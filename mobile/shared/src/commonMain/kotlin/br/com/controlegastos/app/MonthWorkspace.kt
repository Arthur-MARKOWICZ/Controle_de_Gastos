package br.com.controlegastos.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Espaço abaixo da lista para o botão "Novo gasto" não cobrir o último item. */
private val FabClearance = 96.dp

/** Estrutura comum das telas que trabalham sobre um mês. */
@Composable
internal fun MonthScreen(
    controller: FinanceDashboardController,
    state: DashboardState,
    onRefresh: () -> Unit,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    content: LazyListScope.(FinancialDashboard) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = FabClearance),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item { MonthSelector(controller.month, controller.isCurrentMonth, onPreviousMonth, onNextMonth) }
        when (state) {
            DashboardState.Loading -> item { LoadingBox("Carregando verbas", Modifier.fillMaxWidth()) }
            is DashboardState.Error -> item { ErrorCard(state.message, onRefresh) }
            is DashboardState.Content -> content(state.dashboard)
        }
    }
}

@Composable
private fun MonthSelector(
    month: YearMonth,
    isCurrentMonth: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onPrevious, modifier = Modifier.height(TouchTarget)) {
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = null)
            Text("Anterior")
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(month.label(), fontWeight = FontWeight.Bold)
            if (isCurrentMonth) {
                Text(
                    "Mês atual",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
        TextButton(onClick = onNext, modifier = Modifier.height(TouchTarget)) {
            Text("Próximo")
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null)
        }
    }
}

@Composable
internal fun IncomeSummaryCard(
    dashboard: FinancialDashboard,
    onConfigureIncome: (() -> Unit)?,
    onExtraIncome: (() -> Unit)? = null,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            Text(
                "Renda do mês",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelLarge,
            )
            Text(
                dashboard.income?.amount?.toBrl() ?: "Renda não configurada",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                SummaryValue("Reservado", dashboard.allocated.toBrl())
                SummaryValue("Não alocado", dashboard.unallocated.toBrl())
            }
            Spacer(Modifier.height(12.dp))
            val usage = (dashboard.usagePct / 100.0).coerceIn(0.0, 1.0).toFloat()
            LinearProgressIndicator(
                progress = { usage },
                modifier = Modifier.fillMaxWidth().height(6.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
            )
            Text(
                "${dashboard.usagePct.toInt()}% da renda já está reservada",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 6.dp),
            )
            onConfigureIncome?.let {
                OutlinedButton(
                    onClick = it,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp).height(TouchTarget),
                ) { Text(if (dashboard.income == null) "Configurar renda" else "Alterar renda") }
            }
            onExtraIncome?.let {
                OutlinedButton(
                    onClick = it,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(TouchTarget),
                ) { Text("Rendas extras do mês") }
            }
        }
    }
}

/** Seção compacta da Visão geral: poucos lançamentos recentes + atalho ao Histórico. */
@Composable
internal fun RecentEntriesSection(
    items: List<HistoryItemView>?,
    onOpenHistory: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Últimos lançamentos", fontWeight = FontWeight.Bold)
            TextButton(onClick = onOpenHistory, modifier = Modifier.height(TouchTarget)) {
                Text("Ver histórico")
            }
        }
        when {
            items == null -> Text(
                "Carregando lançamentos…",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
            items.isEmpty() -> Text(
                "Nenhum gasto registrado neste mês ainda.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
            else -> items.forEach { CompactHistoryRow(it) }
        }
    }
}

/** Linha compacta reaproveitando o padrão visual do histórico, sem ações. */
@Composable
internal fun CompactHistoryRow(item: HistoryItemView) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(item.envelopeName, fontWeight = FontWeight.Bold)
                Text(
                    "${item.entry.kind.label} · ${formatIsoDateBr(item.entry.occurredAt)}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Text(item.entry.amount.format(item.entry.currency), fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun SummaryValue(label: String, value: String) = Column {
    Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
    Text(value, fontWeight = FontWeight.Bold)
}

/** Aviso agregado de verbas negativas, exibido antes da lista. */
@Composable
internal fun NegativeBalanceAlert(envelopes: List<EnvelopeView>) {
    // Viagem acima do planejado não é saldo negativo do mês: o card e o alerta próprio já avisam.
    val negative = envelopes.filter { it.overspent && !it.isTravel }
    if (negative.isEmpty()) return
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(
                if (negative.size == 1) "1 verba está negativa" else "${negative.size} verbas estão negativas",
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            Text(
                negative.joinToString(", ") { it.name },
                color = MaterialTheme.colorScheme.onErrorContainer,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

/** Alertas persistentes (issue #35) — sobrevivem à sessão até dispensa ou recuperação do saldo. */
@Composable
internal fun PersistentNegativeAlerts(
    alerts: List<InAppAlertView>,
    onDismiss: (String) -> Unit,
) {
    if (alerts.isEmpty()) return
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        alerts.forEach { alert ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val (title, detail) = alertText(alert)
                    Text(title, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onErrorContainer)
                    Text(
                        detail,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedButton(
                        onClick = { onDismiss(alert.id) },
                        modifier = Modifier.fillMaxWidth().height(TouchTarget),
                    ) { Text("Dispensar") }
                }
            }
        }
    }
}

private fun alertText(alert: InAppAlertView): Pair<String, String> {
    val name = alert.envelopeName
    val month = alert.referenceMonth
    return when (alert.type) {
        "SHARED_EXPENSE" ->
            "Novo gasto em verba compartilhada: $name ($month)" to "Confira no histórico e dispense quando quiser."
        "NEGATIVE_BALANCE" ->
            if (alert.envelopePurpose == "TRAVEL") {
                "A viagem $name passou do planejado" to "O registro do gasto não foi bloqueado."
            } else {
                "$name ficou negativa em $month" to "O gasto não foi bloqueado. Dispense quando já tiver tratado o estouro."
            }
        "PRICE_INCREASE" -> "Reajuste em uma assinatura de $name ($month)" to "Confira em Mais, Assinaturas."
        "BILL_DUE" -> "Conta a vencer em $name ($month)" to "Confira em Mais, Assinaturas."
        "MEI_LIMIT" -> "Faturamento perto ou acima do limite do MEI" to "Confira em Mais, Negócio."
        "DAS_DUE" -> "DAS de $month em aberto" to "Confira em Mais, Negócio."
        else -> "Aviso na verba $name ($month)" to "Dispense quando quiser."
    }
}

internal fun LazyListScope.envelopeSection(
    title: String,
    envelopes: List<EnvelopeView>,
    emptyMessage: String,
    onRegister: (EnvelopeView) -> Unit,
    onEdit: (EnvelopeView) -> Unit,
    onArchive: (EnvelopeView) -> Unit,
    onOpenEntries: (EnvelopeView) -> Unit,
    onResetGoal: (EnvelopeView) -> Unit = {},
    onParticipants: (EnvelopeView) -> Unit = {},
    onShared: (EnvelopeView) -> Unit = {},
    onRecurring: (EnvelopeView) -> Unit = {},
    spendingPaceById: Map<String, LimitSpendingPaceRow> = emptyMap(),
) {
    item { Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
    if (envelopes.isEmpty()) {
        item { EmptyCard(emptyMessage) }
        return
    }
    items(envelopes, key = EnvelopeView::id) { envelope ->
        EnvelopeCard(
            envelope = envelope,
            pace = spendingPaceById[envelope.id],
            onRegister = { onRegister(envelope) },
            onOpenEntries = { onOpenEntries(envelope) },
            onParticipants = if (envelope.isOwner) ({ onParticipants(envelope) }) else null,
            onShared = if (!envelope.isOwner) ({ onShared(envelope) }) else null,
            onApprovals = if (envelope.isOwner) ({ onShared(envelope) }) else null,
            onRecurring = if (envelope.isOwner) ({ onRecurring(envelope) }) else null,
            onEdit = if (envelope.isOwner) ({ onEdit(envelope) }) else null,
            onArchive = if (envelope.isOwner) ({ onArchive(envelope) }) else null,
            onResetGoal = if (canResetGoal(envelope)) ({ onResetGoal(envelope) }) else null,
        )
    }
}
