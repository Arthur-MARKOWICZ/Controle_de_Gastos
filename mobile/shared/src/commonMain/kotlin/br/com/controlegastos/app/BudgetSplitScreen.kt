package br.com.controlegastos.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private val SPLIT_PURPOSES = listOf(EnvelopePurpose.FIXED, EnvelopePurpose.LIMIT, EnvelopePurpose.GOAL)

private enum class SplitStep { MODEL, PARTS, REVIEW }

private data class PartDraft(
    val key: Int,
    val name: String,
    val purpose: EnvelopePurpose,
    val wealthAllocation: Boolean,
    val percentage: String,
) {
    val percent: Int get() = percentage.toIntOrNull() ?: 0
    fun toPart() = SplitPart(name.trim(), purpose, wealthAllocation, percent)
}

private data class RowDraft(
    val key: Int,
    val part: Int,
    val name: String,
    val purpose: EnvelopePurpose,
    val digits: String,
) {
    val amount: Money get() = AmountInput.toMoney(digits)
}

private fun List<Money>.total() = Money(sumOf { it.cents })

/** Fluxo "Dividir minha renda": modelo, percentuais e revisão. Nada é criado antes da confirmação. */
@Composable
internal fun BudgetSplitScreen(
    gateway: BudgetSplitGateway,
    onClose: () -> Unit,
    onConfirmed: () -> Unit,
    income: IncomeGateway = UnavailableGateway,
    onSessionExpired: () -> Unit = {},
    /** Verdadeiro enquanto a confirmação está em andamento. */
    onConfirmingChange: (Boolean) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    var view by remember { mutableStateOf<BudgetSplitView?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var step by remember { mutableStateOf(SplitStep.MODEL) }
    var template by remember { mutableStateOf(BudgetSplitTemplate.CUSTOM) }
    var parts by remember { mutableStateOf<List<PartDraft>>(emptyList()) }
    var rows by remember { mutableStateOf<List<RowDraft>>(emptyList()) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var editingIncome by remember { mutableStateOf(false) }
    var nextKey by remember { mutableStateOf(0) }

    fun newKey() = ++nextKey

    fun draft(part: SplitPart) = PartDraft(
        newKey(), part.name, part.purpose, part.wealthAllocation,
        if (part.percentage == 0) "" else part.percentage.toString(),
    )

    fun start(chosen: BudgetSplitTemplate, chosenParts: List<SplitPart>) {
        template = chosen
        parts = chosenParts.map(::draft)
        step = SplitStep.PARTS
    }

    /** A divisão salva abre direto nos percentuais; numa recarga, o que a pessoa editou é mantido. */
    suspend fun load() {
        runCatching { gateway.loadBudgetSplit() }
            .onSuccess { loaded ->
                loadError = null
                view = loaded
                if (parts.isEmpty()) loaded.split?.let { start(it.template, it.parts) }
            }
            .onFailure {
                if (it.isSessionExpired()) onSessionExpired()
                loadError = describeFailure(it, "Não foi possível carregar a divisão de renda.")
            }
    }

    LaunchedEffect(gateway) { load() }
    DisposableEffect(busy) {
        onConfirmingChange(busy)
        onDispose { onConfirmingChange(false) }
    }

    val available = view?.available ?: Money(0)

    fun review() {
        message = null
        rows = parts.map { part ->
            RowDraft(newKey(), part.key, part.name, part.purpose, splitShare(available, part.percent).cents.toString())
        }
        step = SplitStep.REVIEW
    }

    fun confirm() {
        busy = true
        message = null
        // Na ordem das partes, mesmo com verbas acrescentadas depois.
        val envelopes = parts.flatMap { part ->
            rows.filter { it.part == part.key }
                .map { SplitEnvelope(it.name.trim(), it.purpose, part.wealthAllocation, it.amount) }
        }
        val confirmation = BudgetSplitConfirmation(template, parts.map { it.toPart() }, envelopes, available)
        scope.launch {
            runCatching { gateway.confirmBudgetSplit(confirmation) }
                .onSuccess { onConfirmed() }
                .onFailure {
                    busy = false
                    if (it.isSessionExpired()) onSessionExpired()
                    if (it is ApiException && it.code == "BUDGET_SPLIT_STALE") {
                        step = SplitStep.PARTS
                        message = "O disponível mudou. Os percentuais foram mantidos; revise as verbas antes de criar."
                        load()
                    } else {
                        message = describeFailure(it, "Não foi possível criar as verbas.")
                    }
                }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            "Os modelos são pontos de partida educativos, não recomendação financeira. Ajuste à sua realidade.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
        message?.let {
            Text(
                it,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
            )
        }
        val loaded = view
        val failure = loadError
        when {
            failure != null -> {
                ErrorCard(failure) { scope.launch { load() } }
                CancelButton(onClose)
            }
            loaded == null -> LoadingBox("Carregando divisão de renda", Modifier.fillMaxWidth())
            loaded.income == null -> {
                Text("Cadastre sua renda para dividi-la.")
                PrimaryButton("Configurar renda") { editingIncome = true }
                CancelButton(onClose)
            }
            available.cents == 0L -> {
                Text("Não há renda livre para dividir: sua renda já está comprometida com as verbas atuais.")
                CancelButton(onClose)
            }
            else -> {
                Text("Disponível para dividir: ${available.toBrl()}", fontWeight = FontWeight.Bold)
                when (step) {
                    SplitStep.MODEL -> {
                        Heading("Escolha um ponto de partida")
                        BudgetSplitTemplate.entries.forEach { option ->
                            SecondaryButton(option.label) { start(option, option.parts) }
                        }
                        CancelButton(onClose)
                    }

                    SplitStep.PARTS -> {
                        Heading("Ajuste os percentuais")
                        parts.forEachIndexed { index, part ->
                            key(part.key) {
                                PartCard(
                                    number = index + 1,
                                    part = part,
                                    share = splitShare(available, part.percent),
                                    onChange = { changed -> parts = parts.map { if (it.key == changed.key) changed else it } },
                                    onRemove = { parts = parts.filterNot { it.key == part.key } },
                                )
                            }
                        }
                        SecondaryButton("Incluir parte") {
                            parts = parts + draft(BudgetSplitTemplate.CUSTOM.parts.single())
                        }
                        val total = parts.sumOf { it.percent }
                        val allocated = parts.map { splitShare(available, it.percent) }.total()
                        Text("Total alocado: ${allocated.toBrl()} ($total%)", fontWeight = FontWeight.Bold)
                        if (total > 100) {
                            Text(
                                "${total - 100}% a mais: reduza os percentuais para continuar.",
                                color = MaterialTheme.colorScheme.error,
                            )
                        } else {
                            if (total < 100) Text("${100 - total}% não alocados")
                            Text("Não alocado: ${(available - allocated).toBrl()}")
                        }
                        PrimaryButton(
                            "Revisar verbas",
                            enabled = parts.isNotEmpty() && total <= 100 &&
                                parts.all { it.name.isNotBlank() && it.percent >= 1 },
                            onClick = ::review,
                        )
                        SecondaryButton("Voltar") { message = null; step = SplitStep.MODEL }
                        CancelButton(onClose)
                    }

                    SplitStep.REVIEW -> {
                        Heading("Revise as verbas")
                        Text("Nada é criado antes de você confirmar.")
                        parts.forEach { part ->
                            val own = rows.filter { it.part == part.key }
                            Text("Verbas de ${part.name}", fontWeight = FontWeight.Bold)
                            own.forEachIndexed { position, row ->
                                key(row.key) {
                                    RowCard(
                                        row = row,
                                        removeLabel = "Remover verba ${position + 1} de ${part.name}",
                                        onChange = { changed -> rows = rows.map { if (it.key == changed.key) changed else it } },
                                        onRemove = if (own.size > 1) {
                                            { rows = rows.filterNot { it.key == row.key } }
                                        } else {
                                            null
                                        },
                                    )
                                }
                            }
                            val free = splitShare(available, part.percent) - own.map { it.amount }.total()
                            Text(
                                if (free.isNegative) "${Money(-free.cents).toBrl()} acima do valor desta parte"
                                else "${free.toBrl()} livres nesta parte",
                            )
                            SecondaryButton("Adicionar verba em ${part.name}") {
                                rows = rows + RowDraft(newKey(), part.key, "", part.purpose, "")
                            }
                        }
                        val total = rows.map { it.amount }.total()
                        val ready = rows.all { it.name.isNotBlank() && it.amount.cents > 0 }
                        Text("Total das verbas: ${total.toBrl()}", fontWeight = FontWeight.Bold)
                        if (total.cents > available.cents) {
                            Text("${(total - available).toBrl()} acima do disponível", color = MaterialTheme.colorScheme.error)
                        }
                        if (!ready) Text("Dê um nome e um valor maior que zero a cada verba.")
                        PrimaryButton(
                            if (busy) "Aguarde…" else "Criar verbas",
                            enabled = !busy && ready && total.cents <= available.cents,
                            onClick = ::confirm,
                        )
                        SecondaryButton("Voltar", enabled = !busy) { message = null; step = SplitStep.PARTS }
                        CancelButton(onClose, enabled = !busy)
                    }
                }
            }
        }
    }

    if (editingIncome) {
        IncomeFormDialog(
            current = null,
            onSubmit = { amount, result ->
                scope.launch {
                    runCatching { income.saveIncome(amount) }
                        .onSuccess {
                            result(null)
                            load()
                        }
                        .onFailure {
                            if (it.isSessionExpired()) onSessionExpired()
                            result(describeFailure(it, "Não foi possível salvar a renda."))
                        }
                }
            },
            onDismiss = { editingIncome = false },
        )
    }
}

@Composable
private fun PartCard(
    number: Int,
    part: PartDraft,
    share: Money,
    onChange: (PartDraft) -> Unit,
    onRemove: () -> Unit,
) {
    SplitCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Parte $number · ${share.toBrl()}", Modifier.weight(1f), fontWeight = FontWeight.Bold)
            RemoveButton("Remover parte $number", onRemove)
        }
        NameField(part.name, "Nome da parte $number") { onChange(part.copy(name = it)) }
        OutlinedTextField(
            value = part.percentage,
            onValueChange = { onChange(part.copy(percentage = it.filter(Char::isDigit).take(3))) },
            label = { Text("Percentual da parte $number") },
            suffix = { Text("%") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        PurposeChips(part.purpose) { onChange(part.copy(purpose = it)) }
        Row(
            Modifier.fillMaxWidth().heightIn(min = TouchTarget).toggleable(
                value = part.wealthAllocation,
                role = Role.Checkbox,
                onValueChange = { onChange(part.copy(wealthAllocation = it)) },
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Checkbox(checked = part.wealthAllocation, onCheckedChange = null)
            Text("Alocação de patrimônio")
        }
    }
}

@Composable
private fun RowCard(row: RowDraft, removeLabel: String, onChange: (RowDraft) -> Unit, onRemove: (() -> Unit)?) {
    SplitCard {
        NameField(row.name, "Nome da verba") { onChange(row.copy(name = it)) }
        PurposeChips(row.purpose) { onChange(row.copy(purpose = it)) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            AmountField(
                row.digits,
                { onChange(row.copy(digits = it)) },
                "Valor da verba",
                modifier = Modifier.weight(1f),
                hint = null,
            )
            onRemove?.let { RemoveButton(removeLabel, it) }
        }
    }
}

@Composable
private fun SplitCard(content: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            content()
        }
    }
}

@Composable
private fun NameField(value: String, label: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.take(MAX_NAME)) },
        label = { Text(label) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PurposeChips(selected: EnvelopePurpose, onSelect: (EnvelopePurpose) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SPLIT_PURPOSES.forEach { purpose ->
            FilterChip(
                selected = purpose == selected,
                onClick = { onSelect(purpose) },
                label = { Text(purpose.label) },
                modifier = Modifier.heightIn(min = TouchTarget),
            )
        }
    }
}

@Composable
private fun RemoveButton(description: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(TouchTarget)) {
        Icon(Icons.Outlined.Close, contentDescription = description)
    }
}

@Composable
private fun Heading(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
}

@Composable
private fun PrimaryButton(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick, Modifier.fillMaxWidth().heightIn(min = TouchTarget), enabled = enabled) { Text(label) }
}

@Composable
private fun SecondaryButton(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    OutlinedButton(onClick, Modifier.fillMaxWidth().heightIn(min = TouchTarget), enabled = enabled) { Text(label) }
}

@Composable
private fun CancelButton(onClick: () -> Unit, enabled: Boolean = true) {
    TextButton(onClick, Modifier.fillMaxWidth().heightIn(min = TouchTarget), enabled = enabled) { Text("Cancelar") }
}
