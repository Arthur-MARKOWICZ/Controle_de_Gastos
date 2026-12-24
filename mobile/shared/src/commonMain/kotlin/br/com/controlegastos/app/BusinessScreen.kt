package br.com.controlegastos.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private const val PREMIUM_REQUIRED = "PREMIUM_REQUIRED"

private data class BusinessData(
    val profile: BusinessProfileView?,
    val summary: BusinessSummaryView? = null,
    val revenues: List<BusinessRevenueView> = emptyList(),
    val das: List<DasView> = emptyList(),
)

/** Área "Negócio" (spec ui-mobile/business-profile). [today] é `AAAA-MM-DD` em Brasília. */
@Composable
internal fun BusinessScreen(gateway: BusinessGateway, today: String) {
    var data by remember(gateway) { mutableStateOf<BusinessData?>(null) }
    var error by remember(gateway) { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    val year = today.take(4).toInt()

    fun message(cause: Throwable) =
        if ((cause as? ApiException)?.code == PREMIUM_REQUIRED) "A área Negócio faz parte do plano premium."
        else describeFailure(cause, "Não foi possível concluir. Tente novamente.")

    fun act(onDone: () -> Unit = {}, action: suspend () -> Unit) = scope.launch {
        error = null
        runCatching { action() }.onSuccess { onDone(); reload++ }.onFailure { error = message(it) }
    }

    LaunchedEffect(gateway, reload) {
        runCatching {
            val profile = gateway.loadBusinessProfile()
            if (profile == null) {
                BusinessData(null)
            } else {
                BusinessData(
                    profile,
                    gateway.loadBusinessSummary(year),
                    gateway.loadRevenues(year),
                    if (profile.type == BusinessType.MEI) gateway.loadDas() else emptyList(),
                )
            }
        }.onSuccess { data = it }.onFailure { error = message(it) }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Detail("O app organiza seus registros, mas não substitui um contador.")
        error?.let { ErrorCard(it) { error = null; reload++ } }
        val loaded = data ?: run {
            if (error == null) LoadingBox("Carregando negócio", Modifier.fillMaxWidth())
            return@Column
        }
        loaded.summary?.let { Summary(it) }
        if (loaded.profile?.type == BusinessType.MEI) {
            Das(loaded.das) { item -> act { gateway.setDasPaid(item.competence, !item.paid) } }
        }
        if (loaded.profile != null) {
            Revenues(
                loaded.revenues,
                today,
                // Só limpa o formulário se gravou: a falha não pode apagar o que foi digitado.
                onCreate = { amount, description, date, saved ->
                    act(saved) { gateway.createRevenue(amount, description, date) }
                },
                onDelete = { id -> act { gateway.deleteRevenue(id) } },
            )
        }
        ProfileForm(
            loaded.profile,
            onSave = { profile -> act { gateway.saveBusinessProfile(profile) } },
            onDeactivate = { act { gateway.deleteBusinessProfile() } },
        )
    }
}

@Composable
private fun Summary(summary: BusinessSummaryView) = BusinessCard {
    Title("Faturamento de ${summary.year}")
    Text(summary.revenue.toBrl(), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
    val percent = summary.percent
    if (summary.limit != null && percent != null && summary.remaining != null) {
        LinearProgressIndicator(
            progress = { (percent / 100).coerceIn(0.0, 1.0).toFloat() },
            modifier = Modifier.fillMaxWidth().height(6.dp),
        )
        val shown = if (percent % 1.0 == 0.0) percent.roundToInt().toString() else percent.toString().replace('.', ',')
        Text("$shown% do limite de ${summary.limit.toBrl()}. Restam ${summary.remaining.toBrl()}.")
        val warning = when {
            percent >= 100 -> "Você atingiu o limite anual do MEI. Procure um contador."
            percent >= 80 -> "Você está perto do limite anual do MEI."
            else -> null
        }
        warning?.let { Text(it, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold) }
        if (summary.law != null && summary.checkedOn != null) {
            Detail("Fonte do limite: ${summary.law}, conferida em ${formatIsoDateBr(summary.checkedOn)}.")
        }
    }
}

@Composable
private fun Das(items: List<DasView>, onToggle: (DasView) -> Unit) = BusinessCard {
    Title("DAS mensal")
    Detail("Vence no dia 20 do mês seguinte; sem expediente bancário, no dia útil seguinte. Marcar como pago não cria gasto.")
    items.forEach { item ->
        val competence = "${item.competence.takeLast(2)}/${item.competence.take(4)}"
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(
                checked = item.paid,
                onCheckedChange = { onToggle(item) },
                modifier = Modifier.semantics {
                    contentDescription = "Marcar DAS de $competence como ${if (item.paid) "não pago" else "pago"}"
                },
            )
            Column {
                Text("$competence · ${if (item.paid) "pago" else "em aberto"}")
                Detail("Vence em ${formatIsoDateBr(item.dueDate)}")
            }
        }
    }
}

@Composable
private fun Revenues(
    items: List<BusinessRevenueView>,
    today: String,
    onCreate: (Money, String, String, () -> Unit) -> Unit,
    onDelete: (String) -> Unit,
) = BusinessCard {
    var description by remember { mutableStateOf("") }
    var digits by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(today) }
    Title("Receitas do negócio")
    Detail("Não entram na sua renda pessoal: registre o pró-labore como renda.")
    items.forEach { item ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(item.description, fontWeight = FontWeight.Bold)
                Detail("${formatIsoDateBr(item.receivedOn)} · ${item.amount.toBrl()}")
            }
            TextButton(
                onClick = { onDelete(item.id) },
                modifier = Modifier.height(TouchTarget)
                    .semantics { contentDescription = "Remover receita ${item.description}" },
            ) { Text("Remover") }
        }
    }
    if (items.isEmpty()) Detail("Nenhuma receita registrada no ano.")
    OutlinedTextField(
        value = description,
        onValueChange = { description = it.take(120) },
        label = { Text("Descrição") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    AmountField(digits, { digits = it }, "Valor")
    OutlinedTextField(
        value = date,
        onValueChange = { date = it.take(10) },
        label = { Text("Recebido em (AAAA-MM-DD)") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    Button(
        onClick = {
            onCreate(AmountInput.toMoney(digits), description.trim(), date) {
                description = ""
                digits = ""
            }
        },
        enabled = description.isNotBlank() && AmountInput.toMoney(digits).cents > 0 && isIsoDate(date),
        modifier = Modifier.fillMaxWidth().height(TouchTarget),
    ) { Text("Registrar receita") }
}

@Composable
private fun ProfileForm(
    profile: BusinessProfileView?,
    onSave: (BusinessProfileView) -> Unit,
    onDeactivate: () -> Unit,
) = BusinessCard {
    var type by remember(profile) { mutableStateOf(profile?.type ?: BusinessType.AUTONOMOUS) }
    var openingDate by remember(profile) { mutableStateOf(profile?.openingDate.orEmpty()) }
    var mode by remember(profile) { mutableStateOf(profile?.budgetMode ?: BudgetMode.SEPARATE) }
    Title(if (profile == null) "Ativar perfil de negócio" else "Perfil do negócio")
    ChipRow(BusinessType.entries, type, { type = it }, BusinessType::label)
    if (type == BusinessType.MEI) {
        OutlinedTextField(
            value = openingDate,
            onValueChange = { openingDate = it.take(10) },
            label = { Text("Data de abertura (AAAA-MM-DD)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    Detail("Orçamento do negócio. Separado: as verbas do negócio não usam sua renda nem entram nos totais pessoais.")
    ChipRow(BudgetMode.entries, mode, { mode = it }, BudgetMode::label)
    Button(
        onClick = { onSave(BusinessProfileView(type, openingDate.takeIf { type == BusinessType.MEI }, mode)) },
        enabled = type != BusinessType.MEI || isIsoDate(openingDate),
        modifier = Modifier.fillMaxWidth().height(TouchTarget),
    ) { Text(if (profile == null) "Ativar perfil" else "Salvar perfil") }
    if (profile != null) {
        TextButton(onClick = onDeactivate, modifier = Modifier.height(TouchTarget)) { Text("Desativar perfil") }
    }
}

@Composable
private fun BusinessCard(content: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            content()
        }
    }
}

@Composable
private fun Title(text: String) =
    Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

@Composable
private fun Detail(text: String) = Text(
    text,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    style = MaterialTheme.typography.bodySmall,
)
