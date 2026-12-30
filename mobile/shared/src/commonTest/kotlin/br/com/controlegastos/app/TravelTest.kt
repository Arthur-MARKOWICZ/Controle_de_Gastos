package br.com.controlegastos.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal fun money(amount: String) = Money.fromApiAmount(amount)

/** Viagem em euro com planejado de 1.500,00; `planned` nulo é viagem sem planejado. */
internal fun travelEnvelope(
    spent: String = "1720.00",
    planned: String? = "1500.00",
    remaining: String? = "0.00",
    exceeded: String? = "220.00",
    available: String = "-220.00",
    currency: EnvelopeCurrency = EnvelopeCurrency.EUR,
    role: EnvelopeRole = EnvelopeRole.OWNER,
    shared: Boolean = false,
    startDate: String? = "2027-01-20",
    endDate: String? = "2027-02-05",
    currencyLocked: Boolean? = true,
) = EnvelopeView(
    id = "trip",
    name = "Europa",
    purpose = EnvelopePurpose.TRAVEL.api,
    baseAmount = Money(0),
    available = money(available),
    isNegative = available.startsWith("-"),
    role = role,
    shared = shared,
    version = 3,
    currency = currency,
    travel = TravelView(
        plannedAmount = planned?.let(::money),
        spentAmount = money(spent),
        remainingAmount = remaining?.let(::money),
        exceededAmount = exceeded?.let(::money),
        startDate = startDate,
        endDate = endDate,
        currencyLocked = currencyLocked,
    ),
)

/** Regras de apresentação da viagem no Android (specs ui-mobile/cartao-de-verba e shared-envelope-management). */
class TravelTest {

    @Test
    fun `formata na moeda recebida sem ponto flutuante`() {
        assertEquals("€ 1.720,00", money("1720.00").format(EnvelopeCurrency.EUR))
        assertEquals("R$ 1.720,00", money("1720.00").format(EnvelopeCurrency.BRL))
        assertEquals("£ 0,07", Money(7).format(EnvelopeCurrency.GBP))
        assertEquals("-€ 220,00", money("-220.00").format(EnvelopeCurrency.EUR))
        assertEquals("€ 90.071.992.547.409,93", money("90071992547409.93").format(EnvelopeCurrency.EUR))
    }

    @Test
    fun `acima do planejado mostra o total gasto e diz quanto passou`() {
        val trip = travelEnvelope()

        assertTrue(headlineAmount(trip).contains("€ 1.720,00"), headlineAmount(trip))
        assertTrue(statusLine(trip).contains("Passou € 220,00 do planejado"), statusLine(trip))
        assertEquals(1f, progressOf(trip))
    }

    @Test
    fun `dentro do planejado diz quanto resta e enche conforme o gasto`() {
        val trip = travelEnvelope(spent = "375.00", remaining = "1125.00", exceeded = "0.00", available = "1125.00")

        assertTrue(statusLine(trip).contains("€ 1.125,00"), statusLine(trip))
        assertFalse(statusLine(trip).contains("Passou"), statusLine(trip))
        assertEquals(0.25f, progressOf(trip))
    }

    @Test
    fun `sem planejado nao fala em restante nem em saldo negativo`() {
        val trip = travelEnvelope(
            spent = "2300.00", planned = null, remaining = null, exceeded = null, available = "0.00",
            currency = EnvelopeCurrency.BRL,
        )

        assertTrue(headlineAmount(trip).contains("R$ 2.300,00"), headlineAmount(trip))
        assertFalse(Regex("rest|passou|negativ|R\\$ 0,00", RegexOption.IGNORE_CASE).containsMatchIn(statusLine(trip)), statusLine(trip))
    }

    @Test
    fun `dono registra gasto e o menu nao oferece recorrencia`() {
        val actions = envelopeCardActions(travelEnvelope())

        assertEquals(EnvelopeAction.REGISTER, actions.primary)
        assertEquals(LedgerKind.EXPENSE, actions.primaryKind)
        assertEquals(
            listOf(EnvelopeAction.ENTRIES, EnvelopeAction.PARTICIPANTS, EnvelopeAction.EDIT, EnvelopeAction.ARCHIVE),
            actions.menu,
        )
    }

    @Test
    fun `participante nao edita nem encerra nem gerencia participantes`() {
        val actions = envelopeCardActions(travelEnvelope(role = EnvelopeRole.PARTICIPANT))

        assertEquals(EnvelopeAction.REGISTER, actions.primary)
        assertEquals(listOf(EnvelopeAction.ENTRIES), actions.menu)
    }

    @Test
    fun `viagem aparece entre as verbas que recebem gasto`() {
        assertEquals(listOf("trip"), listOf(travelEnvelope()).expenseEnvelopes().map { it.id })
    }

    @Test
    fun `alterar ou remover o planejado conta como edicao`() {
        assertFalse(EnvelopeEdit(version = 1, plannedAmount = Money(100)).isEmpty)
        assertFalse(EnvelopeEdit(version = 1, removePlannedAmount = true).isEmpty)
        assertFalse(EnvelopeEdit(version = 1, currency = EnvelopeCurrency.EUR).isEmpty)
        assertFalse(EnvelopeEdit(version = 1, startDate = "").isEmpty)
        assertFalse(EnvelopeEdit(version = 1, endDate = "2027-02-05").isEmpty)
    }

    // --- Compartilhamento

    private class SettlementGateway : SharedEnvelopeGateway by UnavailableGateway {
        val periods = mutableListOf<Pair<String?, String?>>()
        val payments = mutableListOf<Pair<String, Money>>()

        override suspend fun getSettlement(envelopeId: String, from: String?, to: String?): SettlementView {
            periods += from to to
            return SettlementView(
                balances = emptyList(),
                transfers = listOf(TransferView("u-2", "u-1", money("50.00"))),
                currency = EnvelopeCurrency.EUR,
            )
        }

        override suspend fun registerSettlementPayment(envelopeId: String, payerId: String, amount: Money) {
            payments += payerId to amount
        }
    }

    @Test
    fun `acerto da viagem inteira sai em euro e nao envia periodo`() = runSuspend {
        val gateway = SettlementGateway()
        val controller = SettlementController(gateway, "trip", currentUserId = "u-1", names = mapOf("u-1" to "A", "u-2" to "B"))

        controller.load()

        assertEquals("B deve € 50,00 a A", controller.lines.single().text)
        assertTrue(controller.lines.single().canRegisterReceipt)
        controller.registerReceipt(controller.lines.single())
        assertEquals("u-2" to money("50.00"), gateway.payments.single())
        assertEquals(listOf<Pair<String?, String?>>(null to null, null to null), gateway.periods)
    }

    // --- Histórico e linha do tempo

    @Test
    fun `total filtrado mostra o subtotal em euro separado dos reais`() {
        val page = HistoryPageView(
            items = emptyList(), page = 0, hasNext = false, matchedTotal = money("100.00"),
            foreignTotals = listOf(CurrencyTotalView(EnvelopeCurrency.EUR, money("40.00"))),
        )

        val total = historyListContent(page, filtersActive = true).resultsTotal.orEmpty()

        assertTrue(total.contains("R$ 100,00"), total)
        assertTrue(total.contains("€ 40,00"), total)
        assertNull(historyListContent(page, filtersActive = false).resultsTotal)
    }

    @Test
    fun `linha do tempo mostra o item na propria moeda e nao soma moedas no total do dia`() {
        val metro = timelineItem("m", "EXPENSE", cents = 1000).copy(currency = EnvelopeCurrency.GBP)
        val museum = timelineItem("u", "EXPENSE", cents = 550).copy(currency = EnvelopeCurrency.GBP)
        val market = timelineItem("c", "EXPENSE", cents = 8640)

        assertEquals("− £ 10,00", timelineItemAmountText(metro))
        assertEquals("− £ 15,50", timelineDayTotal(listOf(metro, museum)))
        val total = timelineDayTotal(listOf(market, metro, museum))
        assertTrue(total.contains("− R$ 86,40"), total)
        assertTrue(total.contains("− £ 15,50"), total)
    }

    // --- Edição

    private fun inputOf(trip: EnvelopeView) = TravelInput(
        currency = trip.currency,
        plannedDigits = trip.travel?.plannedAmount?.toAmountDigits().orEmpty(),
        startDate = trip.travel?.startDate.orEmpty(),
        endDate = trip.travel?.endDate.orEmpty(),
    )

    @Test
    fun `salvar sem mudar nada nao envia campo nenhum`() {
        val trip = travelEnvelope()

        assertTrue(travelEdit(trip, trip.name, inputOf(trip)).isEmpty)
    }

    @Test
    fun `mudar so o planejado envia a moeda atual junto dele`() {
        val trip = travelEnvelope()

        val edit = travelEdit(trip, trip.name, inputOf(trip).copy(plannedDigits = "200000"))

        assertEquals(EnvelopeEdit(version = 3, currency = EnvelopeCurrency.EUR, plannedAmount = money("2000.00")), edit)
    }

    @Test
    fun `trocar a moeda reenvia o planejado digitado na nova moeda`() {
        val trip = travelEnvelope(currencyLocked = false)

        val edit = travelEdit(trip, trip.name, inputOf(trip).copy(currency = EnvelopeCurrency.GBP, endDate = ""))

        assertEquals(EnvelopeCurrency.GBP, edit.currency)
        assertEquals(money("1500.00"), edit.plannedAmount)
        assertEquals("", edit.endDate)
        assertNull(edit.startDate)
    }

    @Test
    fun `fim antes do inicio nao e valido e viagem de um dia e`() {
        assertFalse(TravelInput(startDate = "2027-02-05", endDate = "2027-01-20").isValid)
        assertTrue(TravelInput(startDate = "2027-02-05", endDate = "2027-02-05").isValid)
        assertTrue(TravelInput(endDate = "2027-02-05").isValid)
    }

    @Test
    fun `periodo aparece so com as datas informadas`() {
        assertEquals("20/01/2027 a 05/02/2027", travelPeriod(travelEnvelope().travel!!))
        assertEquals("A partir de 20/01/2027", travelPeriod(travelEnvelope(endDate = null).travel!!))
        assertEquals("Até 05/02/2027", travelPeriod(travelEnvelope(startDate = null).travel!!))
        assertNull(travelPeriod(travelEnvelope(startDate = null, endDate = null).travel!!))
    }
}
