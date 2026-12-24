package br.com.controlegastos.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private const val TAX_NOTICE =
    "Este relatório é um apoio à declaração e não substitui os informes de rendimentos do banco, da corretora " +
        "ou da fonte pagadora. Ele contém apenas o que você registrou no app. As vendas só reduzem as posições, " +
        "sem apurar ganho nem imposto. Não inclui imposto retido, CNPJ das fontes nem itens excluídos. Ações, FIIs, Fiagros e Tesouro aparecem pelo custo de compra, " +
        "proventos pelo valor bruto, e os rendimentos de CDB, LCI, LCA e poupança são estimativas."

/**
 * Relatórios exportáveis do período.
 *
 * O período é escolhido por mês inteiro, o que evita a validação de mês
 * incompleto que a API recusa; o apoio ao IR pede só o ano.
 */
@Composable
internal fun ReportsScreen(
    gateway: ReportGateway,
    currentMonth: YearMonth,
    onOpenReport: (DownloadedReport) -> Unit,
    onNotify: (String) -> Unit,
) {
    var report by remember { mutableStateOf(ReportId.EXPENSES_BY_PURPOSE) }
    var from by remember { mutableStateOf(currentMonth) }
    var to by remember { mutableStateOf(currentMonth) }
    var year by remember { mutableStateOf(currentMonth.year) }
    var format by remember { mutableStateOf(ReportFormat.XLSX) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    val tax = report == ReportId.TAX_SUPPORT
    val invertedPeriod = !tax && from > to

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SectionHeader("EXPORTAR", "Relatórios", "Baixe um arquivo para guardar ou enviar.")
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.selectableGroup()) {
                    ReportId.entries.forEach { option ->
                        FilterChip(
                            selected = option == report,
                            onClick = {
                                report = option
                                message = null
                                if (format !in option.formats) format = ReportFormat.XLSX
                            },
                            label = { Text(option.label) },
                        )
                    }
                }
                Text(
                    report.description,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
                if (tax) {
                    Stepper("Ano", year.toString(), "Ano anterior", "Próximo ano",
                        onPrevious = { if (year > 2000) year-- },
                        onNext = { if (year < currentMonth.year) year++ })
                } else {
                    MonthRange("De", from, { from = it })
                    MonthRange("Até", to, { to = it })
                }
                if (invertedPeriod) {
                    Text(
                        "O mês inicial precisa vir antes do final.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Text("Formato", style = MaterialTheme.typography.labelLarge)
                ChipRow(report.formats, format, { format = it }, ReportFormat::label)
                if (tax) Text(TAX_NOTICE, style = MaterialTheme.typography.bodySmall)
                Button(
                    enabled = !busy && !invertedPeriod,
                    onClick = {
                        busy = true
                        message = null
                        val start = if (tax) "$year-01-01" else from.firstDay()
                        val end = if (tax) "$year-12-31" else to.lastDay()
                        scope.launch {
                            runCatching { gateway.downloadReport(report, start, end, format) }
                                .onSuccess {
                                    busy = false
                                    onNotify("${it.fileName} pronto para compartilhar.")
                                    onOpenReport(it)
                                }
                                .onFailure {
                                    busy = false
                                    message = if ((it as? ApiException)?.code == "PREMIUM_REQUIRED") {
                                        "Este relatório faz parte do plano pago."
                                    } else {
                                        describeFailure(it, "Não foi possível gerar o relatório.")
                                    }
                                }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(TouchTarget),
                ) { Text(if (busy) "Gerando…" else "Baixar ${format.extension.uppercase()}") }
            }
        }
        message?.let { ErrorCard(it) }
    }
}

@Composable
private fun MonthRange(label: String, month: YearMonth, onChange: (YearMonth) -> Unit) {
    Stepper(label, month.label(), "Mês anterior", "Próximo mês",
        onPrevious = { onChange(month.previous()) },
        onNext = { onChange(month.next()) })
}

@Composable
private fun Stepper(
    label: String,
    value: String,
    previousDescription: String,
    nextDescription: String,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onPrevious, modifier = Modifier.height(TouchTarget)) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = previousDescription)
            }
            Text(value, fontWeight = FontWeight.Bold)
            IconButton(onClick = onNext, modifier = Modifier.height(TouchTarget)) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = nextDescription)
            }
        }
    }
}
