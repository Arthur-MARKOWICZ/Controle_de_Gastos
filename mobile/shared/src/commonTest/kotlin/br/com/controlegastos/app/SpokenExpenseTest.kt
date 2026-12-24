package br.com.controlegastos.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Interpretação da frase ditada (spec ui-mobile/voice-entry). 2026-12-23 é quarta-feira. */
class SpokenExpenseTest {

    private val today = "2026-12-23"

    private fun envelope(id: String, name: String, role: EnvelopeRole = EnvelopeRole.OWNER) = EnvelopeView(
        id = id,
        name = name,
        purpose = EnvelopePurpose.LIMIT.api,
        baseAmount = Money(50_000),
        available = Money(10_000),
        isNegative = false,
        role = role,
    )

    private val envelopes = listOf(envelope("e-mercado", "Mercado"), envelope("e-almoco", "Almoço"))

    private fun parse(text: String, options: List<EnvelopeView> = envelopes, day: String = today) =
        parseSpokenExpense(text, options, day)

    @Test
    fun `frase completa traz valor verba e data de hoje`() {
        val spoken = parse("gastei 32 no mercado")

        assertEquals(Money(3_200), spoken.amount)
        assertEquals("e-mercado", spoken.envelopeId)
        assertEquals(today, spoken.occurredAt)
    }

    @Test
    fun `valor em algarismos e por extenso com centavos`() {
        listOf(
            "32,50 no mercado",
            "R$ 32 e 50 centavos no mercado",
            "trinta e dois reais e cinquenta no mercado",
        ).forEach { assertEquals(Money(3_250), parse(it).amount, it) }
    }

    @Test
    fun `valor por extenso ate 999 reais`() {
        assertEquals(Money(99_900), parse("novecentos e noventa e nove reais no mercado").amount)
        assertEquals(Money(10_000), parse("cem reais no mercado").amount)
    }

    @Test
    fun `sem valor positivo o valor fica vazio e a verba e mantida`() {
        val spoken = parse("gastei no mercado")

        assertNull(spoken.amount)
        assertEquals("e-mercado", spoken.envelopeId)
        assertNull(parse("zero reais no mercado").amount)
    }

    @Test
    fun `nome da verba ignora acentos e maiusculas`() {
        assertEquals("e-almoco", parse("20 no ALMOCO").envelopeId)
    }

    @Test
    fun `entre dois nomes prefere o mais longo`() {
        val options = listOf(envelope("curta", "Mercado"), envelope("longa", "Mercado Livre"))

        assertEquals("longa", parse("30 no mercado livre", options).envelopeId)
    }

    @Test
    fun `participante seleciona a verba compartilhada`() {
        val options = envelopes + envelope("e-casa", "Casa", EnvelopeRole.PARTICIPANT)

        assertEquals("e-casa", parse("80 reais na casa", options).envelopeId)
    }

    @Test
    fun `sem correspondencia vai para sem categoria com o local na descricao`() {
        val spoken = parse("45 na farmácia")

        assertEquals(UNCATEGORIZED_OPTION_ID, spoken.envelopeId)
        assertEquals("farmácia", spoken.description)
    }

    @Test
    fun `verba de terceiro fora da lista nao e selecionada`() {
        // A lista só tem as verbas em que a pessoa pode lançar.
        assertEquals(UNCATEGORIZED_OPTION_ID, parse("80 na viagem da ana").envelopeId)
    }

    @Test
    fun `nomes repetidos nao sao correspondencia unica`() {
        val options = listOf(envelope("a", "Mercado"), envelope("b", "Mercado"))

        assertEquals(UNCATEGORIZED_OPTION_ID, parse("30 no mercado", options).envelopeId)
    }

    @Test
    fun `datas relativas`() {
        assertEquals("2026-12-23", parse("20 no mercado hoje").occurredAt)
        assertEquals("2026-12-22", parse("20 no mercado ontem").occurredAt)
        assertEquals("2026-12-21", parse("20 no mercado anteontem").occurredAt)
    }

    @Test
    fun `ontem na virada do mes`() {
        assertEquals("2026-11-30", parse("20 no mercado ontem", day = "2026-12-01").occurredAt)
    }

    @Test
    fun `dia da semana e o mais recente`() {
        val spoken = parse("20 no almoço sexta")

        assertEquals("2026-12-18", spoken.occurredAt)
        assertEquals(Money(2_000), spoken.amount)
    }

    @Test
    fun `dia do mes ja passado fica no mes corrente`() {
        val spoken = parse("50 no mercado dia 10")

        assertEquals("2026-12-10", spoken.occurredAt)
        assertEquals(Money(5_000), spoken.amount)
    }

    @Test
    fun `dia do mes ainda nao chegado e do mes anterior`() {
        assertEquals("2026-11-28", parse("50 no mercado dia 28").occurredAt)
    }

    @Test
    fun `frase com mil fica sem valor e mantem a verba`() {
        listOf("mil e duzentos reais no mercado", "mil e quinhentos no mercado", "2 mil no mercado").forEach {
            assertNull(parse(it).amount, it)
            assertEquals("e-mercado", parse(it).envelopeId, it)
        }
    }

    @Test
    fun `mil no nome da verba nao esvazia o valor`() {
        val options = listOf(envelope("e-mil", "Mil Coisas"))

        val spoken = parse("30 reais no mil coisas", options)

        assertEquals(Money(3_000), spoken.amount)
        assertEquals("e-mil", spoken.envelopeId)
    }

    @Test
    fun `nunca inventa centavos`() {
        assertEquals(Money(2_000), parse("gastei 20 reais e um pão na padaria").amount)
        assertEquals(Money(3_000), parse("30 reais e 2 reais de gorjeta").amount)
        assertEquals(Money(2_000), parse("20 reais e 2 pães").amount)
        assertEquals(Money(2_000), parse("20 reais e um no mercado").amount)
        assertEquals(Money(3_250), parse("32 reais e 50 ontem").amount)
    }

    @Test
    fun `varios numeros sem reais deixam o valor vazio`() {
        assertNull(parse("2 pizzas por 80").amount)
        assertEquals(Money(8_000), parse("2 pizzas por 80 reais").amount)
    }
}
