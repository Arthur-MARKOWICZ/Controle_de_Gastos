package br.com.controlegastos.app

import java.io.File
import org.json.JSONArray
import org.json.JSONObject

private const val DATA_COPY_PREFIX = "verbas-meus-dados-"

/**
 * Implementação Android de todas as portas do aplicativo.
 *
 * O parsing é manual com `org.json`, como no restante do módulo: o projeto não
 * carrega biblioteca de serialização e os corpos são pequenos e estáveis.
 */
private const val BUSINESS_PROFILE = "/api/v1/business/profile"
private const val BUDGET_SPLIT = "/api/v1/envelopes/budget-split"

class AndroidApiGateway(
    private val client: AndroidApiClient,
    /** Diretório privado onde os relatórios baixados ficam até serem compartilhados. */
    private val cacheDir: File,
    /** Chamado quando a sessão é encerrada, para os widgets largarem os valores. */
    private val onSessionEnded: suspend () -> Unit = {},
) : AuthGateway, EnvelopeGateway, LedgerGateway, IncomeGateway, ReportGateway, AlertGateway, SharingGateway,
    RecurringGateway, NotificationGateway, InvestmentsGateway, MonthClosingGateway, ExtraIncomeGateway, UserNoteGateway, ProjectionGateway,
    SharedEnvelopeGateway, SubscriptionsGateway, BusinessGateway, DataExportGateway, AccountDeletionGateway,
    BudgetSplitGateway {

    // ------------------------------------------------- divisão de renda (ADR-0057)

    override suspend fun loadBudgetSplit(): BudgetSplitView {
        val body = client.requestJson("GET", BUDGET_SPLIT, failure = "Não foi possível carregar a divisão de renda")
        return BudgetSplitView(
            income = body.optJSONObject("income")?.let(::money),
            available = body.optJSONObject("available")?.let(::money),
            split = body.optJSONObject("split")?.let { split ->
                SavedSplit(
                    BudgetSplitTemplate.valueOf(split.getString("template")),
                    split.getJSONArray("parts").mapObjects { part ->
                        SplitPart(
                            name = part.getString("name"),
                            purpose = EnvelopePurpose.valueOf(part.getString("purpose")),
                            wealthAllocation = part.getBoolean("wealthAllocation"),
                            percentage = part.getInt("percentage"),
                        )
                    },
                )
            },
        )
    }

    override suspend fun confirmBudgetSplit(confirmation: BudgetSplitConfirmation) {
        val parts = JSONArray()
        confirmation.parts.forEach {
            parts.put(
                JSONObject().put("name", it.name).put("purpose", it.purpose.api)
                    .put("wealthAllocation", it.wealthAllocation).put("percentage", it.percentage),
            )
        }
        val envelopes = JSONArray()
        confirmation.envelopes.forEach {
            envelopes.put(
                JSONObject().put("name", it.name).put("purpose", it.purpose.api)
                    .put("wealthAllocation", it.wealthAllocation).put("amount", moneyJson(it.amount)),
            )
        }
        client.request(
            "POST", BUDGET_SPLIT,
            jsonBody = JSONObject().put("template", confirmation.template.name).put("parts", parts)
                .put("envelopes", envelopes).put("expectedAvailable", moneyJson(confirmation.expectedAvailable))
                .toString(),
        ).orThrow("Não foi possível criar as verbas")
    }

    // ---------------------------------------------------------------- negócio (ADR-0049)

    override suspend fun loadBusinessProfile(): BusinessProfileView? {
        val response = client.request("GET", BUSINESS_PROFILE)
        if (response.status == 404) return null
        return readBusinessProfile(JSONObject(response.orThrow("Não foi possível carregar o negócio").body))
    }

    override suspend fun saveBusinessProfile(profile: BusinessProfileView): BusinessProfileView = readBusinessProfile(
        client.requestJson(
            "PUT", BUSINESS_PROFILE,
            jsonBody = JSONObject().put("type", profile.type.name).put("budgetMode", profile.budgetMode.name)
                .apply { profile.openingDate?.let { put("openingDate", it) } }.toString(),
            failure = "Não foi possível salvar o perfil",
        ),
    )

    override suspend fun deleteBusinessProfile() {
        client.request("DELETE", BUSINESS_PROFILE).orThrow("Não foi possível desativar o perfil")
    }

    override suspend fun loadRevenues(year: Int): List<BusinessRevenueView> = client.requestJson(
        "GET", "/api/v1/business/revenues", query = mapOf("year" to year.toString()),
        failure = "Não foi possível carregar as receitas",
    ).getJSONArray("items").mapObjects { json ->
        BusinessRevenueView(
            id = json.getString("id"),
            amount = money(json.getJSONObject("amount")),
            description = json.getString("description"),
            receivedOn = json.getString("receivedOn"),
        )
    }

    override suspend fun createRevenue(amount: Money, description: String, receivedOn: String) {
        val body = JSONObject()
            .put("amount", JSONObject().put("amount", amount.toApiAmount()).put("currency", "BRL"))
            .put("description", description)
            .put("receivedOn", receivedOn)
        client.request("POST", "/api/v1/business/revenues", jsonBody = body.toString())
            .orThrow("Não foi possível registrar a receita")
    }

    override suspend fun deleteRevenue(id: String) {
        client.request("DELETE", "/api/v1/business/revenues/$id").orThrow("Não foi possível remover a receita")
    }

    override suspend fun loadBusinessSummary(year: Int): BusinessSummaryView {
        val json = client.requestJson(
            "GET", "/api/v1/business/revenues/summary", query = mapOf("year" to year.toString()),
            failure = "Não foi possível carregar o faturamento",
        )
        return BusinessSummaryView(
            year = json.getInt("year"),
            revenue = money(json.getJSONObject("revenue")),
            limit = json.optJSONObject("limit")?.let(::money),
            percent = if (json.isNull("percent")) null else json.getDouble("percent"),
            remaining = json.optJSONObject("remaining")?.let(::money),
            law = json.optStringOrNull("law"),
            checkedOn = json.optStringOrNull("checkedOn"),
        )
    }

    override suspend fun loadDas(): List<DasView> = client.requestJson(
        "GET", "/api/v1/business/das", failure = "Não foi possível carregar o DAS",
    ).getJSONArray("items").mapObjects { json ->
        DasView(json.getString("competence"), json.getString("dueDate"), json.getBoolean("paid"))
    }

    override suspend fun setDasPaid(competence: String, paid: Boolean) {
        client.request(if (paid) "PUT" else "DELETE", "/api/v1/business/das/$competence")
            .orThrow("Não foi possível atualizar o DAS")
    }

    private fun readBusinessProfile(json: JSONObject) = BusinessProfileView(
        type = BusinessType.valueOf(json.getString("type")),
        openingDate = json.optStringOrNull("openingDate"),
        budgetMode = BudgetMode.valueOf(json.getString("budgetMode")),
    )


    // ---------------------------------------------------------------- sessão

    override suspend fun restore(): AuthUser? {
        if (!client.hasStoredSession) return null
        return runCatching { if (client.refreshSession()) currentUser() else null }.getOrNull()
    }

    override suspend fun login(email: String, password: String): AuthUser {
        val response = client
            .request("POST", "/api/v1/auth/login", jsonBody = credentials(email, password), authenticated = false)
            .orThrow("Não foi possível entrar")
        val body = JSONObject(response.body)
        if (body.optBoolean("mfaRequired", false)) throw MfaRequiredException(body.getString("challengeId"))
        client.rememberSession(response)
        return currentUser()
    }

    override suspend fun register(email: String, password: String) {
        client.request("POST", "/api/v1/auth/register", jsonBody = credentials(email, password), authenticated = false)
            .orThrow("Não foi possível cadastrar")
    }

    override suspend fun logout() {
        try {
            client.request("POST", "/api/v1/auth/logout")
        } finally {
            client.clearSession()
            reportsDirectory().listFiles().orEmpty().filter { it.name.startsWith(DATA_COPY_PREFIX) }
                .forEach(File::delete)
            onSessionEnded()
        }
    }

    private suspend fun currentUser(): AuthUser {
        val body = client.requestJson("GET", "/api/v1/users/me", failure = "Sessão expirada")
        return AuthUser(body.getString("id"), body.getString("email"), body.getBoolean("emailVerified"))
    }

    // -------------------------------------------------------------------- MFA

    override suspend fun verifyMfa(challengeId: String, code: String): AuthUser {
        val payload = JSONObject().put("challengeId", challengeId).put("code", code).toString()
        val response = client.request("POST", "/api/v1/auth/mfa/verify", jsonBody = payload, authenticated = false)
            .orThrow("Não foi possível confirmar o código")
        client.rememberSession(response)
        return currentUser()
    }

    override suspend fun verifyRecoveryCode(challengeId: String, recoveryCode: String): String {
        val payload = JSONObject().put("challengeId", challengeId).put("recoveryCode", recoveryCode).toString()
        return client.requestJson(
            "POST", "/api/v1/auth/mfa/recovery", jsonBody = payload, authenticated = false,
            failure = "Não foi possível usar o código de recuperação",
        ).getString("restrictedToken")
    }

    override suspend fun startMfaEnrollment(password: String, restrictedToken: String?): MfaEnrollmentStart {
        val body = client.requestJson(
            "POST", "/api/v1/mfa/enroll", jsonBody = JSONObject().put("password", password).toString(),
            bearer = restrictedToken, failure = "Não foi possível iniciar a configuração do MFA",
        )
        return MfaEnrollmentStart(
            otpauthUri = body.getString("otpauthUri"),
            qrImageDataUri = body.getString("qrImageDataUri"),
            manualEntryKey = body.getString("manualEntryKey"),
            pendingExpiresAt = body.getString("pendingExpiresAt"),
        )
    }

    override suspend fun confirmMfaEnrollment(code: String, restrictedToken: String?): List<String> =
        client.requestJson(
            "POST", "/api/v1/mfa/enroll/confirm", jsonBody = JSONObject().put("code", code).toString(),
            bearer = restrictedToken, failure = "Não foi possível confirmar o MFA",
        ).stringList("recoveryCodes")

    override suspend fun disableMfa(password: String) {
        client.request("POST", "/api/v1/mfa/disable", jsonBody = JSONObject().put("password", password).toString())
            .orThrow("Não foi possível desativar o MFA")
    }

    override suspend fun regenerateRecoveryCodes(password: String): List<String> = client.requestJson(
        "POST", "/api/v1/mfa/recovery-codes", jsonBody = JSONObject().put("password", password).toString(),
        failure = "Não foi possível gerar novos códigos",
    ).stringList("recoveryCodes")

    override suspend fun mfaStatus(): MfaStatus {
        val body = client.requestJson("GET", "/api/v1/mfa/status", failure = "Não foi possível consultar o MFA")
        return MfaStatus(body.getString("status"), body.optStringOrNull("pendingExpiresAt"))
    }

    // ------------------------------------------------------- métodos de login

    override suspend fun requestPasswordReset(email: String) {
        client.request(
            "POST", "/api/v1/auth/password-reset-requests",
            jsonBody = JSONObject().put("email", email).toString(), authenticated = false,
        ).orThrow("Não foi possível enviar o e-mail de redefinição")
    }

    override suspend fun loginMethods(): LoginMethods {
        val body = client.requestJson(
            "GET", "/api/v1/auth/login-methods",
            failure = "Não foi possível consultar seus métodos de login",
        )
        return LoginMethods(
            hasPassword = body.getBoolean("hasPassword"),
            linkedProviders = body.stringList("linkedProviders").mapNotNull(OAuthProvider::fromApiOrNull),
        )
    }

    override suspend fun addPassword(password: String) {
        client.request("POST", "/api/v1/auth/password", jsonBody = JSONObject().put("password", password).toString())
            .orThrow("Não foi possível cadastrar a senha")
    }

    override suspend fun unlinkProvider(provider: OAuthProvider) {
        client.request("DELETE", "/api/v1/auth/oauth/${provider.api}")
            .orThrow("Não foi possível desconectar ${provider.label}")
    }

    override fun oauthStartUrl(provider: OAuthProvider): String =
        client.absoluteUrl("/api/v1/auth/oauth/${provider.api}/start", mapOf("client" to "mobile"))

    override suspend fun oauthConnectAuthorizationUrl(provider: OAuthProvider): String {
        val body = client.requestJson(
            "POST",
            "/api/v1/auth/oauth/${provider.api}/authorize-url",
            failure = "Não foi possível iniciar a conexão com ${provider.label}",
        )
        return body.getString("authorizationUrl")
    }

    override suspend fun redeemOAuthHandoff(code: String): AuthUser {
        val response = client.request(
            "POST", "/api/v1/auth/oauth/mobile-handoff",
            jsonBody = JSONObject().put("code", code).toString(), authenticated = false,
        ).orThrow("Não foi possível concluir o login social")
        // O refresh vem no corpo, não em cookie: o navegador do sistema não o
        // compartilha com o aplicativo.
        client.adoptSession(JSONObject(response.body))
        return currentUser()
    }

    // ---------------------------------------------------------------- verbas

    override suspend fun listEnvelopes(month: YearMonth?): List<EnvelopeView> {
        val response = client.request("GET", "/api/v1/envelopes", query = monthQuery(month))
            .orThrow("Não foi possível carregar suas verbas")
        return JSONArray(response.body).mapObjects(::readEnvelope)
    }

    override suspend fun createEnvelope(envelope: NewEnvelope): EnvelopeView = readEnvelope(
        client.requestJson(
            "POST", "/api/v1/envelopes", jsonBody = envelope.toJson(),
            failure = "Não foi possível criar a verba",
        ),
    )

    override suspend fun updateEnvelope(id: String, edit: EnvelopeEdit): EnvelopeView {
        require(!edit.isEmpty) { "Nenhuma alteração informada" }
        return readEnvelope(
            client.requestJson(
                "PATCH", "/api/v1/envelopes/$id", jsonBody = edit.toJson(),
                failure = "Não foi possível salvar a verba",
            ),
        )
    }

    override suspend fun archiveEnvelope(id: String) {
        client.request("POST", "/api/v1/envelopes/$id/archive").orThrow("Não foi possível encerrar a verba")
    }

    override suspend fun resetGoal(id: String) {
        client.request("POST", "/api/v1/envelopes/$id/reset-goal").orThrow("Não foi possível reiniciar a meta")
    }

    override suspend fun ensureUncategorized(): EnvelopeView = readEnvelope(
        client.requestJson(
            "PUT", "/api/v1/envelopes/uncategorized",
            failure = "Não foi possível preparar o gasto sem categoria",
        ),
    )

    // ----------------------------------------------------------- lançamentos

    override suspend fun loadDashboard(month: YearMonth?): FinancialDashboard {
        val body = client.requestJson(
            "GET", "/api/v1/ledger/summary", query = monthQuery(month),
            failure = "Não foi possível carregar suas verbas",
        )
        return FinancialDashboard(
            income = body.optJSONObject("income")?.let {
                IncomeView(
                    amount = Money.fromApiAmount(it.getString("amount")),
                    effectiveFrom = it.optString("effectiveFrom", ""),
                    changedAt = it.optString("changedAt", ""),
                )
            },
            allocated = money(body.getJSONObject("allocated")),
            unallocated = money(body.getJSONObject("unallocated")),
            usagePct = body.optDouble("usagePct", 0.0),
            envelopes = body.getJSONArray("envelopes").mapObjects(::readEnvelope),
        )
    }

    override suspend fun listEntries(envelopeId: String, month: YearMonth?): List<LedgerEntryView> =
        client.requestJson(
            "GET", "/api/v1/envelopes/$envelopeId/entries", query = monthQuery(month) + ("size" to "100"),
            failure = "Não foi possível carregar os lançamentos",
        ).getJSONArray("items").mapObjects(::readEntry)

    override suspend fun createEntry(envelopeId: String, entry: NewLedgerEntry): LedgerEntryView {
        val response = client.request("POST", "/api/v1/envelopes/$envelopeId/entries", jsonBody = entry.toJson())
            .orThrow("Não foi possível registrar o lançamento")
        val body = JSONObject(response.body)
        // 202: gasto pendente de aprovação do proprietário (ADR-0041); ainda não há lançamento.
        if (response.status == 202) {
            return LedgerEntryView(
                id = body.getString("id"), envelopeId = envelopeId, kind = entry.kind, amount = entry.amount,
                occurredAt = entry.occurredAt, description = entry.description, pendingApproval = true,
                currency = entry.currency,
            )
        }
        return readEntry(body)
    }

    override suspend fun loadExpenseSuggestions(): ExpenseSuggestions {
        val body = client.requestJson(
            "GET",
            "/api/v1/ledger/expense-suggestions",
            failure = "Não foi possível carregar sugestões de lançamento",
        )
        val items = body.getJSONArray("items").mapObjects { node ->
            ExpenseSuggestionItem(
                envelopeId = node.getString("envelopeId"),
                name = node.getString("name"),
                suggestedAmount = node.optJSONObject("suggestedAmount")?.let { money(it) },
            )
        }
        return ExpenseSuggestions(asOf = body.getString("asOf"), items = items)
    }

    override suspend fun loadHistory(
        from: String,
        to: String,
        page: Int,
        includeDeleted: Boolean,
        filter: HistoryFilter,
        size: Int,
    ): HistoryPageView {
        val body = client.requestJson(
            "GET", "/api/v1/history",
            query = mapOf(
                "from" to from,
                "to" to to,
                "page" to page.toString(),
                "size" to size.toString(),
                "includeDeleted" to includeDeleted.takeIf { it }?.toString(),
                "q" to filter.query.trim().takeIf { it.isNotEmpty() },
                "envelopeId" to filter.envelopeId,
            ),
            failure = "Não foi possível carregar o histórico",
        )
        return readHistoryPage(body, page)
    }

    override suspend fun loadTimeline(
        from: String,
        to: String,
        types: List<String>,
        q: String,
        cursor: String?,
        size: Int,
    ): TimelinePageView {
        val body = client.requestJson(
            "GET", "/api/v1/timeline",
            query = mapOf(
                "from" to from,
                "to" to to,
                "types" to types.takeIf { it.isNotEmpty() }?.joinToString(","),
                "q" to q.trim().takeIf { it.isNotEmpty() },
                "cursor" to cursor,
                "size" to size.toString(),
            ),
            failure = "Não foi possível carregar a linha do tempo",
        )
        return TimelinePageView(
            items = body.getJSONArray("items").mapObjects { item ->
                TimelineItemView(
                    id = item.getString("id"),
                    type = item.getString("type"),
                    occurredAt = item.getString("occurredAt"),
                    amount = item.optJSONObject("amount")?.let(::money),
                    description = item.optStringOrNull("description"),
                    summary = item.optStringOrNull("summary"),
                    currency = currency(item.optJSONObject("amount")),
                )
            },
            nextCursor = body.optStringOrNull("nextCursor"),
        )
    }

    override suspend fun loadHistorySummary(from: String, to: String): HistorySummaryView {
        val body = client.requestJson(
            "GET", "/api/v1/history/summary", query = mapOf("from" to from, "to" to to),
            failure = "Não foi possível carregar o resumo do período",
        )
        return HistorySummaryView(
            income = money(body.getJSONObject("income")),
            expenses = money(body.getJSONObject("expenses")),
            applied = money(body.getJSONObject("applied")),
            netBalance = money(body.getJSONObject("netBalance")),
            accumulatedBalance = money(body.getJSONObject("accumulatedBalance")),
            monthlyTotals = body.getJSONArray("monthlyTotals").mapObjects {
                MonthlyTotalView(it.getString("month"), money(it.getJSONObject("amount")))
            },
            purposeTotals = body.getJSONArray("purposeTotals").mapObjects {
                PurposeTotalView(it.getString("purpose"), money(it.getJSONObject("amount")))
            },
            foreignTotals = currencyTotals(body),
        )
    }

    override suspend fun updateEntry(id: String, edit: LedgerEntryEdit): LedgerEntryView = readEntry(
        client.requestJson(
            "PATCH", "/api/v1/ledger/entries/$id",
            jsonBody = edit.toJson(),
            failure = "Não foi possível salvar o lançamento",
        ),
    )

    override suspend fun deleteEntry(id: String) {
        client.request("DELETE", "/api/v1/ledger/entries/$id").orThrow("Não foi possível excluir o lançamento")
    }

    override suspend fun listEntryRevisions(id: String, page: Int): LedgerEntryRevisionPageView {
        val body = client.requestJson(
            "GET", "/api/v1/ledger/entries/$id/revisions",
            query = mapOf("page" to page.toString(), "size" to "20"),
            failure = "Não foi possível carregar as alterações",
        )
        return LedgerEntryRevisionPageView(
            items = body.getJSONArray("items").mapObjects { json ->
                LedgerEntryRevisionView(
                    id = json.getString("id"),
                    action = json.getString("action"),
                    previousAmount = money(json.getJSONObject("previousAmount")),
                    previousDescription = json.optStringOrNull("previousDescription"),
                    previousEnvelopeId = json.getString("previousEnvelopeId"),
                    changedAt = json.getString("changedAt"),
                    currency = currency(json.getJSONObject("previousAmount")),
                )
            },
            hasNext = body.optBoolean("hasNext", false),
        )
    }

    // -------------------------------------------------------- fechamento do mês

    override suspend fun loadClosing(month: String?): MonthClosingView {
        val body = client.requestJson(
            "GET",
            "/api/v1/month-closing",
            query = mapOf("month" to month),
            failure = "Não foi possível carregar o fechamento do mês",
        )
        return readMonthClosing(body)
    }

    override suspend fun acknowledge(month: String) {
        client.request("POST", "/api/v1/month-closing/$month/ack")
            .orThrow("Não foi possível confirmar o fechamento")
    }

    override suspend fun applyActions(month: String, actions: MonthClosingActionsInput) {
        client.request(
            "POST",
            "/api/v1/month-closing/$month/actions",
            jsonBody = actions.toJson(),
        ).orThrow("Não foi possível aplicar as ações do fechamento")
    }

    // ------------------------------------------------------------------ renda

    override suspend fun loadIncome(month: YearMonth?): IncomeView? {
        val response = client.request("GET", "/api/v1/income", query = monthQuery(month))
        // A API responde 404 quando o mês ainda não tem renda configurada.
        if (response.status == 404) return null
        val body = JSONObject(response.orThrow("Não foi possível carregar a renda").body)
        return readIncome(body)
    }

    override suspend fun saveIncome(amount: Money): IncomeView = readIncome(
        client.requestJson(
            "PUT", "/api/v1/income",
            // O corpo aceita exatamente um campo; qualquer chave extra devolve 400.
            jsonBody = JSONObject().put("amount", amount.toApiAmount()).toString(),
            failure = "Não foi possível salvar a renda",
        ),
    )

    override suspend fun loadIncomeHistory(page: Int): IncomeHistoryPageView {
        val body = client.requestJson(
            "GET", "/api/v1/income/history", query = mapOf("page" to page.toString(), "size" to "20"),
            failure = "Não foi possível carregar o histórico de renda",
        )
        return IncomeHistoryPageView(
            items = body.getJSONArray("items").mapObjects {
                IncomeHistoryItemView(
                    id = it.getString("id"),
                    amount = Money.fromApiAmount(it.getString("amount")),
                    effectiveFrom = it.getString("effectiveFrom"),
                    changedAt = it.getString("changedAt"),
                )
            },
            page = body.optInt("page", page),
            hasNext = body.optBoolean("hasNext", false),
        )
    }

    // ---------------------------------------------------------------- alertas

    override suspend fun listActiveAlerts(): List<InAppAlertView> {
        val body = client.requestJson("GET", "/api/v1/alerts", failure = "Não foi possível carregar os alertas")
        return body.getJSONArray("items").mapObjects { json ->
            InAppAlertView(
                id = json.getString("id"),
                type = json.getString("type"),
                envelopeId = json.optStringOrNull("envelopeId"),
                envelopeName = json.optStringOrNull("envelopeName"),
                referenceMonth = json.getString("referenceMonth"),
                createdAt = json.getString("createdAt"),
                envelopePurpose = json.optStringOrNull("envelopePurpose"),
            )
        }
    }

    override suspend fun dismissAlert(id: String) {
        client.request("POST", "/api/v1/alerts/$id/dismiss")
            .orThrow("Não foi possível dispensar o alerta")
    }

    // ---------------------------------------------------------------- notificações (ADR-0033)

    override suspend fun loadNotificationPreferences(): NotificationPreferencesView = readNotificationPreferences(
        client.requestJson("GET", "/api/v1/notifications/preferences", failure = "Não foi possível carregar o lembrete"),
    )

    override suspend fun saveNotificationPreferences(preferences: NotificationPreferencesView): NotificationPreferencesView =
        readNotificationPreferences(
            client.requestJson(
                "PUT",
                "/api/v1/notifications/preferences",
                jsonBody = notificationPreferencesJson(preferences),
                failure = "Não foi possível salvar o lembrete",
            ),
        )

    override suspend fun hasExpenseToday(): Boolean = readHasExpense(
        client.requestJson("GET", "/api/v1/notifications/today", failure = "Não foi possível consultar os gastos de hoje"),
    )

    // ------------------------------------------------------------ anotação

    override suspend fun loadUserNote(): UserNoteView = readUserNote(
        client.requestJson("GET", "/api/v1/users/me/note", failure = "Não foi possível carregar as anotações"),
    )

    override suspend fun saveUserNote(text: String): UserNoteView = readUserNote(
        client.requestJson(
            "PUT",
            "/api/v1/users/me/note",
            jsonBody = userNoteJson(text),
            failure = "Não foi possível salvar as anotações",
        ),
    )

    // ------------------------------------------------------ compartilhamento

    override suspend fun listParticipants(envelopeId: String): List<ParticipantView> {
        val body = client.requestJson(
            "GET", "/api/v1/envelopes/$envelopeId/participants",
            failure = "Não foi possível carregar os participantes",
        )
        return body.getJSONArray("items").mapObjects(::readParticipant)
    }

    override suspend fun inviteParticipant(envelopeId: String, email: String): ParticipantView = readParticipant(
        client.requestJson(
            "POST", "/api/v1/envelopes/$envelopeId/participants",
            jsonBody = JSONObject().put("email", email).toString(),
            failure = "Não foi possível convidar este e-mail",
        ),
    )

    override suspend fun removeParticipant(envelopeId: String, userId: String) {
        client.request("DELETE", "/api/v1/envelopes/$envelopeId/participants/$userId")
            .orThrow("Não foi possível remover o participante")
    }

    // ------------------------------------------- compartilhamento avançado

    private val sharedBase = "/api/v1/envelopes"

    override suspend fun getSharingRules(envelopeId: String): SharingRulesView = readRules(
        client.requestJson("GET", "$sharedBase/$envelopeId/sharing-rules", failure = "Não foi possível carregar as regras"),
    )

    override suspend fun updateSharingRules(envelopeId: String, rules: SharingRulesView): SharingRulesView = readRules(
        client.requestJson(
            "PUT", "$sharedBase/$envelopeId/sharing-rules",
            jsonBody = JSONObject()
                .put("splitMode", rules.splitMode.api)
                .put("approvalThreshold", rules.approvalThreshold?.toApiAmount() ?: JSONObject.NULL)
                .toString(),
            failure = "Não foi possível salvar as regras",
        ),
    )

    override suspend fun setParticipantProfile(
        envelopeId: String,
        userId: String,
        profile: ParticipantProfile,
        approvalLimit: Money?,
        monthlyAllowance: Money?,
    ) {
        client.requestJson(
            "PUT", "$sharedBase/$envelopeId/participants/$userId/profile",
            jsonBody = JSONObject()
                .put("profile", profile.api)
                .put("approvalLimit", approvalLimit?.toApiAmount() ?: JSONObject.NULL)
                .put("monthlyAllowance", monthlyAllowance?.toApiAmount() ?: JSONObject.NULL)
                .toString(),
            failure = "Não foi possível salvar o perfil",
        )
    }

    override suspend fun getIncomeConsent(envelopeId: String): IncomeConsentView {
        val body = client.requestJson(
            "GET", "$sharedBase/$envelopeId/participants/me/income-consent",
            failure = "Não foi possível carregar o consentimento",
        )
        return IncomeConsentView(body.getBoolean("useInSplit"), body.getBoolean("showAmount"))
    }

    override suspend fun updateIncomeConsent(envelopeId: String, useInSplit: Boolean, showAmount: Boolean): IncomeConsentView {
        val body = client.requestJson(
            "PUT", "$sharedBase/$envelopeId/participants/me/income-consent",
            jsonBody = JSONObject().put("useInSplit", useInSplit).put("showAmount", showAmount).toString(),
            failure = "Não foi possível salvar o consentimento",
        )
        return IncomeConsentView(body.getBoolean("useInSplit"), body.getBoolean("showAmount"))
    }

    override suspend fun getSplit(envelopeId: String, month: String): SplitView {
        val response = client.request("GET", "$sharedBase/$envelopeId/split", query = mapOf("month" to month))
        throwIfConsentMissing(response)
        val body = JSONObject(response.orThrow("Não foi possível carregar a divisão").body)
        return SplitView(
            percentage = body.optStringOrNull("percentage"),
            shares = body.getJSONArray("shares").mapObjects { share ->
                SplitShareView(
                    userId = share.getString("userId"),
                    share = Money.fromApiAmount(share.getString("share")),
                    income = share.optStringOrNull("income")?.let(Money::fromApiAmount),
                )
            },
        )
    }

    override suspend fun getSettlement(envelopeId: String, from: String?, to: String?): SettlementView {
        val response = client.request("GET", "$sharedBase/$envelopeId/settlement", query = mapOf("from" to from, "to" to to))
        throwIfConsentMissing(response)
        val body = JSONObject(response.orThrow("Não foi possível carregar o acerto").body)
        return SettlementView(
            balances = body.getJSONArray("balances").mapObjects {
                BalanceView(
                    it.getString("userId"),
                    Money.fromApiAmount(it.getString("paid")),
                    Money.fromApiAmount(it.getString("fairShare")),
                    Money.fromApiAmount(it.getString("balance")),
                )
            },
            transfers = body.getJSONArray("transfers").mapObjects {
                TransferView(it.getString("from"), it.getString("to"), Money.fromApiAmount(it.getString("amount")))
            },
            currency = currency(body),
        )
    }

    override suspend fun registerSettlementPayment(envelopeId: String, payerId: String, amount: Money) {
        client.request(
            "POST", "$sharedBase/$envelopeId/settlement/payments",
            jsonBody = JSONObject().put("payerId", payerId).put("amount", amount.toApiAmount()).toString(),
        ).orThrow("Não foi possível registrar o recebimento")
    }

    override suspend fun listApprovals(envelopeId: String): List<PendingExpenseView> =
        client.requestJson("GET", "$sharedBase/$envelopeId/approvals", failure = "Não foi possível carregar as aprovações")
            .getJSONArray("items").mapObjects { item ->
                PendingExpenseView(
                    id = item.getString("id"),
                    requesterId = item.getString("requesterId"),
                    amount = money(item.getJSONObject("amount")),
                    description = item.optStringOrNull("description"),
                    occurredAt = item.getString("occurredAt"),
                    status = PendingStatus.entries.firstOrNull { it.name == item.optString("status") } ?: PendingStatus.PENDING,
                    currency = currency(item.getJSONObject("amount")),
                )
            }

    override suspend fun approveExpense(envelopeId: String, approvalId: String) {
        client.request("POST", "$sharedBase/$envelopeId/approvals/$approvalId/approve", jsonBody = "{}")
            .orThrow("Não foi possível aprovar o gasto")
    }

    override suspend fun rejectExpense(envelopeId: String, approvalId: String) {
        client.request("POST", "$sharedBase/$envelopeId/approvals/$approvalId/reject", jsonBody = "{}")
            .orThrow("Não foi possível rejeitar o gasto")
    }

    override suspend fun listOwnEntries(envelopeId: String): List<LedgerEntryView> = listEntries(envelopeId, null)

    private fun readRules(json: JSONObject) = SharingRulesView(
        splitMode = SplitMode.fromApi(json.optString("splitMode")),
        approvalThreshold = json.optStringOrNull("approvalThreshold")?.let(Money::fromApiAmount),
    )

    /** `409 INCOME_CONSENT_MISSING` vira [IncomeConsentMissing] com só os ids de quem falta. */
    private fun throwIfConsentMissing(response: ApiResponse) {
        if (response.status != 409 || response.problemCode() != "INCOME_CONSENT_MISSING") return
        val ids = JSONObject(response.body).optJSONArray("missingUserIds")
        throw IncomeConsentMissing(List(ids?.length() ?: 0) { ids!!.getString(it) })
    }

    // ----------------------------------------------------------- recorrências

    override suspend fun listRecurring(envelopeId: String): List<RecurringEntryView> {
        val response = client.request("GET", "/api/v1/envelopes/$envelopeId/recurring-entries")
            .orThrow("Não foi possível carregar as recorrências")
        return JSONArray(response.body).mapObjects(::readRecurring)
    }

    override suspend fun createRecurring(envelopeId: String, input: RecurringEntryInput): RecurringEntryView =
        readRecurring(
            client.requestJson(
                "POST", "/api/v1/envelopes/$envelopeId/recurring-entries", jsonBody = input.toJson().toString(),
                failure = "Não foi possível criar a recorrência",
            ),
        )

    override suspend fun updateRecurring(
        envelopeId: String,
        id: String,
        input: RecurringEntryInput,
        active: Boolean,
    ): RecurringEntryView = readRecurring(
        client.requestJson(
            "PUT", "/api/v1/envelopes/$envelopeId/recurring-entries/$id",
            jsonBody = input.toJson().put("active", active).toString(),
            failure = "Não foi possível salvar a recorrência",
        ),
    )

    override suspend fun deleteRecurring(envelopeId: String, id: String) {
        client.request("DELETE", "/api/v1/envelopes/$envelopeId/recurring-entries/$id")
            .orThrow("Não foi possível excluir a recorrência")
    }

    override suspend fun listPendingOccurrences(): PendingOccurrencesView {
        val body = client.requestJson(
            "GET", "/api/v1/recurring-occurrences/pending",
            failure = "Não foi possível carregar as recorrências pendentes",
        )
        return PendingOccurrencesView(
            current = body.getJSONArray("current").mapObjects(::readPending),
            overdue = body.getJSONArray("overdue").mapObjects(::readPending),
        )
    }

    override suspend fun confirmOccurrence(id: String, amount: Money?, occurredAt: String?) {
        val body = JSONObject().apply {
            amount?.let { put("amount", moneyJson(it)) }
            occurredAt?.let { put("occurredAt", it) }
        }
        client.requestJson(
            "POST", "/api/v1/recurring-occurrences/$id/confirm", jsonBody = body.toString(),
            failure = "Não foi possível confirmar a pendência",
        )
    }

    override suspend fun discardOccurrence(id: String) {
        client.request("POST", "/api/v1/recurring-occurrences/$id/discard")
            .orThrow("Não foi possível descartar a pendência")
    }

    // ------------------------------------------------------------ assinaturas

    override suspend fun loadSubscriptions(): SubscriptionsView {
        val body = client.requestJson(
            "GET", "/api/v1/subscriptions", failure = "Não foi possível carregar as assinaturas",
        )
        return SubscriptionsView(
            monthlyTotal = money(body.getJSONObject("monthlyTotal")),
            items = body.getJSONArray("items").mapObjects { item ->
                SubscriptionView(
                    id = item.getString("id"),
                    envelopeId = item.getString("envelopeId"),
                    envelopeName = item.getString("envelopeName"),
                    description = item.optStringOrNull("description"),
                    amount = money(item.getJSONObject("amount")),
                    dayOfMonth = item.getInt("dayOfMonth"),
                    active = item.getBoolean("active"),
                    nextDueDate = item.optStringOrNull("nextDueDate"),
                    priceIncrease = item.optJSONObject("priceIncrease")?.let {
                        PriceIncreaseView(
                            money(it.getJSONObject("previousAmount")),
                            money(it.getJSONObject("newAmount")),
                        )
                    },
                )
            },
        )
    }

    override suspend fun listSubscriptionSuggestions(): List<SubscriptionSuggestionView> =
        client.requestJson(
            "GET", "/api/v1/subscriptions/suggestions", failure = "Não foi possível carregar as sugestões",
        ).getJSONArray("items").mapObjects { item ->
            SubscriptionSuggestionView(
                envelopeId = item.getString("envelopeId"),
                envelopeName = item.getString("envelopeName"),
                description = item.getString("description"),
                amount = money(item.getJSONObject("amount")),
                dayOfMonth = item.getInt("dayOfMonth"),
            )
        }

    override suspend fun acceptSuggestion(envelopeId: String, description: String, amount: Money, dayOfMonth: Int) {
        val body = JSONObject()
            .put("envelopeId", envelopeId)
            .put("description", description)
            .put("amount", moneyJson(amount))
            .put("dayOfMonth", dayOfMonth)
        client.request("POST", "/api/v1/subscriptions/suggestions/accept", jsonBody = body.toString())
            .orThrow("Não foi possível aceitar a sugestão")
    }

    override suspend fun dismissSuggestion(envelopeId: String, description: String) {
        val body = JSONObject().put("envelopeId", envelopeId).put("description", description)
        client.request("POST", "/api/v1/subscriptions/suggestions/dismiss", jsonBody = body.toString())
            .orThrow("Não foi possível ignorar a sugestão")
    }

    override suspend fun loadBills(month: YearMonth): List<BillView> =
        client.requestJson(
            "GET", "/api/v1/subscriptions/calendar?month=${month.toApiMonth()}",
            failure = "Não foi possível carregar as contas do mês",
        ).getJSONArray("items").mapObjects { item ->
            BillView(
                date = item.getString("date"),
                title = item.getString("title"),
                envelopeId = item.getString("envelopeId"),
                envelopeName = item.getString("envelopeName"),
                amount = money(item.getJSONObject("amount")),
                status = BillStatus.valueOf(item.getString("status")),
            )
        }

    // ---------------------------------------------------------- rendas extras

    override suspend fun listExtraIncome(month: YearMonth): ExtraIncomeListView {
        val body = client.requestJson(
            "GET", "/api/v1/income/extra?month=${month.toApiMonth()}",
            failure = "Não foi possível carregar as rendas extras",
        )
        return ExtraIncomeListView(
            entries = body.getJSONArray("entries").mapObjects(::readExtraIncome),
            total = Money.fromApiAmount(body.getString("total")),
        )
    }

    override suspend fun createExtraIncome(input: NewExtraIncome): ExtraIncomeView = readExtraIncome(
        client.requestJson(
            "POST", "/api/v1/income/extra",
            jsonBody = JSONObject()
                .put("amount", input.amount.toApiAmount())
                .put("description", input.description)
                .put("date", input.date)
                .toString(),
            failure = "Não foi possível registrar a renda extra",
        ),
    )

    override suspend fun deleteExtraIncome(id: String) {
        client.request("DELETE", "/api/v1/income/extra/$id").orThrow("Não foi possível remover a renda extra")
    }

    private fun readExtraIncome(json: JSONObject) = ExtraIncomeView(
        id = json.getString("id"),
        amount = Money.fromApiAmount(json.getString("amount")),
        description = json.getString("description"),
        date = json.getString("date"),
        competence = json.getString("competence"),
    )

    // ------------------------------------------------------------- relatórios

    override suspend fun downloadReport(
        report: ReportId,
        from: String,
        to: String,
        format: ReportFormat,
    ): DownloadedReport = client.download(
        path = "/api/v1/reports/${report.api}",
        // o apoio ao IR é anual: a API recebe só o ano
        query = if (report == ReportId.TAX_SUPPORT) {
            mapOf("year" to from.take(4), "format" to format.api)
        } else {
            mapOf("from" to from, "to" to to, "format" to format.api)
        },
        failure = "Não foi possível gerar o relatório",
    ) { suggestedName, stream ->
        // Diretório privado do app: compartilhar por FileProvider dispensa
        // permissão de armazenamento, que o minSdk 24 ainda exigiria.
        val directory = reportsDirectory().apply { mkdirs() }
        val fileName = suggestedName ?: "${report.api}_${from}_$to.${format.extension}"
        val target = File(directory, fileName)
        target.outputStream().use(stream::copyTo)
        DownloadedReport(fileName = fileName, location = target.absolutePath)
    }

    override suspend fun deleteAccountWithPassword(password: String) {
        client.request(
            "DELETE",
            "/api/v1/privacy/account",
            jsonBody = JSONObject().put("password", password).toString(),
        ).orThrow("Não foi possível excluir a conta")
        client.clearSession()
        onSessionEnded()
    }

    override suspend fun deleteAccountWithReauth(reauthToken: String) {
        client.request(
            "DELETE",
            "/api/v1/privacy/account",
            jsonBody = JSONObject().put("reauthToken", reauthToken).toString(),
        ).orThrow("Não foi possível excluir a conta")
        client.clearSession()
        onSessionEnded()
    }

    override suspend fun oauthReauthAuthorizationUrl(provider: OAuthProvider): String {
        val body = client.requestJson(
            "POST",
            "/api/v1/auth/oauth/${provider.api}/reauth-url",
            jsonBody = JSONObject().put("client", "mobile").toString(),
            failure = "Não foi possível iniciar a reautenticação com ${provider.label}",
        )
        return body.getString("authorizationUrl")
    }

    override suspend fun redeemOAuthReauth(code: String): String {
        val body = client.requestJson(
            "POST",
            "/api/v1/auth/oauth/mobile-reauth-handoff",
            jsonBody = JSONObject().put("code", code).toString(),
            failure = "Não foi possível concluir a reautenticação",
        )
        return body.getString("reauthToken")
    }

    override suspend fun downloadDataCopy(today: String): DownloadedReport = client.download(
        path = "/api/v1/privacy/export",
        query = emptyMap(),
        failure = "Não foi possível baixar a cópia",
    ) { _, stream ->
        val directory = reportsDirectory().apply { mkdirs() }
        directory.listFiles().orEmpty().filter { it.name.startsWith(DATA_COPY_PREFIX) }.forEach(File::delete)
        val target = File(directory, "$DATA_COPY_PREFIX$today.json")
        try {
            target.outputStream().use(stream::copyTo)
        } catch (failure: Throwable) {
            target.delete()
            throw failure
        }
        DownloadedReport(fileName = target.name, location = target.absolutePath)
    }

    private fun reportsDirectory() = File(cacheDir, "relatorios")

    override suspend fun loadLimitSpendingPace(month: String): List<LimitSpendingPaceRow> {
        val response = client.request(
            "GET",
            "/api/v1/reports/limit-spending-pace",
            query = mapOf("month" to month),
        ).orThrow("Não foi possível carregar o ritmo das verbas")
        return JSONArray(response.body).mapObjects { json ->
            LimitSpendingPaceRow(
                envelopeId = json.getString("envelopeId"),
                name = json.getString("name"),
                capacity = json.getString("capacity"),
                spent = json.getString("spent"),
                projectedMonthSpend = json.getString("projectedMonthSpend"),
                dailyRemainingAllowance = json.getString("dailyRemainingAllowance"),
                projectedOverrunDay = json.optString("projectedOverrunDay").takeIf { it.isNotBlank() && it != "null" },
                month = json.getString("month"),
            )
        }
    }

    // ------------------------------------------------------------- carteira (ADR-0034)

    override suspend fun loadSummary(): PortfolioSummaryView {
        val body = client.requestJson(
            "GET",
            "/api/v1/investments/summary",
            failure = "Não foi possível carregar sua carteira",
        )
        return PortfolioSummaryView(
            complete = body.getBoolean("complete"),
            totalCost = money(body.getJSONObject("totalCost")),
            totalCurrent = money(body.getJSONObject("totalCurrent")),
            totalPnl = money(body.getJSONObject("totalPnl")),
            stocks = body.getJSONArray("stocks").mapObjects(::readPortfolioStock),
            cdbs = body.getJSONArray("cdbs").mapObjects(::readPortfolioCdb),
            fiis = body.optJSONArray("fiis")?.mapObjects(::readPortfolioStock).orEmpty(),
            fiagros = body.optJSONArray("fiagros")?.mapObjects(::readPortfolioStock).orEmpty(),
            treasuries = body.optJSONArray("treasuries")?.mapObjects(::readTreasuryPosition).orEmpty(),
            savings = body.optJSONArray("savings")?.mapObjects(::readSavingsDeposit).orEmpty(),
            totalNet = body.optJSONObject("totalNet")?.let(::money),
            totalIncome = body.optJSONObject("totalIncome")?.let(::money) ?: Money(0),
        )
    }

    override suspend fun downloadStockImportTemplate(): DownloadedReport = client.download(
        path = "/api/v1/investments/stocks/import/template",
        query = emptyMap(),
        failure = "Não foi possível baixar o modelo",
    ) { suggestedName, stream ->
        val directory = File(cacheDir, "relatorios").apply { mkdirs() }
        val fileName = suggestedName ?: "modelo-carteira.xlsx"
        val target = File(directory, fileName)
        target.outputStream().use(stream::copyTo)
        DownloadedReport(fileName = fileName, location = target.absolutePath)
    }

    override suspend fun previewStockImport(file: StockImportFile): List<StockImportLine> {
        val response = client.upload("/api/v1/investments/stocks/import/preview", file.fileName, file.bytes)
            .orThrow("Não foi possível ler a planilha")
        return JSONObject(response.body).getJSONArray("lines").mapObjects { json ->
            StockImportLine(
                row = json.getInt("row"),
                status = StockImportStatus.valueOf(json.getString("status")),
                reason = json.optStringOrNull("reason"),
                ticker = json.optStringOrNull("ticker"),
                quantity = if (json.isNull("quantity")) null else json.getLong("quantity"),
                unitPrice = json.optJSONObject("unitPrice")?.let(::money),
                purchaseDate = json.optStringOrNull("purchaseDate"),
                assetType = json.optStringOrNull("assetType")?.let(AssetType::valueOf),
            )
        }
    }

    override suspend fun confirmStockImport(lines: List<StockImportConfirmLine>): StockImportResult {
        val body = client.requestJson(
            "POST",
            "/api/v1/investments/stocks/import",
            jsonBody = JSONObject().put(
                "lines",
                JSONArray(
                    lines.map { line ->
                        JSONObject()
                            .put("ticker", line.ticker)
                            .put("quantity", line.quantity)
                            .put("unitPrice", moneyJson(line.unitPrice))
                            .put("purchaseDate", line.purchaseDate)
                            .put("assetType", line.assetType.name)
                            .put("acceptDuplicate", line.acceptDuplicate)
                            .put("matchOnly", line.matchOnly)
                    },
                ),
            ).toString(),
            failure = "Não foi possível importar os lotes",
        )
        return StockImportResult(created = body.getInt("created"), skipped = body.getInt("skipped"))
    }

    override suspend fun registerStockLot(input: NewStockLot): StockLotView {
        val body = client.requestJson(
            "POST",
            "/api/v1/investments/stocks",
            jsonBody = JSONObject()
                .put("ticker", input.ticker)
                .put("quantity", input.quantity)
                .put("unitPrice", moneyJson(input.unitPrice))
                .put("purchaseDate", input.purchaseDate)
                .apply { if (input.assetType != AssetType.STOCK) put("assetType", input.assetType.name) }
                .toString(),
            failure = "Não foi possível cadastrar o lote de ação",
        )
        return StockLotView(
            id = body.getString("id"),
            ticker = body.getString("ticker"),
            quantity = body.getLong("quantity"),
            unitPrice = money(body.getJSONObject("unitPrice")),
            acquisitionCost = money(body.getJSONObject("acquisitionCost")),
            purchaseDate = body.getString("purchaseDate"),
            createdAt = body.getString("createdAt"),
            currentValue = body.optJSONObject("currentValue")?.let(::money),
        )
    }

    override suspend fun deleteStockLot(id: String) {
        client.request("DELETE", "/api/v1/investments/stocks/$id")
            .orThrow("Não foi possível excluir o lote de ação")
    }

    override suspend fun changeStockAssetType(ticker: String, assetType: AssetType) {
        client.request(
            "PUT",
            "/api/v1/investments/stocks/tickers/$ticker/asset-type",
            jsonBody = JSONObject().put("assetType", assetType.name).toString(),
        ).orThrow("Não foi possível alterar a classe do ativo")
    }

    override suspend fun registerCdb(input: NewCdbPosition): CdbPositionView {
        val body = client.requestJson(
            "POST",
            "/api/v1/investments/cdbs",
            jsonBody = JSONObject()
                .put("principal", moneyJson(input.principal))
                .apply {
                    if (input.indexer == CdbIndexer.CDI) {
                        put("indexer", input.indexer.name).put("cdiPercent", input.cdiPercent)
                    } else {
                        put("annualRate", input.annualRate)
                    }
                }
                .put("startDate", input.startDate)
                .put("maturityDate", input.maturityDate)
                .apply { if (input.product != FixedIncomeProduct.CDB) put("product", input.product.name) }
                .toString(),
            failure = "Não foi possível cadastrar o CDB",
        )
        return CdbPositionView(
            id = body.getString("id"),
            principal = money(body.getJSONObject("principal")),
            indexer = cdbIndexer(body),
            annualRate = body.optStringOrNull("annualRate"),
            cdiPercent = body.optStringOrNull("cdiPercent"),
            startDate = body.getString("startDate"),
            maturityDate = body.getString("maturityDate"),
            estimatedValue = money(body.getJSONObject("estimatedValue")),
            createdAt = body.getString("createdAt"),
        )
    }

    override suspend fun deleteCdb(id: String) {
        client.request("DELETE", "/api/v1/investments/cdbs/$id")
            .orThrow("Não foi possível excluir o CDB")
    }

    private fun quoteDate(instant: String): String =
        java.time.Instant.parse(instant).atZone(java.time.ZoneId.of("America/Sao_Paulo"))
            .format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"))

    internal fun readPortfolioStock(json: JSONObject) = PortfolioStockPositionView(
        ticker = json.getString("ticker"),
        quantity = json.getLong("quantity"),
        averagePrice = money(json.getJSONObject("averagePrice")),
        acquisitionCost = money(json.getJSONObject("acquisitionCost")),
        currentValue = json.optJSONObject("currentValue")?.let(::money),
        pnl = json.optJSONObject("pnl")?.let(::money),
        // No Android, optString devolve "null" para JSON null; sem cotação o parse da data estourava.
        quotedOn = json.optStringOrNull("quotedAt")?.let(::quoteDate),
        lots = json.getJSONArray("lots").mapObjects { lot ->
            PortfolioStockLotDetailView(
                id = lot.getString("id"),
                quantity = lot.getLong("quantity"),
                unitPrice = money(lot.getJSONObject("unitPrice")),
                acquisitionCost = money(lot.getJSONObject("acquisitionCost")),
                purchaseDate = lot.getString("purchaseDate"),
                currentValue = lot.optJSONObject("currentValue")?.let(::money),
                pnl = lot.optJSONObject("pnl")?.let(::money),
            )
        },
    )

    /** Tolerante a API mais antiga ou mais nova: indexador ausente ou desconhecido vira PREFIXED. */
    private fun cdbIndexer(json: JSONObject): CdbIndexer =
        CdbIndexer.entries.firstOrNull { it.name == json.optString("indexer") } ?: CdbIndexer.PREFIXED

    private fun readPortfolioCdb(json: JSONObject) = PortfolioCdbPositionView(
        id = json.getString("id"),
        principal = money(json.getJSONObject("principal")),
        indexer = cdbIndexer(json),
        cdiPercent = json.optStringOrNull("cdiPercent"),
        estimatedValue = money(json.getJSONObject("estimatedValue")),
        pnl = money(json.getJSONObject("pnl")),
        product = FixedIncomeProduct.entries.firstOrNull { it.name == json.optString("product") }
            ?: FixedIncomeProduct.CDB,
        net = readNet(json),
    )

    override suspend fun listTreasuryBonds(): List<TreasuryBondView> =
        investmentsList("treasury-bonds", "Não foi possível carregar o catálogo do Tesouro") {
            TreasuryBondView(
                type = TreasuryType.valueOf(it.getString("type")),
                maturityDate = it.getString("maturityDate"),
                unitPrice = money(it.getJSONObject("unitPrice")),
                priceDate = it.getString("priceDate"),
            )
        }

    override suspend fun registerTreasuryPosition(input: NewTreasuryPosition) = postInvestment(
        "treasury-positions",
        JSONObject()
            .put("type", input.type.name)
            .put("maturityDate", input.maturityDate)
            .put("quantity", input.quantity)
            .put("unitPrice", moneyJson(input.unitPrice))
            .put("purchaseDate", input.purchaseDate),
        "Não foi possível cadastrar o título",
    )

    override suspend fun deleteTreasuryPosition(id: String) =
        deleteInvestment("treasury-positions/$id", "Não foi possível excluir o título")

    override suspend fun registerSavingsDeposit(input: NewSavingsDeposit) = postInvestment(
        "savings-deposits",
        JSONObject().put("amount", moneyJson(input.amount)).put("depositDate", input.depositDate),
        "Não foi possível cadastrar o depósito",
    )

    override suspend fun deleteSavingsDeposit(id: String) =
        deleteInvestment("savings-deposits/$id", "Não foi possível excluir o depósito")

    override suspend fun listIncomes(): List<InvestmentIncomeView> =
        investmentsList("incomes", "Não foi possível carregar os proventos") {
            InvestmentIncomeView(
                id = it.getString("id"),
                ticker = it.getString("ticker"),
                type = IncomeType.valueOf(it.getString("type")),
                paymentDate = it.getString("paymentDate"),
                grossAmount = money(it.getJSONObject("grossAmount")),
                incomeTax = it.optJSONObject("incomeTax")?.let(::money),
                netAmount = it.optJSONObject("netAmount")?.let(::money),
            )
        }

    override suspend fun registerIncome(input: NewInvestmentIncome) = postInvestment(
        "incomes",
        JSONObject()
            .put("ticker", input.ticker)
            .put("type", input.type.name)
            .put("paymentDate", input.paymentDate)
            .put("grossAmount", moneyJson(input.grossAmount)),
        "Não foi possível cadastrar o provento",
    )

    override suspend fun deleteIncome(id: String) =
        deleteInvestment("incomes/$id", "Não foi possível excluir o provento")

    override suspend fun compare(input: ComparisonRequest): List<ComparisonResultView> {
        val items = JSONArray(
            input.items.map { item ->
                JSONObject().put("product", item.product.name).apply {
                    if (item.product != ComparisonProduct.SAVINGS) {
                        put("indexer", item.indexer.name)
                        if (item.indexer == CdbIndexer.CDI) put("cdiPercent", item.cdiPercent)
                        else put("annualRate", item.annualRate)
                    }
                }
            },
        )
        val body = client.requestJson(
            "POST",
            "/api/v1/investments/comparisons",
            jsonBody = JSONObject().put("amount", moneyJson(input.amount)).put("days", input.days)
                .put("items", items).toString(),
            failure = "Não foi possível comparar",
        )
        return body.getJSONArray("items").mapObjects {
            ComparisonResultView(
                product = ComparisonProduct.valueOf(it.getString("product")),
                grossValue = money(it.getJSONObject("grossValue")),
                iof = money(it.getJSONObject("iof")),
                incomeTax = money(it.getJSONObject("incomeTax")),
                netValue = money(it.getJSONObject("netValue")),
            )
        }
    }

    override suspend fun loadEvolution(): List<EvolutionMonthView> =
        investmentsList("evolution", "Não foi possível carregar a evolução") { json ->
            fun value(key: String) = json.getJSONObject(key).let {
                ClassValue(money(it.getJSONObject("cost")), money(it.getJSONObject("current")))
            }
            EvolutionMonthView(
                month = json.getString("month"),
                complete = json.getBoolean("complete"),
                fixedIncome = value("fixedIncome"),
                treasury = value("treasury"),
                savings = value("savings"),
                stocks = value("stocks"),
                fiis = value("fiis"),
                fiagros = value("fiagros"),
            )
        }

    private suspend fun <T> investmentsList(path: String, failure: String, read: (JSONObject) -> T): List<T> =
        JSONArray(client.request("GET", "/api/v1/investments/$path").orThrow(failure).body).mapObjects(read)

    private suspend fun postInvestment(path: String, body: JSONObject, failure: String) {
        client.request("POST", "/api/v1/investments/$path", jsonBody = body.toString()).orThrow(failure)
    }

    private suspend fun deleteInvestment(path: String, failure: String) {
        client.request("DELETE", "/api/v1/investments/$path").orThrow(failure)
    }

    private fun readNet(json: JSONObject): NetEstimate? {
        val net = json.optJSONObject("netValue") ?: return null
        return NetEstimate(money(json.getJSONObject("iof")), money(json.getJSONObject("incomeTax")), money(net))
    }

    private fun readTreasuryPosition(json: JSONObject) = TreasuryPositionView(
        id = json.getString("id"),
        type = TreasuryType.valueOf(json.getString("type")),
        maturityDate = json.getString("maturityDate"),
        quantity = json.getString("quantity"),
        unitPrice = money(json.getJSONObject("unitPrice")),
        cost = money(json.getJSONObject("cost")),
        purchaseDate = json.getString("purchaseDate"),
        currentValue = json.optJSONObject("currentValue")?.let(::money),
        priceDate = json.optStringOrNull("priceDate"),
        pnl = json.optJSONObject("pnl")?.let(::money),
        net = readNet(json),
    )

    private fun readSavingsDeposit(json: JSONObject) = SavingsDepositView(
        id = json.getString("id"),
        amount = money(json.getJSONObject("amount")),
        depositDate = json.getString("depositDate"),
        balance = money(json.getJSONObject("balance")),
        net = readNet(json),
    )

    // ---------------------------------------------------------------- projeção

    override suspend fun project(
        cuts: List<ProjectionAdjustment>,
        extraContributions: List<ProjectionAdjustment>,
    ): ProjectionView {
        fun array(list: List<ProjectionAdjustment>) = JSONArray(
            list.map { JSONObject().put("envelopeId", it.envelopeId).put("amount", it.amount.toApiAmount()) },
        )
        val json = client.requestJson(
            "POST", "/api/v1/projections",
            jsonBody = JSONObject().put("cuts", array(cuts))
                .put("extraContributions", array(extraContributions)).toString(),
            failure = "Não foi possível calcular a projeção",
        )
        return ProjectionView(
            savedAmount = Money.fromApiAmount(json.getString("savedAmount")),
            baseline = readScenario(json.getJSONObject("baseline")),
            scenario = readScenario(json.getJSONObject("scenario")),
        )
    }

    private fun readScenario(json: JSONObject) = ScenarioView(
        monthlySurplus = Money.fromApiAmount(json.getString("monthlySurplus")),
        freeAfterContributions = Money.fromApiAmount(json.getString("freeAfterContributions")),
        balance12 = Money.fromApiAmount(json.getString("balance12")),
        balance24 = Money.fromApiAmount(json.getString("balance24")),
        goals = json.getJSONArray("goals").mapObjects { goal ->
            GoalProjectionView(
                envelopeId = goal.getString("envelopeId"),
                name = goal.getString("name"),
                monthlyContribution = Money.fromApiAmount(goal.getString("monthlyContribution")),
                balance12 = Money.fromApiAmount(goal.getString("balance12")),
                balance24 = Money.fromApiAmount(goal.getString("balance24")),
                reachMonth = goal.optStringOrNull("reachMonth")?.let(YearMonth::parse),
            )
        },
    )

    private fun readDeadline(json: JSONObject) = SavingsDeadlineView(
        targetMonth = YearMonth.parse(json.getString("targetMonth")),
        status = DeadlineStatus.valueOf(json.getString("status")),
        monthsLeft = json.getInt("monthsLeft"),
        monthlyRequired = json.optJSONObject("monthlyRequired")?.let(::money),
    )

    // ---------------------------------------------------------------- leitura

    private fun readEnvelope(json: JSONObject) = EnvelopeView(
        id = json.getString("id"),
        name = json.getString("name"),
        purpose = json.getString("purpose"),
        baseAmount = money(json.getJSONObject("baseAmount")),
        available = money(json.getJSONObject("available")),
        isNegative = json.optBoolean("isNegative", false),
        targetAmount = json.optJSONObject("targetAmount")?.let(::money),
        targetReachedAt = json.optStringOrNull("targetReachedAt"),
        annualExpense = json.optJSONObject("annualExpense")?.let {
            AnnualExpenseView(
                annualAmount = money(it.getJSONObject("annualAmount")),
                dueMonth = it.getInt("dueMonth"),
                dueDay = it.getInt("dueDay"),
                fundingMode = FundingMode.fromApiOrNull(it.optString("fundingMode")) ?: FundingMode.MONTHLY,
            )
        },
        goalProgress = json.optJSONObject("goalProgress")?.let {
            GoalProgressView(
                plannedAmount = money(it.getJSONObject("plannedAmount")),
                contributedAmount = money(it.getJSONObject("contributedAmount")),
                remainingAmount = money(it.getJSONObject("remainingAmount")),
                percent = it.getInt("percent"),
            )
        },
        role = role(json.optString("role")),
        wealthAllocation = json.optBoolean("wealthAllocation", false),
        archivedAt = json.optStringOrNull("archivedAt"),
        version = json.optLong("version", 0),
        system = json.optBoolean("system", false),
        participantProfile = ParticipantProfile.fromApiOrNull(json.optString("participantProfile")),
        shared = json.optBoolean("shared", false),
        pendingApprovalCount = json.optInt("pendingApprovalCount", 0),
        deadline = json.optJSONObject("deadline")?.let(::readDeadline),
        context = if (json.optString("context") == "BUSINESS") EnvelopeContext.BUSINESS else EnvelopeContext.PERSONAL,
        countsInPersonalBudget = json.optBoolean("countsInPersonalBudget", true),
        currency = currency(json),
        travel = json.optJSONObject("travel")?.let(::readTravel),
    )

    private fun readTravel(json: JSONObject) = TravelView(
        plannedAmount = json.optJSONObject("plannedAmount")?.let(::money),
        spentAmount = json.optJSONObject("spentAmount")?.let(::money),
        remainingAmount = json.optJSONObject("remainingAmount")?.let(::money),
        exceededAmount = json.optJSONObject("exceededAmount")?.let(::money),
        startDate = json.optStringOrNull("startDate"),
        endDate = json.optStringOrNull("endDate"),
        currencyLocked = if (json.isNull("currencyLocked")) null else json.getBoolean("currencyLocked"),
    )

    private fun readIncome(json: JSONObject) = IncomeView(
        amount = Money.fromApiAmount(json.getString("amount")),
        effectiveFrom = json.getString("effectiveFrom"),
        changedAt = json.getString("changedAt"),
    )

    private fun readRecurring(json: JSONObject) = RecurringEntryView(
        id = json.getString("id"),
        envelopeId = json.getString("envelopeId"),
        kind = ledgerKind(json.getString("kind")),
        amount = money(json.getJSONObject("amount")),
        dayOfMonth = json.getInt("dayOfMonth"),
        description = json.optStringOrNull("description"),
        active = json.getBoolean("active"),
        firstCompetence = json.getString("firstCompetence"),
    )

    private fun readPending(json: JSONObject) = PendingOccurrenceView(
        id = json.getString("id"),
        envelopeId = json.getString("envelopeId"),
        envelopeName = json.getString("envelopeName"),
        kind = ledgerKind(json.getString("kind")),
        description = json.optStringOrNull("description"),
        suggestedAmount = money(json.getJSONObject("suggestedAmount")),
        dueDate = json.getString("dueDate"),
        competence = json.getString("competence"),
    )

    private fun ledgerKind(api: String) =
        if (api == LedgerKind.CONTRIBUTION.api) LedgerKind.CONTRIBUTION else LedgerKind.EXPENSE

    private fun readParticipant(json: JSONObject) = ParticipantView(
        userId = json.getString("userId"),
        email = json.getString("email"),
        addedAt = json.getString("addedAt"),
        profile = ParticipantProfile.fromApiOrNull(json.optString("profile")) ?: ParticipantProfile.MEMBER,
        approvalLimit = json.optStringOrNull("approvalLimit")?.let(Money::fromApiAmount),
        monthlyAllowance = json.optStringOrNull("monthlyAllowance")?.let(Money::fromApiAmount),
    )

    private fun monthQuery(month: YearMonth?) = mapOf("month" to month?.toApiMonth())

    private fun credentials(email: String, password: String) =
        JSONObject().put("email", email).put("password", password).toString()
}

private fun moneyJson(amount: Money, currency: EnvelopeCurrency = EnvelopeCurrency.BRL) =
    JSONObject().put("amount", amount.toApiAmount()).put("currency", currency.name)

private fun NewEnvelope.toJson(): String = JSONObject()
    .put("name", name)
    .put("purpose", purpose.api)
    .put("wealthAllocation", wealthAllocation)
    .apply {
        if (context == EnvelopeContext.BUSINESS) put("context", context.name)
        if (purpose == EnvelopePurpose.TRAVEL) {
            put("currency", currency.name)
            plannedAmount?.let { put("plannedAmount", moneyJson(it, currency)) }
            startDate?.let { put("startDate", it) }
            endDate?.let { put("endDate", it) }
        } else if (purpose == EnvelopePurpose.ANNUAL_EXPENSE) {
            put("annualAmount", moneyJson(annualAmount ?: Money(0)))
            put("dueMonth", dueMonth)
            put("dueDay", dueDay)
            put("fundingMode", (fundingMode ?: FundingMode.MONTHLY).api)
        } else {
            put("baseAmount", moneyJson(baseAmount))
            targetAmount?.let { put("targetAmount", moneyJson(it)) }
            targetMonth?.let { put("targetMonth", it) }
        }
    }
    .toString()

internal fun EnvelopeEdit.toJson(): String = JSONObject()
    .put("version", version)
    .apply {
        name?.let { put("name", it) }
        baseAmount?.let { put("baseAmount", moneyJson(it)) }
        targetAmount?.let { put("targetAmount", moneyJson(it)) }
        annualAmount?.let { put("annualAmount", moneyJson(it)) }
        dueMonth?.let { put("dueMonth", it) }
        dueDay?.let { put("dueDay", it) }
        fundingMode?.let { put("fundingMode", it.api) }
        wealthAllocation?.let { put("wealthAllocation", it) }
        targetMonth?.let { put("targetMonth", it) }
        currency?.let { put("currency", it.name) }
        plannedAmount?.let { put("plannedAmount", moneyJson(it, currency ?: EnvelopeCurrency.BRL)) }
        if (removePlannedAmount) put("plannedAmount", JSONObject.NULL)
        startDate?.let { put("startDate", it.ifEmpty { JSONObject.NULL }) }
        endDate?.let { put("endDate", it.ifEmpty { JSONObject.NULL }) }
    }
    .apply { context?.let { put("context", it.name) } }
    .toString()

internal fun LedgerEntryEdit.toJson(): String = JSONObject()
    .put("envelopeId", envelopeId)
    .put("amount", moneyJson(amount, currency))
    .apply { description?.let { put("description", it) } }
    .toString()

private fun RecurringEntryInput.toJson(): JSONObject = JSONObject()
    .put("kind", kind.api)
    .put("amount", moneyJson(amount))
    .put("dayOfMonth", dayOfMonth)
    .put("description", description?.takeIf(String::isNotBlank) ?: JSONObject.NULL)

private fun NewLedgerEntry.toJson(): String = JSONObject()
    .put("kind", kind.api)
    .put("amount", moneyJson(amount, currency))
    .put("occurredAt", occurredAt)
    .apply { description?.takeIf(String::isNotBlank)?.let { put("description", it) } }
    .toString()

private fun JSONObject.optStringOrNull(key: String): String? =
    if (has(key) && !isNull(key)) getString(key) else null

private fun JSONObject.stringList(key: String): List<String> {
    val array = optJSONArray(key) ?: return emptyList()
    return List(array.length()) { array.getString(it) }
}

private fun <T> JSONArray.mapObjects(read: (JSONObject) -> T): List<T> =
    List(length()) { read(getJSONObject(it)) }

/** Lê a página do histórico; `matchedTotal` ausente (API antiga) vira zero. */
internal fun readHistoryPage(body: JSONObject, requestedPage: Int) = HistoryPageView(
    items = body.getJSONArray("items").mapObjects { item ->
        HistoryItemView(
            entry = readEntry(item.getJSONObject("entry")),
            envelopeName = item.getString("envelopeName"),
            purpose = item.getString("purpose"),
            role = role(item.optString("role")),
        )
    },
    page = body.optInt("page", requestedPage),
    hasNext = body.optBoolean("hasNext", false),
    matchedTotal = body.optJSONObject("matchedTotal")?.let(::money) ?: Money(0),
    foreignTotals = currencyTotals(body),
)

private fun readEntry(json: JSONObject) = LedgerEntryView(
    id = json.getString("id"),
    envelopeId = json.getString("envelopeId"),
    kind = LedgerKind.fromApiOrNull(json.getString("kind")) ?: LedgerKind.EXPENSE,
    amount = money(json.getJSONObject("amount")),
    occurredAt = json.getString("occurredAt"),
    description = json.optStringOrNull("description"),
    targetJustReached = json.optBoolean("targetJustReached", false),
    deletedAt = json.optStringOrNull("deletedAt"),
    currency = currency(json.getJSONObject("amount")),
)

/** API antiga não envia moeda: tudo era BRL. */
private fun currency(json: JSONObject?): EnvelopeCurrency =
    json?.optStringOrNull("currency")?.let(EnvelopeCurrency::valueOf) ?: EnvelopeCurrency.BRL

/** `foreignTotals`; ausente (API antiga) vira lista vazia. */
private fun currencyTotals(body: JSONObject): List<CurrencyTotalView> =
    body.optJSONArray("foreignTotals")?.mapObjects { CurrencyTotalView(currency(it), money(it)) }.orEmpty()

private fun money(json: JSONObject) = Money.fromApiAmount(json.getString("amount"))

private fun role(api: String) =
    if (api.equals("PARTICIPANT", ignoreCase = true)) EnvelopeRole.PARTICIPANT else EnvelopeRole.OWNER

/** Parsing do GET `/month-closing`; dinheiro vem como string decimal, não objeto Money. */
internal fun readMonthClosing(body: JSONObject): MonthClosingView {
    val summary = body.getJSONObject("summary")
    return MonthClosingView(
        month = body.getString("month"),
        pending = body.getBoolean("pending"),
        summary = MonthClosingSummaryView(
            income = Money.fromApiAmount(summary.getString("income")),
            expenses = Money.fromApiAmount(summary.getString("expenses")),
            applied = Money.fromApiAmount(summary.getString("applied")),
            netBalance = Money.fromApiAmount(summary.getString("netBalance")),
        ),
        signals = body.getJSONArray("signals").mapObjects { signal ->
            val kind = MonthClosingSignalKind.fromApiOrNull(signal.getString("kind"))
                ?: error("Sinal de fechamento desconhecido: ${signal.getString("kind")}")
            MonthClosingSignalView(
                kind = kind,
                amount = Money.fromApiAmount(signal.getString("amount")),
                envelopeId = signal.optStringOrNull("envelopeId"),
                name = signal.optStringOrNull("name"),
            )
        },
        overruns = body.getJSONArray("overruns").mapObjects { overrun ->
            MonthClosingOverrunView(
                envelopeId = overrun.getString("envelopeId"),
                name = overrun.getString("name"),
                purpose = overrun.getString("purpose"),
                amount = Money.fromApiAmount(overrun.getString("amount")),
            )
        },
    )
}

private fun MonthClosingActionsInput.toJson(): String = JSONObject()
    .put(
        "contributions",
        JSONArray().also { array ->
            contributions.forEach { item ->
                array.put(
                    JSONObject()
                        .put("envelopeId", item.envelopeId)
                        .put("amount", item.amount.toApiAmount()),
                )
            }
        },
    )
    .put(
        "baseAdjustments",
        JSONArray().also { array ->
            baseAdjustments.forEach { item ->
                array.put(
                    JSONObject()
                        .put("envelopeId", item.envelopeId)
                        .put("newBaseAmount", item.newBaseAmount.toApiAmount())
                        .put("version", item.version),
                )
            }
        },
    )
    .toString()
