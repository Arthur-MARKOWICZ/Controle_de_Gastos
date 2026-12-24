package br.com.controlegastos.app

/**
 * Contrato de investimentos (Carteira) no módulo comum (ADR-0034).
 *
 * Dinheiro segue [Money] (string decimal de duas casas na API, ADR-0006).
 * Isolado dos contratos de verbas e orçamento.
 */
interface InvestmentsGateway {
    suspend fun loadSummary(): PortfolioSummaryView
    suspend fun registerStockLot(input: NewStockLot): StockLotView
    suspend fun deleteStockLot(id: String)
    /** Muda a classe de todos os lotes do ticker (ADR-0052). */
    suspend fun changeStockAssetType(ticker: String, assetType: AssetType)
    suspend fun registerCdb(input: NewCdbPosition): CdbPositionView
    suspend fun deleteCdb(id: String)

    suspend fun listTreasuryBonds(): List<TreasuryBondView>
    suspend fun registerTreasuryPosition(input: NewTreasuryPosition)
    suspend fun deleteTreasuryPosition(id: String)
    suspend fun registerSavingsDeposit(input: NewSavingsDeposit)
    suspend fun deleteSavingsDeposit(id: String)
    suspend fun listIncomes(): List<InvestmentIncomeView>
    suspend fun registerIncome(input: NewInvestmentIncome)
    suspend fun deleteIncome(id: String)
    suspend fun compare(input: ComparisonRequest): List<ComparisonResultView>
    suspend fun loadEvolution(): List<EvolutionMonthView>

    // Importação de lotes por planilha (ADR-0049).
    suspend fun downloadStockImportTemplate(): DownloadedReport
    suspend fun previewStockImport(file: StockImportFile): List<StockImportLine>
    suspend fun confirmStockImport(lines: List<StockImportConfirmLine>): StockImportResult
}

/** Planilha escolhida no aparelho; o conteúdo só existe em memória. */
class StockImportFile(val fileName: String, val bytes: ByteArray) {
    companion object {
        /** Limite da API; a leitura no aparelho para um byte depois dele. */
        const val MAX_BYTES = 512 * 1024
    }
}

enum class StockImportStatus { NEW, DUPLICATE, REJECTED }

/** Linha rejeitada traz só a posição, a situação e o motivo. */
data class StockImportLine(
    val row: Int,
    val status: StockImportStatus,
    val reason: String?,
    val ticker: String?,
    val quantity: Long?,
    val unitPrice: Money?,
    val purchaseDate: String?,
    val assetType: AssetType?,
)

data class StockImportConfirmLine(
    val ticker: String,
    val quantity: Long,
    val unitPrice: Money,
    val purchaseDate: String,
    val assetType: AssetType,
    val acceptDuplicate: Boolean,
    /** Só conta para o casamento de duplicados; a API nunca a cria. */
    val matchOnly: Boolean = false,
)

data class StockImportResult(val created: Int, val skipped: Int)

enum class AssetType(val label: String) {
    STOCK("Ação"),
    FII("FII"),
    FIAGRO("Fiagro"),
}

enum class FixedIncomeProduct { CDB, LCI, LCA }

enum class TreasuryType(val label: String) {
    PREFIXED("Tesouro Prefixado"),
    SELIC("Tesouro Selic"),
    IPCA("Tesouro IPCA+"),
}

enum class IncomeType(val label: String) {
    DIVIDEND("Dividendo"),
    JCP("JCP"),
    FII_INCOME("Rendimento de FII/Fiagro"),
    AMORTIZATION("Amortização"),
}

enum class ComparisonProduct(val label: String) {
    CDB("CDB"),
    LCI("LCI"),
    LCA("LCA"),
    SAVINGS("Poupança"),
}

/** Estimativa para resgate hoje. */
data class NetEstimate(val iof: Money, val incomeTax: Money, val netValue: Money)

data class TreasuryBondView(
    val type: TreasuryType,
    val maturityDate: String,
    val unitPrice: Money,
    val priceDate: String,
)

data class TreasuryPositionView(
    val id: String,
    val type: TreasuryType,
    val maturityDate: String,
    val quantity: String,
    val unitPrice: Money,
    val cost: Money,
    val purchaseDate: String,
    val currentValue: Money?,
    val priceDate: String?,
    val pnl: Money?,
    val net: NetEstimate?,
)

data class SavingsDepositView(
    val id: String,
    val amount: Money,
    val depositDate: String,
    val balance: Money,
    val net: NetEstimate?,
)

data class NewTreasuryPosition(
    val type: TreasuryType,
    val maturityDate: String,
    /** Duas casas, como a API exige ("2.00"). */
    val quantity: String,
    val unitPrice: Money,
    val purchaseDate: String,
)

data class NewSavingsDeposit(val amount: Money, val depositDate: String)

data class NewInvestmentIncome(
    val ticker: String,
    val type: IncomeType,
    val paymentDate: String,
    val grossAmount: Money,
)

data class InvestmentIncomeView(
    val id: String,
    val ticker: String,
    val type: IncomeType,
    val paymentDate: String,
    val grossAmount: Money,
    val incomeTax: Money?,
    val netAmount: Money?,
)

data class ComparisonItem(
    val product: ComparisonProduct,
    val indexer: CdbIndexer = CdbIndexer.PREFIXED,
    val annualRate: String? = null,
    val cdiPercent: String? = null,
)

data class ComparisonRequest(val amount: Money, val days: Int, val items: List<ComparisonItem>)

data class ComparisonResultView(
    val product: ComparisonProduct,
    val grossValue: Money,
    val iof: Money,
    val incomeTax: Money,
    val netValue: Money,
)

data class ClassValue(val cost: Money, val current: Money)

data class EvolutionMonthView(
    /** `AAAA-MM`. */
    val month: String,
    val complete: Boolean,
    val fixedIncome: ClassValue,
    val treasury: ClassValue,
    val savings: ClassValue,
    val stocks: ClassValue,
    val fiis: ClassValue,
    val fiagros: ClassValue,
)

data class PortfolioSummaryView(
    val complete: Boolean,
    val totalCost: Money,
    val totalCurrent: Money,
    val totalPnl: Money,
    val stocks: List<PortfolioStockPositionView>,
    val cdbs: List<PortfolioCdbPositionView>,
    val fiis: List<PortfolioStockPositionView> = emptyList(),
    val treasuries: List<TreasuryPositionView> = emptyList(),
    val savings: List<SavingsDepositView> = emptyList(),
    /** Nulo sem acesso premium. */
    val totalNet: Money? = null,
    val totalIncome: Money = Money(0),
    val fiagros: List<PortfolioStockPositionView> = emptyList(),
)

data class PortfolioStockPositionView(
    val ticker: String,
    val quantity: Long,
    val averagePrice: Money,
    val acquisitionCost: Money,
    val currentValue: Money?,
    val pnl: Money?,
    /** Data da cotação já formatada (dd/MM/yyyy, America/Sao_Paulo); nula sem cotação. */
    val quotedOn: String? = null,
    val lots: List<PortfolioStockLotDetailView>,
)

data class PortfolioStockLotDetailView(
    val id: String,
    val quantity: Long,
    val unitPrice: Money,
    val acquisitionCost: Money,
    val purchaseDate: String,
    val currentValue: Money?,
    val pnl: Money?,
)

/** Indexador do CDB (ADR-0039). */
enum class CdbIndexer { PREFIXED, CDI }

data class PortfolioCdbPositionView(
    val id: String,
    val principal: Money,
    val indexer: CdbIndexer,
    /** Percentual do CDI ("110.00"); nulo no prefixado. */
    val cdiPercent: String?,
    val estimatedValue: Money,
    val pnl: Money,
    val product: FixedIncomeProduct = FixedIncomeProduct.CDB,
    val net: NetEstimate? = null,
)

data class NewStockLot(
    val ticker: String,
    val quantity: Long,
    val unitPrice: Money,
    val purchaseDate: String,
    val assetType: AssetType = AssetType.STOCK,
)

data class StockLotView(
    val id: String,
    val ticker: String,
    val quantity: Long,
    val unitPrice: Money,
    val acquisitionCost: Money,
    val purchaseDate: String,
    val createdAt: String,
    val currentValue: Money?,
)

/** Prefixado envia [annualRate] (decimal, "0.1250"); CDI envia [cdiPercent] (percentual, "110.00"). */
data class NewCdbPosition(
    val principal: Money,
    val indexer: CdbIndexer = CdbIndexer.PREFIXED,
    val annualRate: String? = null,
    val cdiPercent: String? = null,
    val startDate: String,
    val maturityDate: String,
    val product: FixedIncomeProduct = FixedIncomeProduct.CDB,
)

data class CdbPositionView(
    val id: String,
    val principal: Money,
    val indexer: CdbIndexer,
    val annualRate: String?,
    val cdiPercent: String?,
    val startDate: String,
    val maturityDate: String,
    val estimatedValue: Money,
    val createdAt: String,
)
