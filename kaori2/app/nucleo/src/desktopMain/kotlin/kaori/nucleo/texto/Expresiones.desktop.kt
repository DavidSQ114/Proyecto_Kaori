package kaori.nucleo.texto

// (?U): Java's UNICODE_CHARACTER_CLASS, so \w, \b and case-insensitive matching follow Unicode like Python 3
actual fun regexUnicode(patron: String, ignorarMayusculas: Boolean, puntoTodo: Boolean, multilinea: Boolean): Regex {
    val opciones = buildSet {
        if (ignorarMayusculas) add(RegexOption.IGNORE_CASE)
        if (puntoTodo) add(RegexOption.DOT_MATCHES_ALL)
        if (multilinea) add(RegexOption.MULTILINE)
    }
    return Regex("(?U)$patron", opciones)
}

actual fun redondear2(x: Double): Double =
    java.math.BigDecimal(x).setScale(2, java.math.RoundingMode.HALF_EVEN).toDouble()
