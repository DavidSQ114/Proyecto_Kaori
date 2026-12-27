package kaori.nucleo.texto

/** A regular expression with Python's rules: \w and \b know every alphabet (not just a-z), and
 *  ignoring case works for "Ó" / "ó". Kaori 1's patterns were written for Python's `re`. */
expect fun regexUnicode(
    patron: String,
    ignorarMayusculas: Boolean = true,
    puntoTodo: Boolean = false,
    multilinea: Boolean = false,
): Regex

/** Python's round(x, 2): the exact decimal value of the binary number, ties to even. */
expect fun redondear2(x: Double): Double
