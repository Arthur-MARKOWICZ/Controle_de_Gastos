package br.com.controlegastos.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private const val CURRENCIES_PER_ROW = 3

/** O que a pessoa digitou sobre a viagem; planejado e datas vazios são opcionais omitidos. */
internal data class TravelInput(
    val currency: EnvelopeCurrency = EnvelopeCurrency.BRL,
    val plannedDigits: String = "",
    val startDate: String = "",
    val endDate: String = "",
) {
    val plannedAmount: Money? get() = AmountInput.toMoney(plannedDigits).takeIf { it.cents > 0 }
    val datesInOrder: Boolean get() = startDate.isEmpty() || endDate.isEmpty() || endDate >= startDate
    val isValid: Boolean get() = datesInOrder && (plannedDigits.isEmpty() || plannedAmount != null)
}

/** Só o que mudou; o planejado novo leva junto a moeda em que foi digitado. */
internal fun travelEdit(envelope: EnvelopeView, name: String, input: TravelInput): EnvelopeEdit {
    val travel = envelope.travel
    val currencyChanged = input.currency != envelope.currency
    val planned = input.plannedAmount.takeIf { currencyChanged || it != travel?.plannedAmount }
    return EnvelopeEdit(
        version = envelope.version,
        name = name.trim().takeIf { it != envelope.name },
        currency = input.currency.takeIf { currencyChanged || planned != null },
        plannedAmount = planned,
        removePlannedAmount = input.plannedAmount == null && travel?.plannedAmount != null,
        startDate = input.startDate.takeIf { it != travel?.startDate.orEmpty() },
        endDate = input.endDate.takeIf { it != travel?.endDate.orEmpty() },
    )
}

/** Edição de viagem: nome, moeda enquanto a API permitir, planejado e datas. */
@Composable
internal fun TravelEditDialog(
    envelope: EnvelopeView,
    onSubmit: (EnvelopeEdit, FormResult) -> Unit,
    onDismiss: () -> Unit,
    showContext: Boolean,
) {
    val travel = envelope.travel
    var name by remember { mutableStateOf(envelope.name) }
    var context by remember { mutableStateOf(envelope.context) }
    var input by remember {
        mutableStateOf(
            TravelInput(
                currency = envelope.currency,
                plannedDigits = travel?.plannedAmount?.toAmountDigits().orEmpty(),
                startDate = travel?.startDate.orEmpty(),
                endDate = travel?.endDate.orEmpty(),
            ),
        )
    }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    FormDialog(
        title = "Editar ${envelope.name}",
        confirmLabel = "Salvar",
        confirmEnabled = name.isNotBlank() && input.isValid,
        busy = busy,
        message = message,
        scrollable = true,
        onConfirm = {
            busy = true
            message = null
            onSubmit(travelEdit(envelope, name, input).copy(context = context.takeIf { it != envelope.context })) { error ->
                busy = false
                message = error
                if (error == null) onDismiss()
            }
        },
        onDismiss = onDismiss,
    ) {
        Text(
            "A viagem não usa a renda mensal: planejar ou gastar aqui não muda o seu não alocado.",
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(MAX_NAME) },
            label = { Text("Nome") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        if (showContext) ChipRow(EnvelopeContext.entries, context, { context = it }, EnvelopeContext::label)
        TravelFields(input, currencyLocked = travel?.currencyLocked == true) { input = it }
    }
}

@Composable
internal fun TravelFields(input: TravelInput, currencyLocked: Boolean, onChange: (TravelInput) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Moeda: ${input.currency.label}", style = MaterialTheme.typography.labelLarge)
        if (currencyLocked) {
            FilterChip(selected = true, enabled = false, onClick = {}, label = { Text(input.currency.name) })
        } else {
            EnvelopeCurrency.entries.chunked(CURRENCIES_PER_ROW).forEach { row ->
                ChipRow(row, input.currency, { onChange(input.copy(currency = it)) }, EnvelopeCurrency::name)
            }
        }
        Hint(
            if (currencyLocked) "A moeda não muda depois do primeiro gasto, mesmo que ele tenha sido excluído."
            else "Todos os gastos usam esta moeda, sem conversão. Ela não muda depois do primeiro gasto.",
        )
        AmountField(
            input.plannedDigits,
            { onChange(input.copy(plannedDigits = it)) },
            "Valor planejado (opcional)",
            hint = "Só uma referência: você pode gastar mais.",
            emptyWhenBlank = true,
            currency = input.currency,
        )
        OptionalDateField("Início", input.startDate) { onChange(input.copy(startDate = it)) }
        OptionalDateField("Fim", input.endDate) { onChange(input.copy(endDate = it)) }
        if (!input.datesInOrder) {
            Text(
                "O fim não pode ser antes do início.",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun Hint(text: String) =
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)

/** Data civil opcional; vazia quando não informada. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OptionalDateField(label: String, value: String, onChange: (String) -> Unit) {
    var showPicker by remember { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { showPicker = true }, modifier = Modifier.weight(1f).height(TouchTarget)) {
            Text(if (value.isEmpty()) "$label (opcional)" else "$label: ${formatIsoDateBr(value)}")
        }
        if (value.isNotEmpty()) {
            TextButton(onClick = { onChange("") }, modifier = Modifier.height(TouchTarget)) { Text("Limpar") }
        }
    }
    if (showPicker) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = value.takeIf(String::isNotEmpty)?.let(::isoDateToUtcMillis),
        )
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { onChange(utcMillisToIsoDate(it)) }
                        showPicker = false
                    },
                    modifier = Modifier.height(TouchTarget),
                ) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showPicker = false }, modifier = Modifier.height(TouchTarget)) { Text("Cancelar") }
            },
        ) { DatePicker(state = pickerState) }
    }
}
