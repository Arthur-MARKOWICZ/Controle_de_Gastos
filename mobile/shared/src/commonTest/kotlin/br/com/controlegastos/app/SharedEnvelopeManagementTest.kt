package br.com.controlegastos.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Fluxos de verba compartilhada avançada no Android (spec ui-mobile/shared-envelope-management,
 * change add-advanced-shared-envelopes). Os controllers só apresentam o que a API devolve;
 * valores trafegam como [Money] a partir de strings decimais, sem ponto flutuante.
 */
class SharedEnvelopeManagementTest {

    private class FakeGateway : SharedEnvelopeGateway {
        var rules = SharingRulesView(SplitMode.EQUAL, null)
        var currentConsent = IncomeConsentView(useInSplit = false, showAmount = false)
        var split: SplitView? = null
        var splitFailure: Throwable? = null
        var settlement = SettlementView(emptyList(), emptyList())
        var approvals = mutableListOf<PendingExpenseView>()
        val savedRules = mutableListOf<SharingRulesView>()
        val savedProfiles = mutableListOf<Triple<String, ParticipantProfile, Pair<Money?, Money?>>>()
        val consents = mutableListOf<Pair<Boolean, Boolean>>()
        val payments = mutableListOf<Pair<String, Money>>()
        val decisions = mutableListOf<String>()

        override suspend fun getSharingRules(envelopeId: String) = rules
        override suspend fun updateSharingRules(envelopeId: String, rules: SharingRulesView): SharingRulesView {
            savedRules += rules
            return rules
        }
        override suspend fun setParticipantProfile(
            envelopeId: String, userId: String, profile: ParticipantProfile,
            approvalLimit: Money?, monthlyAllowance: Money?,
        ) {
            savedProfiles += Triple(userId, profile, approvalLimit to monthlyAllowance)
        }
        override suspend fun getIncomeConsent(envelopeId: String) = currentConsent
        override suspend fun updateIncomeConsent(envelopeId: String, useInSplit: Boolean, showAmount: Boolean): IncomeConsentView {
            consents += useInSplit to showAmount
            return IncomeConsentView(useInSplit, showAmount)
        }
        override suspend fun getSplit(envelopeId: String, month: String): SplitView {
            splitFailure?.let { throw it }
            return split!!
        }
        override suspend fun getSettlement(envelopeId: String, from: String?, to: String?) = settlement
        override suspend fun registerSettlementPayment(envelopeId: String, payerId: String, amount: Money) {
            payments += payerId to amount
        }
        override suspend fun listApprovals(envelopeId: String) = approvals.toList()
        override suspend fun approveExpense(envelopeId: String, approvalId: String) {
            decisions += "approve:$approvalId"
            approvals.removeAll { it.id == approvalId }
        }
        override suspend fun rejectExpense(envelopeId: String, approvalId: String) {
            decisions += "reject:$approvalId"
            approvals.removeAll { it.id == approvalId }
        }
    }

    // --- Owner manages sharing rules and profiles

    @Test
    fun `owner changes split mode and limit and the controller shows the confirmed values`() = runSuspend {
        val gateway = FakeGateway()
        val controller = SharingRulesController(gateway, "e-1")
        controller.load()

        controller.save(SplitMode.INCOME_PROPORTIONAL, Money.fromApiAmount("200.00"))

        assertEquals(SharingRulesView(SplitMode.INCOME_PROPORTIONAL, Money.fromApiAmount("200.00")), gateway.savedRules.single())
        assertEquals(SplitMode.INCOME_PROPORTIONAL, controller.rules?.splitMode)
        assertEquals(Money.fromApiAmount("200.00"), controller.rules?.approvalThreshold)
    }

    @Test
    fun `owner sets a dependent with allowance and per-entry limit`() = runSuspend {
        val gateway = FakeGateway()
        val controller = SharingRulesController(gateway, "e-1")

        controller.setProfile("u-3", ParticipantProfile.DEPENDENT, Money.fromApiAmount("50.00"), Money.fromApiAmount("150.00"))

        assertEquals(
            Triple("u-3", ParticipantProfile.DEPENDENT, Money.fromApiAmount("50.00") to Money.fromApiAmount("150.00")),
            gateway.savedProfiles.single(),
        )
    }

    @Test
    fun `management sections are visible to the owner only and a dependent sees only own entries pending and expense form`() {
        assertTrue(SharedEnvelopeSection.MANAGEMENT in sharedEnvelopeSections(EnvelopeRole.OWNER, null))
        assertFalse(SharedEnvelopeSection.MANAGEMENT in sharedEnvelopeSections(EnvelopeRole.PARTICIPANT, ParticipantProfile.MEMBER))
        assertFalse(SharedEnvelopeSection.APPROVAL_QUEUE_ACTIONS in sharedEnvelopeSections(EnvelopeRole.PARTICIPANT, ParticipantProfile.MEMBER))
        assertEquals(
            setOf(SharedEnvelopeSection.OWN_ENTRIES, SharedEnvelopeSection.OWN_PENDING, SharedEnvelopeSection.EXPENSE_FORM),
            sharedEnvelopeSections(EnvelopeRole.PARTICIPANT, ParticipantProfile.DEPENDENT),
        )
    }

    // --- Income consent

    @Test
    fun `consent starts with both options off`() {
        val controller = IncomeConsentController(FakeGateway(), "e-1")

        assertEquals(IncomeConsentView(useInSplit = false, showAmount = false), controller.consent)
    }

    @Test
    fun `load shows the saved consent of the current user`() = runSuspend {
        val gateway = FakeGateway().apply { currentConsent = IncomeConsentView(useInSplit = true, showAmount = true) }
        val controller = IncomeConsentController(gateway, "e-1")

        controller.load()

        assertEquals(IncomeConsentView(useInSplit = true, showAmount = true), controller.consent)
    }

    @Test
    fun `giving use consent sends useInSplit true and showAmount false`() = runSuspend {
        val gateway = FakeGateway()
        val controller = IncomeConsentController(gateway, "e-1")

        controller.setUseInSplit(true)

        assertEquals(true to false, gateway.consents.last())
    }

    @Test
    fun `display consent is refused locally while use consent is off`() = runSuspend {
        val gateway = FakeGateway()
        val controller = IncomeConsentController(gateway, "e-1")

        controller.setShowAmount(true)

        assertTrue(gateway.consents.isEmpty())
        assertFalse(controller.consent.showAmount)
    }

    @Test
    fun `revoking use consent revokes display too`() = runSuspend {
        val gateway = FakeGateway()
        val controller = IncomeConsentController(gateway, "e-1", IncomeConsentView(useInSplit = true, showAmount = true))

        controller.setUseInSplit(false)

        assertEquals(false to false, gateway.consents.last())
    }

    // --- Split

    @Test
    fun `split shows percentage and shares and income only when the API sent it`() = runSuspend {
        val gateway = FakeGateway()
        gateway.split = SplitView(
            "10.00",
            listOf(
                SplitShareView("u-1", Money.fromApiAmount("600.00"), Money.fromApiAmount("6000.00")),
                SplitShareView("u-2", Money.fromApiAmount("400.00"), null),
            ),
        )
        val controller = SplitController(gateway, "e-1")

        controller.load("2026-09")

        val content = assertIs<SplitState.Content>(controller.state)
        assertEquals("10.00", content.split.percentage)
        assertEquals(Money.fromApiAmount("6000.00"), content.split.shares[0].income)
        assertNull(content.split.shares[1].income)
    }

    @Test
    fun `income consent missing lists who must consent and carries no income values`() = runSuspend {
        val gateway = FakeGateway()
        gateway.splitFailure = IncomeConsentMissing(listOf("u-2"))
        val controller = SplitController(gateway, "e-1")

        controller.load("2026-09")

        val state = assertIs<SplitState.ConsentMissing>(controller.state)
        assertEquals(listOf("u-2"), state.missingUserIds)
    }

    // --- Settlement

    private val settlement = SettlementView(
        balances = listOf(
            BalanceView("u-1", Money.fromApiAmount("300.00"), Money.fromApiAmount("200.00"), Money.fromApiAmount("100.00")),
            BalanceView("u-2", Money.fromApiAmount("100.00"), Money.fromApiAmount("200.00"), Money.fromApiAmount("-100.00")),
        ),
        transfers = listOf(TransferView("u-2", "u-1", Money.fromApiAmount("100.00"))),
    )

    @Test
    fun `settlement line reads B owes the amount to A and only the creditor can register receipt`() = runSuspend {
        val gateway = FakeGateway().also { it.settlement = settlement }
        val names = mapOf("u-1" to "A", "u-2" to "B")

        val asCreditor = SettlementController(gateway, "e-1", currentUserId = "u-1", names = names)
        asCreditor.load("2026-09-01", "2026-09-30")
        val asDebtor = SettlementController(gateway, "e-1", currentUserId = "u-2", names = names)
        asDebtor.load("2026-09-01", "2026-09-30")

        val line = asCreditor.lines.single()
        assertEquals("B deve ${Money.fromApiAmount("100.00").toBrl()} a A", line.text)
        assertTrue(line.canRegisterReceipt)
        assertFalse(asDebtor.lines.single().canRegisterReceipt)
    }

    @Test
    fun `creditor registers the receipt of the transfer amount`() = runSuspend {
        val gateway = FakeGateway().also { it.settlement = settlement }
        val controller = SettlementController(gateway, "e-1", currentUserId = "u-1", names = emptyMap())
        controller.load("2026-09-01", "2026-09-30")

        controller.registerReceipt(controller.lines.single())

        assertEquals("u-2" to Money.fromApiAmount("100.00"), gateway.payments.single())
    }

    // --- Approvals

    private val pending = PendingExpenseView(
        "p-1", "u-2", Money.fromApiAmount("250.00"), "Mercado", "2026-09-10", PendingStatus.PENDING,
    )

    @Test
    fun `owner approves and the item leaves the queue`() = runSuspend {
        val gateway = FakeGateway().also { it.approvals = mutableListOf(pending) }
        val controller = ApprovalsController(gateway, "e-1")
        controller.load()

        controller.approve("p-1")

        assertEquals(listOf("approve:p-1"), gateway.decisions)
        assertTrue(controller.items.isEmpty())
    }

    @Test
    fun `owner rejects and the item leaves the queue`() = runSuspend {
        val gateway = FakeGateway().also { it.approvals = mutableListOf(pending) }
        val controller = ApprovalsController(gateway, "e-1")
        controller.load()

        controller.reject("p-1")

        assertEquals(listOf("reject:p-1"), gateway.decisions)
        assertTrue(controller.items.isEmpty())
    }

    // --- Dependent never sees balance

    @Test
    fun `dependent envelope does not show balance while owner and member do`() {
        fun envelope(profile: ParticipantProfile?, role: EnvelopeRole) = EnvelopeView(
            id = "e-1", name = "Mesada", purpose = EnvelopePurpose.LIMIT.api, baseAmount = Money(0),
            available = Money(0), isNegative = false, role = role, participantProfile = profile,
        )

        assertFalse(envelope(ParticipantProfile.DEPENDENT, EnvelopeRole.PARTICIPANT).showsBalance)
        assertTrue(envelope(ParticipantProfile.MEMBER, EnvelopeRole.PARTICIPANT).showsBalance)
        assertTrue(envelope(null, EnvelopeRole.OWNER).showsBalance)
    }
}
