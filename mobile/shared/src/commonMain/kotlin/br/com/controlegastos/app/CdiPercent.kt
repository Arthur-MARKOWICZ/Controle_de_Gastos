package br.com.controlegastos.app

/**
 * Converte o percentual do CDI digitado ("110" ou "110,5") para o formato da API
 * (percentual com duas casas, "110.00"). Rejeita vazio, não numérico, mais de duas casas,
 * zero, negativo ou acima de 300. Só aritmética de texto, sem Double/Float.
 */
fun parseCdiPercent(raw: String): String? {
    val cleaned = raw.trim().replace("%", "").replace(",", ".")
    if (!CDI_PERCENT.matches(cleaned)) return null
    val dot = cleaned.indexOf('.')
    val intPart = (if (dot < 0) cleaned else cleaned.substring(0, dot)).trimStart('0').ifEmpty { "0" }
    val fracPart = (if (dot < 0) "" else cleaned.substring(dot + 1)).padEnd(2, '0')
    val intValue = intPart.toLongOrNull() ?: return null
    val isZero = intValue == 0L && fracPart.all { it == '0' }
    val aboveMax = intValue > 300L || (intValue == 300L && fracPart.any { it != '0' })
    if (isZero || aboveMax) return null
    return "$intPart.$fracPart"
}

/** Rótulo do indexador no item: "110% do CDI" (zeros finais omitidos) ou "Prefixado". */
fun cdbIndexerLabel(indexer: CdbIndexer, cdiPercent: String?): String {
    if (indexer != CdbIndexer.CDI || cdiPercent == null) return "Prefixado"
    val shown = cdiPercent.removeSuffix(".00").let { if (it.contains('.')) it.removeSuffix("0") else it }
    return "${shown.replace('.', ',')}% do CDI"
}

private val CDI_PERCENT = Regex("^\\d+(\\.\\d{1,2})?$")
