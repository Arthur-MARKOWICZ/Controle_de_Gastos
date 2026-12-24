package br.com.controlegastos.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Telas dos produtos, líquido, comparação e evolução da carteira (ADR-0047). */

internal enum class ProductDialog { TREASURY, SAVINGS, INCOME }

/** `AAAA-MM-DD` para `dd/MM/AAAA`. */
internal fun brDate(iso: String): String = iso.split("-").reversed().joinToString("/")

internal fun describePremium(cause: Throwable, feature: String, fallback: String): String =
    if (cause is ApiException && cause.code == "PREMIUM_REQUIRED") {
        "$feature é um recurso premium e não está disponível."
    } else {
        describeFailure(cause, fallback)
    }

/** "2", "2,5" ou "2.50" para "2.50"; nulo se não for positivo com até duas casas. */
internal fun parseQuantity(raw: String): String? {
    val match = Regex("^(\\d{1,9})(?:[.,](\\d{1,2}))?$").find(raw.trim()) ?: return null
    val quantity = "${match.groupValues[1]}.${match.groupValues[2].padEnd(2, '0')}"
    return quantity.takeIf { it.any { digit -> digit in '1'..'9' } }
}

@Composable
internal fun SectionTitle(title: String, note: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(note, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun PositionCard(
    title: String,
    subtitle: String? = null,
    deleteLabel: String? = null,
    onDelete: () -> Unit = {},
    content: @Composable () -> Unit,
) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, fontWeight = FontWeight.Bold)
            subtitle?.let {
                Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            content()
            deleteLabel?.let {
                TextButton(onClick = onDelete, modifier = Modifier.height(TouchTarget)) { Text(it) }
            }
        }
    }
}

@Composable
internal fun NetRows(net: NetEstimate?) {
    if (net == null) return
    TotalRow("IOF estimado", net.iof.toBrl())
    TotalRow("IR estimado", net.incomeTax.toBrl())
    TotalRow("Líquido estimado", net.netValue.toBrl())
}

@Composable
internal fun NetUnavailable() {
    Text(
        "O líquido estimado é um recurso premium e não está disponível.",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall,
    )
}

@Composable
internal fun ProductButtons(onOpen: (ProductDialog) -> Unit) {
    listOf(
        ProductDialog.TREASURY to "Cadastrar Tesouro",
        ProductDialog.SAVINGS to "Cadastrar poupança",
        ProductDialog.INCOME to "Cadastrar provento",
    ).forEach { (dialog, label) ->
        OutlinedButton(onClick = { onOpen(dialog) }, modifier = Modifier.height(TouchTarget)) { Text(label) }
    }
}

// ------------------------------------------------------------------ cadastros

@Composable
internal fun ProductFormDialog(
    dialog: ProductDialog,
    gateway: InvestmentsGateway,
    onDismiss: () -> Unit,
    onSaved: (String) -> Unit,
) {
    when (dialog) {
        ProductDialog.TREASURY -> TreasuryForm(gateway, onDismiss) { onSaved("Título do Tesouro cadastrado.") }
        ProductDialog.SAVINGS -> SavingsForm(gateway, onDismiss) { onSaved("Depósito cadastrado.") }
        ProductDialog.INCOME -> IncomeForm(gateway, onDismiss) { onSaved("Provento registrado.") }
    }
}

/** Erros de validação ou da API mantêm o diálogo aberto com o que foi digitado. */
@Composable
private fun SubmitDialog(
    title: String,
    confirmLabel: String,
    failure: String,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
    validate: () -> String?,
    save: suspend () -> Unit,
    content: @Composable (busy: Boolean) -> Unit,
) {
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    FormDialog(
        title = title,
        scrollable = true,
        confirmLabel = confirmLabel,
        busy = busy,
        message = message,
        onDismiss = onDismiss,
        onConfirm = {
            message = validate()
            if (message == null) {
                scope.launch {
                    busy = true
                    runCatching { save() }
                        .onSuccess { onSaved() }
                        .onFailure { message = describeFailure(it, failure) }
                    busy = false
                }
            }
        },
    ) { content(busy) }
}

@Composable
private fun TextInput(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    enabled: Boolean,
    hint: String? = null,
    keyboard: KeyboardType = KeyboardType.Text,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        supportingText = hint?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        singleLine = true,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun TreasuryForm(gateway: InvestmentsGateway, onDismiss: () -> Unit, onSaved: () -> Unit) {
    var bonds by remember { mutableStateOf<List<TreasuryBondView>?>(null) }
    var catalogError by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf<TreasuryBondView?>(null) }
    var quantity by remember { mutableStateOf("") }
    var unitPrice by remember { mutableStateOf("") }
    var purchaseDate by remember { mutableStateOf("") }
    LaunchedEffect(gateway) {
        runCatching { gateway.listTreasuryBonds() }
            .onSuccess { bonds = it }
            .onFailure { catalogError = describeFailure(it, "Não foi possível carregar o catálogo do Tesouro.") }
    }

    SubmitDialog(
        title = "Cadastrar Tesouro",
        confirmLabel = "Salvar título",
        failure = "Não foi possível cadastrar o título.",
        onDismiss = onDismiss,
        onSaved = onSaved,
        validate = {
            when {
                selected == null -> "Escolha um título do catálogo."
                parseQuantity(quantity) == null -> "Informe a quantidade com até duas casas (ex.: 0,50)."
                AmountInput.toMoney(unitPrice).cents <= 0 -> "Informe o preço unitário pago."
                purchaseDate.isBlank() -> "Informe a data de compra (AAAA-MM-DD)."
                else -> null
            }
        },
        save = {
            val bond = selected!!
            gateway.registerTreasuryPosition(
                NewTreasuryPosition(
                    bond.type, bond.maturityDate, parseQuantity(quantity)!!,
                    AmountInput.toMoney(unitPrice), purchaseDate.trim(),
                ),
            )
        },
    ) { busy ->
        (catalogError ?: when {
            bonds == null -> "Carregando catálogo…"
            bonds!!.isEmpty() -> "O catálogo do Tesouro ainda não está disponível."
            else -> null
        })?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        bonds?.forEach { bond ->
            TextButton(
                onClick = { selected = bond },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                RadioButton(selected = selected == bond, onClick = null)
                Text(
                    "${bond.type.label} ${bond.maturityDate.take(4)} · ${bond.unitPrice.toBrl()} " +
                        "em ${brDate(bond.priceDate)}",
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
        TextInput(quantity, { quantity = it }, "Quantidade", !busy, keyboard = KeyboardType.Decimal)
        AmountField(digits = unitPrice, onDigitsChange = { unitPrice = it }, label = "Preço unitário pago", enabled = !busy)
        TextInput(purchaseDate, { purchaseDate = it }, "Data de compra", !busy, "Formato AAAA-MM-DD")
    }
}

@Composable
private fun SavingsForm(gateway: InvestmentsGateway, onDismiss: () -> Unit, onSaved: () -> Unit) {
    var amount by remember { mutableStateOf("") }
    var date by remember { mutableStateOf("") }
    SubmitDialog(
        title = "Cadastrar poupança",
        confirmLabel = "Salvar depósito",
        failure = "Não foi possível cadastrar o depósito.",
        onDismiss = onDismiss,
        onSaved = onSaved,
        validate = {
            when {
                AmountInput.toMoney(amount).cents <= 0 -> "Informe um valor maior que zero."
                date.isBlank() -> "Informe a data do depósito (AAAA-MM-DD)."
                else -> null
            }
        },
        save = { gateway.registerSavingsDeposit(NewSavingsDeposit(AmountInput.toMoney(amount), date.trim())) },
    ) { busy ->
        AmountField(digits = amount, onDigitsChange = { amount = it }, label = "Valor do depósito", enabled = !busy)
        TextInput(date, { date = it }, "Data do depósito", !busy, "AAAA-MM-DD, a partir de 2012-05-04")
    }
}

@Composable
private fun IncomeForm(gateway: InvestmentsGateway, onDismiss: () -> Unit, onSaved: () -> Unit) {
    var ticker by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(IncomeType.DIVIDEND) }
    var date by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    SubmitDialog(
        title = "Cadastrar provento",
        confirmLabel = "Salvar provento",
        failure = "Não foi possível cadastrar o provento.",
        onDismiss = onDismiss,
        onSaved = onSaved,
        validate = {
            when {
                ticker.isBlank() -> "Informe o ticker B3."
                date.isBlank() -> "Informe a data de pagamento (AAAA-MM-DD)."
                AmountInput.toMoney(amount).cents <= 0 -> "Informe o valor bruto."
                else -> null
            }
        },
        save = {
            gateway.registerIncome(
                NewInvestmentIncome(ticker.trim().uppercase(), type, date.trim(), AmountInput.toMoney(amount)),
            )
        },
    ) { busy ->
        TextInput(ticker, { ticker = it }, "Ticker B3", !busy)
        IncomeType.entries.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { option ->
                    IndexerChoice(option.label, type == option, !busy) { type = option }
                }
            }
        }
        TextInput(date, { date = it }, "Data de pagamento", !busy, "Formato AAAA-MM-DD")
        AmountField(digits = amount, onDigitsChange = { amount = it }, label = "Valor bruto", enabled = !busy)
    }
}

// ------------------------------------------------------------------- evolução

internal fun LazyListScope.evolutionSection(months: List<EvolutionMonthView>?, error: String?) {
    item {
        SectionTitle(
            "Evolução patrimonial",
            "O histórico começa na implantação deste recurso; meses anteriores não são estimados.",
        )
    }
    if (error != null) item { Text(error, style = MaterialTheme.typography.bodySmall) }
    if (months == null) {
        if (error == null) item { LoadingBox("Carregando evolução", Modifier.fillMaxWidth()) }
        return
    }
    if (months.isEmpty()) item { PositionCard("Ainda não há meses gravados.") {} }
    val totals = months.associate { it.month to it.classes().sumOf { (_, value) -> value.current.cents } }
    val largest = totals.values.maxOrNull()?.coerceAtLeast(1) ?: 1
    months.forEach { month ->
        item(key = "mes-${month.month}") {
            val total = totals.getValue(month.month)
            PositionCard(
                title = month.month.split("-").reversed().joinToString("/") + if (month.complete) "" else " (parcial)",
            ) {
                // a barra é só apoio visual: os valores em texto abaixo dizem o mesmo
                LinearProgressIndicator(progress = { total.toFloat() / largest }, modifier = Modifier.fillMaxWidth())
                TotalRow("Total no mês", Money(total).toBrl())
                month.classes().forEach { (label, value) -> TotalRow(label, value.current.toBrl()) }
            }
        }
    }
}

private fun EvolutionMonthView.classes() = listOf(
    "Renda fixa" to fixedIncome,
    "Tesouro" to treasury,
    "Poupança" to savings,
    "Ações" to stocks,
    "FIIs" to fiis,
    "Fiagros" to fiagros,
)

// ----------------------------------------------------------------- comparação

private const val MAX_COMPARISON_ITEMS = 6

internal data class ComparisonDraft(
    val product: ComparisonProduct = ComparisonProduct.CDB,
    val indexer: CdbIndexer = CdbIndexer.PREFIXED,
    val rate: String = "",
) {
    fun toItem(): ComparisonItem? = when {
        product == ComparisonProduct.SAVINGS -> ComparisonItem(product)
        indexer == CdbIndexer.CDI -> parseCdiPercent(rate)?.let { ComparisonItem(product, indexer, cdiPercent = it) }
        else -> parseAnnualRatePercentToDecimal(rate)?.let { ComparisonItem(product, indexer, annualRate = it) }
    }
}

/** Fica fora dos itens da lista para o que foi digitado sobreviver à rolagem. */
internal class ComparisonState {
    var amount by mutableStateOf("")
    var days by mutableStateOf("")
    val drafts = mutableStateListOf(ComparisonDraft())
    var results by mutableStateOf<List<ComparisonResultView>>(emptyList())
    var message by mutableStateOf<String?>(null)
    var busy by mutableStateOf(false)

    fun submit(gateway: InvestmentsGateway, scope: CoroutineScope) {
        val value = AmountInput.toMoney(amount)
        val term = days.toIntOrNull()
        val items = drafts.map { it.toItem() }
        results = emptyList()
        message = when {
            value.cents <= 0 || term == null || term !in 1..3600 -> "Informe o valor e um prazo de 1 a 3600 dias."
            items.any { it == null } -> "Informe a taxa de cada produto."
            else -> null
        }
        if (message != null) return
        scope.launch {
            busy = true
            runCatching { gateway.compare(ComparisonRequest(value, term!!, items.filterNotNull())) }
                .onSuccess { results = it }
                .onFailure { message = describePremium(it, "A comparação", "Não foi possível comparar.") }
            busy = false
        }
    }
}

internal fun LazyListScope.comparisonSection(
    state: ComparisonState,
    gateway: InvestmentsGateway,
    scope: CoroutineScope,
) {
    // separa a ferramenta de simulação do que é a carteira do titular
    item { HorizontalDivider(Modifier.padding(vertical = 12.dp)) }
    item {
        SectionTitle(
            "Comparar produtos",
            "Simulação estimada com a última taxa conhecida mantida constante. Nada é gravado.",
        )
    }
    item {
        AmountField(
            digits = state.amount,
            onDigitsChange = { state.amount = it },
            label = "Valor a aplicar",
        )
    }
    item {
        TextInput(
            state.days, { state.days = it.filter(Char::isDigit) }, "Prazo (dias)", true,
            hint = "De 1 a 3600 dias.", keyboard = KeyboardType.Number,
        )
    }
    state.drafts.forEachIndexed { index, draft -> comparisonDraft(state, index, draft) }
    item {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.drafts.size < MAX_COMPARISON_ITEMS) {
                OutlinedButton(
                    onClick = { state.drafts.add(ComparisonDraft()) },
                    modifier = Modifier.fillMaxWidth().height(TouchTarget),
                ) { Text("Adicionar produto") }
            }
            state.message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            Button(
                onClick = { state.submit(gateway, scope) },
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth().height(TouchTarget),
            ) { Text("Comparar") }
        }
    }
    state.results.forEach { result ->
        item {
            PositionCard(title = result.product.label) {
                TotalRow("Bruto estimado", result.grossValue.toBrl())
                NetRows(NetEstimate(result.iof, result.incomeTax, result.netValue))
            }
        }
    }
}

/** Um item da lista por controle: só o que está na tela é composto. */
private fun LazyListScope.comparisonDraft(state: ComparisonState, index: Int, draft: ComparisonDraft) {
    // rótulos numerados só a partir do segundo produto, para cada campo ter um nome único
    val suffix = if (index == 0) "" else " ${index + 1}"
    fun change(next: ComparisonDraft) {
        state.drafts[index] = next
    }
    item {
        Choice("Produto$suffix: ${draft.product.label}", ComparisonProduct.entries, { it.label }) {
            change(draft.copy(product = it))
        }
    }
    if (draft.product != ComparisonProduct.SAVINGS) {
        val label = { indexer: CdbIndexer -> if (indexer == CdbIndexer.CDI) "% do CDI" else "Prefixado" }
        item {
            Choice("Indexador$suffix: ${label(draft.indexer)}", CdbIndexer.entries, label) {
                change(draft.copy(indexer = it, rate = ""))
            }
        }
        item {
            TextInput(
                draft.rate,
                { change(draft.copy(rate = it)) },
                (if (draft.indexer == CdbIndexer.CDI) "% do CDI" else "Taxa anual (% a.a.)") + suffix,
                true,
                keyboard = KeyboardType.Decimal,
            )
        }
    }
    if (state.drafts.size > 1) {
        item {
            TextButton(onClick = { state.drafts.removeAt(index) }, modifier = Modifier.height(TouchTarget)) {
                Text("Remover produto$suffix")
            }
        }
    }
}

@Composable
private fun <T> Choice(current: String, options: List<T>, label: (T) -> String, onChoose: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth().height(TouchTarget)) {
            Text(current)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(label(option)) },
                    onClick = {
                        open = false
                        onChoose(option)
                    },
                )
            }
        }
    }
}
