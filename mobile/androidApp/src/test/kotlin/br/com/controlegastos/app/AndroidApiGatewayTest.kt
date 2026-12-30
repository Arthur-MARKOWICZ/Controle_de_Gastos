package br.com.controlegastos.app

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.json.JSONException
import org.json.JSONObject

/** Portas HTTP de alerta, compartilhamento, relatório, verba e renda. */
class AndroidApiGatewayTest {

    private val server = FakeApiServer()
    private val store = InMemoryRefreshStore()
    private val client = AndroidApiClient(server.baseUrl, store).apply {
        rememberSession(ApiResponse(200, """{"accessToken": "t1"}""", "refresh_token=r1"))
    }
    private val cacheDir: File = Files.createTempDirectory("relatorios-teste").toFile()
    private val gateway = AndroidApiGateway(client, cacheDir)

    @AfterTest
    fun stop() {
        server.close()
        cacheDir.deleteRecursively()
    }

    private val envelopeJson = """
        {"id": "e-1", "name": "Mercado", "purpose": "LIMIT",
         "baseAmount": {"amount": "500.00", "currency": "BRL"},
         "available": {"amount": "10.50", "currency": "BRL"},
         "isNegative": false, "role": "PARTICIPANT", "version": 3}
    """

    // ------------------------------------------------------------------ divisão de renda

    private val budgetSplitPath = "/api/v1/envelopes/budget-split"

    private fun brl(amount: String) = """{"amount": "$amount", "currency": "BRL"}"""

    @Test
    fun `le renda disponivel e divisao salva`() = runBlocking {
        server.on("GET", budgetSplitPath, FakeApiServer.Reply(200, """{"income": ${brl("5000.00")},
            "available": ${brl("3200.01")}, "split": {"template": "FIFTY_THIRTY_TWENTY", "parts": [
            {"name": "Poupança", "purpose": "GOAL", "wealthAllocation": true, "percentage": 20}]}}"""))

        assertEquals(
            BudgetSplitView(
                Money(500_000), Money(320_001),
                SavedSplit(BudgetSplitTemplate.FIFTY_THIRTY_TWENTY,
                    listOf(SplitPart("Poupança", EnvelopePurpose.GOAL, true, 20))),
            ),
            gateway.loadBudgetSplit(),
        )
    }

    @Test
    fun `sem renda nem divisao salva os campos vem nulos`() = runBlocking {
        server.on("GET", budgetSplitPath, FakeApiServer.Reply(200, """{"income": null, "available": null, "split": null}"""))

        assertEquals(BudgetSplitView(null, null, null), gateway.loadBudgetSplit())
    }

    @Test
    fun `confirma a divisao com dinheiro como string de duas casas`() = runBlocking {
        server.on("POST", budgetSplitPath, FakeApiServer.Reply(201, "[]"))

        gateway.confirmBudgetSplit(
            BudgetSplitConfirmation(
                BudgetSplitTemplate.CUSTOM,
                listOf(SplitPart("Casa", EnvelopePurpose.FIXED, false, 60)),
                listOf(SplitEnvelope("Aluguel", EnvelopePurpose.FIXED, false, Money(200_000))),
                Money(500_000),
            ),
        )

        val sent = JSONObject(server.requestsTo("POST", budgetSplitPath).single().body)
        assertEquals("CUSTOM", sent.getString("template"))
        val part = sent.getJSONArray("parts").getJSONObject(0)
        assertEquals("Casa", part.getString("name"))
        assertEquals("FIXED", part.getString("purpose"))
        assertFalse(part.getBoolean("wealthAllocation"))
        assertEquals(60, part.getInt("percentage"))
        val envelope = sent.getJSONArray("envelopes").getJSONObject(0)
        assertEquals("Aluguel", envelope.getString("name"))
        assertEquals("FIXED", envelope.getString("purpose"))
        assertFalse(envelope.getBoolean("wealthAllocation"))
        assertEquals("2000.00", envelope.getJSONObject("amount").get("amount"))
        assertEquals("BRL", envelope.getJSONObject("amount").getString("currency"))
        assertEquals("5000.00", sent.getJSONObject("expectedAvailable").get("amount"))
    }

    @Test
    fun `disponivel desatualizado chega com o codigo BUDGET_SPLIT_STALE`() = runBlocking {
        server.on("POST", budgetSplitPath, FakeApiServer.Reply(409, problem("BUDGET_SPLIT_STALE", "O disponível mudou.")))

        val error = assertFailsWith<ApiException> {
            gateway.confirmBudgetSplit(
                BudgetSplitConfirmation(BudgetSplitTemplate.CUSTOM, emptyList(), emptyList(), Money(0)),
            )
        }

        assertEquals(409, error.status)
        assertEquals("BUDGET_SPLIT_STALE", error.code)
    }

    // ------------------------------------------------------------------ anotação

    @Test
    fun `le e grava a anotacao pelo endpoint do usuario`() = runBlocking {
        server.on("GET", "/api/v1/users/me/note", FakeApiServer.Reply(200, """{"text": "A", "updatedAt": null}"""))
        server.on("PUT", "/api/v1/users/me/note", FakeApiServer.Reply(200, """{"text": "B", "updatedAt": "2026-11-24T12:00:00Z"}"""))

        assertEquals(UserNoteView("A"), gateway.loadUserNote())
        assertEquals(UserNoteView("B"), gateway.saveUserNote("B"))
        assertEquals("""{"text":"B"}""", server.requestsTo("PUT", "/api/v1/users/me/note").single().body)
    }

    @Test
    fun `falha ao gravar a anotacao vira ApiException`() = runBlocking {
        server.on("PUT", "/api/v1/users/me/note", FakeApiServer.Reply(400))

        assertFailsWith<ApiException> { gateway.saveUserNote("x") }
        Unit
    }

    // ------------------------------------------------------------------ alertas

    @Test
    fun `lista alertas ativos sem valores monetarios`() = runBlocking {
        server.on("GET", "/api/v1/alerts", FakeApiServer.Reply(200, """{"items": [
            {"id": "a-1", "type": "NEGATIVE_BALANCE", "envelopeId": "e-1", "envelopeName": "Mercado",
             "referenceMonth": "2026-11", "createdAt": "2026-11-05T18:00:00Z"}]}"""))

        val alerts = gateway.listActiveAlerts()

        assertEquals(InAppAlertView("a-1", "NEGATIVE_BALANCE", "e-1", "Mercado", "2026-11", "2026-11-05T18:00:00Z"), alerts.single())
    }

    @Test
    fun `sessao expirada ao listar alertas apaga a sessao e lanca 401`() = runBlocking {
        server.on("GET", "/api/v1/alerts", FakeApiServer.Reply(401))
        server.on("POST", "/api/v1/auth/refresh", FakeApiServer.Reply(401))

        val error = assertFailsWith<ApiException> { gateway.listActiveAlerts() }

        assertEquals(401, error.status)
        assertTrue(error.isSessionExpired())
        assertNull(store.cookie)
    }

    @Test
    fun `dispensar alerta de outro titular lanca o 404 da API`() = runBlocking {
        server.on("POST", "/api/v1/alerts/a-9/dismiss", FakeApiServer.Reply(404, problem("ALERT_NOT_FOUND", "Alerta não encontrado.")))

        val error = assertFailsWith<ApiException> { gateway.dismissAlert("a-9") }

        assertEquals("ALERT_NOT_FOUND", error.code)
    }

    // --------------------------------------------------------- compartilhamento

    @Test
    fun `convida enviando so o e-mail no corpo`() = runBlocking {
        server.on("POST", "/api/v1/envelopes/e-1/participants", FakeApiServer.Reply(201,
            """{"userId": "u-2", "email": "bruno@example.com", "addedAt": "2026-11-05T18:00:00Z"}"""))

        val participant = gateway.inviteParticipant("e-1", "bruno@example.com")

        assertEquals("u-2", participant.userId)
        assertEquals(setOf("email"), JSONObject(server.requests.single().body).keys().asSequence().toSet())
    }

    @Test
    fun `participante tentando remover outra pessoa recebe 403 FORBIDDEN`() = runBlocking {
        server.on("DELETE", "/api/v1/envelopes/e-1/participants/u-1", FakeApiServer.Reply(403, problem("FORBIDDEN", "")))

        val error = assertFailsWith<ApiException> { gateway.removeParticipant("e-1", "u-1") }

        assertEquals(403, error.status)
        assertEquals("Só quem criou a verba pode fazer isso.", describeFailure(error, "x"))
    }

    // ---------------------------------------------------------------- relatórios

    @Test
    fun `relatorio baixado fica no diretorio privado com o nome sugerido`() = runBlocking {
        server.on("GET", "/api/v1/reports/expenses-by-purpose", FakeApiServer.Reply(200, "tipo;total",
            mapOf("Content-Disposition" to "attachment; filename=\"gastos.csv\"")))

        val report = gateway.downloadReport(ReportId.EXPENSES_BY_PURPOSE, "2026-11-01", "2026-11-30", ReportFormat.CSV)

        assertEquals("gastos.csv", report.fileName)
        assertEquals(File(cacheDir, "relatorios/gastos.csv").absolutePath, report.location)
        assertEquals("tipo;total", File(report.location).readText())
        assertEquals("from=2026-11-01&to=2026-11-30&format=csv", server.requests.single().query)
    }

    @Test
    fun `resumo por periodo em PDF envia o intervalo e grava o arquivo`() = runBlocking {
        server.on("GET", "/api/v1/reports/period-summary", FakeApiServer.Reply(200, "pdf sintetico",
            mapOf("Content-Disposition" to "attachment; filename=\"resumo.pdf\"")))

        val report = gateway.downloadReport(ReportId.PERIOD_SUMMARY, "2026-01-01", "2026-12-31", ReportFormat.PDF)

        assertEquals("resumo.pdf", report.fileName)
        assertEquals("from=2026-01-01&to=2026-12-31&format=pdf", server.requests.single().query)
    }

    @Test
    fun `apoio ao IR envia o ano em vez do intervalo`() = runBlocking {
        server.on("GET", "/api/v1/reports/tax-support", FakeApiServer.Reply(200, "pdf sintetico",
            mapOf("Content-Disposition" to "attachment; filename=\"ir.pdf\"")))

        gateway.downloadReport(ReportId.TAX_SUPPORT, "2025-01-01", "2025-12-31", ReportFormat.PDF)

        assertEquals("year=2025&format=pdf", server.requests.single().query)
    }

    @Test
    fun `relatorio premium negado chega com o codigo PREMIUM_REQUIRED`() = runBlocking {
        server.on("GET", "/api/v1/reports/tax-support", FakeApiServer.Reply(403, problem("PREMIUM_REQUIRED", "Recurso premium")))

        val error = assertFailsWith<ApiException> {
            gateway.downloadReport(ReportId.TAX_SUPPORT, "2025-01-01", "2025-12-31", ReportFormat.XLSX)
        }

        assertEquals("PREMIUM_REQUIRED", error.code)
    }

    @Test
    fun `falha do servidor no relatorio nao grava arquivo`() = runBlocking {
        server.on("GET", "/api/v1/reports/expenses-by-purpose", FakeApiServer.Reply(503, ""))

        val error = assertFailsWith<ApiException> {
            gateway.downloadReport(ReportId.EXPENSES_BY_PURPOSE, "2026-11-01", "2026-11-30", ReportFormat.XLSX)
        }

        assertEquals(503, error.status)
        assertFalse(File(cacheDir, "relatorios").listFiles().orEmpty().any())
    }

    @Test
    fun `le ritmo LIMIT com strings decimais e dia de estouro`() = runBlocking {
        server.on(
            "GET",
            "/api/v1/reports/limit-spending-pace",
            FakeApiServer.Reply(
                200,
                """[{"envelopeId":"e1","name":"Combustível","capacity":"400.00","spent":"200.00","projectedMonthSpend":"620.00","dailyRemainingAllowance":"9.09","projectedOverrunDay":"2026-10-20","month":"2026-10"}]""",
            ),
        )

        val row = gateway.loadLimitSpendingPace("2026-10").single()

        assertEquals("e1", row.envelopeId)
        assertEquals("400.00", row.capacity)
        assertEquals("9.09", row.dailyRemainingAllowance)
        assertEquals("2026-10-20", row.projectedOverrunDay)
        assertEquals("month=2026-10", server.requests.single().query)
    }

    // --------------------------------------------------------------------- verbas

    @Test
    fun `le verbas com centavos exatos e papel de participante`() = runBlocking {
        server.on("GET", "/api/v1/envelopes", FakeApiServer.Reply(200, "[$envelopeJson]"))

        val envelope = gateway.listEnvelopes(YearMonth(2026, 11)).single()

        assertEquals(Money(1050), envelope.available)
        assertEquals(EnvelopeRole.PARTICIPANT, envelope.role)
        assertEquals("month=2026-11", server.requests.single().query)
    }

    @Test
    fun `corpo de verbas fora do contrato falha com JSONException`() = runBlocking {
        server.on("GET", "/api/v1/envelopes", FakeApiServer.Reply(200, """{"items": "não é lista"}"""))

        assertFailsWith<JSONException> { gateway.listEnvelopes(null) }
        Unit
    }

    @Test
    fun `valor com escala errada vindo da API e recusado`() = runBlocking {
        server.on("GET", "/api/v1/envelopes", FakeApiServer.Reply(200, "[${envelopeJson.replace("10.50", "10.5")}]"))

        assertFailsWith<IllegalArgumentException> { gateway.listEnvelopes(null) }
        Unit
    }

    // ---------------------------------------------------------------------- renda

    @Test
    fun `mes sem renda configurada vira nulo`() = runBlocking {
        server.on("GET", "/api/v1/income", FakeApiServer.Reply(404, problem("INCOME_NOT_CONFIGURED", "")))

        assertNull(gateway.loadIncome(YearMonth(2026, 11)))
    }

    @Test
    fun `salva a renda com duas casas e um unico campo`() = runBlocking {
        server.on("PUT", "/api/v1/income", FakeApiServer.Reply(200,
            """{"amount": "5000.00", "effectiveFrom": "2026-11", "changedAt": "2026-11-05T18:00:00Z"}"""))

        val income = gateway.saveIncome(Money(500_000))

        assertEquals(Money(500_000), income.amount)
        assertEquals("""{"amount":"5000.00"}""", server.requests.single().body)
    }

    @Test
    fun `renda abaixo das verbas lanca o codigo da API`() = runBlocking {
        server.on("PUT", "/api/v1/income", FakeApiServer.Reply(422, problem("INCOME_BELOW_BASE_ALLOCATIONS", "Renda insuficiente.")))

        val error = assertFailsWith<ApiException> { gateway.saveIncome(Money(0)) }

        assertEquals("INCOME_BELOW_BASE_ALLOCATIONS", error.code)
        assertEquals("""{"amount":"0.00"}""", server.requests.single().body)
    }

    @Test
    fun `lista e registra rendas extras com strings decimais`() = runBlocking {
        val entry = """{"id": "x-1", "amount": "5000.00", "currency": "BRL", "description": "13º salário",
            "date": "2026-12-20", "competence": "2026-12"}"""
        server.on("GET", "/api/v1/income/extra", FakeApiServer.Reply(200,
            """{"entries": [$entry], "total": "5000.00", "currency": "BRL"}"""))
        server.on("POST", "/api/v1/income/extra", FakeApiServer.Reply(201, entry))

        val list = gateway.listExtraIncome(YearMonth(2026, 12))
        val created = gateway.createExtraIncome(NewExtraIncome(Money(500_000), "13º salário", "2026-12-20"))

        assertEquals(Money(500_000), list.total)
        assertEquals("13º salário", list.entries.single().description)
        assertEquals("x-1", created.id)
        val sent = JSONObject(server.requestsTo("POST", "/api/v1/income/extra").single().body)
        assertEquals(setOf("amount", "description", "date"), sent.keys().asSequence().toSet())
        assertEquals("5000.00", sent.getString("amount"))
    }

    @Test
    fun `remove renda extra e propaga o 404`() = runBlocking {
        server.on("DELETE", "/api/v1/income/extra/x-1", FakeApiServer.Reply(204))
        server.on("DELETE", "/api/v1/income/extra/x-2", FakeApiServer.Reply(404, problem("INCOME_ENTRY_NOT_FOUND", "Renda extra não encontrada")))

        gateway.deleteExtraIncome("x-1")

        assertEquals("INCOME_ENTRY_NOT_FOUND", assertFailsWith<ApiException> { gateway.deleteExtraIncome("x-2") }.code)
    }

    // ------------------------------------------------------------- cópia dos dados

    @Test
    fun `copia dos dados fica no diretorio privado com nome datado e substitui a anterior`() = runBlocking {
        server.on("GET", "/api/v1/privacy/export",
            FakeApiServer.Reply(200, """{"v": 1}"""), FakeApiServer.Reply(200, """{"v": 2}"""))

        val first = gateway.downloadDataCopy("2026-12-22")
        val second = gateway.downloadDataCopy("2026-12-23")

        assertEquals("verbas-meus-dados-2026-12-23.json", second.fileName)
        assertEquals(File(cacheDir, "relatorios/${second.fileName}").absolutePath, second.location)
        assertEquals("""{"v": 2}""", File(second.location).readText())
        assertFalse(File(first.location).exists())
    }

    @Test
    fun `falha na exportacao nao grava arquivo parcial`() = runBlocking {
        server.on("GET", "/api/v1/privacy/export", FakeApiServer.Reply(503))

        assertFailsWith<ApiException> { gateway.downloadDataCopy("2026-12-23") }

        assertFalse(File(cacheDir, "relatorios").listFiles().orEmpty().any())
    }

    @Test
    fun `sair da conta apaga a copia mesmo se o logout falhar no servidor`() = runBlocking {
        server.on("GET", "/api/v1/privacy/export", FakeApiServer.Reply(200, "{}"))
        server.on("POST", "/api/v1/auth/logout", FakeApiServer.Reply(503))
        val copy = gateway.downloadDataCopy("2026-12-23")

        runCatching { gateway.logout() }

        assertFalse(File(copy.location).exists())
    }

    @Test
    fun `widget de saldo le o disponivel do resumo do ledger`() = runBlocking {
        server.on("GET", "/api/v1/ledger/summary", FakeApiServer.Reply(200, """
            {"allocated": {"amount": "500.00"}, "unallocated": {"amount": "0.00"}, "usagePct": 0,
             "envelopes": [{"id": "e1", "name": "Mercado", "purpose": "LIMIT",
              "baseAmount": {"amount": "500.00"}, "available": {"amount": "-15.50"}, "isNegative": true}]}
        """.trimIndent()))

        val envelopes = BalanceWidgetLogic.fetch(gateway)

        assertEquals(listOf("-15.50"), envelopes?.map { it.available.toApiAmount() })
    }

    @Test
    fun `exclui a conta com senha e limpa a sessao`() = runBlocking {
        server.on("DELETE", "/api/v1/privacy/account", FakeApiServer.Reply(204, ""))

        gateway.deleteAccountWithPassword("frase segura de teste")

        assertEquals("""{"password":"frase segura de teste"}""", server.requestsTo("DELETE", "/api/v1/privacy/account").single().body)
    }

    @Test
    fun `exclui a conta social com reauthToken`() = runBlocking {
        server.on("DELETE", "/api/v1/privacy/account", FakeApiServer.Reply(204, ""))

        gateway.deleteAccountWithReauth("prova-social")

        assertEquals("""{"reauthToken":"prova-social"}""", server.requestsTo("DELETE", "/api/v1/privacy/account").single().body)
    }

    @Test
    fun `pede a URL de reautenticacao mobile`() = runBlocking {
        server.on(
            "POST",
            "/api/v1/auth/oauth/google/reauth-url",
            FakeApiServer.Reply(200, """{"authorizationUrl":"https://accounts.example/reauth"}"""),
        )

        assertEquals("https://accounts.example/reauth", gateway.oauthReauthAuthorizationUrl(OAuthProvider.GOOGLE))
        assertEquals("""{"client":"mobile"}""", server.requestsTo("POST", "/api/v1/auth/oauth/google/reauth-url").single().body)
    }

    @Test
    fun `troca o reauthCode pelo reauthToken`() = runBlocking {
        server.on(
            "POST",
            "/api/v1/auth/oauth/mobile-reauth-handoff",
            FakeApiServer.Reply(200, """{"reauthToken":"prova","expiresIn":300}"""),
        )

        assertEquals("prova", gateway.redeemOAuthReauth("codigo"))
    }

    @Test
    fun `falha na exclusao nao e silenciada`() = runBlocking {
        server.on("DELETE", "/api/v1/privacy/account", FakeApiServer.Reply(401, """{"code":"AUTHENTICATION_FAILED"}"""))

        assertFailsWith<ApiException> { gateway.deleteAccountWithPassword("errada") }
        Unit
    }

    @Test
    fun `resumo que falha deixa o widget sem valores`() = runBlocking {
        server.on("GET", "/api/v1/ledger/summary", FakeApiServer.Reply(503))

        assertNull(BalanceWidgetLogic.fetch(gateway))
    }
}
