package br.com.controlegastos.app

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
internal fun MonthClosingHost(controller: MonthClosingController) {
    when (val current = controller.state) {
        MonthClosingUiState.Idle, MonthClosingUiState.Dismissed -> Unit
        MonthClosingUiState.Loading -> {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.4f)) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        Modifier.semantics { contentDescription = "Carregando fechamento do mês" },
                    )
                }
            }
        }
        is MonthClosingUiState.Active -> MonthClosingFlow(controller = controller, active = current)
    }
}

@Composable
private fun MonthClosingFlow(
    controller: MonthClosingController,
    active: MonthClosingUiState.Active,
) {
    val scope = rememberCoroutineScope()
    Surface(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val monthLabel = YearMonth.parseOrNull(active.closing.month)?.label()
                ?: active.closing.month
            Text(
                "Fechamento de $monthLabel",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() },
            )

            when (active.step) {
                MonthClosingStep.SUMMARY -> SummaryStep(active.closing.summary)
                MonthClosingStep.OVERRUNS -> OverrunsStep(active.closing.overruns)
                MonthClosingStep.DECISION -> DecisionStep(active.closing.signals)
                MonthClosingStep.CONTRIBUTE -> ContributeStep(
                    destinations = active.destinations,
                    busy = active.busy,
                    onSubmit = { envelopeId, amount, done ->
                        scope.launch {
                            done(if (controller.contribute(envelopeId, amount)) null else controller.messageOrDefault())
                        }
                    },
                )
                MonthClosingStep.PERMANENT -> PermanentStep(
                    destinations = active.destinations,
                    busy = active.busy,
                    onSubmit = { envelopeId, amount, version, done ->
                        scope.launch {
                            done(
                                if (controller.makePermanent(envelopeId, amount, version)) null
                                else controller.messageOrDefault(),
                            )
                        }
                    },
                )
            }

            active.message?.let {
                Text(
                    it,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.semantics { contentDescription = it },
                )
            }

            StepActions(
                active = active,
                onNext = { controller.goNext() },
                onBack = { controller.goBack() },
                onKeep = { scope.launch { controller.keepPlan() } },
                onContribute = { scope.launch { controller.openContribute() } },
                onPermanent = { scope.launch { controller.openPermanent() } },
                onTransform = { scope.launch { controller.openContribute() } },
            )
        }
    }
}

private fun MonthClosingController.messageOrDefault(): String =
    (state as? MonthClosingUiState.Active)?.message ?: "Não foi possível concluir."

@Composable
private fun SummaryStep(summary: MonthClosingSummaryView) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            "Resumo do mês fechado",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        MetricRow("Renda", summary.income.toBrl())
        MetricRow("Consumi (gastos)", summary.expenses.toBrl())
        MetricRow("Apliquei (aportes)", summary.applied.toBrl())
        MetricRow("Saldo do mês", summary.netBalance.toBrl())
    }
}

@Composable
private fun OverrunsStep(overruns: List<MonthClosingOverrunView>) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            "Estouros",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            "Estas verbas terminaram o mês no vermelho.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
        overruns.forEach { overrun ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(overrun.name, fontWeight = FontWeight.SemiBold)
                    Text(
                        "${EnvelopePurpose.labelOf(overrun.purpose)} · ${overrun.amount.toBrl()}",
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
        }
    }
}

@Composable
private fun DecisionStep(signals: List<MonthClosingSignalView>) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            "O que fazer com a sobra",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        if (signals.isEmpty()) {
            Text(
                "Nenhum sinal de sobra neste fechamento. Você pode manter o plano.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            signals.forEach { signal -> SignalMarker(signal) }
        }
        if (signals.any { it.kind == MonthClosingSignalKind.UNALLOCATED_INCOME }) {
            Text(
                MonthClosingController.UNALLOCATED_HINT,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
internal fun SignalMarker(signal: MonthClosingSignalView) {
    val colors = signalToneColors(signal.tone)
    Card(
        colors = CardDefaults.cardColors(containerColor = colors.container),
        modifier = Modifier
            .fillMaxWidth()
            .border(2.dp, colors.border, MaterialTheme.shapes.medium)
            .semantics {
                contentDescription = "${signal.label}: ${signal.amount.toBrl()}"
            },
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                signal.label,
                color = colors.onContainer,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.labelLarge,
            )
            signal.name?.takeIf { it.isNotBlank() }?.let {
                Text(it, color = colors.onContainer)
            }
            Text(
                signal.amount.toBrl(),
                color = colors.onContainer,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            if (signal.kind == MonthClosingSignalKind.LIMIT_UNUSED) {
                Text(
                    MonthClosingController.LIMIT_UNUSED_HINT,
                    color = colors.onContainer,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

internal data class MonthClosingToneColors(val container: Color, val onContainer: Color, val border: Color)

@Composable
internal fun signalToneColors(tone: MonthClosingSignalTone): MonthClosingToneColors {
    val scheme = MaterialTheme.colorScheme
    return when (tone) {
        MonthClosingSignalTone.ACCENT -> MonthClosingToneColors(
            container = scheme.primaryContainer,
            onContainer = scheme.onPrimaryContainer,
            border = scheme.primary,
        )
        MonthClosingSignalTone.SUCCESS -> MonthClosingToneColors(
            container = scheme.tertiaryContainer,
            onContainer = scheme.onTertiaryContainer,
            border = scheme.tertiary,
        )
        MonthClosingSignalTone.DANGER -> MonthClosingToneColors(
            container = scheme.errorContainer,
            onContainer = scheme.onErrorContainer,
            border = scheme.error,
        )
    }
}

@Composable
private fun ContributeStep(
    destinations: List<EnvelopeView>,
    busy: Boolean,
    onSubmit: (String, Money, FormResult) -> Unit,
) {
    var selectedId by remember { mutableStateOf(destinations.firstOrNull()?.id) }
    var digits by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            MonthClosingController.PRIMARY_CTA,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            "Registra um aporte pontual no mês novo. Não altera o valor-base da verba.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
        if (destinations.isEmpty()) {
            Text(
                "Não há verbas acumuláveis próprias para receber o aporte.",
                color = MaterialTheme.colorScheme.error,
            )
        } else {
            destinations.forEach { envelope ->
                FilterChip(
                    selected = envelope.id == selectedId,
                    onClick = { selectedId = envelope.id },
                    label = { Text(envelope.name) },
                )
            }
            AmountField(digits, { digits = it }, "Valor do aporte")
            message?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            Button(
                onClick = {
                    val id = selectedId ?: return@Button
                    message = null
                    onSubmit(id, AmountInput.toMoney(digits)) { error -> message = error }
                },
                enabled = !busy && selectedId != null && AmountInput.toMoney(digits).cents > 0,
                modifier = Modifier.height(TouchTarget).fillMaxWidth(),
            ) {
                Text(if (busy) "Aguarde…" else "Confirmar aporte")
            }
        }
    }
}

@Composable
private fun PermanentStep(
    destinations: List<EnvelopeView>,
    busy: Boolean,
    onSubmit: (String, Money, Long, FormResult) -> Unit,
) {
    var selectedId by remember { mutableStateOf(destinations.firstOrNull()?.id) }
    var digits by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    val selected = destinations.firstOrNull { it.id == selectedId }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            MonthClosingController.SECONDARY_CTA,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            "Altera o valor-base da verba no plano. A soma das bases não pode passar da renda.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
        if (destinations.isEmpty()) {
            Text("Não há verbas próprias para ajustar.", color = MaterialTheme.colorScheme.error)
        } else {
            destinations.forEach { envelope ->
                FilterChip(
                    selected = envelope.id == selectedId,
                    onClick = {
                        selectedId = envelope.id
                        digits = envelope.baseAmount.cents.toString().takeIf { it != "0" }.orEmpty()
                    },
                    label = { Text("${envelope.name} (${envelope.baseAmount.toBrl()})") },
                )
            }
            AmountField(digits, { digits = it }, "Novo valor-base")
            message?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            Button(
                onClick = {
                    val envelope = selected ?: return@Button
                    message = null
                    onSubmit(envelope.id, AmountInput.toMoney(digits), envelope.version) { error ->
                        message = error
                    }
                },
                enabled = !busy && selected != null,
                modifier = Modifier.height(TouchTarget).fillMaxWidth(),
            ) {
                Text(if (busy) "Aguarde…" else "Confirmar no plano")
            }
        }
    }
}

@Composable
private fun StepActions(
    active: MonthClosingUiState.Active,
    onNext: () -> Unit,
    onBack: () -> Unit,
    onKeep: () -> Unit,
    onContribute: () -> Unit,
    onPermanent: () -> Unit,
    onTransform: () -> Unit,
) {
    val hasLimitUnused = active.closing.signals.any { it.kind == MonthClosingSignalKind.LIMIT_UNUSED }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        when (active.step) {
            MonthClosingStep.SUMMARY, MonthClosingStep.OVERRUNS -> {
                Button(
                    onClick = onNext,
                    enabled = !active.busy,
                    modifier = Modifier.height(TouchTarget).fillMaxWidth(),
                ) { Text("Continuar") }
                if (active.step != MonthClosingStep.SUMMARY) {
                    TextButton(onClick = onBack, enabled = !active.busy) { Text("Voltar") }
                }
            }
            MonthClosingStep.DECISION -> {
                Button(
                    onClick = onContribute,
                    enabled = !active.busy,
                    modifier = Modifier
                        .height(TouchTarget)
                        .fillMaxWidth()
                        .semantics { contentDescription = MonthClosingController.PRIMARY_CTA },
                ) { Text(MonthClosingController.PRIMARY_CTA) }
                OutlinedButton(
                    onClick = onPermanent,
                    enabled = !active.busy,
                    modifier = Modifier
                        .height(TouchTarget)
                        .fillMaxWidth()
                        .semantics { contentDescription = MonthClosingController.SECONDARY_CTA },
                ) { Text(MonthClosingController.SECONDARY_CTA) }
                if (hasLimitUnused) {
                    TextButton(
                        onClick = onTransform,
                        enabled = !active.busy,
                        modifier = Modifier.semantics {
                            contentDescription = MonthClosingController.TRANSFORM_CTA
                        },
                    ) { Text(MonthClosingController.TRANSFORM_CTA) }
                }
                TextButton(
                    onClick = onKeep,
                    enabled = !active.busy,
                    modifier = Modifier.semantics { contentDescription = MonthClosingController.KEEP_CTA },
                ) { Text(MonthClosingController.KEEP_CTA) }
            }
            MonthClosingStep.CONTRIBUTE, MonthClosingStep.PERMANENT -> {
                TextButton(onClick = onBack, enabled = !active.busy) { Text("Voltar") }
                TextButton(
                    onClick = onKeep,
                    enabled = !active.busy,
                    modifier = Modifier.semantics { contentDescription = MonthClosingController.KEEP_CTA },
                ) { Text(MonthClosingController.KEEP_CTA) }
            }
        }
    }
}

@Composable
private fun MetricRow(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontWeight = FontWeight.SemiBold)
    }
}
