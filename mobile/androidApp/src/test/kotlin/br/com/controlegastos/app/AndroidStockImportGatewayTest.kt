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

class AndroidStockImportGatewayTest {

    private val base = "/api/v1/investments/stocks/import"
    private val server = FakeApiServer()
    private val client = AndroidApiClient(server.baseUrl, InMemoryRefreshStore()).apply {
        rememberSession(ApiResponse(200, """{"accessToken": "t1"}""", "refresh_token=r1"))
    }
    private val cacheDir: File = Files.createTempDirectory("importacao-teste").toFile()
    private val gateway = AndroidApiGateway(client, cacheDir)
    private val file = StockImportFile("carteira.xlsx", "PK-conteudo".toByteArray())

    @AfterTest
    fun stop() {
        server.close()
        cacheDir.deleteRecursively()
    }

    @Test
    fun `grava o modelo no diretorio exposto pelo FileProvider`() = runBlocking {
        server.on(
            "GET",
            "$base/template",
            FakeApiServer.Reply(200, "PK", mapOf("Content-Disposition" to "attachment; filename=\"modelo-carteira.xlsx\"")),
        )

        val template = gateway.downloadStockImportTemplate()

        assertEquals("modelo-carteira.xlsx", template.fileName)
        assertEquals(File(cacheDir, "relatorios/modelo-carteira.xlsx").absolutePath, template.location)
        assertEquals("PK", File(template.location).readText())
        assertEquals("Bearer t1", server.requestsTo("GET", "$base/template").single().authorization)
    }

    @Test
    fun `envia o arquivo como multipart e le as situacoes da previa`() = runBlocking {
        server.on(
            "POST",
            "$base/preview",
            FakeApiServer.Reply(
                200,
                """
                {"lines": [
                  {"row": 2, "status": "NEW", "reason": null, "ticker": "PETR4", "quantity": 100,
                   "unitPrice": {"amount": "38.47", "currency": "BRL"}, "purchaseDate": "2026-09-03", "assetType": "STOCK"},
                  {"row": 3, "status": "DUPLICATE", "reason": null, "ticker": "MXRF11", "quantity": 5,
                   "unitPrice": {"amount": "9.90", "currency": "BRL"}, "purchaseDate": "2026-09-01", "assetType": "FII"},
                  {"row": 4, "status": "REJECTED", "reason": "Ticker inválido", "ticker": null, "quantity": null,
                   "unitPrice": null, "purchaseDate": null, "assetType": null},
                  {"row": 5, "status": "NEW", "reason": null, "ticker": "SNAG11", "quantity": 1,
                   "unitPrice": {"amount": "9.90", "currency": "BRL"}, "purchaseDate": "2026-09-01", "assetType": "FIAGRO"}
                ]}
                """.trimIndent(),
            ),
        )

        val lines = gateway.previewStockImport(file)

        assertEquals(
            StockImportLine(2, StockImportStatus.NEW, null, "PETR4", 100, Money(3_847), "2026-09-03", AssetType.STOCK),
            lines[0],
        )
        assertEquals(StockImportStatus.DUPLICATE, lines[1].status)
        assertEquals(AssetType.FII, lines[1].assetType)
        assertEquals(AssetType.FIAGRO, lines[3].assetType)
        assertEquals("Ticker inválido", lines[2].reason)
        assertNull(lines[2].ticker)
        assertNull(lines[2].unitPrice)
        val request = server.requestsTo("POST", "$base/preview").single()
        assertTrue(request.contentType!!.startsWith("multipart/form-data; boundary="))
        assertTrue(request.body.contains("name=\"file\""))
        assertTrue(request.body.contains("PK-conteudo"))
        assertEquals("Bearer t1", request.authorization)
    }

    @Test
    fun `recusa do arquivo preserva status e motivo`() {
        server.on("POST", "$base/preview", FakeApiServer.Reply(400, problem("IMPORT_INVALID", "Falta a coluna ticker")))

        val error = assertFailsWith<ApiException> { runBlocking { gateway.previewStockImport(file) } }

        assertEquals(400, error.status)
        assertEquals("Falta a coluna ticker", error.detail)
    }

    @Test
    fun `sessao expirada e renovada e o arquivo reenviado inteiro`() = runBlocking {
        server.on("POST", "$base/preview", FakeApiServer.Reply(401), FakeApiServer.Reply(200, """{"lines": []}"""))
        server.on("POST", "/api/v1/auth/refresh", FakeApiServer.Reply(200, """{"accessToken": "t2"}"""))

        assertEquals(emptyList(), gateway.previewStockImport(file))

        val retry = server.requestsTo("POST", "$base/preview").last()
        assertEquals("Bearer t2", retry.authorization)
        assertTrue(retry.body.contains("PK-conteudo"))
    }

    @Test
    fun `confirma com dinheiro como string e le criados e ignorados`() = runBlocking {
        server.on("POST", base, FakeApiServer.Reply(200, """{"created": 1, "skipped": 2}"""))

        val result = gateway.confirmStockImport(
            listOf(StockImportConfirmLine("PETR4", 100, Money(3_847), "2026-09-03", AssetType.STOCK, true)),
        )

        assertEquals(StockImportResult(created = 1, skipped = 2), result)
        val line = JSONObject(server.requestsTo("POST", base).single().body).getJSONArray("lines").getJSONObject(0)
        assertEquals("PETR4", line.getString("ticker"))
        assertEquals(100, line.getLong("quantity"))
        assertEquals("38.47", line.getJSONObject("unitPrice").getString("amount"))
        assertEquals("BRL", line.getJSONObject("unitPrice").getString("currency"))
        assertEquals("2026-09-03", line.getString("purchaseDate"))
        assertEquals("STOCK", line.getString("assetType"))
        assertTrue(line.getBoolean("acceptDuplicate"))
    }

    @Test
    fun `linha so de casamento vai marcada como matchOnly`() = runBlocking {
        server.on("POST", base, FakeApiServer.Reply(200, """{"created": 0, "skipped": 0}"""))

        gateway.confirmStockImport(
            listOf(StockImportConfirmLine("PETR4", 1, Money(100), "2026-09-03", AssetType.STOCK, false, true)),
        )

        val line = JSONObject(server.requestsTo("POST", base).single().body).getJSONArray("lines").getJSONObject(0)
        assertTrue(line.getBoolean("matchOnly"))
    }

    @Test
    fun `falha na confirmacao vira ApiException`() {
        server.on("POST", base, FakeApiServer.Reply(400, problem("INVALID_REQUEST", "Quantidade inválida")))

        val error = assertFailsWith<ApiException> { runBlocking { gateway.confirmStockImport(emptyList()) } }

        assertEquals("Quantidade inválida", error.detail)
    }
}
