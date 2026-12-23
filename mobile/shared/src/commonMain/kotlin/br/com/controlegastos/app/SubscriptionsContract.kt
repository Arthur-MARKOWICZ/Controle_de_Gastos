package br.com.controlegastos.app

/** Assinaturas e contas a pagar (ADR-0043). Datas em `YYYY-MM-DD`. */
data class PriceIncreaseView(val previousAmount: Money, val newAmount: Money)

data class SubscriptionView(
    val id: String,
    val envelopeId: String,
    val envelopeName: String,
    val description: String?,
    val amount: Money,
    val dayOfMonth: Int,
    val active: Boolean,
    val nextDueDate: String?,
    val priceIncrease: PriceIncreaseView?,
)

data class SubscriptionsView(val monthlyTotal: Money, val items: List<SubscriptionView>)

data class SubscriptionSuggestionView(
    val envelopeId: String,
    val envelopeName: String,
    val description: String,
    val amount: Money,
    val dayOfMonth: Int,
)

enum class BillStatus(val label: String) {
    PAID("Paga"), PENDING("Pendente"), SKIPPED("Pulada"), SCHEDULED("Prevista")
}

data class BillView(
    val date: String,
    val title: String,
    val envelopeId: String,
    val envelopeName: String,
    val amount: Money,
    val status: BillStatus,
)

interface SubscriptionsGateway {
    suspend fun loadSubscriptions(): SubscriptionsView
    suspend fun listSubscriptionSuggestions(): List<SubscriptionSuggestionView>
    suspend fun acceptSuggestion(envelopeId: String, description: String, amount: Money, dayOfMonth: Int)
    suspend fun dismissSuggestion(envelopeId: String, description: String)
    suspend fun loadBills(month: YearMonth): List<BillView>
}
