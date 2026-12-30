package br.com.controlegastos.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
}

@Composable
private fun ErrorLine(message: String?) {
    message?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
}

/** Duas opções independentes, desligadas por padrão; exibir fica bloqueado enquanto o uso não for consentido. */
@Composable
internal fun IncomeConsentSection(consent: IncomeConsentView, onChange: (useInSplit: Boolean, showAmount: Boolean) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SectionTitle("Minha renda")
        Text(
            "Sua renda só entra na divisão se você consentir. Com poucos participantes, sua renda pode ser " +
                "inferida pelo percentual e pelas partes. Você revoga quando quiser.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ConsentRow("Usar minha renda na divisão", consent.useInSplit, enabled = true) {
            onChange(it, it && consent.showAmount)
        }
        ConsentRow("Mostrar o valor da minha renda", consent.showAmount, enabled = consent.useInSplit) {
            onChange(true, it)
        }
    }
}

@Composable
private fun ConsentRow(label: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = TouchTarget)
            .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Text(label)
    }
}

@Composable
internal fun SettlementSection(
    lines: List<SettlementLine>,
    wholeTrip: Boolean = false,
    onRegister: (SettlementLine) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SectionTitle("Acerto de contas")
        if (lines.isEmpty()) {
            Text(if (wholeTrip) "Tudo acertado nesta viagem." else "Tudo acertado neste período.", style = MaterialTheme.typography.bodySmall)
        }
        lines.forEach { line ->
            Text(line.text)
            if (line.canRegisterReceipt) {
                OutlinedButton(onClick = { onRegister(line) }, modifier = Modifier.heightIn(min = TouchTarget)) {
                    Text("Registrar recebimento")
                }
            }
        }
    }
}

/** Visão do dependente: só os próprios lançamentos e pendências e o registro de gasto. */
@Composable
internal fun DependentEnvelopeSection(
    entries: List<LedgerEntryView>,
    pending: List<PendingExpenseView>,
    onRegister: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Button(onClick = onRegister, modifier = Modifier.fillMaxWidth().heightIn(min = TouchTarget)) {
            Text("Registrar gasto")
        }
        if (pending.isNotEmpty()) {
            SectionTitle("Aguardando aprovação")
            pending.forEach { Text("${it.description ?: "Gasto"} · ${it.amount.format(it.currency)}") }
        }
        SectionTitle("Meus lançamentos")
        entries.forEach { Text("${it.description ?: "Gasto"} · ${it.amount.format(it.currency)}") }
    }
}

@Composable
private fun SplitSection(state: SplitState, names: Map<String, String>) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SectionTitle("Divisão do aporte")
        when (state) {
            SplitState.Loading -> Text("Carregando…", style = MaterialTheme.typography.bodySmall)
            is SplitState.Error -> ErrorLine(state.message)
            is SplitState.ConsentMissing -> Text(
                "Falta o consentimento de renda de: " +
                    state.missingUserIds.joinToString(", ") { names[it] ?: "participante" } + ".",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
            is SplitState.Content -> {
                state.split.percentage?.let { Text("Cada membro contribui com ${it.replace('.', ',')}% da renda.") }
                state.split.shares.forEach { share ->
                    val income = share.income?.let { " · renda ${it.toBrl()}" }.orEmpty()
                    Text("${names[share.userId] ?: "Participante"}: ${share.share.toBrl()}$income")
                }
            }
        }
    }
}

@Composable
private fun ApprovalsSection(items: List<PendingExpenseView>, names: Map<String, String>, canDecide: Boolean,
                             onApprove: (String) -> Unit, onReject: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SectionTitle("Gastos aguardando aprovação")
        if (items.isEmpty()) Text("Nenhum gasto pendente.", style = MaterialTheme.typography.bodySmall)
        items.forEach { item ->
            Text("${names[item.requesterId] ?: "Participante"} · ${item.amount.format(item.currency)} · ${item.occurredAt}" +
                (item.description?.let { " · $it" }.orEmpty()))
            if (canDecide) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onApprove(item.id) }, modifier = Modifier.heightIn(min = TouchTarget)) { Text("Aprovar") }
                    OutlinedButton(onClick = { onReject(item.id) }, modifier = Modifier.heightIn(min = TouchTarget)) { Text("Rejeitar") }
                }
            }
        }
    }
}

@Composable
private fun RulesSection(
    envelope: EnvelopeView,
    controller: SharingRulesController,
    participants: List<ParticipantView>,
    revision: Int,
    onChanged: () -> Unit,
    onError: (String?) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var threshold by remember(revision) { mutableStateOf("") }
    val rules = controller.rules
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SectionTitle("Regras da verba")
        if (rules == null) {
            Text("Carregando…", style = MaterialTheme.typography.bodySmall)
            return@Column
        }
        Text(if (envelope.isTravel) "Divisão em partes iguais entre quem viaja" else "Divisão: ${rules.splitMode.label}")
        Text("Limite de aprovação: ${rules.approvalThreshold?.format(envelope.currency) ?: "sem limite"}")
        if (!envelope.isTravel) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SplitMode.entries.filter { it != rules.splitMode }.forEach { mode ->
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            runCatching { controller.save(mode, rules.approvalThreshold) }
                                .onSuccess { onError(null); onChanged() }
                                .onFailure { onError(describeFailure(it, "Não foi possível salvar as regras.")) }
                        }
                    },
                    modifier = Modifier.heightIn(min = TouchTarget),
                ) { Text("Usar ${mode.label.lowercase()}") }
            }
        }
        OutlinedTextField(
            value = threshold,
            onValueChange = { threshold = AmountInput.sanitize(it) },
            label = { Text("Novo limite de aprovação (digite os centavos)") },
            supportingText = { Text(AmountInput.display(threshold, envelope.currency)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = {
                val value = AmountInput.toMoney(threshold).takeIf { it.cents > 0 }
                scope.launch {
                    runCatching { controller.save(rules.splitMode, value) }
                        .onSuccess { onError(null); onChanged() }
                        .onFailure { onError(describeFailure(it, "Não foi possível salvar as regras.")) }
                }
            },
            modifier = Modifier.heightIn(min = TouchTarget),
        ) { Text(if (threshold.isEmpty()) "Remover limite" else "Salvar limite") }
        participants.forEach { participant ->
            val next = if (participant.profile == ParticipantProfile.DEPENDENT) ParticipantProfile.MEMBER else ParticipantProfile.DEPENDENT
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${participant.email} · ${participant.profile.label}", Modifier.padding(end = 8.dp))
                TextButton(
                    onClick = {
                        scope.launch {
                            runCatching {
                                controller.setProfile(participant.userId, next, participant.approvalLimit, participant.monthlyAllowance)
                            }.onSuccess { onError(null); onChanged() }
                                .onFailure { onError(describeFailure(it, "Não foi possível salvar o perfil.")) }
                        }
                    },
                    modifier = Modifier.heightIn(min = TouchTarget),
                ) { Text("Tornar ${next.label.lowercase()}") }
            }
        }
    }
}

/**
 * Compartilhamento da verba: o proprietário gere regras, perfis e a fila de aprovação; o membro consente,
 * vê divisão e acerto; o dependente só os próprios gastos. A API recusa o que o perfil não pode.
 */
@Composable
internal fun SharedEnvelopeDialog(
    envelope: EnvelopeView,
    gateway: SharedEnvelopeGateway,
    sharing: SharingGateway,
    currentUserId: String,
    month: String,
    from: String,
    to: String,
    onRegisterExpense: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sections = remember(envelope) { sharedEnvelopeSections(envelope) }
    val scope = rememberCoroutineScope()
    val rules = remember(envelope.id) { SharingRulesController(gateway, envelope.id) }
    val consent = remember(envelope.id) { IncomeConsentController(gateway, envelope.id) }
    val split = remember(envelope.id) { SplitController(gateway, envelope.id) }
    val approvals = remember(envelope.id) { ApprovalsController(gateway, envelope.id) }
    var participants by remember(envelope.id) { mutableStateOf<List<ParticipantView>>(emptyList()) }
    var settlement by remember(envelope.id) { mutableStateOf<SettlementController?>(null) }
    var ownEntries by remember(envelope.id) { mutableStateOf<List<LedgerEntryView>>(emptyList()) }
    var revision by remember(envelope.id) { mutableStateOf(0) }
    var error by remember(envelope.id) { mutableStateOf<String?>(null) }

    LaunchedEffect(envelope.id, revision) {
        val names = buildMap {
            put(currentUserId, "Você")
            if (envelope.isOwner) {
                runCatching { sharing.listParticipants(envelope.id) }.onSuccess { list ->
                    participants = list
                    list.forEach { put(it.userId, it.email) }
                }
            }
        }
        names.let { namesById ->
            if (SharedEnvelopeSection.MANAGEMENT in sections) runCatching { rules.load() }
            if (SharedEnvelopeSection.CONSENT in sections) runCatching { consent.load() }
            if (SharedEnvelopeSection.SPLIT in sections) split.load(month)
            if (SharedEnvelopeSection.SETTLEMENT in sections) {
                settlement = SettlementController(gateway, envelope.id, currentUserId, namesById).also { controller ->
                    runCatching { if (envelope.isTravel) controller.load() else controller.load(from, to) }
                        .onFailure { error = describeFailure(it, "Não foi possível carregar o acerto.") }
                }
            }
            if (sections.any { it == SharedEnvelopeSection.OWN_PENDING || it == SharedEnvelopeSection.APPROVAL_QUEUE_ACTIONS }) {
                runCatching { approvals.load() }
            }
            if (SharedEnvelopeSection.OWN_ENTRIES in sections) {
                runCatching { gateway.listOwnEntries(envelope.id) }.onSuccess { ownEntries = it }
            }
        }
    }
    val names = buildMap {
        put(currentUserId, "Você")
        participants.forEach { put(it.userId, it.email) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${envelope.name}: compartilhamento", fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                ErrorLine(error)
                if (SharedEnvelopeSection.OWN_ENTRIES in sections) {
                    DependentEnvelopeSection(
                        entries = ownEntries,
                        pending = approvals.items,
                        onRegister = onRegisterExpense,
                    )
                } else {
                    if (SharedEnvelopeSection.MANAGEMENT in sections) {
                        RulesSection(envelope, rules, participants, revision, onChanged = { revision++ }, onError = { error = it })
                    }
                    if (SharedEnvelopeSection.CONSENT in sections) {
                        IncomeConsentSection(consent.consent) { use, show ->
                            scope.launch {
                                runCatching {
                                    if (use != consent.consent.useInSplit) consent.setUseInSplit(use) else consent.setShowAmount(show)
                                }.onSuccess { error = null; revision++ }
                                    .onFailure { error = describeFailure(it, "Não foi possível salvar o consentimento.") }
                            }
                        }
                    }
                    if (SharedEnvelopeSection.SPLIT in sections) SplitSection(split.state, names)
                    settlement?.let { controller ->
                        SettlementSection(controller.lines, wholeTrip = envelope.isTravel) { line ->
                            scope.launch {
                                runCatching { controller.registerReceipt(line) }
                                    .onSuccess { error = null; revision++ }
                                    .onFailure { error = describeFailure(it, "Não foi possível registrar o recebimento.") }
                            }
                        }
                    }
                    ApprovalsSection(
                        items = approvals.items,
                        names = names,
                        canDecide = SharedEnvelopeSection.APPROVAL_QUEUE_ACTIONS in sections,
                        onApprove = { id -> scope.launch { runCatching { approvals.approve(id) }.onSuccess { revision++ }
                            .onFailure { error = describeFailure(it, "Não foi possível aprovar.") } } },
                        onReject = { id -> scope.launch { runCatching { approvals.reject(id) }.onSuccess { revision++ }
                            .onFailure { error = describeFailure(it, "Não foi possível rejeitar.") } } },
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = TouchTarget)) { Text("Fechar") } },
    )
}
