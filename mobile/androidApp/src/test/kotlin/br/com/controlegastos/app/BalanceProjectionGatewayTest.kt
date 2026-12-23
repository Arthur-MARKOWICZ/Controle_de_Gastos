package br.com.controlegastos.app

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlinx.coroutines.runBlocking
import org.json.JSONObject

/** Serialização de `deadline`, `targetMonth` e `POST /projections`. */
class BalanceProjectionGatewayTest {

    private val server = FakeApiServer()
    private val client = AndroidApiClient(server.baseUrl, InMemoryRefreshStore()).apply {
        rememberSession(ApiResponse(200, """{"accessToken": "t1"}""", "refresh_token=r1"))
    }
    private val cacheDir: File = Files.createTempDirectory("projecao-teste").toFile()
    private val gateway = AndroidApiGateway(client, cacheDir)

    @AfterTest
    fun stop() {
        server.close()
        cacheDir.deleteRecursively()
    }

    private fun goalJson(deadline: String) = """
        {"id": "v", "name": "Viagem", "purpose": "SAVINGS_TARGET",
         "baseAmount": {"amount": "0.00", "currency": "BRL"},
         "available": {"amount": "0.00", "currency": "BRL"},
         "targetAmount": {"amount": "1000.00", "currency": "BRL"},
         "isNegative": false, "role": "OWNER", "version": 3, "deadline": $deadline}
    """

    // PATCH não passa pelo HttpURLConnection da JVM (só pelo do Android): o corpo é
    // verificado direto na serialização e a resposta é lida pelo GET.
    private fun patchBody(edit: EnvelopeEdit) = JSONObject(edit.toJson())

    private suspend fun readingEnvelope(deadline: String): EnvelopeView {
        server.on("GET", "/api/v1/envelopes", FakeApiServer.Reply(200, "[${goalJson(deadline)}]"))
        return gateway.listEnvelopes(null).single()
    }

    @Test
    fun `envia o prazo e le o deadline da resposta`() = runBlocking {
        val view = readingEnvelope(
            """{"targetMonth": "2027-02", "status": "OPEN", "monthsLeft": 3,
                "monthlyRequired": {"amount": "333.34", "currency": "BRL"}}""",
        )

        assertEquals("2027-02", patchBody(EnvelopeEdit(version = 3, targetMonth = "2027-02")).getString("targetMonth"))
        assertEquals(
            SavingsDeadlineView(YearMonth(2027, 2), DeadlineStatus.OPEN, 3, Money.fromApiAmount("333.34")),
            view.deadline,
        )
    }

    @Test
    fun `prazo vencido vem sem aporte e prazo vazio remove`() = runBlocking {
        val overdue = readingEnvelope(
            """{"targetMonth": "2027-02", "status": "OVERDUE", "monthsLeft": 0, "monthlyRequired": null}""",
        )
        assertNull(overdue.deadline?.monthlyRequired)
        assertEquals(false, patchBody(EnvelopeEdit(version = 3, name = "Férias")).has("targetMonth"))

        assertEquals("", patchBody(EnvelopeEdit(version = 3, targetMonth = "")).getString("targetMonth"))
        assertNull(readingEnvelope("null").deadline)
    }

    @Test
    fun `serializa os ajustes e le os dois cenarios`() = runBlocking {
        fun scenario(surplus: String, reach: String) = """
            {"monthlySurplus": "$surplus", "freeAfterContributions": "-150.00",
             "balance12": "19999.92", "balance24": "36999.84",
             "goals": [{"envelopeId": "v", "name": "Viagem", "monthlyContribution": "250.00",
                        "balance12": "6000.00", "balance24": "9000.00", "reachMonth": $reach}]}"""
        server.on("POST", "/api/v1/projections", FakeApiServer.Reply(200,
            """{"savedAmount": "3000.00", "baseline": ${scenario("-200.00", "null")}, "scenario": ${scenario("1616.66", "\"2027-05\"")}}"""))

        val projection = gateway.project(
            cuts = listOf(ProjectionAdjustment("m", Money.fromApiAmount("200.00"))),
            extraContributions = emptyList(),
        )

        val body = JSONObject(server.requestsTo("POST", "/api/v1/projections").single().body)
        assertEquals("m", body.getJSONArray("cuts").getJSONObject(0).getString("envelopeId"))
        assertEquals("200.00", body.getJSONArray("cuts").getJSONObject(0).getString("amount"))
        assertEquals(0, body.optJSONArray("extraContributions")?.length() ?: 0)
        assertEquals(Money.fromApiAmount("3000.00"), projection.savedAmount)
        assertEquals(Money.fromApiAmount("-200.00"), projection.baseline.monthlySurplus)
        assertNull(projection.baseline.goals.single().reachMonth)
        assertEquals(YearMonth(2027, 5), projection.scenario.goals.single().reachMonth)
        assertEquals(Money.fromApiAmount("-150.00"), projection.scenario.freeAfterContributions)
    }

    @Test
    fun `falta de renda vira ApiException 409`() = runBlocking {
        server.on("POST", "/api/v1/projections", FakeApiServer.Reply(409, problem("projection.income_required", "Informe a renda")))

        val error = assertFailsWith<ApiException> { gateway.project() }

        assertEquals(409, error.status)
    }
}
