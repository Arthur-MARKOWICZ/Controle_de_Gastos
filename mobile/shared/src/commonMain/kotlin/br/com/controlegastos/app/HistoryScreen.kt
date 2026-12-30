package br.com.controlegastos.app

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Pausa de digitação antes de aplicar a busca, para não consultar a cada tecla. */
private const val SEARCH_DEBOUNCE_MS = 400L

private sealed interface HistoryDialog {
    data class Edit(val item: HistoryItemView) : HistoryDialog
    data class Delete(val item: HistoryItemView) : HistoryDialog
    data class Revisions(val item: HistoryItemView) : HistoryDialog
}

/**
 * Histórico do período, com o lançamento rápido do mês que está na lista.
 *
 * A aba pode estar num mês diferente do painel, então a folha aberta daqui
 * usa [HistoryController.month] e avisa o mês escolhido em [onMonthChanged]
 * para a casca decidir se ainda oferece o atalho de novo gasto.
 */
@Composable
internal fun HistoryScreen(
    controller: HistoryController,
    envelopeGateway: EnvelopeGateway,
    today: String,
    timeline: TimelineController? = null,
    onSessionExpired: () -> Unit = {},
    onMonthChanged: (YearMonth) -> Unit = {},
    onNotify: (String) -> Unit = {},
    onEntryRegistered: (RegisterEntryResult) -> Unit = { onNotify(it.message) },
    quickExpenseRequested: Boolean = false,
    onQuickExpenseHandled: () -> Unit = {},
    onRegisterEntry: suspend (envelopeId: String, name: String, entry: NewLedgerEntry) -> RegisterEntryResult =
        { _, _, _ -> RegisterEntryResult("", "") },
) {
    // A tela carrega as próprias verbas em vez de receber as do painel: o
    // histórico pode ser a primeira aba aberta, e aí o painel nunca carregou.
    var envelopes by remember(envelopeGateway) { mutableStateOf<List<EnvelopeView>>(emptyList()) }
    var state by remember(controller) { mutableStateOf(controller.state) }
    var dialog by remember { mutableStateOf<HistoryDialog?>(null) }
    var entrySheetOpen by remember { mutableStateOf(false) }
    var searchText by remember(controller) { mutableStateOf(controller.query) }
    var showAdvancedFilters by remember { mutableStateOf(controller.filtersActive || controller.includeDeleted) }
    var view by remember(controller) { mutableStateOf(HistoryView.LIST) }
    var timelineState by remember(timeline) { mutableStateOf(timeline?.state ?: TimelineState.Loading) }
    val scope = rememberCoroutineScope()
    val periodPreset = controller.periodPreset(today)

    fun timelineAction(showLoading: Boolean = false, action: suspend (TimelineController) -> Unit) {
        val feed = timeline ?: return
        val current = timelineState
        timelineState = if (showLoading || current !is TimelineState.Content) {
            TimelineState.Loading
        } else {
            current.copy(loadingMore = true, loadMoreError = null)
        }
        scope.launch {
            action(feed)
            timelineState = feed.state
            if (feed.lastFailure?.isSessionExpired() == true) onSessionExpired()
        }
    }

    fun reloading(action: suspend () -> Unit) = scope.launch {
        action()
        state = controller.state
        onMonthChanged(controller.month)
        if (controller.lastFailure?.isSessionExpired() == true) onSessionExpired()
        // O feed segue o período da lista: mudou o período, recomeça da primeira página.
        if (view == HistoryView.TIMELINE) timelineAction(showLoading = true) { it.load(controller.from, controller.to) }
    }

    LaunchedEffect(controller) { reloading { controller.refresh() } }
    LaunchedEffect(quickExpenseRequested) {
        if (quickExpenseRequested) {
            entrySheetOpen = true
            onQuickExpenseHandled()
        }
    }
    LaunchedEffect(searchText) {
        delay(SEARCH_DEBOUNCE_MS)
        if (searchText.trim() != controller.query) reloading { controller.search(searchText) }
    }
    LaunchedEffect(envelopeGateway, controller.month) {
        envelopes = runCatching { envelopeGateway.listEnvelopes(controller.month) }.getOrDefault(envelopes)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item { SectionHeader("REGISTRO", "Gastos", "Tudo o que foi lançado no período.") }
        if (timeline != null) {
            item {
                HistoryViewToggle(view) { chosen ->
                    view = chosen
                    if (chosen == HistoryView.TIMELINE) {
                        timelineAction(showLoading = true) { it.load(controller.from, controller.to) }
                    }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = { reloading { controller.showPreviousMonth() } },
                    modifier = Modifier.height(TouchTarget),
                ) {
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = null)
                    Text("Anterior")
                }
                Text(controller.month.label(), fontWeight = FontWeight.Bold)
                TextButton(
                    onClick = { reloading { controller.showNextMonth() } },
                    modifier = Modifier.height(TouchTarget),
                ) {
                    Text("Próximo")
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null)
                }
            }
        }
        item {
            HistoryPeriodChips(
                selected = periodPreset,
                onSelect = { preset ->
                    when (preset) {
                        HistoryPeriodPreset.THIS_MONTH -> reloading { controller.showThisMonth(today) }
                        HistoryPeriodPreset.PREV_MONTH -> reloading { controller.showPreviousCalendarMonth() }
                        HistoryPeriodPreset.LAST_7 -> reloading { controller.showLast7Days(today) }
                        HistoryPeriodPreset.CUSTOM -> showAdvancedFilters = true
                    }
                },
            )
        }
        if (view == HistoryView.TIMELINE) {
            timelineSection(
                state = timelineState,
                today = today,
                onRetry = { timelineAction(showLoading = true) { it.retry() } },
                onLoadMore = { timelineAction { it.loadMore() } },
            )
            return@LazyColumn
        }
        item {
            HistoryFilters(
                searchText = searchText,
                onSearchTextChange = { searchText = it },
                onSearch = { reloading { controller.search(searchText) } },
                showAdvanced = showAdvancedFilters,
                onToggleAdvanced = { showAdvancedFilters = !showAdvancedFilters },
                includeDeleted = controller.includeDeleted,
                onIncludeDeletedChange = { include -> reloading { controller.showDeleted(include) } },
                envelopes = envelopes,
                envelopeId = controller.envelopeId,
                onEnvelopeSelected = { id -> reloading { controller.filterEnvelope(id) } },
                filtersActive = controller.filtersActive,
                onClear = {
                    searchText = ""
                    reloading { controller.clearFilters() }
                },
            )
        }
        when (val current = state) {
            HistoryState.Loading -> item { LoadingBox("Carregando histórico", Modifier.fillMaxWidth()) }
            is HistoryState.Error -> item { ErrorCard(current.message) { reloading { controller.refresh() } } }
            is HistoryState.Content -> {
                item { PeriodSummaryCard(current.summary) }
                if (current.summary.purposeTotals.isNotEmpty()) {
                    item { PurposeTotals(current.summary.purposeTotals) }
                }
                item {
                    Text("Lançamentos", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
                val listContent = historyListContent(current.page, controller.filtersActive)
                listContent.resultsTotal?.let { total ->
                    item { Text(total, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                val emptyState = listContent.emptyState
                if (emptyState != null) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            EmptyCard(emptyState.message)
                            if (emptyState.offerClearFilters) {
                                TextButton(
                                    onClick = {
                                        searchText = ""
                                        reloading { controller.clearFilters() }
                                    },
                                    modifier = Modifier.height(TouchTarget),
                                ) { Text("Limpar filtros") }
                            }
                        }
                    }
                } else {
                    groupHistoryByDay(current.page.items).forEach { (day, dayItems) ->
                        item(key = "day-$day") {
                            Text(
                                formatHistoryDayHeading(day, today),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        items(dayItems, key = { it.entry.id }) { item ->
                            HistoryRow(
                                item = item,
                                onRevisions = if (item.isOwner) {
                                    { dialog = HistoryDialog.Revisions(item) }
                                } else {
                                    null
                                },
                                onEdit = if (item.isOwner && item.entry.deletedAt == null) {
                                    { dialog = HistoryDialog.Edit(item) }
                                } else {
                                    null
                                },
                                onDelete = if (item.isOwner && item.entry.deletedAt == null) {
                                    { dialog = HistoryDialog.Delete(item) }
                                } else {
                                    null
                                },
                            )
                        }
                    }
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(
                                onClick = { reloading { controller.previousPage() } },
                                enabled = controller.page > 0,
                                modifier = Modifier.height(TouchTarget),
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = null)
                                Text("Anteriores")
                            }
                            TextButton(
                                onClick = { reloading { controller.nextPage() } },
                                enabled = current.page.hasNext,
                                modifier = Modifier.height(TouchTarget),
                            ) {
                                Text("Próximos")
                                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null)
                            }
                        }
                    }
                }
            }
        }
    }

    if (entrySheetOpen) {
        val target = envelopes.expenseEnvelopes()
        VoiceEntrySheet(
            envelopes = target,
            initialEnvelopeId = null,
            kind = LedgerKind.EXPENSE,
            month = controller.month,
            today = today,
            onSubmit = { envelopeId, entry, result ->
                val name = target.firstOrNull { it.id == envelopeId }?.name ?: "verba"
                scope.launch {
                    runCatching { onRegisterEntry(envelopeId, name, entry) }
                        .onSuccess { registered ->
                            result(null)
                            if (registered.message.isNotBlank()) onEntryRegistered(registered)
                            reloading { controller.refresh() }
                        }
                        .onFailure { result(describeFailure(it, "Não foi possível registrar o gasto.")) }
                }
            },
            onDismiss = { entrySheetOpen = false },
        )
    }

    when (val open = dialog) {
        null -> Unit
        is HistoryDialog.Edit -> EntryEditDialog(
            item = open.item,
            envelopes = envelopes,
            onSubmit = { edit, result ->
                scope.launch {
                    runCatching { controller.editEntry(open.item.entry.id, edit) }
                        .onSuccess { result(null); dialog = null }
                        .onFailure { result(describeFailure(it, "Não foi possível salvar o lançamento.")) }
                    state = controller.state
                }
            },
            onDismiss = { dialog = null },
        )
        is HistoryDialog.Delete -> ConfirmDialog(
            title = "Excluir lançamento?",
            message = "O valor volta para o saldo de ${open.item.envelopeName}. O registro continua visível ao " +
                "marcar \"mostrar lançamentos excluídos\".",
            confirmLabel = "Excluir",
            destructive = true,
            onConfirm = {
                dialog = null
                reloading { controller.deleteEntry(open.item.entry.id) }
            },
            onDismiss = { dialog = null },
        )
        is HistoryDialog.Revisions -> EntryRevisionsDialog(
            item = open.item,
            load = { controller.listRevisions(open.item.entry.id) },
            onDismiss = { dialog = null },
        )
    }
}

@Composable
private fun HistoryPeriodChips(
    selected: HistoryPeriodPreset,
    onSelect: (HistoryPeriodPreset) -> Unit,
) {
    val options = listOf(
        HistoryPeriodPreset.THIS_MONTH to "Este mês",
        HistoryPeriodPreset.PREV_MONTH to "Mês passado",
        HistoryPeriodPreset.LAST_7 to "Últimos 7 dias",
        HistoryPeriodPreset.CUSTOM to "Personalizado",
    )
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { (preset, label) ->
            FilterChip(
                selected = selected == preset,
                onClick = { onSelect(preset) },
                label = { Text(label) },
            )
        }
    }
}

@Composable
private fun HistoryFilters(
    searchText: String,
    onSearchTextChange: (String) -> Unit,
    onSearch: () -> Unit,
    showAdvanced: Boolean,
    onToggleAdvanced: () -> Unit,
    includeDeleted: Boolean,
    onIncludeDeletedChange: (Boolean) -> Unit,
    envelopes: List<EnvelopeView>,
    envelopeId: String?,
    onEnvelopeSelected: (String?) -> Unit,
    filtersActive: Boolean,
    onClear: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val selectedName = envelopes.firstOrNull { it.id == envelopeId }?.name ?: "Todas"
    val advancedCount = (if (envelopeId != null) 1 else 0) + (if (includeDeleted) 1 else 0)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = searchText,
            onValueChange = { onSearchTextChange(it.take(140)) },
            label = { Text("Buscar na descrição") },
            placeholder = { Text("Ex.: farmácia") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onToggleAdvanced, modifier = Modifier.height(TouchTarget)) {
                Text(if (advancedCount > 0) "Filtros ($advancedCount)" else "Filtros")
            }
            if (filtersActive) {
                TextButton(onClick = onClear, modifier = Modifier.height(TouchTarget)) { Text("Limpar filtros") }
            }
        }
        if (showAdvanced) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = includeDeleted, onCheckedChange = onIncludeDeletedChange)
                Text("Mostrar lançamentos excluídos")
            }
            Column {
                TextButton(onClick = { menuOpen = true }, modifier = Modifier.height(TouchTarget)) {
                    Text("Verba: $selectedName")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Todas") },
                        onClick = { menuOpen = false; onEnvelopeSelected(null) },
                        modifier = Modifier.semantics { selected = envelopeId == null },
                    )
                    envelopes.forEach { envelope ->
                        DropdownMenuItem(
                            text = { Text(envelope.name) },
                            onClick = { menuOpen = false; onEnvelopeSelected(envelope.id) },
                            modifier = Modifier.semantics { selected = envelope.id == envelopeId },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PeriodSummaryCard(summary: HistorySummaryView) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Metric("Renda", summary.income.toBrl())
                Metric("Consumo", summary.expenses.toBrl())
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Metric("Aplicado", summary.applied.toBrl())
                Metric("Saldo do período", summary.netBalance.toBrl(), summary.netBalance.isNegative)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Metric("Saldo acumulado", summary.accumulatedBalance.toBrl(), summary.accumulatedBalance.isNegative)
            }
            // Um subtotal por moeda, sem somar aos valores em reais.
            summary.foreignTotals.forEach { Metric("Consumo em ${it.currency.name}", it.format()) }
        }
    }
}

@Composable
private fun Metric(label: String, value: String, negative: Boolean = false) = Column {
    Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
    Text(
        value,
        fontWeight = FontWeight.Bold,
        color = if (negative) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
private fun PurposeTotals(totals: List<PurposeTotalView>) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Gastos por natureza", fontWeight = FontWeight.Bold)
            totals.forEach { total ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(EnvelopePurpose.labelOf(total.purpose), style = MaterialTheme.typography.bodySmall)
                    Text(total.amount.toBrl(), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun HistoryRow(
    item: HistoryItemView,
    onRevisions: (() -> Unit)?,
    onEdit: (() -> Unit)?,
    onDelete: (() -> Unit)?,
) {
    val deleted = item.entry.deletedAt != null
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (deleted) MaterialTheme.colorScheme.surfaceVariant
            else MaterialTheme.colorScheme.surface,
        ),
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text(item.envelopeName, fontWeight = FontWeight.Bold)
                    Text(
                        "${item.entry.kind.label} · ${formatIsoDateBr(item.entry.occurredAt)}" +
                            if (item.isOwner) "" else " · Participante",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Text(item.entry.amount.format(item.entry.currency), fontWeight = FontWeight.Bold)
            }
            item.entry.description?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
            }
            if (deleted) {
                Text(
                    "Excluído",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            if (onRevisions != null || onEdit != null || onDelete != null) {
                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    onRevisions?.let {
                        TextButton(onClick = it, modifier = Modifier.height(TouchTarget)) { Text("Alterações") }
                    }
                    onEdit?.let {
                        TextButton(onClick = it, modifier = Modifier.height(TouchTarget)) { Text("Editar") }
                    }
                    onDelete?.let {
                        TextButton(onClick = it, modifier = Modifier.height(TouchTarget)) { Text("Excluir") }
                    }
                }
            }
        }
    }
}

@Composable
private fun EntryRevisionsDialog(
    item: HistoryItemView,
    load: suspend () -> List<LedgerEntryRevisionView>,
    onDismiss: () -> Unit,
) {
    var items by remember(item.entry.id) { mutableStateOf<List<LedgerEntryRevisionView>?>(null) }
    var error by remember(item.entry.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(item.entry.id) {
        runCatching { load() }
            .onSuccess { items = it; error = null }
            .onFailure { error = describeFailure(it, "Não foi possível carregar as alterações.") }
    }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Alterações · ${item.envelopeName}", fontWeight = FontWeight.Bold) },
        text = {
            when {
                error != null -> Text(error!!, color = MaterialTheme.colorScheme.error)
                items == null -> Text("Carregando…")
                items!!.isEmpty() -> Text("Nenhuma edição ou exclusão registrada ainda.")
                else -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items!!.forEach { revision ->
                        Column {
                            Text(
                                if (revision.action == "DELETE") "Exclusão" else "Edição",
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                revision.previousAmount.format(revision.currency) +
                                    (revision.previousDescription?.let { " · $it" } ?: ""),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.height(TouchTarget)) { Text("Fechar") }
        },
    )
}

/** Edição de lançamento. A data é imutável na API e por isso não é oferecida. */
@Composable
private fun EntryEditDialog(
    item: HistoryItemView,
    envelopes: List<EnvelopeView>,
    onSubmit: (LedgerEntryEdit, FormResult) -> Unit,
    onDismiss: () -> Unit,
) {
    var digits by remember { mutableStateOf(item.entry.amount.cents.toString()) }
    var description by remember { mutableStateOf(item.entry.description.orEmpty()) }
    var envelopeId by remember { mutableStateOf(item.entry.envelopeId) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    val currency = item.entry.currency
    // Mover entre moedas é recusado pela API (ADR-0056).
    val movable = envelopes.filter { it.isOwner && it.currency == currency }

    FormDialog(
        title = "Editar lançamento",
        confirmLabel = "Salvar",
        confirmEnabled = AmountInput.toMoney(digits).cents > 0,
        busy = busy,
        message = message,
        onConfirm = {
            busy = true
            message = null
            onSubmit(
                LedgerEntryEdit(
                    envelopeId = envelopeId,
                    amount = AmountInput.toMoney(digits),
                    description = description.trim().takeIf(String::isNotBlank),
                    currency = currency,
                ),
            ) { error ->
                busy = false
                message = error
            }
        },
        onDismiss = onDismiss,
    ) {
        AmountField(digits, { digits = it }, "Valor", currency = currency)
        OutlinedTextField(
            value = description,
            onValueChange = { description = it.take(140) },
            label = { Text("Descrição (opcional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        if (movable.size > 1) {
            Text("Verba", style = MaterialTheme.typography.labelLarge)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                movable.chunked(2).forEach { row ->
                    ChipRow(row, movable.firstOrNull { it.id == envelopeId }, { envelopeId = it.id }, EnvelopeView::name)
                }
            }
        }
        Text(
            "A data do lançamento não pode ser alterada. Exclua e registre de novo se ela estiver errada.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
