package kaori.nucleo.texto

// Android's regex is ICU's: \w, \b and case-insensitive matching already follow Unicode (like Python 3), and it
// doesn't take Java's (?U) flag
actual fun regexUnicode(patron: String, ignorarMayusculas: Boolean, puntoTodo: Boolean, multilinea: Boolean): Regex {
    val opciones = buildSet {
        if (ignorarMayusculas) add(RegexOption.IGNORE_CASE)
        if (puntoTodo) add(RegexOption.DOT_MATCHES_ALL)
        if (multilinea) add(RegexOption.MULTILINE)
    }
    return Regex(patron, opciones)
}

actual fun redondear2(x: Double): Double =
    java.math.BigDecimal(x).setScale(2, java.math.RoundingMode.HALF_EVEN).toDouble()
