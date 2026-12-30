package br.com.controlegastos.app

import kotlin.test.Test
import kotlin.test.assertEquals

/** Cálculo e modelos da divisão de renda (spec ui-mobile/budget-split). */
class BudgetSplitTest {

    private fun share(available: String, percentage: Int) = splitShare(money(available), percentage)

    @Test
    fun `parte do exemplo de 5000 reais`() {
        assertEquals(money("3000.00"), share("5000.00", 60))
        assertEquals(money("1000.00"), share("5000.00", 20))
        assertEquals(money("500.00"), share("5000.00", 10))
    }

    @Test
    fun `arredonda para baixo no centavo e nunca passa do disponivel`() {
        val shares = listOf(33, 33, 34).map { share("1000.01", it) }

        assertEquals(listOf(money("330.00"), money("330.00"), money("340.00")), shares)
        assertEquals(1L, money("1000.01").cents - shares.sumOf { it.cents })
        assertEquals(money("0.49"), share("0.99", 50))
        assertEquals(money("0.00"), share("0.01", 99))
    }

    @Test
    fun `modelo 60 20 10 10`() {
        assertEquals("60/20/10/10", BudgetSplitTemplate.SIXTY_TWENTY.label)
        assertEquals(
            listOf(
                SplitPart("Gastos fixos", EnvelopePurpose.FIXED, false, 60),
                SplitPart("Investimento", EnvelopePurpose.GOAL, true, 20),
                SplitPart("Reserva de emergência", EnvelopePurpose.GOAL, false, 10),
                SplitPart("Lazer", EnvelopePurpose.LIMIT, false, 10),
            ),
            BudgetSplitTemplate.SIXTY_TWENTY.parts,
        )
    }

    @Test
    fun `modelo 50 30 20`() {
        assertEquals("50/30/20", BudgetSplitTemplate.FIFTY_THIRTY_TWENTY.label)
        assertEquals(
            listOf(
                SplitPart("Necessidades", EnvelopePurpose.FIXED, false, 50),
                SplitPart("Desejos", EnvelopePurpose.LIMIT, false, 30),
                SplitPart("Poupança e investimentos", EnvelopePurpose.GOAL, true, 20),
            ),
            BudgetSplitTemplate.FIFTY_THIRTY_TWENTY.parts,
        )
    }

    @Test
    fun `montar do zero abre com uma parte em branco`() {
        assertEquals("Montar do zero", BudgetSplitTemplate.CUSTOM.label)
        assertEquals("", BudgetSplitTemplate.CUSTOM.parts.single().name)
    }
}
