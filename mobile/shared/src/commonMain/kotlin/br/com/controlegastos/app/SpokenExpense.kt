package br.com.controlegastos.app

/** O que a frase ditada preenche na folha; nada é gravado sem confirmação (ADR-0050). */
data class SpokenExpense(
    val amount: Money?,
    val envelopeId: String,
    val occurredAt: String,
    val description: String?,
)

private val UNITS = listOf(
    "zero", "um", "dois", "tres", "quatro", "cinco", "seis", "sete", "oito", "nove", "dez", "onze", "doze",
    "treze", "quatorze", "quinze", "dezesseis", "dezessete", "dezoito", "dezenove",
).withIndex().associate { it.value to it.index } + mapOf("uma" to 1, "duas" to 2, "catorze" to 14)
private val TENS = listOf("vinte", "trinta", "quarenta", "cinquenta", "sessenta", "setenta", "oitenta", "noventa")
    .withIndex().associate { it.value to (it.index + 2) * 10 }
private val HUNDREDS = listOf(
    "cento", "duzentos", "trezentos", "quatrocentos", "quinhentos", "seiscentos", "setecentos", "oitocentos",
    "novecentos",
).withIndex().associate { it.value to (it.index + 1) * 100 } + mapOf("cem" to 100)

/** Domingo primeiro, como o resto da divisão dos dias desde 1970 (quinta) mais quatro. */
private val WEEKDAYS = listOf("domingo", "segunda", "terca", "quarta", "quinta", "sexta", "sabado")
private val PLACE_PREPOSITIONS = setOf("no", "na", "em", "num", "numa")
private val DIGITS = Regex("""(?:r\$)?(\d{1,3}(?:\.\d{3})+|\d{1,7})(?:[,.](\d{1,2}))?""")
private val DATE_WORDS = WEEKDAYS.flatMap { listOf(it, "$it-feira") }.toSet() +
    setOf("hoje", "ontem", "anteontem", "dia")
private const val MILLIS_PER_DAY = 86_400_000L

private class Amount(val cents: Long, val range: IntRange, val marked: Boolean)

/**
 * Interpreta "gastei 32 no mercado ontem". [envelopes] são as verbas em que a pessoa pode lançar;
 * [today] é `YYYY-MM-DD` em America/Sao_Paulo.
 */
fun parseSpokenExpense(text: String, envelopes: List<EnvelopeView>, today: String): SpokenExpense {
    val original = text.split(Regex("\\s+")).map { it.trim('.', ',', '!', '?', ';', ':') }.filter(String::isNotEmpty)
    val words = original.map(::fold)
    val used = mutableSetOf<Int>()
    val occurredAt = spokenDate(words, today, used)
    // Palavras que são nome de verba não contam como número ("Casa 2", "Mil Coisas").
    val nameWords = mutableSetOf<Int>()
    val matches = envelopes.filter { envelope ->
        val name = fold(envelope.name).split(' ').filter(String::isNotEmpty)
        val starts = if (name.isEmpty()) emptyList() else {
            words.windowed(name.size).withIndex().filter { it.value == name }.map { it.index }
        }
        starts.forEach { nameWords += it until it + name.size }
        starts.isNotEmpty()
    }
    // Acima de 999 (qualquer "mil") fica sem valor, em vez de virar um valor errado.
    val thousands = words.indices.any { words[it] == "mil" && it !in nameWords }
    val amount = if (thousands) null else spokenAmount(words, used + nameWords)
    amount?.let { used += it.range }

    val longest = matches.maxOfOrNull { it.name.length }
    val match = matches.singleOrNull { it.name.length == longest }

    return SpokenExpense(
        amount = amount?.takeIf { it.cents > 0 }?.let { Money(it.cents) },
        envelopeId = match?.id ?: UNCATEGORIZED_OPTION_ID,
        occurredAt = occurredAt,
        description = if (match == null) place(original, words, used) else null,
    )
}

private fun fold(text: String): String = text.lowercase().map { char ->
    when (char) {
        'á', 'à', 'â', 'ã' -> 'a'
        'é', 'ê' -> 'e'
        'í' -> 'i'
        'ó', 'ô', 'õ' -> 'o'
        'ú', 'ü' -> 'u'
        'ç' -> 'c'
        else -> char
    }
}.joinToString("")

/** Número até 999 a partir de [start], em algarismos inteiros ou por extenso: valor e próximo índice. */
private fun number(words: List<String>, start: Int): Pair<Long, Int>? {
    val first = words.getOrNull(start) ?: return null
    first.toLongOrNull()?.let { return it to start + 1 }
    var index = start
    var total = 0L
    fun take(table: Map<String, Int>, accepts: (Int) -> Boolean = { true }): Boolean {
        val at = if (index > start && words.getOrNull(index) == "e") index + 1 else index
        val value = words.getOrNull(at)?.let(table::get)?.takeIf(accepts) ?: return false
        total += value
        index = at + 1
        return true
    }
    val hundred = take(HUNDREDS)
    if (hundred && first == "cem") return total to index
    val ten = take(TENS)
    take(UNITS) { if (ten) it in 1..9 else !hundred || it > 0 }
    return if (index == start) null else total to index
}

private fun amountAt(words: List<String>, start: Int): Amount? {
    val token = words[start]
    var marked = token.startsWith("r$") || words.getOrNull(start - 1) == "r$"
    val digits = DIGITS.matchEntire(token)
    var units: Long
    var cents = 0L
    var next: Int
    if (digits != null) {
        units = digits.groupValues[1].replace(".", "").toLong()
        cents = digits.groupValues[2].padEnd(2, '0').toLong()
        next = start + 1
    } else {
        val spoken = number(words, start) ?: return null
        units = spoken.first
        next = spoken.second
        // "um lanche" não é um real.
        if ((token == "um" || token == "uma") && words.getOrNull(next) !in setOf("real", "reais", "centavos")) return null
    }
    if (words.getOrNull(next) == "centavos" && cents == 0L && units < 100) {
        return Amount(units, start..next, marked = true)
    }
    if (words.getOrNull(next) == "real" || words.getOrNull(next) == "reais") {
        marked = true
        next++
    }
    if (cents == 0L && words.getOrNull(next) == "e") {
        number(words, next + 1)?.takeIf { it.first < 100 }?.let { (value, after) ->
            val following = words.getOrNull(after)
            // Sem "centavos", só vale no fim do trecho: "e um pão" ou "e 2 reais" são outra coisa.
            val bare = words[next + 1] !in setOf("um", "uma") &&
                (following == null || following in PLACE_PREPOSITIONS || following in DATE_WORDS)
            if (following == "centavos" || bare) {
                cents = value
                next = if (following == "centavos") after + 1 else after
            }
        }
    }
    return Amount(units * 100 + cents, start until next, marked)
}

/** O número seguido de "reais" (ou após "R$") vence; sem isso, só vale se for o único da frase. */
private fun spokenAmount(words: List<String>, used: Set<Int>): Amount? {
    val found = mutableListOf<Amount>()
    var index = 0
    while (index < words.size) {
        val amount = if (index in used) null else amountAt(words, index)
        if (amount != null) found += amount
        index = amount?.let { it.range.last + 1 } ?: (index + 1)
    }
    return found.firstOrNull { it.marked } ?: found.singleOrNull()
}

private fun spokenDate(words: List<String>, today: String, used: MutableSet<Int>): String {
    words.forEachIndexed { index, word ->
        val daysAgo = listOf("hoje", "ontem", "anteontem").indexOf(word)
        if (daysAgo >= 0) {
            used += index
            return (0 until daysAgo).fold(today) { date, _ -> previousIsoDay(date) }
        }
        if (word == "dia") {
            val spoken = if (words.getOrNull(index + 1) == "primeiro") 1L to index + 2 else number(words, index + 1)
            if (spoken != null && spoken.first in 1..31) {
                used += index until spoken.second
                return lastDayOfMonthNumber(spoken.first.toInt(), today)
            }
        }
        val weekday = WEEKDAYS.indexOf(word.removeSuffix("-feira"))
        if (weekday >= 0) {
            used += index
            if (words.getOrNull(index + 1) == "feira") used += index + 1
            val todayWeekday = ((isoDateToUtcMillis(today) / MILLIS_PER_DAY + 4) % 7).toInt()
            return (0 until (todayWeekday - weekday + 7) % 7).fold(today) { date, _ -> previousIsoDay(date) }
        }
    }
    return today
}

/** O "dia N" mais recente que não está no futuro. */
private fun lastDayOfMonthNumber(day: Int, today: String): String {
    var month = monthOf(today)
    while (true) {
        val date = "${month.toApiMonth()}-${day.toString().padStart(2, '0')}"
        if (day <= month.lengthOfMonth() && date <= today) return date
        month = month.previous()
    }
}

/** Trecho do local ("na farmácia"), sem o que já virou valor ou data. */
private fun place(original: List<String>, words: List<String>, used: Set<Int>): String? {
    val start = words.indices.firstOrNull {
        words[it] in PLACE_PREPOSITIONS && it + 1 < words.size && it + 1 !in used
    } ?: return null
    return (start + 1 until words.size)
        .takeWhile { it !in used }
        .dropLastWhile { words[it] in PLACE_PREPOSITIONS }
        .joinToString(" ") { original[it] }
        .take(MAX_ENTRY_DESCRIPTION)
        .ifBlank { null }
}
