package br.com.controlegastos.app

/** Renda extra avulsa; vale só na competência da data (ADR-0038). */
data class ExtraIncomeView(
    val id: String,
    val amount: Money,
    val description: String,
    val date: String,
    val competence: String,
)

data class ExtraIncomeListView(val entries: List<ExtraIncomeView>, val total: Money)

data class NewExtraIncome(val amount: Money, val description: String, val date: String)

interface ExtraIncomeGateway {
    suspend fun listExtraIncome(month: YearMonth): ExtraIncomeListView
    suspend fun createExtraIncome(input: NewExtraIncome): ExtraIncomeView
    suspend fun deleteExtraIncome(id: String)
}

/** @return mensagem do primeiro problema, ou `null` quando o formulário pode ser enviado. */
internal fun validateExtraIncome(amount: Money, description: String, date: String): String? = when {
    amount.cents <= 0 -> "Informe um valor positivo"
    description.isBlank() -> "Informe uma descrição"
    !isIsoDate(date) -> "Use a data no formato AAAA-MM-DD"
    else -> null
}
