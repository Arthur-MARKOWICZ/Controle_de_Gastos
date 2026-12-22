package br.com.controlegastos.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private const val PREMIUM_REQUIRED = "PREMIUM_REQUIRED"

@Composable
internal fun SubscriptionsScreen(gateway: SubscriptionsGateway, currentMonth: YearMonth) {
    var data by remember(gateway) {
        mutableStateOf<Pair<SubscriptionsView, List<SubscriptionSuggestionView>>?>(null)
    }
    var month by remember { mutableStateOf(currentMonth) }
    var bills by remember { mutableStateOf<List<BillView>?>(null) }
    var failure by remember { mutableStateOf<Throwable?>(null) }
    var actionError by remember { mutableStateOf<String?>(null) }
    var accepting by remember { mutableStateOf<SubscriptionSuggestionView?>(null) }
    var reload by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(gateway, reload) {
        failure = null
        runCatching { gateway.loadSubscriptions() to gateway.listSubscriptionSuggestions() }
            .onSuccess { data = it }
            .onFailure {
                // Troca de mês cancela a busca anterior: isso não é erro.
                if (it is CancellationException) throw it
                failure = it
            }
    }
    LaunchedEffect(gateway, month, reload) {
        bills = null
        runCatching { gateway.loadBills(month) }
            .onSuccess { bills = it }
            .onFailure {
                // Troca de mês cancela a busca anterior: isso não é erro.
                if (it is CancellationException) throw it
                failure = it
            }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val error = failure
        val loaded = data
        when {
            (error as? ApiException)?.code == PREMIUM_REQUIRED ->
                EmptyCard("Assinaturas é um recurso premium e não está disponível para a sua conta.")
            error != null -> ErrorCard(describeFailure(error, "Não foi possível carregar as assinaturas.")) { reload++ }
            loaded == null -> LoadingBox("Carregando assinaturas", Modifier.fillMaxWidth())
            else -> {
                val (subscriptions, suggestions) = loaded
                actionError?.let { ErrorCard(it) }
                SectionHeader("TOTAL MENSAL", subscriptions.monthlyTotal.toBrl())

                SectionTitle("Suas assinaturas")
                if (subscriptions.items.isEmpty()) {
                    EmptyCard("Nenhuma assinatura ainda. Cadastre uma recorrência de despesa em uma verba.")
                }
                subscriptions.items.forEach { SubscriptionCard(it) }

                if (suggestions.isNotEmpty()) SectionTitle("Sugestões")
                suggestions.forEach { suggestion ->
                    ItemCard {
                        Text(suggestion.description, fontWeight = FontWeight.Bold)
                        Detail(
                            "${suggestion.envelopeName} · dia ${suggestion.dayOfMonth} · ${suggestion.amount.toBrl()}",
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(
                                onClick = { accepting = suggestion },
                                modifier = Modifier.height(TouchTarget)
                                    .semantics { contentDescription = "Aceitar ${suggestion.description}" },
                            ) { Text("Aceitar") }
                            TextButton(
                                onClick = {
                                    scope.launch {
                                        actionError = null
                                        runCatching {
                                            gateway.dismissSuggestion(suggestion.envelopeId, suggestion.description)
                                        }
                                            .onSuccess { reload++ }
                                            .onFailure {
                                                actionError =
                                                    describeFailure(it, "Não foi possível ignorar a sugestão.")
                                            }
                                    }
                                },
                                modifier = Modifier.height(TouchTarget)
                                    .semantics { contentDescription = "Ignorar ${suggestion.description}" },
                            ) { Text("Ignorar") }
                        }
                    }
                }

                SectionTitle("Contas do mês")
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = { month = month.previous() },
                        modifier = Modifier.height(TouchTarget).semantics { contentDescription = "Mês anterior" },
                    ) { Text("‹") }
                    Text(month.label(), Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                    TextButton(
                        onClick = { month = month.next() },
                        modifier = Modifier.height(TouchTarget).semantics { contentDescription = "Próximo mês" },
                    ) { Text("›") }
                }
                val list = bills
                when {
                    list == null -> Detail("Buscando as contas…")
                    list.isEmpty() -> Detail("Nenhuma conta neste mês.")
                    else -> list.forEach { bill ->
                        ItemCard {
                            Text(bill.title, fontWeight = FontWeight.Bold)
                            Detail("${formatIsoDateBr(bill.date)} · ${bill.envelopeName} · ${bill.status.label}")
                            Text(bill.amount.toBrl())
                        }
                    }
                }
            }
        }
    }

    accepting?.let { suggestion ->
        AcceptSuggestionDialog(
            suggestion = suggestion,
            onDismiss = { accepting = null },
            onAccept = { amount, day ->
                gateway.acceptSuggestion(suggestion.envelopeId, suggestion.description, amount, day)
                accepting = null
                reload++
            },
        )
    }
}

@Composable
private fun AcceptSuggestionDialog(
    suggestion: SubscriptionSuggestionView,
    onDismiss: () -> Unit,
    onAccept: suspend (Money, Int) -> Unit,
) {
    var digits by remember(suggestion) { mutableStateOf(suggestion.amount.cents.toString()) }
    var day by remember(suggestion) { mutableStateOf(suggestion.dayOfMonth.toString()) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    FormDialog(
        title = "Aceitar ${suggestion.description}",
        confirmLabel = "Confirmar",
        busy = busy,
        message = error,
        onDismiss = onDismiss,
        onConfirm = {
            val amount = AmountInput.toMoney(digits)
            val dayOfMonth = day.toIntOrNull()
            if (amount.cents <= 0 || dayOfMonth == null || dayOfMonth !in 1..31) {
                error = "Informe um valor positivo e um dia de 1 a 31."
            } else {
                busy = true
                scope.launch {
                    runCatching { onAccept(amount, dayOfMonth) }
                        .onFailure { error = describeFailure(it, "Não foi possível aceitar a sugestão.") }
                    busy = false
                }
            }
        },
    ) {
        AmountField(digits = digits, onDigitsChange = { digits = it }, label = "Valor", enabled = !busy)
        OutlinedTextField(
            value = day,
            onValueChange = { day = it.filter(Char::isDigit).take(2) },
            label = { Text("Dia do mês") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun SubscriptionCard(item: SubscriptionView) = ItemCard {
    Text(item.description ?: item.envelopeName, fontWeight = FontWeight.Bold)
    val due = if (!item.active) " · Pausada" else item.nextDueDate?.let { " · próxima em ${formatIsoDateBr(it)}" }
    Detail("${item.envelopeName} · dia ${item.dayOfMonth}${due.orEmpty()}")
    item.priceIncrease?.let {
        Detail("Reajuste: de ${it.previousAmount.toBrl()} para ${it.newAmount.toBrl()}")
    }
    Text(item.amount.toBrl())
}

@Composable
private fun SectionTitle(text: String) =
    Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

@Composable
private fun Detail(text: String) = Text(
    text,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    style = MaterialTheme.typography.bodySmall,
)

@Composable
private fun ItemCard(content: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            content()
        }
    }
}
