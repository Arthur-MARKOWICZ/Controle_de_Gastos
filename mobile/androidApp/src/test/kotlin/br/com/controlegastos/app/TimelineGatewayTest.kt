package br.com.controlegastos.app

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.runBlocking

class TimelineGatewayTest {
    private val server = FakeApiServer()
    private val client = AndroidApiClient(server.baseUrl, InMemoryRefreshStore()).apply {
        rememberSession(ApiResponse(200, """{"accessToken": "t1"}""", "refresh_token=r1"))
    }
    private val cacheDir: File = Files.createTempDirectory("timeline-teste").toFile()
    private val gateway = AndroidApiGateway(client, cacheDir)

    @AfterTest
    fun stop() {
        server.close()
        cacheDir.deleteRecursively()
    }

    @Test
    fun `le itens de todos os tipos sem perder centavos e envia cursor e periodo`() = runBlocking {
        server.on(
            "GET", "/api/v1/timeline",
            FakeApiServer.Reply(
                200,
                """{"items": [
                  {"id": "a", "type": "EXPENSE", "occurredAt": "2026-12-08", "createdAt": "2026-12-08T10:00:00Z",
                   "amount": {"amount": "34.50", "currency": "BRL"}, "description": "Uber"},
                  {"id": "b", "type": "INCOME", "occurredAt": "2026-12-08", "createdAt": "2026-12-08T09:00:00Z",
                   "amount": {"amount": "1200.00", "currency": "BRL"}, "description": null},
                  {"id": "c", "type": "MONTH_CLOSING", "occurredAt": "2026-11-30", "createdAt": "2026-12-01T00:00:00Z",
                   "description": null, "summary": "Novembro fechado"},
                  {"id": "d", "type": "FUTURE_THING", "occurredAt": "2026-11-29", "createdAt": "2026-11-29T00:00:00Z",
                   "description": "x"}
                 ], "nextCursor": "cur-2", "totals": null}""",
            ),
        )

        val page = gateway.loadTimeline("2026-11-01", "2026-12-31", cursor = "cur-1", size = 20)

        assertEquals(listOf("a", "b", "c", "d"), page.items.map { it.id })
        assertEquals(Money(3450), page.items[0].amount)
        assertEquals("Uber", page.items[0].description)
        assertNull(page.items[1].description)
        assertNull(page.items[2].amount)
        assertEquals("Novembro fechado", page.items[2].summary)
        assertEquals("FUTURE_THING", page.items[3].type)
        assertEquals("cur-2", page.nextCursor)
        val query = server.requestsTo("GET", "/api/v1/timeline").single().query.orEmpty()
        listOf("from=2026-11-01", "to=2026-12-31", "cursor=cur-1", "size=20").forEach {
            assertEquals(true, query.contains(it), "faltou $it em $query")
        }
    }
}
