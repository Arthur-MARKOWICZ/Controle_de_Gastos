package br.com.controlegastos.app

/** Verba pessoal ou do negócio (ADR-0049). */
enum class EnvelopeContext(val label: String) {
    PERSONAL("Pessoal"),
    BUSINESS("Negócio"),
}

/** Nulo não filtra. */
fun List<EnvelopeView>.inContext(context: EnvelopeContext?): List<EnvelopeView> =
    if (context == null) this else filter { it.context == context }

/** As que entram nos totais pessoais, conforme o modo do dono de cada uma. */
fun List<EnvelopeView>.inPersonalBudget(): List<EnvelopeView> = filter { it.countsInPersonalBudget }

enum class BusinessType(val label: String) { AUTONOMOUS("Autônomo"), MEI("MEI") }

enum class BudgetMode(val label: String) { SEPARATE("Separado do pessoal"), COMBINED("Junto com o pessoal") }

data class BusinessProfileView(val type: BusinessType, val openingDate: String?, val budgetMode: BudgetMode)

data class BusinessRevenueView(val id: String, val amount: Money, val description: String, val receivedOn: String)

/** [limit], [percent] e [remaining] são nulos sem limite (autônomo). */
data class BusinessSummaryView(
    val year: Int,
    val revenue: Money,
    val limit: Money?,
    val percent: Double?,
    val remaining: Money?,
    val law: String?,
    val checkedOn: String?,
)

data class DasView(val competence: String, val dueDate: String, val paid: Boolean)

interface BusinessGateway {
    /** Nulo sem perfil ativo. */
    suspend fun loadBusinessProfile(): BusinessProfileView?
    suspend fun saveBusinessProfile(profile: BusinessProfileView): BusinessProfileView
    suspend fun deleteBusinessProfile()
    suspend fun loadRevenues(year: Int): List<BusinessRevenueView>
    suspend fun createRevenue(amount: Money, description: String, receivedOn: String)
    suspend fun deleteRevenue(id: String)
    suspend fun loadBusinessSummary(year: Int): BusinessSummaryView
    suspend fun loadDas(): List<DasView>
    suspend fun setDasPaid(competence: String, paid: Boolean)
}
