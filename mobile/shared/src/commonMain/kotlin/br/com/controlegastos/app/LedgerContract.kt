package br.com.controlegastos.app

enum class LedgerKind(val api: String, val label: String) {
    EXPENSE("EXPENSE", "Gasto"),
    CONTRIBUTION("CONTRIBUTION", "Aporte"),
    ;

    companion object {
        fun fromApiOrNull(api: String): LedgerKind? = entries.firstOrNull { it.api == api }
    }
}

data class IncomeView(
    val amount: Money,
    val effectiveFrom: String,
    val changedAt: String,
)

data class FinancialDashboard(
    val income: IncomeView?,
    val allocated: Money,
    val unallocated: Money,
    val usagePct: Double,
    val envelopes: List<EnvelopeView>,
)

data class LedgerEntryView(
    val id: String,
    val envelopeId: String,
    val kind: LedgerKind,
    val amount: Money,
    val occurredAt: String,
    val description: String?,
    val targetJustReached: Boolean = false,
    val deletedAt: String? = null,
    /** `202`: o gasto ficou pendente de aprovação do proprietário e ainda não está no ledger (ADR-0041). */
    val pendingApproval: Boolean = false,
    val currency: EnvelopeCurrency = EnvelopeCurrency.BRL,
)

data class HistoryItemView(
    val entry: LedgerEntryView,
    val envelopeName: String,
    val purpose: String,
    val role: EnvelopeRole,
) {
    val isOwner: Boolean get() = role == EnvelopeRole.OWNER
}

/** Soma em uma moeda diferente de BRL, que nunca entra nos totais em reais. */
data class CurrencyTotalView(val currency: EnvelopeCurrency, val amount: Money) {
    fun format(): String = amount.format(currency)
}

data class HistoryPageView(
    val items: List<HistoryItemView>,
    val page: Int,
    val hasNext: Boolean,
    /** Soma dos gastos ativos que atendem aos filtros, em todas as páginas. */
    val matchedTotal: Money = Money(0),
    val foreignTotals: List<CurrencyTotalView> = emptyList(),
)

/** Item do feed `GET /timeline`; `type` é o nome cru da API (tipos futuros viram "Evento"). */
data class TimelineItemView(
    val id: String,
    val type: String,
    val occurredAt: String,
    val amount: Money?,
    val description: String?,
    val summary: String?,
    val currency: EnvelopeCurrency = EnvelopeCurrency.BRL,
)

/** Página do feed por cursor; `totals` da API é ignorado na v1. */
data class TimelinePageView(val items: List<TimelineItemView>, val nextCursor: String?)

/** Filtros opcionais do histórico; termo vazio e verba nula não filtram. */
data class HistoryFilter(
    val query: String = "",
    val envelopeId: String? = null,
) {
    val isActive: Boolean get() = query.isNotBlank() || envelopeId != null
}

data class PurposeTotalView(val purpose: String, val amount: Money)

data class MonthlyTotalView(val month: String, val amount: Money)

data class HistorySummaryView(
    val income: Money,
    val expenses: Money,
    val applied: Money,
    val netBalance: Money,
    val accumulatedBalance: Money,
    val monthlyTotals: List<MonthlyTotalView>,
    val purposeTotals: List<PurposeTotalView>,
    val foreignTotals: List<CurrencyTotalView> = emptyList(),
)

data class LedgerEntryRevisionView(
    val id: String,
    val action: String,
    val previousAmount: Money,
    val previousDescription: String?,
    val previousEnvelopeId: String,
    val changedAt: String,
    val currency: EnvelopeCurrency = EnvelopeCurrency.BRL,
)

data class LedgerEntryRevisionPageView(
    val items: List<LedgerEntryRevisionView>,
    val hasNext: Boolean,
)

/** Lançamento novo. `occurredAt` é `YYYY-MM-DD` e não pode ser futuro. */
data class NewLedgerEntry(
    val kind: LedgerKind,
    val amount: Money,
    val occurredAt: String,
    val description: String? = null,
    /** Moeda da verba; a API recusa outra. */
    val currency: EnvelopeCurrency = EnvelopeCurrency.BRL,
)

/**
 * Edição de lançamento. A data é imutável no backend: enviá-la devolve 400,
 * então ela não faz parte deste tipo.
 */
data class LedgerEntryEdit(
    val envelopeId: String,
    val amount: Money,
    val description: String?,
    val currency: EnvelopeCurrency = EnvelopeCurrency.BRL,
)

interface LedgerGateway {
    suspend fun loadDashboard(month: YearMonth?): FinancialDashboard
    suspend fun listEntries(envelopeId: String, month: YearMonth?): List<LedgerEntryView>
    suspend fun createEntry(envelopeId: String, entry: NewLedgerEntry): LedgerEntryView
    suspend fun loadHistory(
        from: String,
        to: String,
        page: Int,
        includeDeleted: Boolean,
        filter: HistoryFilter = HistoryFilter(),
        size: Int = 20,
    ): HistoryPageView
    suspend fun loadHistorySummary(from: String, to: String): HistorySummaryView
    suspend fun loadTimeline(
        from: String,
        to: String,
        types: List<String> = emptyList(),
        q: String = "",
        cursor: String? = null,
        size: Int = 20,
    ): TimelinePageView
    suspend fun updateEntry(id: String, edit: LedgerEntryEdit): LedgerEntryView
    suspend fun deleteEntry(id: String)
    suspend fun listEntryRevisions(id: String, page: Int = 0): LedgerEntryRevisionPageView
    suspend fun loadExpenseSuggestions(): ExpenseSuggestions
}

interface IncomeGateway {
    suspend fun loadIncome(month: YearMonth?): IncomeView?
    suspend fun saveIncome(amount: Money): IncomeView
    suspend fun loadIncomeHistory(page: Int): IncomeHistoryPageView
}

data class IncomeHistoryItemView(
    val id: String,
    val amount: Money,
    val effectiveFrom: String,
    val changedAt: String,
)

data class IncomeHistoryPageView(
    val items: List<IncomeHistoryItemView>,
    val page: Int,
    val hasNext: Boolean,
)
