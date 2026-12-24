package br.com.controlegastos.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private val importSteps = listOf(
    "Baixe o modelo.",
    "Opcional: exporte Movimentação e Negociação em investidor.b3.com.br (até 12 meses por arquivo).",
    "Copie só os lotes (ticker, quantidade, preço e data) para o modelo.",
    "Salve em xlsx e envie o arquivo.",
    "Confira a prévia e confirme.",
)

private fun lots(count: Int) = if (count == 1) "1 lote" else "$count lotes"

/** Importação de lotes por planilha (ADR-0049): passos, prévia e confirmação. */
@Composable
internal fun ImportStocksDialog(
    gateway: InvestmentsGateway,
    onOpenReport: (DownloadedReport) -> Unit,
    onPickSpreadsheet: ((StockImportFile) -> Unit) -> Unit,
    onDismiss: () -> Unit,
    onSaved: (String) -> Unit,
) {
    var lines by remember { mutableStateOf<List<StockImportLine>?>(null) }
    var checked by remember { mutableStateOf(emptySet<Int>()) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val selected = lines.orEmpty().filter { it.row in checked }

    fun run(failure: String, action: suspend () -> Unit) {
        scope.launch {
            busy = true
            message = null
            runCatching { action() }.onFailure { message = describeFailure(it, failure) }
            busy = false
        }
    }

    fun confirm() = run("Não foi possível importar os lotes.") {
        // As duplicadas desmarcadas vão só para o casamento: assim a API não toma a linha nova
        // igual por repetida, e nunca as cria.
        val sent = lines.orEmpty().filter { it.row in checked || it.status == StockImportStatus.DUPLICATE }
        val result = gateway.confirmStockImport(
            sent.map {
                StockImportConfirmLine(
                    ticker = it.ticker!!,
                    quantity = it.quantity!!,
                    unitPrice = it.unitPrice!!,
                    purchaseDate = it.purchaseDate!!,
                    assetType = it.assetType!!,
                    acceptDuplicate = it.row in checked && it.status == StockImportStatus.DUPLICATE,
                    matchOnly = it.row !in checked,
                )
            },
        )
        val skipped = result.skipped
        val created = if (result.created == 1) "1 lote criado" else "${result.created} lotes criados"
        onSaved(
            when {
                skipped <= 0 -> "$created."
                skipped == 1 -> "$created e 1 ignorado por já existir."
                else -> "$created e $skipped ignorados por já existir."
            },
        )
    }

    FormDialog(
        title = "Importar planilha",
        scrollable = true,
        confirmLabel = if (lines == null) "Confirmar" else "Confirmar ${lots(selected.size)}",
        confirmEnabled = selected.isNotEmpty(),
        busy = busy,
        message = message,
        onDismiss = onDismiss,
        onConfirm = ::confirm,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            importSteps.forEachIndexed { index, step ->
                Text("${index + 1}. $step", style = MaterialTheme.typography.bodySmall)
            }
        }
        Text(
            "Não pedimos a senha da B3 nem da corretora. O arquivo não é guardado.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(
            onClick = { run("Não foi possível baixar o modelo.") { onOpenReport(gateway.downloadStockImportTemplate()) } },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().height(TouchTarget),
        ) { Text("Baixar modelo") }
        OutlinedButton(
            onClick = {
                onPickSpreadsheet { file ->
                    lines = null
                    checked = emptySet()
                    run("Não foi possível ler a planilha.") {
                        val preview = gateway.previewStockImport(file)
                        lines = preview
                        checked = preview.filter { it.status == StockImportStatus.NEW }.map { it.row }.toSet()
                    }
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().height(TouchTarget),
        ) { Text("Escolher arquivo") }

        if (lines?.isEmpty() == true) Text("Nenhum lote encontrado na planilha.")
        lines.orEmpty().forEach { line ->
            ImportLineRow(line, line.row in checked, !busy) { on ->
                checked = if (on) checked + line.row else checked - line.row
            }
        }
    }
}

@Composable
private fun ImportLineRow(line: StockImportLine, checked: Boolean, enabled: Boolean, onChecked: (Boolean) -> Unit) {
    val rejected = line.status == StockImportStatus.REJECTED
    // A linha inteira é um alvo só: o leitor de tela anuncia posição, valores, situação e marcação.
    val target = if (rejected) {
        Modifier.semantics(mergeDescendants = true) {}
    } else {
        Modifier.toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onChecked)
    }
    Row(
        Modifier.fillMaxWidth().then(target).heightIn(min = TouchTarget),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!rejected) Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Column {
            Text(
                if (rejected) "Linha ${line.row}" else "Linha ${line.row}: ${line.ticker}" +
                    line.assetType?.takeIf { it != AssetType.STOCK }?.let { " (${it.label})" }.orEmpty(),
                fontWeight = FontWeight.Bold,
            )
            if (!rejected) {
                Text(
                    "${line.quantity} × ${line.unitPrice?.toBrl()} em ${line.purchaseDate?.let(::brDate)}",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Text(
                when (line.status) {
                    StockImportStatus.NEW -> "Nova"
                    StockImportStatus.DUPLICATE -> "Duplicada: já existe um lote igual, marque para cadastrar outro"
                    StockImportStatus.REJECTED -> "Rejeitada: ${line.reason}"
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (rejected) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
