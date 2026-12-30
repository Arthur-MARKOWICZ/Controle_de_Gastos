package br.com.controlegastos.app

import org.junit.Assert.assertEquals
import org.junit.Test

/** Estado do widget de saldo (spec ui-mobile/home-screen-shortcuts). */
class BalanceWidgetLogicTest {

    private fun envelope(
        id: String,
        purpose: String = "LIMIT",
        available: String = "120.00",
        role: EnvelopeRole = EnvelopeRole.OWNER,
    ) = EnvelopeView(
        id = id,
        name = "Verba $id",
        purpose = purpose,
        baseAmount = Money.fromApiAmount("500.00"),
        available = Money.fromApiAmount(available),
        isNegative = available.startsWith("-"),
        role = role,
    )

    private fun ready(envelopes: List<EnvelopeView>) =
        BalanceWidgetLogic.stateFor(authenticated = true, envelopes = envelopes) as BalanceWidgetState.Ready

    @Test
    fun `mostra proprias e compartilhadas com o disponivel da API`() {
        val items = ready(
            listOf(envelope("mercado"), envelope("casa", available = "-15.50", role = EnvelopeRole.PARTICIPANT)),
        ).items

        assertEquals(listOf("mercado", "casa"), items.map { it.id })
        assertEquals(listOf("120.00", "-15.50"), items.map { it.available.toApiAmount() })
    }

    @Test
    fun `so verbas de limite, ate quatro, na ordem da API`() {
        val envelopes = listOf(envelope("6"), envelope("fixa", purpose = "FIXED")) +
            listOf("5", "4", "3", "2").map { envelope(it) }

        assertEquals(listOf("6", "5", "4", "3"), ready(envelopes).items.map { it.id })
    }

    @Test
    fun `viagem em outra moeda fica fora do widget`() {
        val europe = envelope("europa", purpose = "TRAVEL").copy(currency = EnvelopeCurrency.EUR)

        assertEquals(listOf("mercado"), ready(listOf(europe, envelope("mercado"))).items.map { it.id })
    }

    @Test
    fun `sem sessao nao ha nomes nem valores, mesmo com dados em maos`() {
        assertEquals(
            BalanceWidgetState.SignedOut,
            BalanceWidgetLogic.stateFor(authenticated = false, envelopes = listOf(envelope("mercado"))),
        )
    }

    @Test
    fun `consulta que falha nao mostra valores`() {
        assertEquals(
            BalanceWidgetState.Unavailable,
            BalanceWidgetLogic.stateFor(authenticated = true, envelopes = null),
        )
    }
}
