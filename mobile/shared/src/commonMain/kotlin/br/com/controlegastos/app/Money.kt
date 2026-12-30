package br.com.controlegastos.app

import kotlin.jvm.JvmInline

/** Moedas aceitas em viagem (ADR-0056); as demais verbas são sempre em [BRL]. */
enum class EnvelopeCurrency(val symbol: String, val label: String) {
    BRL("R$", "Real brasileiro"),
    USD("US$", "Dólar americano"),
    EUR("€", "Euro"),
    GBP("£", "Libra esterlina"),
    ARS("ARS", "Peso argentino"),
    UYU("UYU", "Peso uruguaio"),
    PEN("PEN", "Sol peruano"),
    COP("COP", "Peso colombiano"),
    MXN("MX$", "Peso mexicano"),
    BOB("BOB", "Boliviano"),
    CAD("CA$", "Dólar canadense"),
    AUD("AU$", "Dólar australiano"),
    CHF("CHF", "Franco suíço"),
}

/**
 * Valor com escala fixa de duas casas, guardado em centavos. A moeda é a da verba, não a do valor.
 *
 * A API troca dinheiro como string decimal de duas casas. Manter centavos
 * inteiros evita que um valor passe por ponto flutuante entre ler e devolver.
 */
@JvmInline
value class Money(val cents: Long) {
    val isNegative: Boolean get() = cents < 0

    /**
     * Diferença entre dois valores, em centavos inteiros.
     *
     * Serve para apresentação no cliente; o saldo que vale continua sendo o
     * que a API devolve depois do lançamento.
     */
    operator fun minus(other: Money): Money = Money(cents - other.cents)

    /** Formato aceito pela API: `^-?\d+\.\d{2}$`. */
    fun toApiAmount(): String = render(unitSeparator = "", decimalSeparator = ".", prefix = "")

    /** Formato de leitura em pt-BR, com ponto de milhar e vírgula decimal. */
    fun toBrl(): String = format(EnvelopeCurrency.BRL)

    /** Como [toBrl], com o símbolo da moeda da verba. */
    fun format(currency: EnvelopeCurrency): String =
        render(unitSeparator = ".", decimalSeparator = ",", prefix = "${currency.symbol} ")

    private fun render(unitSeparator: String, decimalSeparator: String, prefix: String): String {
        val absolute = if (cents < 0) -cents else cents
        val units = (absolute / 100).toString().let { plain ->
            if (unitSeparator.isEmpty()) plain
            else plain.reversed().chunked(3).joinToString(unitSeparator).reversed()
        }
        val centavos = (absolute % 100).toString().padStart(2, '0')
        return "${if (cents < 0) "-" else ""}$prefix$units$decimalSeparator$centavos"
    }

    companion object {
        private val API_AMOUNT = Regex("^-?\\d{1,17}\\.\\d{2}$")

        fun fromApiAmountOrNull(text: String): Money? {
            if (!API_AMOUNT.matches(text)) return null
            val negative = text.startsWith("-")
            val cents = text.removePrefix("-").replace(".", "").toLongOrNull() ?: return null
            return Money(if (negative) -cents else cents)
        }

        fun fromApiAmount(text: String): Money =
            requireNotNull(fromApiAmountOrNull(text)) { "Valor monetário fora do contrato da API: '$text'" }
    }
}

/**
 * Entrada de valor por teclado numérico: o usuário digita centavos da direita
 * para a esquerda, sem precisar posicionar a vírgula.
 */
object AmountInput {
    /** Sustenta até 999.999.999.999,99, dentro das 17 casas aceitas pela API. */
    const val MAX_DIGITS = 14

    fun sanitize(raw: String): String = raw.filter(Char::isDigit).take(MAX_DIGITS)

    fun toMoney(sanitized: String): Money = Money(sanitized.toLongOrNull() ?: 0L)

    fun display(sanitized: String, currency: EnvelopeCurrency = EnvelopeCurrency.BRL): String =
        toMoney(sanitized).format(currency)
}

/**
 * Saldo previsto da verba se o gasto informado for registrado.
 *
 * A prévia nunca trava o registro: estourar o limite é permitido e vira
 * alerta, então o valor negativo é exibido como está. Aporte não usa esta
 * conta, porque não consome saldo.
 */
internal fun balanceAfterExpense(available: Money, expense: Money): Money = available - expense
