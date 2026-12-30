package br.com.controlegastos.app

/** Natureza da verba, conforme `EnvelopePurpose` do backend. */
enum class EnvelopePurpose(val api: String, val label: String, val explanation: String) {
    LIMIT(
        "LIMIT",
        "Limite de gasto",
        "Teto planejado para um tipo de gasto neste mês. O saldo reinicia no valor-base a cada mês.",
    ),
    FIXED(
        "FIXED",
        "Compromisso fixo",
        "Despesa recorrente de valor previsível, como aluguel. O saldo reinicia a cada mês.",
    ),
    GOAL(
        "GOAL",
        "Meta de aporte",
        "Quanto você pretende guardar por mês. O progresso soma os aportes registrados.",
    ),
    SAVINGS_TARGET(
        "SAVINGS_TARGET",
        "Meta de acumulação",
        "Objetivo com valor-alvo. Acumula até alcançar o total definido.",
    ),
    ANNUAL_EXPENSE(
        "ANNUAL_EXPENSE",
        "Gasto anual",
        "Despesa que vence uma vez por ano e é provisionada até o vencimento.",
    ),
    TRAVEL(
        "TRAVEL",
        "Viagem",
        "Gastos de uma viagem em uma só moeda, somados até o fim dela. Não usa a renda mensal, e o " +
            "planejado é opcional e pode ser ultrapassado.",
    ),
    ;

    companion object {
        /** Propósito desconhecido cai em [LIMIT] apenas para rotular, sem inventar regra. */
        fun fromApiOrNull(api: String): EnvelopePurpose? = entries.firstOrNull { it.api == api }

        fun labelOf(api: String): String = fromApiOrNull(api)?.label ?: api
    }
}

enum class EnvelopeRole { OWNER, PARTICIPANT }

data class GoalProgressView(
    val plannedAmount: Money,
    val contributedAmount: Money,
    val remainingAmount: Money,
    val percent: Int,
)

enum class FundingMode(val api: String, val label: String) {
    MONTHLY("MONTHLY", "Reservar por mês"),
    ONE_TIME("ONE_TIME", "Reservar de uma vez"),
    ;

    companion object {
        fun fromApiOrNull(api: String): FundingMode? = entries.firstOrNull { it.api == api }
    }
}

data class AnnualExpenseView(
    val annualAmount: Money,
    val dueMonth: Int,
    val dueDay: Int,
    val fundingMode: FundingMode,
)

/** Situação da viagem, na moeda da verba; para dependente, valores e trava são nulos (ADR-0056). */
data class TravelView(
    val plannedAmount: Money?,
    val spentAmount: Money?,
    val remainingAmount: Money?,
    val exceededAmount: Money?,
    /** Datas civis `YYYY-MM-DD`, só informativas. */
    val startDate: String?,
    val endDate: String?,
    /** A API recusaria trocar a moeda: já houve lançamento, mesmo excluído, ou há gasto pendente. */
    val currencyLocked: Boolean? = null,
)

data class EnvelopeView(
    val id: String,
    val name: String,
    val purpose: String,
    val baseAmount: Money,
    val available: Money,
    val isNegative: Boolean,
    val targetAmount: Money? = null,
    val targetReachedAt: String? = null,
    val annualExpense: AnnualExpenseView? = null,
    val goalProgress: GoalProgressView? = null,
    val role: EnvelopeRole = EnvelopeRole.OWNER,
    val wealthAllocation: Boolean = false,
    val archivedAt: String? = null,
    val version: Long = 0,
    /** Verba de sistema "Sem categoria": imutável e sem alerta de limite. */
    val system: Boolean = false,
    /** Perfil de quem participa da verba (nulo para o proprietário). */
    val participantProfile: ParticipantProfile? = null,
    /** Verba com participantes (ou da qual a pessoa participa). */
    val shared: Boolean = false,
    /** Gastos aguardando aprovação; só o proprietário recebe valor diferente de zero. */
    val pendingApprovalCount: Int = 0,
    /** Prazo da meta de acumulação; nulo sem prazo. */
    val deadline: SavingsDeadlineView? = null,
    val context: EnvelopeContext = EnvelopeContext.PERSONAL,
    /** Falso para verba do negócio que o dono mantém separada; calculado pela API. */
    val countsInPersonalBudget: Boolean = true,
    /** Moeda de todos os valores da verba. */
    val currency: EnvelopeCurrency = EnvelopeCurrency.BRL,
    /** Só em viagem. */
    val travel: TravelView? = null,
) {
    val isTravel: Boolean get() = purpose == EnvelopePurpose.TRAVEL.api

    /** Viagem sem planejado não tem saldo nem progresso para mostrar. */
    val hasBalance: Boolean get() = !isTravel || travel?.plannedAmount != null


    /** Saldo negativo que merece destaque de estouro; na verba de sistema ele é o normal. */
    val overspent: Boolean get() = isNegative && !system
    val purposeLabel: String get() = EnvelopePurpose.labelOf(purpose)
    val isOwner: Boolean get() = role == EnvelopeRole.OWNER

    /** Dependente não vê saldo, metas nem progresso da verba (ADR-0041); a API já zera esses valores. */
    val showsBalance: Boolean get() = participantProfile != ParticipantProfile.DEPENDENT
}

/**
 * Dados para criar uma verba. Os campos anuais só vão ao corpo quando o
 * propósito é [EnvelopePurpose.ANNUAL_EXPENSE]; o backend rejeita chave extra.
 */
data class NewEnvelope(
    val name: String,
    val purpose: EnvelopePurpose,
    val baseAmount: Money = Money(0),
    val targetAmount: Money? = null,
    val annualAmount: Money? = null,
    val dueMonth: Int? = null,
    val dueDay: Int? = null,
    val fundingMode: FundingMode? = null,
    val wealthAllocation: Boolean = false,
    /** Prazo `YYYY-MM` da meta de acumulação. */
    val targetMonth: String? = null,
    val context: EnvelopeContext = EnvelopeContext.PERSONAL,
    /** Daqui em diante, só em viagem; o planejado vai na moeda dela. */
    val currency: EnvelopeCurrency = EnvelopeCurrency.BRL,
    val plannedAmount: Money? = null,
    val startDate: String? = null,
    val endDate: String? = null,
)

/** Alteração parcial de verba: só os campos de negócio não nulos são enviados; version é obrigatória. */
data class EnvelopeEdit(
    val version: Long,
    val name: String? = null,
    val baseAmount: Money? = null,
    val targetAmount: Money? = null,
    val annualAmount: Money? = null,
    val dueMonth: Int? = null,
    val dueDay: Int? = null,
    val fundingMode: FundingMode? = null,
    val wealthAllocation: Boolean? = null,
    /** `YYYY-MM`; vazio remove o prazo. */
    val targetMonth: String? = null,
    val context: EnvelopeContext? = null,
    /** Obrigatória junto de [plannedAmount] fora de BRL: é a moeda em que ele vai. */
    val currency: EnvelopeCurrency? = null,
    val plannedAmount: Money? = null,
    val removePlannedAmount: Boolean = false,
    /** `YYYY-MM-DD`; vazio remove a data. */
    val startDate: String? = null,
    val endDate: String? = null,
) {
    val isEmpty: Boolean
        get() = name == null && baseAmount == null && targetAmount == null &&
            annualAmount == null && dueMonth == null && dueDay == null && fundingMode == null &&
            wealthAllocation == null && targetMonth == null && context == null &&
            currency == null && plannedAmount == null && !removePlannedAmount && startDate == null && endDate == null
}

interface EnvelopeGateway {
    suspend fun listEnvelopes(month: YearMonth?): List<EnvelopeView>
    suspend fun createEnvelope(envelope: NewEnvelope): EnvelopeView
    suspend fun updateEnvelope(id: String, edit: EnvelopeEdit): EnvelopeView
    suspend fun archiveEnvelope(id: String)

    /** `POST /envelopes/{id}/reset-goal`: descarta o pendente da meta de aporte; 409 se nada pendente. */
    suspend fun resetGoal(id: String)

    /** `PUT /envelopes/uncategorized`: devolve a verba "Sem categoria", criada se preciso. */
    suspend fun ensureUncategorized(): EnvelopeView
}
