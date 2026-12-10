package br.com.controlegastos.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

internal enum class HistoryView(val label: String) { LIST("Lista"), TIMELINE("Linha do tempo") }

/** Alternador Lista · Linha do tempo; a opção ativa é identificada por estado de seleção e por texto. */
@Composable
internal fun HistoryViewToggle(selected: HistoryView, onSelect: (HistoryView) -> Unit) {
    val options = HistoryView.entries
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, option ->
            SegmentedButton(
                selected = selected == option,
                onClick = { onSelect(option) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
            ) { Text(option.label) }
        }
    }
}

/** Itens da linha do tempo dentro da `LazyColumn` do histórico. */
internal fun LazyListScope.timelineSection(
    state: TimelineState,
    today: String,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
) {
    when (state) {
        TimelineState.Loading -> item { LoadingBox("Carregando linha do tempo", Modifier.fillMaxWidth()) }
        TimelineState.Empty -> item { EmptyCard("Nenhum evento neste período.") }
        is TimelineState.Error -> item { RetryCard(state.message, onRetry) }
        is TimelineState.Content -> {
            groupTimelineByDay(state.items, today).forEach { day ->
                item(key = "tl-day-${day.date}") { TimelineDayHeader(day) }
                items(day.items, key = { "tl-${it.id}" }) { TimelineRow(it) }
            }
            if (state.loadMoreError != null) {
                item(key = "tl-more-error") {
                    RetryCard(state.loadMoreError, onLoadMore)
                }
            } else if (state.nextCursor != null) {
                item(key = "tl-more") {
                    if (state.loadingMore) {
                        LoadingBox("Carregando mais eventos", Modifier.fillMaxWidth())
                    } else {
                        Button(onClick = onLoadMore, modifier = Modifier.fillMaxWidth().height(TouchTarget)) {
                            Text("Carregar mais")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TimelineDayHeader(day: TimelineDay) {
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp).semantics(mergeDescendants = true) { heading() },
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(day.heading, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(timelineDayTotal(day.items), fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun TimelineRow(item: TimelineItemView) {
    val meta = timelineTypeMeta(item.type)
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Ícone decorativo: o tipo é sempre dito pelo rótulo.
        Text(meta.icon, modifier = Modifier.clearAndSetSemantics {}, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f)) {
            Text(meta.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            item.description?.let { Text(it) }
            item.summary?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        timelineItemAmountText(item)?.let { Text(it, fontWeight = FontWeight.SemiBold) }
    }
}

/** Como `ErrorCard`, mas com o rótulo "Tentar de novo" pedido pela spec da linha do tempo. */
@Composable
private fun RetryCard(message: String, onRetry: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(message, color = MaterialTheme.colorScheme.onErrorContainer)
            Button(onClick = onRetry, modifier = Modifier.height(TouchTarget)) { Text("Tentar de novo") }
        }
    }
}
