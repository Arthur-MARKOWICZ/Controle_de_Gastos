package br.com.controlegastos.app

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.json.JSONObject

class MonthClosingParsingTest {

    private val server = FakeApiServer()
    private val store = InMemoryRefreshStore()
    private val client = AndroidApiClient(server.baseUrl, store).apply {
        rememberSession(ApiResponse(200, """{"accessToken": "t1"}""", "refresh_token=r1"))
    }
    private val cacheDir: File = Files.createTempDirectory("month-closing-teste").toFile()
    private val gateway = AndroidApiGateway(client, cacheDir)

    @AfterTest
    fun stop() {
        server.close()
        cacheDir.deleteRecursively()
    }

    private val sampleBody = """
        {
          "month": "2026-10",
          "pending": true,
          "summary": {
            "income": "5000.00",
            "expenses": "1200.50",
            "applied": "800.00",
            "netBalance": "2999.50"
          },
          "signals": [
            {"kind": "UNALLOCATED_INCOME", "amount": "100.00"},
            {"kind": "LIMIT_UNUSED", "envelopeId": "e-limit", "name": "Lazer", "amount": "80.00"},
            {"kind": "GOAL_UNDERFUNDED", "envelopeId": "e-goal", "name": "Investimentos", "amount": "150.00"}
          ],
          "overruns": [
            {"envelopeId": "e-over", "name": "Mercado", "purpose": "LIMIT", "amount": "-40.00"}
          ]
        }
    """.trimIndent()

    @Test
    fun `parses decimal money strings and the three signal kinds`() {
        val closing = readMonthClosing(JSONObject(sampleBody))

        assertEquals("2026-10", closing.month)
        assertTrue(closing.pending)
        assertEquals(Money.fromApiAmount("5000.00"), closing.summary.income)
        assertEquals(Money.fromApiAmount("1200.50"), closing.summary.expenses)
        assertEquals(Money.fromApiAmount("800.00"), closing.summary.applied)
        assertEquals(Money.fromApiAmount("2999.50"), closing.summary.netBalance)
        assertEquals(
            listOf(
                MonthClosingSignalKind.UNALLOCATED_INCOME,
                MonthClosingSignalKind.LIMIT_UNUSED,
                MonthClosingSignalKind.GOAL_UNDERFUNDED,
            ),
            closing.signals.map { it.kind },
        )
        assertEquals(Money.fromApiAmount("100.00"), closing.signals[0].amount)
        assertNull(closing.signals[0].envelopeId)
        assertEquals("Lazer", closing.signals[1].name)
        assertEquals("e-goal", closing.signals[2].envelopeId)
        assertEquals("Mercado", closing.overruns.single().name)
        assertEquals(Money.fromApiAmount("-40.00"), closing.overruns.single().amount)
    }

    @Test
    fun `loadClosing hits the API without month query when omitted`() = runBlocking {
        server.on("GET", "/api/v1/month-closing", FakeApiServer.Reply(200, sampleBody))

        val closing = gateway.loadClosing(null)

        assertEquals("2026-10", closing.month)
        assertTrue(closing.pending)
        assertEquals(null, server.requests.single().query)
    }

    @Test
    fun `acknowledge posts ack without body`() = runBlocking {
        server.on("POST", "/api/v1/month-closing/2026-10/ack", FakeApiServer.Reply(204, ""))

        gateway.acknowledge("2026-10")

        assertEquals("POST", server.requests.single().method)
        assertEquals("/api/v1/month-closing/2026-10/ack", server.requests.single().path)
    }

    @Test
    fun `applyActions sends contribution amounts as decimal strings`() = runBlocking {
        server.on("POST", "/api/v1/month-closing/2026-10/actions", FakeApiServer.Reply(204, ""))

        gateway.applyActions(
            "2026-10",
            MonthClosingActionsInput(
                contributions = listOf(
                    MonthClosingContributionInput("e-goal", Money.fromApiAmount("100.00")),
                ),
            ),
        )

        val body = JSONObject(server.requests.single().body)
        val contribution = body.getJSONArray("contributions").getJSONObject(0)
        assertEquals("e-goal", contribution.getString("envelopeId"))
        assertEquals("100.00", contribution.getString("amount"))
        assertEquals(0, body.getJSONArray("baseAdjustments").length())
    }

    @Test
    fun `unknown signal kind fails parsing`() {
        val body = JSONObject(sampleBody)
        body.getJSONArray("signals").getJSONObject(0).put("kind", "UNKNOWN")

        assertFailsWith<IllegalStateException> { readMonthClosing(body) }
    }
}
