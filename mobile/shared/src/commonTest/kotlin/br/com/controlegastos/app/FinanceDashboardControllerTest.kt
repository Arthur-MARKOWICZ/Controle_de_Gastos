package br.com.controlegastos.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val SEPTEMBER = YearMonth(2026, 9)

class FinanceDashboardControllerTest {
    @Test
    fun `uses the server goal percentage for a contribution goal progress bar`() {
        val goal = EnvelopeView(
            id = "goal-1",
            name = "Investimentos",
            purpose = "GOAL",
            baseAmount = Money.fromApiAmount("100.00"),
            available = Money.fromApiAmount("120.00"),
            isNegative = false,
            goalProgress = GoalProgressView(
                Money.fromApiAmount("200.00"),
                Money.fromApiAmount("20.00"),
                Money.fromApiAmount("180.00"),
                10,
            ),
        )

        assertEquals(0.1f, progressOf(goal))
    }

    @Test
    fun `resets a goal through the gateway and reloads the month`() = runSuspend {
        val ledger = FakeLedgerGateway(dashboard())
        val envelopes = FakeResetGateway()
        val controller = FinanceDashboardController(ledger, SEPTEMBER, envelopes)
        controller.refresh()

        controller.resetGoal("goal-1")

        assertEquals(listOf("goal-1"), envelopes.reset)
        assertEquals(2, ledger.loads)
    }

    @Test
    fun `keeps the card and explains a 409 when there is nothing pending to reset`() = runSuspend {
        val ledger = FakeLedgerGateway(dashboard())
        val envelopes = FakeResetGateway(ApiException(409, "GOAL_RESET_NOT_ALLOWED", "Nada pendente a reiniciar"))
        val controller = FinanceDashboardController(ledger, SEPTEMBER, envelopes)
        controller.refresh()

        val failure = runCatching { controller.resetGoal("goal-1") }.exceptionOrNull()

        assertTrue(failure is ApiException)
        assertEquals("Nada pendente a reiniciar.", describeFailure(failure, "falhou"))
        assertEquals(1, ledger.loads)
    }

    @Test
    fun `loads the financial dashboard from the gateway`() = runSuspend {
        val gateway = FakeLedgerGateway(dashboard())
        val controller = FinanceDashboardController(gateway, SEPTEMBER)

        controller.refresh()

        assertEquals(DashboardState.Content(dashboard()), controller.state)
    }

    @Test
    fun `omits the month while showing the current one so the server resolves the timezone`() = runSuspend {
        val gateway = FakeLedgerGateway(dashboard())
        val controller = FinanceDashboardController(gateway, SEPTEMBER)

        controller.refresh()

        assertNull(gateway.lastMonth)
        assertEquals(SEPTEMBER, controller.month)
    }

    @Test
    fun `sends the month explicitly once the user navigates away from today`() = runSuspend {
        val gateway = FakeLedgerGateway(dashboard())
        val controller = FinanceDashboardController(gateway, SEPTEMBER)

        controller.showPreviousMonth()

        assertEquals(YearMonth(2026, 8), controller.month)
        assertEquals(YearMonth(2026, 8), gateway.lastMonth)
    }

    @Test
    fun `explains a rejected allocation instead of showing a generic error`() = runSuspend {
        val gateway = FakeLedgerGateway(dashboard())
        gateway.failure = ApiException(400, ApiErrorCode.ALLOCATION_EXCEEDS_INCOME, "")
        val controller = FinanceDashboardController(gateway, SEPTEMBER)

        controller.refresh()

        val state = controller.state as DashboardState.Error
        assertTrue(state.message.contains("passaria da sua renda"), state.message)
    }

    @Test
    fun `reloads the month after registering an entry`() = runSuspend {
        val gateway = FakeLedgerGateway(dashboard())
        val controller = FinanceDashboardController(gateway, SEPTEMBER)
        controller.refresh()

        controller.registerEntry(
            envelopeId = "envelope-1",
            entry = NewLedgerEntry(LedgerKind.EXPENSE, Money.fromApiAmount("10.00"), "2026-09-09"),
        )

        assertEquals(1, gateway.createdEntries.size)
        assertEquals(2, gateway.loads)
    }

    @Test
    fun `confirms an expense with its amount and envelope`() = runSuspend {
        val controller = FinanceDashboardController(FakeLedgerGateway(dashboard()), SEPTEMBER)
        controller.refresh()

        val confirmation = controller.registerEntry(
            envelopeId = "envelope-1",
            entry = NewLedgerEntry(LedgerKind.EXPENSE, Money.fromApiAmount("1250.00"), "2026-09-09"),
        )

        assertEquals("Gasto de R$ 1.250,00 em Combustível.", confirmation.message)
        assertEquals("entry-1", confirmation.entryId)
    }

    @Test
    fun `warns when the expense leaves the envelope negative`() = runSuspend {
        val gateway = FakeLedgerGateway(dashboard())
        gateway.dashboardAfterEntry = dashboard(available = "-60.00", isNegative = true)
        val controller = FinanceDashboardController(gateway, SEPTEMBER)
        controller.refresh()

        val confirmation = controller.registerEntry(
            envelopeId = "envelope-1",
            entry = NewLedgerEntry(LedgerKind.EXPENSE, Money.fromApiAmount("300.00"), "2026-09-09"),
        )

        assertEquals(
            "Gasto de R$ 300,00 em Combustível. A verba ficou negativa: -R$ 60,00.",
            confirmation.message,
        )
        assertEquals("entry-1", confirmation.entryId)
    }

    @Test
    fun `confirms a contribution with its amount and envelope`() = runSuspend {
        val controller = FinanceDashboardController(FakeLedgerGateway(dashboard()), SEPTEMBER)
        controller.refresh()

        val confirmation = controller.registerEntry(
            envelopeId = "goal-1",
            entry = NewLedgerEntry(LedgerKind.CONTRIBUTION, Money.fromApiAmount("50.00"), "2026-09-09"),
        )

        assertEquals("Aporte de R$ 50,00 em Viagem.", confirmation.message)
        assertEquals("entry-1", confirmation.entryId)
    }

    @Test
    fun `celebrates when a contribution just reached the target`() = runSuspend {
        val gateway = FakeLedgerGateway(dashboard())
        gateway.targetJustReached = true
        val controller = FinanceDashboardController(gateway, SEPTEMBER)
        controller.refresh()

        val confirmation = controller.registerEntry(
            envelopeId = "goal-1",
            entry = NewLedgerEntry(LedgerKind.CONTRIBUTION, Money.fromApiAmount("50.00"), "2026-09-09"),
        )

        assertEquals("Meta de Viagem alcançada.", confirmation.message)
        assertEquals("entry-1", confirmation.entryId)
    }

    @Test
    fun `loads a small recent history page for the overview`() = runSuspend {
        val gateway = FakeLedgerGateway(dashboard()).apply {
            historyItems = List(8) { index ->
                HistoryItemView(
                    entry = LedgerEntryView(
                        id = "entry-$index",
                        envelopeId = "envelope-1",
                        kind = LedgerKind.EXPENSE,
                        amount = Money.fromApiAmount("10.00"),
                        occurredAt = "2026-09-0${(index % 9) + 1}",
                        description = null,
                    ),
                    envelopeName = "Combustível",
                    purpose = "LIMIT",
                    role = EnvelopeRole.OWNER,
                )
            }
        }
        val controller = FinanceDashboardController(gateway, SEPTEMBER)

        val recent = controller.loadRecentEntries(limit = 5)

        assertEquals(5, recent.size)
        assertEquals("entry-0", recent.first().entry.id)
        assertEquals(5, gateway.lastHistorySize)
        assertEquals("2026-09-01" to "2026-09-30", gateway.lastHistoryPeriod)
    }

    @Test
    fun `deletes an entry and reloads the month for undo`() = runSuspend {
        val gateway = FakeLedgerGateway(dashboard())
        val controller = FinanceDashboardController(gateway, SEPTEMBER)
        controller.refresh()

        controller.deleteEntry("entry-1")

        assertEquals(listOf("entry-1"), gateway.deletedEntryIds)
        assertEquals(2, gateway.loads)
    }

    @Test
    fun `offers only envelopes that receive expenses for a quick entry`() = runSuspend {
        val controller = FinanceDashboardController(FakeLedgerGateway(dashboard()), SEPTEMBER)
        controller.refresh()

        assertEquals(listOf("envelope-1", "shared-1"), controller.expenseEnvelopes.map(EnvelopeView::id))
    }

    @Test
    fun `registers an uncategorized expense after resolving the system envelope`() = runSuspend {
        val ledger = FakeLedgerGateway(dashboard())
        val envelopes = FakeUncategorizedGateway()
        val controller = FinanceDashboardController(ledger, SEPTEMBER, envelopes)
        controller.refresh()

        val confirmation = controller.registerEntry(
            envelopeId = UNCATEGORIZED_OPTION_ID,
            entry = NewLedgerEntry(LedgerKind.EXPENSE, Money.fromApiAmount("12.50"), "2026-09-09"),
        )

        assertEquals(1, envelopes.calls)
        assertEquals(listOf("system-1"), ledger.entryEnvelopeIds)
        assertEquals("Gasto de R$ 12,50 em Sem categoria.", confirmation.message)
    }

    @Test
    fun `does not register the expense when resolving the system envelope fails`() = runSuspend {
        val ledger = FakeLedgerGateway(dashboard())
        val envelopes = FakeUncategorizedGateway(failure = ApiException(500, "", ""))
        val controller = FinanceDashboardController(ledger, SEPTEMBER, envelopes)
        controller.refresh()

        val failed = runCatching {
            controller.registerEntry(
                envelopeId = UNCATEGORIZED_OPTION_ID,
                entry = NewLedgerEntry(LedgerKind.EXPENSE, Money.fromApiAmount("12.50"), "2026-09-09"),
            )
        }.isFailure

        assertTrue(failed)
        assertTrue(ledger.createdEntries.isEmpty())
    }

    @Test
    fun `negative balance of the system envelope is not flagged as overspent`() = runSuspend {
        val ledger = FakeLedgerGateway(dashboard())
        ledger.dashboardAfterEntry = dashboard().let {
            it.copy(envelopes = it.envelopes + EnvelopeView(
                id = "system-1", name = "Sem categoria", purpose = "LIMIT", baseAmount = Money(0),
                available = Money.fromApiAmount("-12.50"), isNegative = true, system = true,
            ))
        }
        val controller = FinanceDashboardController(ledger, SEPTEMBER, FakeUncategorizedGateway())
        controller.refresh()

        val confirmation = controller.registerEntry(
            UNCATEGORIZED_OPTION_ID,
            NewLedgerEntry(LedgerKind.EXPENSE, Money.fromApiAmount("12.50"), "2026-09-09"),
        )

        assertEquals("Gasto de R$ 12,50 em Sem categoria.", confirmation.message)
    }

    @Test
    fun `quick expense preselects uncategorized only when there is no expense envelope`() {
        val real = (dashboard().envelopes).first()
        assertEquals(UNCATEGORIZED_OPTION_ID, defaultEntryEnvelopeId(null, emptyList(), LedgerKind.EXPENSE))
        assertEquals(real.id, defaultEntryEnvelopeId(null, listOf(real), LedgerKind.EXPENSE))
        assertNull(defaultEntryEnvelopeId(null, listOf(real, real.copy(id = "x")), LedgerKind.EXPENSE))
        assertNull(defaultEntryEnvelopeId(null, emptyList(), LedgerKind.CONTRIBUTION))
    }

    @Test
    fun `system envelope is left out of the expense options and card menu`() {
        val system = EnvelopeView(
            id = "system-1", name = "Sem categoria", purpose = "LIMIT", baseAmount = Money(0),
            available = Money.fromApiAmount("-1.00"), isNegative = true, system = true,
        )

        assertTrue(listOf(system).expenseEnvelopes().isEmpty())
        assertEquals(listOf(EnvelopeAction.ENTRIES), envelopeCardActions(system).menu)
        assertEquals("Gastos sem categoria", statusLine(system))
    }

    private fun dashboard(available: String = "240.00", isNegative: Boolean = false) = FinancialDashboard(
        income = IncomeView(Money.fromApiAmount("5000.00"), "2026-09", "2026-09-01T00:00:00Z"),
        allocated = Money.fromApiAmount("4250.00"),
        unallocated = Money.fromApiAmount("750.00"),
        usagePct = 85.0,
        envelopes = listOf(
            EnvelopeView(
                id = "envelope-1",
                name = "Combustível",
                purpose = "LIMIT",
                baseAmount = Money.fromApiAmount("400.00"),
                available = Money.fromApiAmount(available),
                isNegative = isNegative,
            ),
            EnvelopeView(
                id = "goal-1",
                name = "Viagem",
                purpose = "SAVINGS_TARGET",
                baseAmount = Money.fromApiAmount("0.00"),
                available = Money.fromApiAmount("900.00"),
                isNegative = false,
            ),
            EnvelopeView(
                id = "shared-1",
                name = "Mercado da casa",
                purpose = "FIXED",
                baseAmount = Money.fromApiAmount("800.00"),
                available = Money.fromApiAmount("500.00"),
                isNegative = false,
                role = EnvelopeRole.PARTICIPANT,
            ),
        ),
    )
}

private class FakeResetGateway(private val failure: Throwable? = null) : EnvelopeGateway by UnavailableGateway {
    val reset = mutableListOf<String>()

    override suspend fun resetGoal(id: String) {
        failure?.let { throw it }
        reset += id
    }
}

private class FakeUncategorizedGateway(private val failure: Throwable? = null) : EnvelopeGateway by UnavailableGateway {
    var calls = 0

    override suspend fun ensureUncategorized(): EnvelopeView {
        calls++
        failure?.let { throw it }
        return EnvelopeView(
            id = "system-1", name = "Sem categoria", purpose = "LIMIT", baseAmount = Money(0),
            available = Money(0), isNegative = false, system = true,
        )
    }
}

private class FakeLedgerGateway(private var dashboard: FinancialDashboard) : LedgerGateway {
    var lastMonth: YearMonth? = null
    var loads = 0
    var failure: Throwable? = null
    var targetJustReached = false
    var dashboardAfterEntry: FinancialDashboard? = null
    val createdEntries = mutableListOf<NewLedgerEntry>()
    val entryEnvelopeIds = mutableListOf<String>()
    var historyItems: List<HistoryItemView> = emptyList()
    var lastHistorySize: Int? = null
    var lastHistoryPeriod: Pair<String, String>? = null
    val deletedEntryIds = mutableListOf<String>()

    override suspend fun loadDashboard(month: YearMonth?): FinancialDashboard {
        failure?.let { throw it }
        lastMonth = month
        loads++
        return dashboard
    }

    override suspend fun createEntry(envelopeId: String, entry: NewLedgerEntry): LedgerEntryView {
        createdEntries += entry
        entryEnvelopeIds += envelopeId
        dashboardAfterEntry?.let { dashboard = it }
        return LedgerEntryView(
            id = "entry-1",
            envelopeId = envelopeId,
            kind = entry.kind,
            amount = entry.amount,
            occurredAt = entry.occurredAt,
            description = entry.description,
            targetJustReached = targetJustReached,
        )
    }

    override suspend fun loadExpenseSuggestions(): ExpenseSuggestions =
        ExpenseSuggestions(asOf = "2026-11-27T12:00:00-03:00", items = emptyList())

    override suspend fun listEntries(envelopeId: String, month: YearMonth?): List<LedgerEntryView> = emptyList()
    override suspend fun loadHistory(
        from: String,
        to: String,
        page: Int,
        includeDeleted: Boolean,
        filter: HistoryFilter,
        size: Int,
    ): HistoryPageView {
        lastHistoryPeriod = from to to
        lastHistorySize = size
        return HistoryPageView(historyItems.take(size), page, historyItems.size > size)
    }
    override suspend fun loadHistorySummary(from: String, to: String) = HistorySummaryView(
        Money(0), Money(0), Money(0), Money(0), Money(0), emptyList(), emptyList(),
    )
    override suspend fun loadTimeline(
        from: String,
        to: String,
        types: List<String>,
        q: String,
        cursor: String?,
        size: Int,
    ): TimelinePageView = error("não usado")
    override suspend fun updateEntry(id: String, edit: LedgerEntryEdit): LedgerEntryView = error("não usado")
    override suspend fun deleteEntry(id: String) {
        deletedEntryIds += id
    }
    override suspend fun listEntryRevisions(id: String, page: Int) =
        LedgerEntryRevisionPageView(emptyList(), false)
}
