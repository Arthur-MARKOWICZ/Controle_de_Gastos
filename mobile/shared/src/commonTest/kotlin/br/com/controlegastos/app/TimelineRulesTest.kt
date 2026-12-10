package br.com.controlegastos.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

internal fun timelineItem(
    id: String,
    type: String = "EXPENSE",
    day: String = "2026-12-08",
    cents: Long? = null,
    description: String? = id,
    summary: String? = null,
) = TimelineItemView(id, type, day, cents?.let { Money(it) }, description, summary)

class TimelineRulesTest {
    @Test
    fun `cabecalhos Hoje e Ontem e dias do mais recente ao mais antigo`() {
        val items = listOf(
            timelineItem("a", day = "2026-12-05"),
            timelineItem("b", day = "2026-12-10"),
            timelineItem("c", day = "2026-12-09"),
        )

        val days = groupTimelineByDay(items, today = "2026-12-10")

        assertEquals(
            listOf("Hoje · 10/12/2026", "Ontem · 09/12/2026", "05/12/2026"),
            days.map { it.heading },
        )
    }

    @Test
    fun `mantem a ordem recebida dentro do dia`() {
        val items = listOf(
            timelineItem("1", day = "2026-12-08"),
            timelineItem("2", day = "2026-12-07"),
            timelineItem("3", day = "2026-12-08"),
            timelineItem("4", day = "2026-12-08"),
        )

        val days = groupTimelineByDay(items, today = "2026-12-10")

        assertEquals(listOf("1", "3", "4"), days.first().items.map { it.id })
        assertEquals(2, days.size)
    }

    @Test
    fun `total do dia soma renda e subtrai gasto em centavos inteiros`() {
        val items = listOf(
            timelineItem("g", "EXPENSE", cents = 3450),
            timelineItem("r", "INCOME", cents = 120000),
        )
        assertEquals("+ R$ 1.165,50", timelineDayTotal(items))
    }

    @Test
    fun `total negativo leva sinal de menos no texto`() {
        assertEquals(
            "− R$ 86,40",
            timelineDayTotal(listOf(timelineItem("g", "EXPENSE", cents = 8640))),
        )
        assertEquals(
            "− R$ 0,05",
            timelineDayTotal(listOf(timelineItem("g", "RECURRING_CONFIRMED", cents = 5))),
        )
    }

    @Test
    fun `dia so com eventos de sistema mostra travessao`() {
        val items = listOf(
            timelineItem("e", "EXPENSE_EDITED", cents = 1000),
            timelineItem("m", "MONTH_CLOSING"),
        )
        assertEquals("—", timelineDayTotal(items))
    }

    @Test
    fun `gasto sem valor nao entra na soma`() {
        assertEquals("—", timelineDayTotal(listOf(timelineItem("g", "EXPENSE"))))
    }

    @Test
    fun `meta por tipo com rotulo e sinal`() {
        assertEquals("Gasto", timelineTypeMeta("EXPENSE").label)
        assertEquals(-1, timelineTypeMeta("EXPENSE").sign)
        assertEquals("Renda extra", timelineTypeMeta("INCOME").label)
        assertEquals(1, timelineTypeMeta("INCOME").sign)
        assertEquals("Recorrência confirmada", timelineTypeMeta("RECURRING_CONFIRMED").label)
        assertEquals("Gasto editado", timelineTypeMeta("EXPENSE_EDITED").label)
        assertEquals("Gasto excluído", timelineTypeMeta("EXPENSE_DELETED").label)
        assertEquals("Mês fechado", timelineTypeMeta("MONTH_CLOSING").label)
        assertEquals(0, timelineTypeMeta("MONTH_CLOSING").sign)
    }

    @Test
    fun `tipo desconhecido vira Evento sem sinal`() {
        val meta = timelineTypeMeta("ALGO_NOVO")
        assertEquals("Evento", meta.label)
        assertEquals(0, meta.sign)
    }

    @Test
    fun `valor do item com sinal ou sem valor`() {
        assertEquals("− R$ 86,40", timelineItemAmountText(timelineItem("g", "EXPENSE", cents = 8640)))
        assertEquals("+ R$ 1.200,00", timelineItemAmountText(timelineItem("r", "INCOME", cents = 120000)))
        assertEquals("R$ 10,00", timelineItemAmountText(timelineItem("e", "EXPENSE_EDITED", cents = 1000)))
        assertNull(timelineItemAmountText(timelineItem("m", "MONTH_CLOSING")))
    }
}
