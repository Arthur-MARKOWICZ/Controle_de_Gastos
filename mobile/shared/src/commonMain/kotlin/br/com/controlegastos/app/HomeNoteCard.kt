package br.com.controlegastos.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal const val HOME_NOTE_DEBOUNCE_MS = 800L

/**
 * Card "Anotações" da home (spec ui-mobile/home-note). Salva sozinho quando a pessoa
 * para de digitar e tenta enviar o que ficou pendente ao sair da tela.
 */
@Composable
internal fun HomeNoteCard(controller: HomeNoteController) {
    val state by controller.state.collectAsState()
    // O campo usa estado local: devolver cada tecla pelo fluxo faria o cursor pular.
    var text by remember(controller) { mutableStateOf(controller.state.value.text) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(controller) { controller.load() }
    LaunchedEffect(state.revision) { text = controller.state.value.text }
    // Reinicia a espera a cada tecla; só grava depois de 800 ms parado.
    LaunchedEffect(text) {
        if (controller.state.value.status == NoteSaveStatus.Saving) {
            delay(HOME_NOTE_DEBOUNCE_MS)
            controller.flushInBackground()
        }
    }
    DisposableEffect(controller) { onDispose { controller.flushInBackground() } }

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Anotações", fontWeight = FontWeight.Bold)
            Text(
                "Escreva o que quiser lembrar. Não guarde senhas aqui.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
            if (state.loadFailed) {
                Text(
                    "Não foi possível carregar as anotações.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
                TextButton(
                    onClick = { scope.launch { controller.load() } },
                    modifier = Modifier.height(TouchTarget),
                ) { Text("Tentar novamente") }
            } else {
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it.take(USER_NOTE_MAX_LENGTH)
                        controller.edit(text)
                    },
                    label = { Text("Anotações") },
                    placeholder = { Text("Ex.: pagar o IPTU dia 10") },
                    enabled = state.loaded,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
                )
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            noteStatusText(state.status),
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            color = if (state.status == NoteSaveStatus.Error) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                        if (state.status == NoteSaveStatus.Error) {
                            TextButton(
                                onClick = { scope.launch { controller.save() } },
                                modifier = Modifier.height(TouchTarget),
                            ) { Text("Tentar novamente") }
                        }
                    }
                    Text(
                        noteCounterText(text.length),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

internal fun noteStatusText(status: NoteSaveStatus): String = when (status) {
    NoteSaveStatus.Idle -> ""
    NoteSaveStatus.Saving -> "Salvando…"
    NoteSaveStatus.Saved -> "Salvo"
    NoteSaveStatus.Error -> "Não foi possível salvar. O texto continua aqui."
}

internal fun noteCounterText(length: Int): String {
    val remaining = USER_NOTE_MAX_LENGTH - length
    return if (remaining <= 0) "Limite de 2.000 caracteres atingido" else "$remaining caracteres restantes"
}
