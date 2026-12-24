package br.com.controlegastos.app

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlinx.coroutines.runBlocking
import org.json.JSONObject

class AndroidExpandedPortfolioGatewayTest {

    private val server = FakeApiServer()
    private val client = AndroidApiClient(server.baseUrl, InMemoryRefreshStore()).apply {
        rememberSession(ApiResponse(200, """{"accessToken": "t1"}""", "refresh_token=r1"))
    }
    private val cacheDir: File = Files.createTempDirectory("carteira-ampliada-teste").toFile()
    private val gateway = AndroidApiGateway(client, cacheDir)

    @AfterTest
    fun stop() {
        server.close()
        cacheDir.deleteRecursively()
    }

    private fun m(amount: String) = """{"amount": "$amount", "currency": "BRL"}"""

    private fun on(method: String, path: String, body: String, status: Int = 200) =
        server.on(method, "/api/v1/investments/$path", FakeApiServer.Reply(status, body))

    private fun sent() = JSONObject(server.requests.single().body)

    private fun summaryBody(net: String) = """
        {"complete": true, "totalCost": ${m("22000.00")}, "totalCurrent": ${m("23111.00")},
         "totalPnl": ${m("1111.00")}, "totalNet": $net, "totalIncome": ${m("50.00")},
         "stocks": [],
         "fiis": [{"ticker": "MXRF11", "quantity": 100, "averagePrice": ${m("10.00")},
                   "acquisitionCost": ${m("1000.00")}, "currentValue": ${m("1100.00")}, "pnl": ${m("100.00")},
                   "lots": []}],
         "fiagros": [{"ticker": "SNAG11", "quantity": 100, "averagePrice": ${m("10.00")},
                   "acquisitionCost": ${m("1000.00")}, "currentValue": null, "pnl": null, "lots": []}],
         "cdbs": [{"id": "l-1", "product": "LCI", "principal": ${m("1000.00")}, "indexer": "PREFIXED",
                   "cdiPercent": null, "estimatedValue": ${m("1001.00")}, "pnl": ${m("1.00")},
                   "iof": null, "incomeTax": null, "netValue": null}],
         "treasuries": [{"id": "t-1", "type": "SELIC", "maturityDate": "2031-03-01", "quantity": "2.00",
                   "unitPrice": ${m("10000.00")}, "cost": ${m("20000.00")}, "purchaseDate": "2025-11-26",
                   "currentValue": ${m("21000.00")}, "priceDate": "2026-11-25", "pnl": ${m("1000.00")},
                   "iof": ${m("0.00")}, "incomeTax": ${m("175.00")}, "netValue": ${m("20825.00")}}],
         "savings": [{"id": "s-1", "amount": ${m("1000.00")}, "depositDate": "2026-09-26",
                   "balance": ${m("1010.02")}, "iof": ${m("0.00")}, "incomeTax": ${m("0.00")},
                   "netValue": ${m("1010.02")}}]}
    """.trimIndent()

    @Test
    fun `le os produtos novos e o liquido do resumo`() = runBlocking {
        on("GET", "summary", summaryBody(m("22911.00")))

        val summary = gateway.loadSummary()

        assertEquals(Money(2_291_100), summary.totalNet)
        assertEquals(Money(5_000), summary.totalIncome)
        assertEquals("MXRF11", summary.fiis.single().ticker)
        assertEquals("SNAG11", summary.fiagros.single().ticker)
        assertEquals(FixedIncomeProduct.LCI, summary.cdbs.single().product)
        assertNull(summary.cdbs.single().net)
        val treasury = summary.treasuries.single()
        assertEquals(TreasuryType.SELIC, treasury.type)
        assertEquals("2.00", treasury.quantity)
        assertEquals("2026-11-25", treasury.priceDate)
        assertEquals(NetEstimate(Money(0), Money(17_500), Money(2_082_500)), treasury.net)
        assertEquals(Money(101_002), summary.savings.single().balance)
    }

    @Test
    fun `liquido negado vira nulo`() = runBlocking {
        on("GET", "summary", summaryBody("null"))

        assertNull(gateway.loadSummary().totalNet)
    }

    @Test
    fun `cadastra Tesouro, poupanca e provento com dinheiro em string`() = runBlocking {
        on("POST", "treasury-positions", "{}", 201)
        gateway.registerTreasuryPosition(
            NewTreasuryPosition(TreasuryType.SELIC, "2031-03-01", "2.00", Money(1_000_000), "2026-01-05"),
        )
        sent().let {
            assertEquals("SELIC", it.getString("type"))
            assertEquals("2031-03-01", it.getString("maturityDate"))
            assertEquals("2.00", it.getString("quantity"))
            assertEquals("10000.00", it.getJSONObject("unitPrice").getString("amount"))
            assertEquals("2026-01-05", it.getString("purchaseDate"))
        }

        server.requests.clear()
        on("POST", "savings-deposits", "{}", 201)
        gateway.registerSavingsDeposit(NewSavingsDeposit(Money(100_000), "2026-09-26"))
        assertEquals("1000.00", sent().getJSONObject("amount").getString("amount"))
        assertEquals("2026-09-26", sent().getString("depositDate"))

        server.requests.clear()
        on("POST", "incomes", "{}", 201)
        gateway.registerIncome(NewInvestmentIncome("ITUB4", IncomeType.JCP, "2026-01-05", Money(10_000)))
        assertEquals("JCP", sent().getString("type"))
        assertEquals("100.00", sent().getJSONObject("grossAmount").getString("amount"))
    }

    @Test
    fun `envia product da LCA e assetType do FII`() = runBlocking {
        on(
            "POST",
            "cdbs",
            """{"id": "c", "product": "LCA", "principal": ${m("10.00")}, "indexer": "PREFIXED", "annualRate": "0.1000",
                "cdiPercent": null, "startDate": "2026-01-05", "maturityDate": "2027-01-05",
                "estimatedValue": ${m("10.00")}, "createdAt": "2026-01-05T12:00:00Z"}""",
            201,
        )
        gateway.registerCdb(
            NewCdbPosition(
                Money(1_000), annualRate = "0.1000", startDate = "2026-01-05", maturityDate = "2027-01-05",
                product = FixedIncomeProduct.LCA,
            ),
        )
        assertEquals("LCA", sent().getString("product"))

        server.requests.clear()
        on(
            "POST",
            "stocks",
            """{"id": "s", "ticker": "MXRF11", "assetType": "FII", "quantity": 1, "unitPrice": ${m("10.00")},
                "acquisitionCost": ${m("10.00")}, "purchaseDate": "2026-01-05", "createdAt": "2026-01-05T12:00:00Z",
                "currentQuote": null, "currentValue": null}""",
            201,
        )
        gateway.registerStockLot(NewStockLot("MXRF11", 1, Money(1_000), "2026-01-05", AssetType.FII))
        assertEquals("FII", sent().getString("assetType"))
    }

    @Test
    fun `altera a classe do ticker e preserva o erro da API`() = runBlocking {
        on("PUT", "stocks/tickers/MXRF11/asset-type", "", 204)

        gateway.changeStockAssetType("MXRF11", AssetType.FIAGRO)

        assertEquals("FIAGRO", sent().getString("assetType"))
        assertEquals("PUT", server.requests.single().method)

        on("PUT", "stocks/tickers/MXRF11/asset-type", """{"code": "NOT_FOUND", "title": "Não encontrado"}""", 404)
        assertEquals(404, assertFailsWith<ApiException> { gateway.changeStockAssetType("MXRF11", AssetType.FII) }.status)
    }

    @Test
    fun `le catalogo e proventos e exclui pelos ids`() = runBlocking {
        on(
            "GET",
            "treasury-bonds",
            """[{"type": "IPCA", "maturityDate": "2035-05-15", "unitPrice": ${m("2100.10")}, "priceDate": "2026-11-25"}]""",
        )
        on(
            "GET",
            "incomes",
            """[{"id": "i", "ticker": "ITUB4", "type": "JCP", "paymentDate": "2026-01-05",
                 "grossAmount": ${m("100.00")}, "incomeTax": null, "netAmount": null}]""",
        )
        listOf("treasury-positions/a", "savings-deposits/b", "incomes/c").forEach { on("DELETE", it, "", 204) }

        assertEquals(TreasuryType.IPCA, gateway.listTreasuryBonds().single().type)
        assertNull(gateway.listIncomes().single().netAmount)
        server.requests.clear()
        gateway.deleteTreasuryPosition("a")
        gateway.deleteSavingsDeposit("b")
        gateway.deleteIncome("c")

        assertEquals(
            listOf("treasury-positions/a", "savings-deposits/b", "incomes/c").map { "DELETE /api/v1/investments/$it" },
            server.requests.map { "${it.method} ${it.path}" },
        )
    }

    @Test
    fun `compara na ordem da resposta`() = runBlocking {
        fun item(product: String) = """{"product": "$product", "grossValue": ${m("11000.00")},
            "iof": ${m("0.00")}, "incomeTax": ${m("0.00")}, "netValue": ${m("11000.00")}}"""
        on("POST", "comparisons", """{"items": [${item("LCI")}, ${item("SAVINGS")}]}""")

        val results = gateway.compare(
            ComparisonRequest(
                Money(1_000_000), 365,
                listOf(
                    ComparisonItem(ComparisonProduct.LCI, CdbIndexer.CDI, cdiPercent = "95.00"),
                    ComparisonItem(ComparisonProduct.SAVINGS),
                ),
            ),
        )

        assertEquals(listOf(ComparisonProduct.LCI, ComparisonProduct.SAVINGS), results.map { it.product })
        assertEquals(Money(1_100_000), results.first().netValue)
        assertEquals(365, sent().getInt("days"))
        val (lci, savings) = sent().getJSONArray("items").let { it.getJSONObject(0) to it.getJSONObject(1) }
        assertEquals("95.00", lci.getString("cdiPercent"))
        assertFalse(lci.has("annualRate"))
        assertFalse(savings.has("indexer"))
    }

    @Test
    fun `le a evolucao e preserva o codigo de premium negado`() = runBlocking {
        val value = """{"cost": ${m("10.00")}, "current": ${m("11.00")}}"""
        on(
            "GET",
            "evolution",
            """[{"month": "2026-11", "complete": false, "fixedIncome": $value, "treasury": $value,
                 "savings": $value, "stocks": $value, "fiis": $value,
                 "fiagros": {"cost": ${m("5.00")}, "current": ${m("6.00")}}}]""",
        )
        val month = gateway.loadEvolution().single()
        assertEquals("2026-11", month.month)
        assertFalse(month.complete)
        assertEquals(Money(1_100), month.savings.current)
        assertEquals(Money(600), month.fiagros.current)

        on("GET", "evolution", """{"code": "PREMIUM_REQUIRED", "title": "Recurso premium"}""", 403)
        assertEquals("PREMIUM_REQUIRED", assertFailsWith<ApiException> { gateway.loadEvolution() }.code)
    }
}
