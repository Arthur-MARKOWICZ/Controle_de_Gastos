package br.com.controlegastos.app

sealed interface TimelineState {
    data object Loading : TimelineState
    data class Content(
        val items: List<TimelineItemView>,
        val nextCursor: String?,
        val loadingMore: Boolean = false,
        val loadMoreError: String? = null,
    ) : TimelineState
    data object Empty : TimelineState
    data class Error(val message: String) : TimelineState
}

/**
 * Feed cronológico do período, paginado por cursor.
 *
 * O período vem de fora (HistoryController): quem chama usa [load] a cada
 * mudança de mês, o que descarta cursor e itens anteriores.
 */
class TimelineController(private val gateway: LedgerGateway) {
    var state: TimelineState = TimelineState.Loading
        private set

    /** Última falha, para a casca distinguir sessão expirada de erro comum. */
    var lastFailure: Throwable? = null
        private set

    private var from = ""
    private var to = ""
    private var generation = 0

    suspend fun load(from: String, to: String) {
        this.from = from
        this.to = to
        val mine = ++generation
        state = TimelineState.Loading
        lastFailure = null
        try {
            val page = gateway.loadTimeline(from, to)
            if (mine != generation) return
            state = if (page.items.isEmpty()) {
                TimelineState.Empty
            } else {
                TimelineState.Content(page.items.distinctBy { it.id }, page.nextCursor)
            }
        } catch (failure: Throwable) {
            if (mine != generation) return
            lastFailure = failure
            state = TimelineState.Error(describeFailure(failure, "Não foi possível carregar a linha do tempo."))
        }
    }

    suspend fun retry() = load(from, to)

    suspend fun loadMore() {
        val content = state as? TimelineState.Content ?: return
        val cursor = content.nextCursor ?: return
        if (content.loadingMore) return
        val mine = generation
        state = content.copy(loadingMore = true, loadMoreError = null)
        try {
            val page = gateway.loadTimeline(from, to, cursor = cursor)
            if (mine != generation) return
            val known = content.items.mapTo(HashSet()) { it.id }
            state = TimelineState.Content(
                items = content.items + page.items.filter { known.add(it.id) },
                nextCursor = page.nextCursor,
            )
        } catch (failure: Throwable) {
            if (mine != generation) return
            lastFailure = failure
            state = content.copy(
                loadingMore = false,
                loadMoreError = describeFailure(failure, "Não foi possível carregar mais eventos."),
            )
        }
    }
}

/** Rótulo, ícone decorativo e sinal (+1 soma, -1 subtrai, 0 fora da soma) de um tipo da API. */
internal data class TimelineTypeMeta(val label: String, val icon: String, val sign: Int)

internal fun timelineTypeMeta(type: String): TimelineTypeMeta = when (type) {
    "EXPENSE" -> TimelineTypeMeta("Gasto", "↓", -1)
    "INCOME" -> TimelineTypeMeta("Renda extra", "↑", 1)
    "RECURRING_CONFIRMED" -> TimelineTypeMeta("Recorrência confirmada", "↻", -1)
    "EXPENSE_EDITED" -> TimelineTypeMeta("Gasto editado", "✎", 0)
    "EXPENSE_DELETED" -> TimelineTypeMeta("Gasto excluído", "✕", 0)
    "MONTH_CLOSING" -> TimelineTypeMeta("Mês fechado", "▣", 0)
    else -> TimelineTypeMeta("Evento", "•", 0)
}

internal data class TimelineDay(val date: String, val heading: String, val items: List<TimelineItemView>)

/** Agrupa por `occurredAt`, dia mais recente primeiro, mantendo a ordem recebida dentro do dia. */
internal fun groupTimelineByDay(items: List<TimelineItemView>, today: String): List<TimelineDay> =
    items.groupBy { it.occurredAt }
        .toList()
        .sortedByDescending { it.first }
        .map { (day, dayItems) -> TimelineDay(day, formatHistoryDayHeading(day, today), dayItems) }

private fun signed(cents: Long, sign: Int, currency: EnvelopeCurrency): String =
    "${if (sign < 0) "−" else "+"} ${Money(cents).format(currency)}"

/** Total do dia em centavos inteiros, um por moeda (reais primeiro); "—" quando nenhum item entra na soma. */
// shortcut: soma só as páginas já carregadas, parcial até "Carregar mais" acabar (a web faz igual).
internal fun timelineDayTotal(items: List<TimelineItemView>): String {
    val totals = mutableMapOf<EnvelopeCurrency, Long>()
    for (item in items) {
        val sign = timelineTypeMeta(item.type).sign
        val amount = item.amount ?: continue
        if (sign == 0) continue
        totals[item.currency] = (totals[item.currency] ?: 0L) + sign * amount.cents
    }
    if (totals.isEmpty()) return "—"
    return totals.entries
        .sortedWith(compareBy({ it.key != EnvelopeCurrency.BRL }, { it.key.name }))
        .joinToString(" · ") { (currency, total) ->
            if (total < 0) signed(-total, -1, currency) else signed(total, 1, currency)
        }
}

/** Valor do item à direita: com sinal para gasto/renda, cru para eventos, nulo sem valor. */
internal fun timelineItemAmountText(item: TimelineItemView): String? {
    val amount = item.amount ?: return null
    val sign = timelineTypeMeta(item.type).sign
    return if (sign == 0) amount.format(item.currency) else signed(amount.cents, sign, item.currency)
}
