package br.com.controlegastos.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

interface DataExportGateway {
    /** Grava a cópia dos dados do titular num arquivo privado do app. */
    suspend fun downloadDataCopy(today: String): DownloadedReport
}

/** "Baixar cópia dos meus dados" (spec privacy/data-export). */
@Composable
internal fun DataCopyCard(gateway: DataExportGateway, today: String, onOpen: (DownloadedReport) -> Unit) {
    var asking by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            enabled = !busy,
            onClick = { asking = true },
            modifier = Modifier.fillMaxWidth().height(TouchTarget),
        ) { Text(if (busy) "Aguarde…" else "Baixar cópia dos meus dados") }
        if (failed) {
            Text(
                "Não foi possível baixar a cópia. Tente de novo.",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
            )
        }
    }

    if (asking) {
        ConfirmDialog(
            title = "Cópia dos seus dados",
            message = "O arquivo contém seus dados financeiros. Guarde em local seguro; " +
                "ele não serve para restaurar a conta.",
            confirmLabel = "Baixar",
            onConfirm = {
                asking = false
                busy = true
                failed = false
                scope.launch {
                    runCatching { gateway.downloadDataCopy(today) }
                        .onSuccess(onOpen)
                        .onFailure { failed = true }
                    busy = false
                }
            },
            onDismiss = { asking = false },
        )
    }
}
