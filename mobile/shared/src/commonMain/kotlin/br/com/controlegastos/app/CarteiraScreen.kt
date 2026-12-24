package br.com.controlegastos.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private sealed interface PortfolioDeleteTarget {
    val label: String

    data class StockLot(val id: String, override val label: String) : PortfolioDeleteTarget
    data class Cdb(val id: String, override val label: String) : PortfolioDeleteTarget
    data class Treasury(val id: String, override val label: String) : PortfolioDeleteTarget
    data class Savings(val id: String, override val label: String) : PortfolioDeleteTarget
    data class Income(val id: String, override val label: String) : PortfolioDeleteTarget
}

/**
 * Hub de Carteira no app mobile (ADR-0034).
 *
 * Isolado do orçamento mensal: lê apenas `/api/v1/investments/summary` e
 * cadastra/exclui posições da carteira do próprio usuário autenticado.
 */
@Composable
internal fun CarteiraScreen(
    gateway: InvestmentsGateway,
    onNotify: (String) -> Unit = {},
    onOpenReport: (DownloadedReport) -> Unit = {},
    /** Abre o seletor do sistema; só chama de volta se um arquivo for escolhido. */
    onPickSpreadsheet: ((StockImportFile) -> Unit) -> Unit = {},
) {
    var showImport by remember { mutableStateOf(false) }
    var summary by remember { mutableStateOf<PortfolioSummaryView?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var showStockDialog by remember { mutableStateOf(false) }
    var showCdbDialog by remember { mutableStateOf(false) }
    var productDialog by remember { mutableStateOf<ProductDialog?>(null) }
    var deleteTarget by remember { mutableStateOf<PortfolioDeleteTarget?>(null) }
    var classTarget by remember { mutableStateOf<Pair<String, AssetType>?>(null) }
    var incomes by remember { mutableStateOf<List<InvestmentIncomeView>?>(null) }
    var incomesError by remember { mutableStateOf<String?>(null) }
    var evolution by remember { mutableStateOf<List<EvolutionMonthView>?>(null) }
    var evolutionError by remember { mutableStateOf<String?>(null) }
    val comparison = remember { ComparisonState() }
    val scope = rememberCoroutineScope()

    fun reload() = scope.launch {
        loading = true
        error = null
        runCatching { gateway.loadSummary() }
            .onSuccess { summary = it }
            .onFailure { error = describeFailure(it, "Não foi possível carregar sua carteira.") }
        loading = false
    }

    fun reloadIncomes() = scope.launch {
        runCatching { gateway.listIncomes() }
            .onSuccess {
                incomes = it
                incomesError = null
            }
            .onFailure { incomesError = describeFailure(it, "Não foi possível carregar os proventos.") }
    }

    LaunchedEffect(gateway) {
        reload()
        reloadIncomes()
        runCatching { gateway.loadEvolution() }
            .onSuccess { evolution = it }
            .onFailure {
                evolutionError = describePremium(it, "A evolução patrimonial", "Não foi possível carregar a evolução.")
            }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SectionHeader(
                overline = "PATRIMÔNIO PRÓPRIO",
                title = "Carteira",
                description = "Seus investimentos separados do orçamento mensal.",
            )
        }
        item {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { showStockDialog = true },
                    modifier = Modifier.height(TouchTarget),
                ) { Text("Cadastrar ação") }
                OutlinedButton(
                    onClick = { showCdbDialog = true },
                    modifier = Modifier.height(TouchTarget),
                ) { Text("Cadastrar CDB") }
                ProductButtons { productDialog = it }
                OutlinedButton(
                    onClick = { showImport = true },
                    modifier = Modifier.height(TouchTarget),
                ) { Text("Importar") }
            }
        }

        when {
            error != null -> item { ErrorCard(error!!) { reload() } }
            loading && summary == null -> item { LoadingBox("Carregando carteira", Modifier.fillMaxWidth()) }
            summary != null && summary!!.isEmpty() -> {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(
                            Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text("Ainda não há posições cadastradas", fontWeight = FontWeight.Bold)
                            Text(
                                "Comece cadastrando um lote de ação B3 ou um CDB (prefixado ou % do CDI). " +
                                    "Esses registros não criam lançamentos nas suas verbas.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                            OutlinedButton(
                                onClick = { showImport = true },
                                modifier = Modifier.height(TouchTarget),
                            ) { Text("Importar") }
                        }
                    }
                }
            }
            summary != null -> {
                val data = summary!!
                if (!data.complete) {
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                            Text(
                                "Resumo parcial: uma ou mais posições ainda não têm cotação ou preço disponível.",
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                            )
                        }
                    }
                }
                item { PortfolioTotalsCard(data) }

                listOf(
                    Triple("Ações", AssetType.STOCK, data.stocks),
                    Triple("FIIs", AssetType.FII, data.fiis),
                    Triple("Fiagros", AssetType.FIAGRO, data.fiagros),
                ).forEach { (title, type, positions) ->
                    quotedPositions(
                        title = title,
                        unit = if (type == AssetType.STOCK) "ações" else "cotas",
                        positions = positions,
                        onChangeClass = { classTarget = it to type },
                        onDelete = { deleteTarget = it },
                    )
                }

                if (data.cdbs.isNotEmpty()) {
                    item {
                        Column {
                            Text(
                                "CDBs",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                "Inclui LCI e LCA. Valor bruto estimado.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    items(data.cdbs, key = PortfolioCdbPositionView::id) { cdb ->
                        CdbPositionCard(cdb) {
                            deleteTarget = PortfolioDeleteTarget.Cdb(
                                id = cdb.id,
                                label = "o ${cdb.product.name} de ${cdb.principal.toBrl()}",
                            )
                        }
                    }
                }
                treasuryAndSavings(data) { deleteTarget = it }
            }
        }
        incomeSection(incomes, incomesError) { deleteTarget = it }
        evolutionSection(evolution, evolutionError)
        comparisonSection(comparison, gateway, scope)
    }

    if (showImport) {
        ImportStocksDialog(
            gateway = gateway,
            onOpenReport = onOpenReport,
            onPickSpreadsheet = onPickSpreadsheet,
            onDismiss = { showImport = false },
            onSaved = { message ->
                showImport = false
                onNotify(message)
                reload()
            },
        )
    }

    productDialog?.let { dialog ->
        ProductFormDialog(
            dialog = dialog,
            gateway = gateway,
            onDismiss = { productDialog = null },
            onSaved = { message ->
                productDialog = null
                onNotify(message)
                reload()
                reloadIncomes()
            },
        )
    }

    if (showStockDialog) {
        RegisterStockDialog(
            gateway = gateway,
            onDismiss = { showStockDialog = false },
            onSaved = {
                showStockDialog = false
                onNotify("Lote de ação cadastrado.")
                reload()
            },
        )
    }

    if (showCdbDialog) {
        RegisterCdbDialog(
            gateway = gateway,
            onDismiss = { showCdbDialog = false },
            onSaved = {
                showCdbDialog = false
                onNotify("CDB cadastrado.")
                reload()
            },
        )
    }

    classTarget?.let { (ticker, current) ->
        ChangeClassDialog(
            gateway = gateway,
            ticker = ticker,
            current = current,
            onDismiss = { classTarget = null },
            onSaved = { chosen ->
                classTarget = null
                onNotify("$ticker agora está como ${chosen.label}.")
                reload()
            },
        )
    }

    deleteTarget?.let { target ->
        ConfirmDialog(
            title = "Excluir posição",
            message = "Tem certeza que deseja excluir ${target.label}? Esta ação não pode ser desfeita.",
            confirmLabel = "Excluir",
            destructive = true,
            onDismiss = { deleteTarget = null },
            onConfirm = {
                deleteTarget = null
                scope.launch {
                    runCatching {
                        when (target) {
                            is PortfolioDeleteTarget.StockLot -> gateway.deleteStockLot(target.id)
                            is PortfolioDeleteTarget.Cdb -> gateway.deleteCdb(target.id)
                            is PortfolioDeleteTarget.Treasury -> gateway.deleteTreasuryPosition(target.id)
                            is PortfolioDeleteTarget.Savings -> gateway.deleteSavingsDeposit(target.id)
                            is PortfolioDeleteTarget.Income -> gateway.deleteIncome(target.id)
                        }
                    }
                        .onSuccess {
                            onNotify("Posição excluída.")
                            reload()
                            reloadIncomes()
                        }
                        .onFailure { error = describeFailure(it, "Não foi possível excluir a posição.") }
                }
            },
        )
    }
}

@Composable
private fun PortfolioTotalsCard(summary: PortfolioSummaryView) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TotalRow("Custo total", summary.totalCost.toBrl())
            TotalRow(if (summary.complete) "Valor atual" else "Valor atual (parcial)", summary.totalCurrent.toBrl())
            TotalRow("Resultado (P&L)", summary.totalPnl.toBrl())
            summary.totalNet?.let { TotalRow("Líquido estimado", it.toBrl()) }
            if (summary.totalIncome.cents != 0L) TotalRow("Proventos recebidos", summary.totalIncome.toBrl())
            if (summary.totalNet == null) NetUnavailable()
        }
    }
}

@Composable
internal fun TotalRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        Text(value, fontWeight = FontWeight.Bold)
    }
}

private fun PortfolioSummaryView.isEmpty() =
    stocks.isEmpty() && cdbs.isEmpty() && fiis.isEmpty() && fiagros.isEmpty() && treasuries.isEmpty() && savings.isEmpty()

private fun LazyListScope.quotedPositions(
    title: String,
    unit: String,
    positions: List<PortfolioStockPositionView>,
    onChangeClass: (ticker: String) -> Unit,
    onDelete: (PortfolioDeleteTarget) -> Unit,
) {
    if (positions.isEmpty()) return
    item { SectionTitle(title, "Cotações atualizadas só ao fim do pregão, não em tempo real.") }
    items(positions, key = { "$title-${it.ticker}" }) { stock ->
        StockPositionCard(stock, unit, { onChangeClass(stock.ticker) }) { lot ->
            onDelete(
                PortfolioDeleteTarget.StockLot(
                    id = lot.id,
                    label = "o lote de ${stock.ticker} (${lot.quantity} em ${lot.purchaseDate})",
                ),
            )
        }
    }
}

private fun LazyListScope.treasuryAndSavings(data: PortfolioSummaryView, onDelete: (PortfolioDeleteTarget) -> Unit) {
    if (data.treasuries.isNotEmpty()) {
        item { SectionTitle("Tesouro Direto", "Preço de resgate do Tesouro. Valores de estimativa.") }
        items(data.treasuries, key = { "tesouro-${it.id}" }) { bond ->
            val name = "${bond.type.label} ${bond.maturityDate.take(4)}"
            PositionCard(
                title = name,
                subtitle = "${bond.quantity.replace('.', ',')} un. · comprado em ${brDate(bond.purchaseDate)}",
                deleteLabel = "Excluir título",
                onDelete = { onDelete(PortfolioDeleteTarget.Treasury(bond.id, "a posição $name")) },
            ) {
                bond.priceDate?.let { TotalRow("Preço de", brDate(it)) }
                TotalRow("Custo", bond.cost.toBrl())
                TotalRow("Valor atual", bond.currentValue?.toBrl() ?: "Sem preço")
                TotalRow("Resultado", bond.pnl?.toBrl() ?: "Sem preço")
                NetRows(bond.net)
                if (data.totalNet == null) NetUnavailable()
            }
        }
    }
    if (data.savings.isNotEmpty()) {
        item { SectionTitle("Poupança", "Saldo estimado, creditado no aniversário. Isenta de IR.") }
        items(data.savings, key = { "poupanca-${it.id}" }) { deposit ->
            PositionCard(
                title = "Depósito em ${brDate(deposit.depositDate)}",
                deleteLabel = "Excluir depósito",
                onDelete = {
                    onDelete(PortfolioDeleteTarget.Savings(deposit.id, "o depósito de ${deposit.amount.toBrl()}"))
                },
            ) {
                TotalRow("Depositado", deposit.amount.toBrl())
                TotalRow("Saldo", deposit.balance.toBrl())
                NetRows(deposit.net)
            }
        }
    }
}

private fun LazyListScope.incomeSection(
    incomes: List<InvestmentIncomeView>?,
    error: String?,
    onDelete: (PortfolioDeleteTarget) -> Unit,
) {
    item { SectionTitle("Proventos", error ?: "Lançados à mão. Imposto e líquido são estimativas.") }
    if (incomes == null) {
        if (error == null) item { LoadingBox("Carregando proventos", Modifier.fillMaxWidth()) }
        return
    }
    if (incomes.isEmpty()) {
        item { Text("Nenhum provento registrado.", style = MaterialTheme.typography.bodySmall) }
    }
    items(incomes, key = { "provento-${it.id}" }) { income ->
        PositionCard(
            title = income.ticker,
            subtitle = "${income.type.label} · pago em ${brDate(income.paymentDate)}",
            deleteLabel = "Excluir provento",
            onDelete = { onDelete(PortfolioDeleteTarget.Income(income.id, "o provento de ${income.ticker}")) },
        ) {
            TotalRow("Bruto", income.grossAmount.toBrl())
            if (income.netAmount == null) {
                NetUnavailable()
            } else {
                income.incomeTax?.let { TotalRow("IR estimado", it.toBrl()) }
                TotalRow("Líquido estimado", income.netAmount.toBrl())
            }
        }
    }
}

@Composable
private fun StockPositionCard(
    stock: PortfolioStockPositionView,
    unit: String,
    onChangeClass: () -> Unit,
    onDeleteLot: (PortfolioStockLotDetailView) -> Unit,
) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stock.ticker, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "${stock.quantity} $unit · PM ${stock.averagePrice.toBrl()}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            TextButton(
                onClick = onChangeClass,
                modifier = Modifier.height(TouchTarget)
                    .semantics { contentDescription = "Alterar classe de ${stock.ticker}" },
            ) { Text("Alterar classe") }
            TotalRow("Custo de aquisição", stock.acquisitionCost.toBrl())
            TotalRow("Valor atual", stock.currentValue?.toBrl() ?: "Sem cotação")
            stock.quotedOn?.let { date ->
                Text(
                    "Cotado em $date",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            TotalRow("Resultado", stock.pnl?.toBrl() ?: "Sem cotação")
            stock.lots.forEach { lot ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "${lot.purchaseDate} · ${lot.quantity} × ${lot.unitPrice.toBrl()}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(
                        onClick = { onDeleteLot(lot) },
                        modifier = Modifier.height(TouchTarget),
                    ) { Text("Excluir lote") }
                }
            }
        }
    }
}

@Composable
private fun CdbPositionCard(
    cdb: PortfolioCdbPositionView,
    onDelete: () -> Unit,
) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text("${cdb.product.name} ${cdbIndexerLabel(cdb.indexer, cdb.cdiPercent)}", fontWeight = FontWeight.Bold)
                    Text(
                        "Estimado",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                TextButton(onClick = onDelete, modifier = Modifier.height(TouchTarget)) {
                    Text("Excluir ${cdb.product.name}")
                }
            }
            TotalRow("Principal aplicado", cdb.principal.toBrl())
            TotalRow("Valor estimado", cdb.estimatedValue.toBrl())
            TotalRow("Resultado estimado", cdb.pnl.toBrl())
            NetRows(cdb.net)
        }
    }
}

@Composable
private fun RegisterStockDialog(
    gateway: InvestmentsGateway,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    var assetType by remember { mutableStateOf(AssetType.STOCK) }
    var ticker by remember { mutableStateOf("") }
    var quantityText by remember { mutableStateOf("") }
    var unitPriceDigits by remember { mutableStateOf("") }
    var purchaseDate by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    FormDialog(
        title = "Cadastrar ação",
        scrollable = true,
        confirmLabel = "Salvar ação",
        busy = busy,
        message = message,
        onDismiss = onDismiss,
        onConfirm = {
            val qty = quantityText.trim().toLongOrNull()
            val price = AmountInput.toMoney(unitPriceDigits)
            when {
                ticker.isBlank() -> message = "Informe o ticker B3."
                qty == null || qty <= 0 -> message = "Informe uma quantidade inteira positiva."
                price.cents <= 0 -> message = "Informe um preço unitário maior que zero."
                purchaseDate.isBlank() -> message = "Informe a data de compra (AAAA-MM-DD)."
                else -> scope.launch {
                    busy = true
                    message = null
                    runCatching {
                        gateway.registerStockLot(
                            NewStockLot(
                                ticker = ticker.trim().uppercase(),
                                quantity = qty,
                                unitPrice = price,
                                purchaseDate = purchaseDate.trim(),
                                assetType = assetType,
                            ),
                        )
                    }
                        .onSuccess { onSaved() }
                        .onFailure { message = describeFailure(it, "Não foi possível cadastrar o lote de ação.") }
                    busy = false
                }
            }
        },
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AssetType.entries.forEach { option ->
                IndexerChoice(option.label, assetType == option, !busy) { assetType = option }
            }
        }
        OutlinedTextField(
            value = ticker,
            onValueChange = { ticker = it },
            label = { Text("Ticker B3") },
            singleLine = true,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = quantityText,
            onValueChange = { quantityText = it.filter(Char::isDigit) },
            label = { Text("Quantidade") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        )
        AmountField(
            digits = unitPriceDigits,
            onDigitsChange = { unitPriceDigits = it },
            label = "Preço unitário",
            enabled = !busy,
        )
        OutlinedTextField(
            value = purchaseDate,
            onValueChange = { purchaseDate = it },
            label = { Text("Data de compra") },
            supportingText = { Text("Formato AAAA-MM-DD") },
            singleLine = true,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ChangeClassDialog(
    gateway: InvestmentsGateway,
    ticker: String,
    current: AssetType,
    onDismiss: () -> Unit,
    onSaved: (AssetType) -> Unit,
) {
    var chosen by remember { mutableStateOf(current) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    FormDialog(
        title = "Classe de $ticker",
        confirmLabel = "Salvar classe",
        busy = busy,
        message = message,
        onDismiss = onDismiss,
        onConfirm = {
            scope.launch {
                busy = true
                message = null
                runCatching { gateway.changeStockAssetType(ticker, chosen) }
                    .onSuccess { onSaved(chosen) }
                    .onFailure { message = describeFailure(it, "Não foi possível alterar a classe do ativo.") }
                busy = false
            }
        },
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AssetType.entries.forEach { option ->
                IndexerChoice(option.label, chosen == option, !busy) { chosen = option }
            }
        }
    }
}

@Composable
private fun RegisterCdbDialog(
    gateway: InvestmentsGateway,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    var product by remember { mutableStateOf(FixedIncomeProduct.CDB) }
    var principalDigits by remember { mutableStateOf("") }
    var indexer by remember { mutableStateOf(CdbIndexer.PREFIXED) }
    var annualRate by remember { mutableStateOf("") }
    var cdiPercent by remember { mutableStateOf("") }
    var startDate by remember { mutableStateOf("") }
    var maturityDate by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    FormDialog(
        title = "Cadastrar CDB",
        scrollable = true,
        confirmLabel = "Salvar CDB",
        busy = busy,
        message = message,
        onDismiss = onDismiss,
        onConfirm = {
            val principal = AmountInput.toMoney(principalDigits)
            val annualRateDecimal = parseAnnualRatePercentToDecimal(annualRate)
            val cdiPercentDecimal = parseCdiPercent(cdiPercent)
            when {
                principal.cents <= 0 -> message = "Informe um valor aplicado maior que zero."
                indexer == CdbIndexer.PREFIXED && annualRateDecimal == null ->
                    message = "Informe uma taxa anual válida em percentual (ex.: 12,50)."
                indexer == CdbIndexer.CDI && cdiPercentDecimal == null ->
                    message = "Informe um percentual do CDI válido, de 0,01 a 300 (ex.: 110)."
                startDate.isBlank() || maturityDate.isBlank() -> message = "Informe as datas de início e vencimento."
                else -> scope.launch {
                    busy = true
                    message = null
                    runCatching {
                        gateway.registerCdb(
                            NewCdbPosition(
                                principal = principal,
                                indexer = indexer,
                                annualRate = if (indexer == CdbIndexer.PREFIXED) annualRateDecimal else null,
                                cdiPercent = if (indexer == CdbIndexer.CDI) cdiPercentDecimal else null,
                                startDate = startDate.trim(),
                                maturityDate = maturityDate.trim(),
                                product = product,
                            ),
                        )
                    }
                        .onSuccess { onSaved() }
                        .onFailure { message = describeFailure(it, "Não foi possível cadastrar o CDB.") }
                    busy = false
                }
            }
        },
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FixedIncomeProduct.entries.forEach { option ->
                IndexerChoice(option.name, product == option, !busy) { product = option }
            }
        }
        if (product != FixedIncomeProduct.CDB) {
            Text(
                "A data de início vale como emissão e aplicação para o imposto.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        AmountField(
            digits = principalDigits,
            onDigitsChange = { principalDigits = it },
            label = "Valor aplicado",
            enabled = !busy,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IndexerChoice("Prefixado", indexer == CdbIndexer.PREFIXED, !busy) { indexer = CdbIndexer.PREFIXED }
            IndexerChoice("Indexado ao CDI", indexer == CdbIndexer.CDI, !busy) { indexer = CdbIndexer.CDI }
        }
        if (indexer == CdbIndexer.PREFIXED) {
            OutlinedTextField(
                value = annualRate,
                onValueChange = { annualRate = it },
                label = { Text("Taxa anual (% a.a.)") },
                supportingText = { Text("Ex.: 12,50") },
                singleLine = true,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            OutlinedTextField(
                value = cdiPercent,
                onValueChange = { cdiPercent = it },
                label = { Text("% do CDI") },
                supportingText = { Text("Ex.: 110. Início a partir de 2023-01-01") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        OutlinedTextField(
            value = startDate,
            onValueChange = { startDate = it },
            label = { Text("Data de início") },
            supportingText = { Text("Formato AAAA-MM-DD") },
            singleLine = true,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = maturityDate,
            onValueChange = { maturityDate = it },
            label = { Text("Data de vencimento") },
            supportingText = { Text("Formato AAAA-MM-DD") },
            singleLine = true,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
internal fun RowScope.IndexerChoice(label: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val modifier = Modifier.weight(1f).height(TouchTarget)
    if (selected) {
        Button(onClick = onClick, enabled = enabled, modifier = modifier) { Text(label) }
    } else {
        OutlinedButton(onClick = onClick, enabled = enabled, modifier = modifier) { Text(label) }
    }
}
