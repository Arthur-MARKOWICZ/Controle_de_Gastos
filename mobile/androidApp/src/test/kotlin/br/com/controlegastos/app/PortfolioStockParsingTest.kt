package br.com.controlegastos.app

import java.io.File
import kotlin.test.Test
import kotlin.test.assertNull
import org.json.JSONObject

class PortfolioStockParsingTest {

    /**
     * O `org.json` dos testes devolve o default para `null`; o do Android devolve o texto "null".
     * Esta subclasse reproduz o do aparelho.
     */
    private class AndroidJson(source: String) : JSONObject(source) {
        override fun optString(key: String, defaultValue: String): String = opt(key)?.toString() ?: defaultValue
    }

    @Test
    fun `acao sem cotacao nao tem data de cotacao`() {
        val gateway = AndroidApiGateway(AndroidApiClient("http://localhost", InMemoryRefreshStore()), File("."))
        val money = """{"amount": "38.47", "currency": "BRL"}"""

        val position = gateway.readPortfolioStock(
            AndroidJson(
                """{"ticker": "PETR4", "quantity": 1, "averagePrice": $money, "acquisitionCost": $money,
                    "currentValue": null, "pnl": null, "quotedAt": null, "lots": []}""",
            ),
        )

        assertNull(position.quotedOn)
    }
}
