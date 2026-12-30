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
import org.json.JSONObject

/** Contrato HTTP da viagem no Android: moeda, campos planos na escrita e objeto `travel` na leitura. */
class TravelGatewayTest {

    private val server = FakeApiServer()
    private val client = AndroidApiClient(server.baseUrl, InMemoryRefreshStore()).apply {
        rememberSession(ApiResponse(200, """{"accessToken": "t1"}""", "refresh_token=r1"))
    }
    private val cacheDir: File = Files.createTempDirectory("viagem-teste").toFile()
    private val gateway = AndroidApiGateway(client, cacheDir)

    @AfterTest
    fun stop() {
        server.close()
        cacheDir.deleteRecursively()
    }

    private fun eur(amount: String) = """{"amount": "$amount", "currency": "EUR"}"""

    private val trip = """
        {"id": "trip", "name": "Europa", "purpose": "TRAVEL", "currency": "EUR", "baseAmount": ${eur("0.00")},
         "available": ${eur("-220.00")}, "isNegative": true, "role": "OWNER", "version": 3,
         "travel": {"plannedAmount": ${eur("1500.00")}, "spentAmount": ${eur("1720.00")}, "remainingAmount": ${eur("0.00")},
                    "exceededAmount": ${eur("220.00")}, "startDate": "2027-01-20", "endDate": null, "currencyLocked": true}}
    """

    private fun body(method: String, path: String) = JSONObject(server.requestsTo(method, path).single().body)

    @Test
    fun `le moeda e dados da viagem e assume BRL quando a API antiga nao envia moeda`() = runBlocking {
        server.on("GET", "/api/v1/envelopes", FakeApiServer.Reply(200, """[$trip,
            {"id": "e-1", "name": "Mercado", "purpose": "LIMIT", "baseAmount": {"amount": "500.00", "currency": "BRL"},
             "available": {"amount": "10.50", "currency": "BRL"}, "isNegative": false}]"""))

        val (europe, market) = gateway.listEnvelopes(null)

        assertEquals(EnvelopeCurrency.EUR, europe.currency)
        assertEquals(
            TravelView(Money(150_000), Money(172_000), Money(0), Money(22_000), "2027-01-20", null, currencyLocked = true),
            europe.travel,
        )
        assertEquals(EnvelopeCurrency.BRL, market.currency)
        assertNull(market.travel)
    }

    @Test
    fun `dependente recebe a viagem sem planejado nem totais`() = runBlocking {
        server.on("GET", "/api/v1/envelopes", FakeApiServer.Reply(200, """[{"id": "trip", "name": "Europa", "purpose": "TRAVEL",
            "currency": "EUR", "baseAmount": ${eur("0.00")}, "available": ${eur("0.00")}, "isNegative": false,
            "role": "PARTICIPANT", "participantProfile": "DEPENDENT",
            "travel": {"plannedAmount": null, "spentAmount": null, "remainingAmount": null, "exceededAmount": null,
                       "startDate": null, "endDate": null}}]"""))

        val travel = gateway.listEnvelopes(null).single().travel

        assertEquals(TravelView(null, null, null, null, null, null), travel)
    }

    @Test
    fun `cria viagem com campos planos e sem os campos de outros propositos`() = runBlocking {
        server.on("POST", "/api/v1/envelopes", FakeApiServer.Reply(201, trip))

        gateway.createEnvelope(
            NewEnvelope(
                name = "Europa", purpose = EnvelopePurpose.TRAVEL, currency = EnvelopeCurrency.EUR,
                plannedAmount = Money(150_000), startDate = "2027-01-20", endDate = "2027-02-05",
            ),
        )

        val sent = body("POST", "/api/v1/envelopes")
        assertEquals("TRAVEL", sent.getString("purpose"))
        assertEquals("EUR", sent.getString("currency"))
        assertEquals("1500.00", sent.getJSONObject("plannedAmount").getString("amount"))
        assertEquals("EUR", sent.getJSONObject("plannedAmount").getString("currency"))
        assertEquals("2027-01-20", sent.getString("startDate"))
        assertEquals("2027-02-05", sent.getString("endDate"))
        listOf("baseAmount", "targetAmount", "annualAmount", "travel").forEach { assertFalse(sent.has(it), "enviou $it") }
    }

    @Test
    fun `edicao envia null para remover e omite o que nao mudou`() {
        // O HttpURLConnection da JVM não envia PATCH (o do Android envia): confere o corpo direto.
        val sent = JSONObject(EnvelopeEdit(version = 3, removePlannedAmount = true, startDate = "").toJson())

        assertTrue(sent.has("plannedAmount") && sent.isNull("plannedAmount"))
        assertTrue(sent.has("startDate") && sent.isNull("startDate"))
        assertEquals(setOf("version", "plannedAmount", "startDate"), sent.keys().asSequence().toSet())
    }

    @Test
    fun `trocar a moeda envia o planejado na nova moeda`() {
        val sent = JSONObject(
            EnvelopeEdit(version = 3, currency = EnvelopeCurrency.GBP, plannedAmount = Money(130_000)).toJson(),
        )

        assertEquals("GBP", sent.getString("currency"))
        assertEquals("GBP", sent.getJSONObject("plannedAmount").getString("currency"))
    }

    @Test
    fun `moeda travada chega com o codigo CURRENCY_LOCKED`() {
        val refused = ApiResponse(409, problem("CURRENCY_LOCKED", "A moeda não muda depois do primeiro gasto."), null)

        val error = assertFailsWith<ApiException> { refused.orThrow("Não foi possível salvar a verba") }

        assertEquals("CURRENCY_LOCKED", error.code)
        assertEquals("A moeda não muda depois do primeiro gasto.", describeFailure(error, "x"))
    }

    @Test
    fun `registra e edita gasto na moeda da viagem`() = runBlocking {
        val entry = """{"id": "l-1", "envelopeId": "trip", "kind": "EXPENSE", "amount": ${eur("40.00")},
            "occurredAt": "2027-02-03", "description": "Museu"}"""
        server.on("POST", "/api/v1/envelopes/trip/entries", FakeApiServer.Reply(201, entry))

        val saved = gateway.createEntry(
            "trip", NewLedgerEntry(LedgerKind.EXPENSE, Money(4_000), "2027-02-03", "Museu", EnvelopeCurrency.EUR),
        )
        val edited = JSONObject(LedgerEntryEdit("trip", Money(4_000), "Museu", EnvelopeCurrency.EUR).toJson())

        assertEquals(EnvelopeCurrency.EUR, saved.currency)
        listOf(body("POST", "/api/v1/envelopes/trip/entries"), edited).forEach { sent ->
            val amount = sent.getJSONObject("amount")
            assertEquals("40.00", amount.getString("amount"))
            assertEquals("EUR", amount.getString("currency"))
        }
    }

    @Test
    fun `acerto da viagem inteira nao envia periodo e le a moeda`() = runBlocking {
        server.on("GET", "/api/v1/envelopes/trip/settlement", FakeApiServer.Reply(200,
            """{"currency": "EUR", "balances": [], "transfers": [{"from": "u-2", "to": "u-1", "amount": "50.00"}]}"""))

        val settlement = gateway.getSettlement("trip", null, null)

        assertEquals(EnvelopeCurrency.EUR, settlement.currency)
        assertEquals(Money(5_000), settlement.transfers.single().amount)
        assertTrue(server.requests.single().query.isNullOrEmpty())
    }

    @Test
    fun `pendencia e linha do tempo leem a moeda de cada valor`() = runBlocking {
        server.on("GET", "/api/v1/envelopes/trip/approvals", FakeApiServer.Reply(200, """{"items": [{"id": "p-1", "requesterId": "u-2",
            "amount": ${eur("150.00")}, "description": "Show", "occurredAt": "2027-02-03", "status": "PENDING"}]}"""))
        server.on("GET", "/api/v1/timeline", FakeApiServer.Reply(200, """{"items": [
            {"id": "a", "type": "EXPENSE", "occurredAt": "2027-02-03", "createdAt": "2027-02-03T10:00:00Z",
             "amount": ${eur("10.00")}, "description": "Metrô"}], "nextCursor": null, "totals": null}"""))

        assertEquals(EnvelopeCurrency.EUR, gateway.listApprovals("trip").single().currency)
        assertEquals(EnvelopeCurrency.EUR, gateway.loadTimeline("2027-02-01", "2027-02-28").items.single().currency)
    }

    @Test
    fun `historico le subtotais por moeda e aceita API antiga sem o campo`() {
        val foreign = readHistoryPage(
            JSONObject("""{"items": [], "hasNext": false, "matchedTotal": {"amount": "100.00", "currency": "BRL"},
                "foreignTotals": [${eur("40.00")}]}"""),
            requestedPage = 0,
        )
        val old = readHistoryPage(JSONObject("""{"items": [], "hasNext": false}"""), requestedPage = 0)

        assertEquals(Money(10_000), foreign.matchedTotal)
        assertEquals(listOf(CurrencyTotalView(EnvelopeCurrency.EUR, Money(4_000))), foreign.foreignTotals)
        assertEquals(emptyList(), old.foreignTotals)
    }
}
