package br.com.controlegastos.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CdiPercentTest {
    @Test
    fun `converts typed percent to two decimal places`() {
        assertEquals("110.00", parseCdiPercent("110"))
        assertEquals("110.50", parseCdiPercent("110,5"))
        assertEquals("90.00", parseCdiPercent(" 90% "))
        assertEquals("300.00", parseCdiPercent("300"))
        assertEquals("0.01", parseCdiPercent("0,01"))
    }

    @Test
    fun `rejects blank zero negative above max and malformed`() {
        listOf("", "  ", "0", "0,00", "-5", "300,01", "301", "abc", "1,234", "1e2").forEach {
            assertNull(parseCdiPercent(it), "deveria rejeitar '$it'")
        }
    }

    @Test
    fun `label shows percent for CDI and Prefixado otherwise`() {
        assertEquals("110% do CDI", cdbIndexerLabel(CdbIndexer.CDI, "110.00"))
        assertEquals("110,5% do CDI", cdbIndexerLabel(CdbIndexer.CDI, "110.50"))
        assertEquals("Prefixado", cdbIndexerLabel(CdbIndexer.PREFIXED, null))
    }
}
