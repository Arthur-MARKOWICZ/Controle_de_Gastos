package br.com.controlegastos.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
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

private const val INCOME_REQUIRED = "projection.income_required"

/** Simulação "e se?": cortes por verba e aportes por meta, comparados com o cenário atual. */
@Composable
internal fun SimulationScreen(
    envelopes: List<EnvelopeView>,
    gateway: ProjectionGateway,
    onSessionExpired: () -> Unit = {},
) {
    var projection by remember { mutableStateOf<ProjectionView?>(null) }
    var failure by remember { mutableStateOf<Throwable?>(null) }
    var digits by remember { mutableStateOf(mapOf<String, String>()) }
    var busy by remember { mutableStateOf(false) }
    var attempt by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    val owned = envelopes.filter { it.isOwner && !it.system }
    val cuttable = owned.filter {
        it.purpose == EnvelopePurpose.LIMIT.api || it.purpose == EnvelopePurpose.FIXED.api
    }
    val targets = owned.filter { it.purpose == EnvelopePurpose.SAVINGS_TARGET.api }

    fun adjustments(list: List<EnvelopeView>) = list.mapNotNull { envelope ->
        AmountInput.toMoney(digits[envelope.id].orEmpty())
            .takeIf { it.cents > 0 }
            ?.let { ProjectionAdjustment(envelope.id, it) }
    }

    fun run(cuts: List<ProjectionAdjustment>, extras: List<ProjectionAdjustment>) {
        busy = true
        failure = null
        scope.launch {
            runCatching { gateway.project(cuts, extras) }
                .onSuccess { projection = it }
                .onFailure {
                    failure = it
                    if (it.isSessionExpired()) onSessionExpired()
                }
            busy = false
        }
    }

    LaunchedEffect(attempt) { run(emptyList(), emptyList()) }

    val noIncome = (failure as? ApiException)?.code == INCOME_REQUIRED

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            "Isto é uma projeção com base nos dados de hoje; não é promessa nem recomendação financeira.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
        if (noIncome) {
            Text("Informe sua renda mensal para ver a projeção de saldo.")
            return@Column
        }
        failure?.let {
            Text(
                describeFailure(it, "Não foi possível calcular a projeção."),
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
            )
        }
        val result = projection
        if (result == null) {
            if (failure == null) {
                Text("Carregando…")
            } else {
                TextButton(onClick = { attempt++ }, modifier = Modifier.heightIn(min = TouchTarget)) {
                    Text("Tentar novamente")
                }
            }
            return@Column
        }
        cuttable.forEach { envelope ->
            AmountField(
                digits[envelope.id].orEmpty(),
                { digits = digits + (envelope.id to it) },
                "Corte mensal em ${envelope.name}",
                hint = null,
                emptyWhenBlank = true,
            )
        }
        targets.forEach { envelope ->
            AmountField(
                digits[envelope.id].orEmpty(),
                { digits = digits + (envelope.id to it) },
                "Aporte adicional em ${envelope.name}",
                hint = null,
                emptyWhenBlank = true,
            )
        }
        Button(
            onClick = { run(adjustments(cuttable), adjustments(targets)) },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().heightIn(min = TouchTarget),
        ) { Text("Simular") }
        Comparison(result)
    }
}

@Composable
private fun Comparison(projection: ProjectionView) {
    val current = projection.baseline
    val simulated = projection.scenario
    Text("Guardado hoje nas metas: ${projection.savedAmount.toBrl()}", fontWeight = FontWeight.Bold)
    Compared("Sobra mensal", current.monthlySurplus.toBrl(), simulated.monthlySurplus.toBrl())
    Compared("Livre após aportes", current.freeAfterContributions.toBrl(), simulated.freeAfterContributions.toBrl())
    Compared("Saldo em 12 meses", current.balance12.toBrl(), simulated.balance12.toBrl())
    Compared("Saldo em 24 meses", current.balance24.toBrl(), simulated.balance24.toBrl())
    current.goals.forEach { goal ->
        val other = simulated.goals.firstOrNull { it.envelopeId == goal.envelopeId } ?: goal
        Compared("Aporte mensal em ${goal.name}", goal.monthlyContribution.toBrl(), other.monthlyContribution.toBrl())
        Compared("${goal.name} em 12 meses", goal.balance12.toBrl(), other.balance12.toBrl())
        Compared("${goal.name} em 24 meses", goal.balance24.toBrl(), other.balance24.toBrl())
        Compared("Previsão de ${goal.name}", reachLabel(goal.reachMonth), reachLabel(other.reachMonth))
    }
}

private fun reachLabel(month: YearMonth?) = month?.label()?.lowercase() ?: "sem previsão"

@Composable
private fun Compared(label: String, current: String, simulated: String) {
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Text(label, fontWeight = FontWeight.SemiBold)
        Text("Atual: $current", style = MaterialTheme.typography.bodySmall)
        Text("Simulado: $simulated", style = MaterialTheme.typography.bodySmall)
    }
}
