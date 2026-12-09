package br.com.controlegastos.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Rendas extras do mês: registrar, listar e remover com confirmação (ADR-0038). */
@Composable
internal fun ExtraIncomeDialog(
    month: YearMonth,
    today: String,
    gateway: ExtraIncomeGateway,
    onChanged: () -> Unit,
    onDismiss: () -> Unit,
) {
    var data by remember(month) { mutableStateOf<ExtraIncomeListView?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var description by remember { mutableStateOf("") }
    var digits by remember { mutableStateOf("") }
    var date by remember(month) { mutableStateOf(if (today.startsWith(month.toApiMonth())) today else month.firstDay()) }
    var pendingDelete by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(month, reload) {
        runCatching { gateway.listExtraIncome(month) }
            .onSuccess { data = it }
            .onFailure { error = describeFailure(it, "Não foi possível carregar as rendas extras.") }
    }

    fun run(fallback: String, action: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            runCatching { action() }
                .onSuccess { reload++; onChanged() }
                .onFailure { error = describeFailure(it, fallback) }
            busy = false
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rendas extras de ${month.label()}", fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Somam ao não alocado só deste mês. A renda fixa e o limite das verbas-base não mudam.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
                error?.let {
                    Text(
                        it,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
                    )
                }
                val list = data
                when {
                    list == null && error == null -> Text("Carregando…", style = MaterialTheme.typography.bodySmall)
                    list != null && list.entries.isEmpty() ->
                        Text("Nenhuma renda extra neste mês. Registre a primeira abaixo.", style = MaterialTheme.typography.bodySmall)
                }
                list?.entries.orEmpty().forEach { entry ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                        Column(Modifier.fillMaxWidth().padding(10.dp)) {
                            Text(entry.description, fontWeight = FontWeight.SemiBold)
                            Text(
                                "${entry.amount.toBrl()} · ${formatIsoDateBr(entry.date)}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (pendingDelete == entry.id) {
                                    TextButton(onClick = { pendingDelete = null }, enabled = !busy,
                                        modifier = Modifier.height(TouchTarget)) { Text("Manter") }
                                    TextButton(
                                        onClick = {
                                            run("Não foi possível remover a renda extra.") {
                                                gateway.deleteExtraIncome(entry.id)
                                                pendingDelete = null
                                            }
                                        },
                                        enabled = !busy,
                                        modifier = Modifier.height(TouchTarget),
                                    ) { Text("Remover de vez") }
                                } else {
                                    TextButton(onClick = { pendingDelete = entry.id }, enabled = !busy,
                                        modifier = Modifier.height(TouchTarget)) { Text("Remover") }
                                }
                            }
                        }
                    }
                }
                if (list != null && list.entries.isNotEmpty()) {
                    Text("Total do mês: ${list.total.toBrl()}", fontWeight = FontWeight.SemiBold)
                }
                Text("Nova renda extra", fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it.take(120) },
                    label = { Text("Descrição") },
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
                AmountField(digits = digits, onDigitsChange = { digits = it }, label = "Valor", enabled = !busy)
                OutlinedTextField(
                    value = date,
                    onValueChange = { date = it.take(10) },
                    label = { Text("Data (AAAA-MM-DD)") },
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val amount = AmountInput.toMoney(digits)
                    validateExtraIncome(amount, description, date)?.let { error = it; return@Button }
                    run("Não foi possível registrar a renda extra. Tente novamente.") {
                        gateway.createExtraIncome(NewExtraIncome(amount, description.trim(), date))
                        description = ""
                        digits = ""
                    }
                },
                enabled = !busy,
                modifier = Modifier.height(TouchTarget),
            ) { Text("Registrar") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy, modifier = Modifier.height(TouchTarget)) { Text("Fechar") }
        },
    )
}
