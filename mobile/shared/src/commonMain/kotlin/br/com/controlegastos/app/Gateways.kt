package br.com.controlegastos.app

/**
 * Conjunto de portas que a plataforma injeta no aplicativo.
 *
 * Agrupá-las evita uma lista longa de parâmetros em [VerbasApp] e deixa
 * explícito que uma plataforma sem rede fornece o conjunto indisponível.
 */
data class VerbasGateways(
    val auth: AuthGateway,
    val envelopes: EnvelopeGateway,
    val ledger: LedgerGateway,
    val income: IncomeGateway,
    val reports: ReportGateway,
    val alerts: AlertGateway,
    val sharing: SharingGateway,
    val recurring: RecurringGateway = UnavailableGateway,
    val notifications: NotificationGateway = UnavailableGateway,
    val investments: InvestmentsGateway = UnavailableGateway,
    val monthClosing: MonthClosingGateway = UnavailableGateway,
    val extraIncome: ExtraIncomeGateway = UnavailableGateway,
    val userNote: UserNoteGateway = UnavailableGateway,
    val sharedEnvelope: SharedEnvelopeGateway = UnavailableGateway,
    val projection: ProjectionGateway = UnavailableGateway,
    val subscriptions: SubscriptionsGateway = UnavailableGateway,
    val business: BusinessGateway = UnavailableGateway,
    val dataExport: DataExportGateway = UnavailableGateway,
    val budgetSplit: BudgetSplitGateway = UnavailableGateway,
    val accountDeletion: AccountDeletionGateway = UnavailableAccountDeletionGateway,
) {
    companion object {
        val Unavailable = VerbasGateways(
            auth = UnavailableAuthGateway,
            envelopes = UnavailableGateway,
            ledger = UnavailableGateway,
            income = UnavailableGateway,
            reports = UnavailableGateway,
            alerts = UnavailableGateway,
            sharing = UnavailableGateway,
        )
    }
}

private const val UNAVAILABLE = "Dados financeiros não configurados para esta plataforma"

/** Usado pelo iOS, que ainda não tem cliente HTTP (ADR-004). */
object UnavailableGateway :
    EnvelopeGateway, LedgerGateway, IncomeGateway, ReportGateway, AlertGateway, SharingGateway, RecurringGateway,
    NotificationGateway, InvestmentsGateway, MonthClosingGateway, ExtraIncomeGateway, UserNoteGateway,
    SharedEnvelopeGateway, ProjectionGateway, SubscriptionsGateway, BusinessGateway, DataExportGateway,
    BudgetSplitGateway {
    override suspend fun loadBudgetSplit(): BudgetSplitView = error(UNAVAILABLE)
    override suspend fun confirmBudgetSplit(confirmation: BudgetSplitConfirmation) = error(UNAVAILABLE)
    override suspend fun loadBusinessProfile(): BusinessProfileView? = error(UNAVAILABLE)
    override suspend fun saveBusinessProfile(profile: BusinessProfileView): BusinessProfileView = error(UNAVAILABLE)
    override suspend fun deleteBusinessProfile() = error(UNAVAILABLE)
    override suspend fun loadRevenues(year: Int): List<BusinessRevenueView> = error(UNAVAILABLE)
    override suspend fun createRevenue(amount: Money, description: String, receivedOn: String) = error(UNAVAILABLE)
    override suspend fun deleteRevenue(id: String) = error(UNAVAILABLE)
    override suspend fun loadBusinessSummary(year: Int): BusinessSummaryView = error(UNAVAILABLE)
    override suspend fun loadDas(): List<DasView> = error(UNAVAILABLE)
    override suspend fun setDasPaid(competence: String, paid: Boolean) = error(UNAVAILABLE)
    override suspend fun downloadDataCopy(today: String): DownloadedReport = error(UNAVAILABLE)

    override suspend fun project(
        cuts: List<ProjectionAdjustment>,
        extraContributions: List<ProjectionAdjustment>,
    ): ProjectionView = error(UNAVAILABLE)

    override suspend fun loadSubscriptions(): SubscriptionsView = error(UNAVAILABLE)
    override suspend fun listSubscriptionSuggestions(): List<SubscriptionSuggestionView> = error(UNAVAILABLE)
    override suspend fun acceptSuggestion(envelopeId: String, description: String, amount: Money, dayOfMonth: Int) =
        error(UNAVAILABLE)
    override suspend fun dismissSuggestion(envelopeId: String, description: String) = error(UNAVAILABLE)
    override suspend fun loadBills(month: YearMonth): List<BillView> = error(UNAVAILABLE)
    override suspend fun listEnvelopes(month: YearMonth?): List<EnvelopeView> = error(UNAVAILABLE)
    override suspend fun createEnvelope(envelope: NewEnvelope): EnvelopeView = error(UNAVAILABLE)
    override suspend fun updateEnvelope(id: String, edit: EnvelopeEdit): EnvelopeView = error(UNAVAILABLE)
    override suspend fun archiveEnvelope(id: String) = error(UNAVAILABLE)
    override suspend fun resetGoal(id: String) = error(UNAVAILABLE)
    override suspend fun ensureUncategorized(): EnvelopeView = error(UNAVAILABLE)

    override suspend fun listActiveAlerts(): List<InAppAlertView> = error(UNAVAILABLE)
    override suspend fun loadNotificationPreferences(): NotificationPreferencesView = error(UNAVAILABLE)
    override suspend fun saveNotificationPreferences(preferences: NotificationPreferencesView): NotificationPreferencesView =
        error(UNAVAILABLE)
    override suspend fun hasExpenseToday(): Boolean = error(UNAVAILABLE)
    override suspend fun loadUserNote(): UserNoteView = error(UNAVAILABLE)
    override suspend fun saveUserNote(text: String): UserNoteView = error(UNAVAILABLE)
    override suspend fun dismissAlert(id: String) = error(UNAVAILABLE)

    override suspend fun listParticipants(envelopeId: String): List<ParticipantView> = error(UNAVAILABLE)
    override suspend fun inviteParticipant(envelopeId: String, email: String): ParticipantView = error(UNAVAILABLE)
    override suspend fun removeParticipant(envelopeId: String, userId: String) = error(UNAVAILABLE)

    override suspend fun getSharingRules(envelopeId: String): SharingRulesView = error(UNAVAILABLE)
    override suspend fun updateSharingRules(envelopeId: String, rules: SharingRulesView): SharingRulesView =
        error(UNAVAILABLE)
    override suspend fun setParticipantProfile(
        envelopeId: String,
        userId: String,
        profile: ParticipantProfile,
        approvalLimit: Money?,
        monthlyAllowance: Money?,
    ) = error(UNAVAILABLE)
    override suspend fun getIncomeConsent(envelopeId: String): IncomeConsentView = error(UNAVAILABLE)
    override suspend fun updateIncomeConsent(envelopeId: String, useInSplit: Boolean, showAmount: Boolean): IncomeConsentView =
        error(UNAVAILABLE)
    override suspend fun getSplit(envelopeId: String, month: String): SplitView = error(UNAVAILABLE)
    override suspend fun getSettlement(envelopeId: String, from: String?, to: String?): SettlementView = error(UNAVAILABLE)
    override suspend fun registerSettlementPayment(envelopeId: String, payerId: String, amount: Money) =
        error(UNAVAILABLE)
    override suspend fun listApprovals(envelopeId: String): List<PendingExpenseView> = error(UNAVAILABLE)
    override suspend fun approveExpense(envelopeId: String, approvalId: String) = error(UNAVAILABLE)
    override suspend fun rejectExpense(envelopeId: String, approvalId: String) = error(UNAVAILABLE)

    override suspend fun listRecurring(envelopeId: String): List<RecurringEntryView> = error(UNAVAILABLE)
    override suspend fun createRecurring(envelopeId: String, input: RecurringEntryInput): RecurringEntryView =
        error(UNAVAILABLE)
    override suspend fun updateRecurring(
        envelopeId: String,
        id: String,
        input: RecurringEntryInput,
        active: Boolean,
    ): RecurringEntryView = error(UNAVAILABLE)
    override suspend fun deleteRecurring(envelopeId: String, id: String) = error(UNAVAILABLE)
    override suspend fun listPendingOccurrences(): PendingOccurrencesView = error(UNAVAILABLE)
    override suspend fun confirmOccurrence(id: String, amount: Money?, occurredAt: String?) = error(UNAVAILABLE)
    override suspend fun discardOccurrence(id: String) = error(UNAVAILABLE)

    override suspend fun loadDashboard(month: YearMonth?): FinancialDashboard = error(UNAVAILABLE)
    override suspend fun listEntries(envelopeId: String, month: YearMonth?): List<LedgerEntryView> = error(UNAVAILABLE)
    override suspend fun createEntry(envelopeId: String, entry: NewLedgerEntry): LedgerEntryView = error(UNAVAILABLE)
    override suspend fun loadExpenseSuggestions(): ExpenseSuggestions = error(UNAVAILABLE)
    override suspend fun loadHistory(
        from: String,
        to: String,
        page: Int,
        includeDeleted: Boolean,
        filter: HistoryFilter,
        size: Int,
    ): HistoryPageView = error(UNAVAILABLE)
    override suspend fun loadHistorySummary(from: String, to: String): HistorySummaryView = error(UNAVAILABLE)
    override suspend fun loadTimeline(
        from: String,
        to: String,
        types: List<String>,
        q: String,
        cursor: String?,
        size: Int,
    ): TimelinePageView = error(UNAVAILABLE)
    override suspend fun updateEntry(id: String, edit: LedgerEntryEdit): LedgerEntryView = error(UNAVAILABLE)
    override suspend fun deleteEntry(id: String) = error(UNAVAILABLE)
    override suspend fun listEntryRevisions(id: String, page: Int): LedgerEntryRevisionPageView = error(UNAVAILABLE)

    override suspend fun loadIncome(month: YearMonth?): IncomeView? = error(UNAVAILABLE)
    override suspend fun saveIncome(amount: Money): IncomeView = error(UNAVAILABLE)
    override suspend fun loadIncomeHistory(page: Int): IncomeHistoryPageView = error(UNAVAILABLE)

    override suspend fun listExtraIncome(month: YearMonth): ExtraIncomeListView = error(UNAVAILABLE)
    override suspend fun createExtraIncome(input: NewExtraIncome): ExtraIncomeView = error(UNAVAILABLE)
    override suspend fun deleteExtraIncome(id: String) = error(UNAVAILABLE)

    override suspend fun downloadReport(
        report: ReportId,
        from: String,
        to: String,
        format: ReportFormat,
    ): DownloadedReport = error(UNAVAILABLE)

    override suspend fun loadLimitSpendingPace(month: String): List<LimitSpendingPaceRow> = error(UNAVAILABLE)

    override suspend fun loadSummary(): PortfolioSummaryView = error(UNAVAILABLE)
    override suspend fun registerStockLot(input: NewStockLot): StockLotView = error(UNAVAILABLE)
    override suspend fun deleteStockLot(id: String) = error(UNAVAILABLE)
    override suspend fun changeStockAssetType(ticker: String, assetType: AssetType) = error(UNAVAILABLE)
    override suspend fun registerCdb(input: NewCdbPosition): CdbPositionView = error(UNAVAILABLE)
    override suspend fun deleteCdb(id: String) = error(UNAVAILABLE)
    override suspend fun listTreasuryBonds(): List<TreasuryBondView> = error(UNAVAILABLE)
    override suspend fun registerTreasuryPosition(input: NewTreasuryPosition) = error(UNAVAILABLE)
    override suspend fun deleteTreasuryPosition(id: String) = error(UNAVAILABLE)
    override suspend fun registerSavingsDeposit(input: NewSavingsDeposit) = error(UNAVAILABLE)
    override suspend fun deleteSavingsDeposit(id: String) = error(UNAVAILABLE)
    override suspend fun listIncomes(): List<InvestmentIncomeView> = error(UNAVAILABLE)
    override suspend fun registerIncome(input: NewInvestmentIncome) = error(UNAVAILABLE)
    override suspend fun deleteIncome(id: String) = error(UNAVAILABLE)
    override suspend fun compare(input: ComparisonRequest): List<ComparisonResultView> = error(UNAVAILABLE)
    override suspend fun loadEvolution(): List<EvolutionMonthView> = error(UNAVAILABLE)
    override suspend fun downloadStockImportTemplate(): DownloadedReport = error(UNAVAILABLE)
    override suspend fun previewStockImport(file: StockImportFile): List<StockImportLine> = error(UNAVAILABLE)
    override suspend fun confirmStockImport(lines: List<StockImportConfirmLine>): StockImportResult = error(UNAVAILABLE)

    override suspend fun loadClosing(month: String?): MonthClosingView = error(UNAVAILABLE)
    override suspend fun acknowledge(month: String) = error(UNAVAILABLE)
    override suspend fun applyActions(month: String, actions: MonthClosingActionsInput) = error(UNAVAILABLE)
}
