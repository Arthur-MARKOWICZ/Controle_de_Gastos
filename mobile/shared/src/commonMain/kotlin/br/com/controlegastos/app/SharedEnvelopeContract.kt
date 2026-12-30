package br.com.controlegastos.app

/**
 * Verbas compartilhadas avançadas (ADR-0041): regras, perfis, consentimento de renda, divisão,
 * acerto de contas e aprovação de gastos. As regras vivem na API; aqui só se apresenta o que ela devolve.
 */
enum class SplitMode(val api: String, val label: String) {
    EQUAL("EQUAL", "Igualitária"),
    INCOME_PROPORTIONAL("INCOME_PROPORTIONAL", "Proporcional à renda"),
    ;

    companion object {
        fun fromApi(api: String): SplitMode = entries.firstOrNull { it.api == api } ?: EQUAL
    }
}

enum class ParticipantProfile(val api: String, val label: String) {
    MEMBER("MEMBER", "Membro"),
    DEPENDENT("DEPENDENT", "Dependente"),
    ;

    companion object {
        fun fromApiOrNull(api: String?): ParticipantProfile? = entries.firstOrNull { it.api == api }
    }
}

enum class PendingStatus { PENDING, APPROVED, REJECTED }

data class SharingRulesView(val splitMode: SplitMode, val approvalThreshold: Money?)

data class IncomeConsentView(val useInSplit: Boolean, val showAmount: Boolean)

/** `income` só vem preenchida quando o titular consentiu a exibição (ou é a própria pessoa). */
data class SplitShareView(val userId: String, val share: Money, val income: Money?)

data class SplitView(val percentage: String?, val shares: List<SplitShareView>)

data class BalanceView(val userId: String, val paid: Money, val fairShare: Money, val balance: Money)

data class TransferView(val from: String, val to: String, val amount: Money)

/** [currency] vale para todos os valores do acerto. */
data class SettlementView(
    val balances: List<BalanceView>,
    val transfers: List<TransferView>,
    val currency: EnvelopeCurrency = EnvelopeCurrency.BRL,
)

data class PendingExpenseView(
    val id: String,
    val requesterId: String,
    val amount: Money,
    val description: String?,
    val occurredAt: String,
    val status: PendingStatus,
    val currency: EnvelopeCurrency = EnvelopeCurrency.BRL,
)

/** `409 INCOME_CONSENT_MISSING`: quem ainda não consentiu o uso da renda; nunca carrega valores. */
class IncomeConsentMissing(val missingUserIds: List<String>) : RuntimeException("Falta consentimento de renda")

interface SharedEnvelopeGateway {
    suspend fun getSharingRules(envelopeId: String): SharingRulesView
    suspend fun updateSharingRules(envelopeId: String, rules: SharingRulesView): SharingRulesView
    suspend fun setParticipantProfile(
        envelopeId: String,
        userId: String,
        profile: ParticipantProfile,
        approvalLimit: Money?,
        monthlyAllowance: Money?,
    )
    suspend fun getIncomeConsent(envelopeId: String): IncomeConsentView
    suspend fun updateIncomeConsent(envelopeId: String, useInSplit: Boolean, showAmount: Boolean): IncomeConsentView
    suspend fun getSplit(envelopeId: String, month: String): SplitView
    /** Sem período só em viagem: o acerto cobre a viagem inteira. */
    suspend fun getSettlement(envelopeId: String, from: String?, to: String?): SettlementView
    suspend fun registerSettlementPayment(envelopeId: String, payerId: String, amount: Money)
    suspend fun listApprovals(envelopeId: String): List<PendingExpenseView>
    suspend fun approveExpense(envelopeId: String, approvalId: String)
    suspend fun rejectExpense(envelopeId: String, approvalId: String)

    /** Lançamentos da verba que a pessoa pode ver; para o dependente, só os próprios (filtrados pela API). */
    suspend fun listOwnEntries(envelopeId: String): List<LedgerEntryView> = emptyList()
}

/** O que cada perfil enxerga numa verba compartilhada. */
enum class SharedEnvelopeSection {
    MANAGEMENT,
    APPROVAL_QUEUE_ACTIONS,
    CONSENT,
    SPLIT,
    SETTLEMENT,
    OWN_ENTRIES,
    OWN_PENDING,
    EXPENSE_FORM,
}

/** Viagem se divide só em partes iguais: sem consentimento de renda nem divisão do aporte (ADR-0056). */
internal fun sharedEnvelopeSections(envelope: EnvelopeView): Set<SharedEnvelopeSection> {
    val sections = sharedEnvelopeSections(envelope.role, envelope.participantProfile)
    return if (envelope.isTravel) sections - SharedEnvelopeSection.CONSENT - SharedEnvelopeSection.SPLIT else sections
}

/** Proprietário gere e decide; membro consente, vê divisão e acerto; dependente só os próprios gastos. */
fun sharedEnvelopeSections(role: EnvelopeRole, profile: ParticipantProfile?): Set<SharedEnvelopeSection> = when {
    role == EnvelopeRole.OWNER -> setOf(
        SharedEnvelopeSection.MANAGEMENT,
        SharedEnvelopeSection.APPROVAL_QUEUE_ACTIONS,
        SharedEnvelopeSection.CONSENT,
        SharedEnvelopeSection.SPLIT,
        SharedEnvelopeSection.SETTLEMENT,
        SharedEnvelopeSection.EXPENSE_FORM,
    )
    profile == ParticipantProfile.DEPENDENT -> setOf(
        SharedEnvelopeSection.OWN_ENTRIES,
        SharedEnvelopeSection.OWN_PENDING,
        SharedEnvelopeSection.EXPENSE_FORM,
    )
    else -> setOf(
        SharedEnvelopeSection.CONSENT,
        SharedEnvelopeSection.SPLIT,
        SharedEnvelopeSection.SETTLEMENT,
        SharedEnvelopeSection.OWN_PENDING,
        SharedEnvelopeSection.EXPENSE_FORM,
    )
}

class SharingRulesController(private val gateway: SharedEnvelopeGateway, private val envelopeId: String) {
    var rules: SharingRulesView? = null
        private set

    suspend fun load() {
        rules = gateway.getSharingRules(envelopeId)
    }

    /** Mostra o que a API confirmou, não o que foi digitado. */
    suspend fun save(mode: SplitMode, approvalThreshold: Money?) {
        rules = gateway.updateSharingRules(envelopeId, SharingRulesView(mode, approvalThreshold))
    }

    suspend fun setProfile(userId: String, profile: ParticipantProfile, approvalLimit: Money?, monthlyAllowance: Money?) {
        gateway.setParticipantProfile(envelopeId, userId, profile, approvalLimit, monthlyAllowance)
    }
}

/** Dois consentimentos independentes e desligados por padrão; exibir só existe com o uso consentido. */
class IncomeConsentController(
    private val gateway: SharedEnvelopeGateway,
    private val envelopeId: String,
    initial: IncomeConsentView = IncomeConsentView(useInSplit = false, showAmount = false),
) {
    var consent: IncomeConsentView = initial
        private set

    /** O estado salvo é do próprio usuário (proprietário ou participante); a tela não pode mostrar "desligado" por padrão. */
    suspend fun load() {
        consent = gateway.getIncomeConsent(envelopeId)
    }

    suspend fun setUseInSplit(value: Boolean) {
        consent = gateway.updateIncomeConsent(envelopeId, value, value && consent.showAmount)
    }

    suspend fun setShowAmount(value: Boolean) {
        if (value && !consent.useInSplit) return
        consent = gateway.updateIncomeConsent(envelopeId, consent.useInSplit, value)
    }
}

sealed interface SplitState {
    data object Loading : SplitState
    data class Content(val split: SplitView) : SplitState
    data class ConsentMissing(val missingUserIds: List<String>) : SplitState
    data class Error(val message: String) : SplitState
}

class SplitController(private val gateway: SharedEnvelopeGateway, private val envelopeId: String) {
    var state: SplitState = SplitState.Loading
        private set

    suspend fun load(month: String) {
        state = SplitState.Loading
        state = try {
            SplitState.Content(gateway.getSplit(envelopeId, month))
        } catch (missing: IncomeConsentMissing) {
            SplitState.ConsentMissing(missing.missingUserIds)
        } catch (failure: Throwable) {
            SplitState.Error(describeFailure(failure, "Não foi possível carregar a divisão."))
        }
    }
}

/** Uma transferência do acerto, já em texto; só o credor registra o recebimento. */
data class SettlementLine(
    val payerId: String,
    val receiverId: String,
    val amount: Money,
    val text: String,
    val canRegisterReceipt: Boolean,
)

class SettlementController(
    private val gateway: SharedEnvelopeGateway,
    private val envelopeId: String,
    private val currentUserId: String,
    private val names: Map<String, String>,
) {
    var lines: List<SettlementLine> = emptyList()
        private set
    private var from: String? = null
    private var to: String? = null

    private fun name(id: String) = names[id] ?: "Participante"

    /** Sem período, a viagem inteira. */
    suspend fun load(from: String? = null, to: String? = null) {
        this.from = from
        this.to = to
        val settlement = gateway.getSettlement(envelopeId, from, to)
        lines = settlement.transfers.map { transfer ->
            SettlementLine(
                payerId = transfer.from,
                receiverId = transfer.to,
                amount = transfer.amount,
                text = "${name(transfer.from)} deve ${transfer.amount.format(settlement.currency)} a ${name(transfer.to)}",
                canRegisterReceipt = transfer.to == currentUserId,
            )
        }
    }

    suspend fun registerReceipt(line: SettlementLine) {
        if (!line.canRegisterReceipt) return
        gateway.registerSettlementPayment(envelopeId, line.payerId, line.amount)
        load(from, to)
    }
}

class ApprovalsController(private val gateway: SharedEnvelopeGateway, private val envelopeId: String) {
    var items: List<PendingExpenseView> = emptyList()
        private set

    suspend fun load() {
        items = gateway.listApprovals(envelopeId).filter { it.status == PendingStatus.PENDING }
    }

    suspend fun approve(id: String) {
        gateway.approveExpense(envelopeId, id)
        items = items.filterNot { it.id == id }
    }

    suspend fun reject(id: String) {
        gateway.rejectExpense(envelopeId, id)
        items = items.filterNot { it.id == id }
    }
}
