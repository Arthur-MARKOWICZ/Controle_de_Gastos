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

/** Serialização do contrato `/api/v1/subscriptions`. */
class SubscriptionsGatewayTest {

    private val server = FakeApiServer()
    private val client = AndroidApiClient(server.baseUrl, InMemoryRefreshStore()).apply {
        rememberSession(ApiResponse(200, """{"accessToken": "t1"}""", "refresh_token=r1"))
    }
    private val cacheDir: File = Files.createTempDirectory("assinaturas-teste").toFile()
    private val gateway = AndroidApiGateway(client, cacheDir)

    @AfterTest
    fun stop() {
        server.close()
        cacheDir.deleteRecursively()
    }

    private fun brl(amount: String) = """{"amount": "$amount", "currency": "BRL"}"""

    @Test
    fun `le a lista com total, reajuste e descricao nula`() = runBlocking {
        server.on(
            "GET", "/api/v1/subscriptions",
            FakeApiServer.Reply(
                200,
                """{"monthlyTotal": ${brl("61.80")}, "items": [
                  {"id": "r1", "envelopeId": "e1", "envelopeName": "Lazer", "description": "Netflix",
                   "amount": ${brl("39.90")}, "dayOfMonth": 25, "active": true, "nextDueDate": "2026-12-25",
                   "priceIncrease": {"previousAmount": ${brl("34.90")}, "newAmount": ${brl("39.90")}}},
                  {"id": "r2", "envelopeId": "e1", "envelopeName": "Lazer", "description": null,
                   "amount": ${brl("21.90")}, "dayOfMonth": 5, "active": false, "nextDueDate": "2027-01-05",
                   "priceIncrease": null}]}""",
            ),
        )

        val result = gateway.loadSubscriptions()

        assertEquals(Money.fromApiAmount("61.80"), result.monthlyTotal)
        assertEquals(
            PriceIncreaseView(Money.fromApiAmount("34.90"), Money.fromApiAmount("39.90")),
            result.items[0].priceIncrease,
        )
        assertNull(result.items[1].description)
        assertNull(result.items[1].priceIncrease)
        assertEquals(false, result.items[1].active)
    }

    @Test
    fun `le sugestoes e envia aceite e descarte no corpo`() = runBlocking {
        server.on(
            "GET", "/api/v1/subscriptions/suggestions",
            FakeApiServer.Reply(
                200,
                """{"items": [{"envelopeId": "e1", "envelopeName": "Lazer", "description": "Academia",
                    "amount": ${brl("99.90")}, "dayOfMonth": 8}]}""",
            ),
        )
        server.on("POST", "/api/v1/subscriptions/suggestions/accept", FakeApiServer.Reply(201, """{"id": "r3"}"""))
        server.on("POST", "/api/v1/subscriptions/suggestions/dismiss", FakeApiServer.Reply(204))

        assertEquals(
            listOf(SubscriptionSuggestionView("e1", "Lazer", "Academia", Money.fromApiAmount("99.90"), 8)),
            gateway.listSubscriptionSuggestions(),
        )
        gateway.acceptSuggestion("e1", "Academia", Money.fromApiAmount("109.90"), 12)
        gateway.dismissSuggestion("e1", "Academia")

        val accept = JSONObject(server.requestsTo("POST", "/api/v1/subscriptions/suggestions/accept").single().body)
        assertEquals("109.90", accept.getJSONObject("amount").getString("amount"))
        assertEquals(12, accept.getInt("dayOfMonth"))
        assertEquals("Academia", accept.getString("description"))
        val dismiss = JSONObject(server.requestsTo("POST", "/api/v1/subscriptions/suggestions/dismiss").single().body)
        assertEquals(setOf("envelopeId", "description"), dismiss.keys().asSequence().toSet())
    }

    @Test
    fun `le as contas do mes pedido`() = runBlocking {
        server.on(
            "GET", "/api/v1/subscriptions/calendar",
            FakeApiServer.Reply(
                200,
                """{"month": "2027-02", "items": [{"date": "2027-02-10", "title": "IPVA", "envelopeId": "e2",
                    "envelopeName": "IPVA", "amount": ${brl("1200.00")}, "status": "SCHEDULED"}]}""",
            ),
        )

        val bills = gateway.loadBills(YearMonth(2027, 2))

        assertEquals(
            listOf(BillView("2027-02-10", "IPVA", "e2", "IPVA", Money.fromApiAmount("1200.00"), BillStatus.SCHEDULED)),
            bills,
        )
        assertEquals("month=2027-02", server.requests.single().query)
    }

    @Test
    fun `acesso premium negado preserva o codigo`() {
        server.on(
            "GET", "/api/v1/subscriptions",
            FakeApiServer.Reply(403, problem("PREMIUM_REQUIRED", "Recurso premium")),
        )

        val failure = assertFailsWith<ApiException> { runBlocking { gateway.loadSubscriptions() } }

        assertEquals("PREMIUM_REQUIRED", failure.code)
    }
}
