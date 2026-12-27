package kaori.nucleo.texto

/** Python's html.unescape for what AniList and MyMemory send: numeric references (&#39; &#x2014;) and the
 *  named entities that appear in synopses. Like Python, a few common ones also work without ";". */
fun desescaparHtml(texto: String): String {
    if ('&' !in texto) return texto
    val salida = StringBuilder(texto.length)
    var i = 0
    while (i < texto.length) {
        val c = texto[i]
        if (c != '&') {
            salida.append(c); i++; continue
        }
        val numerica = NUMERICA.matchAt(texto, i)
        if (numerica != null) {
            val (hex, decimal) = numerica.destructured
            val numero = if (hex.isNotEmpty()) hex.toLongOrNull(16) else decimal.toLongOrNull()
            salida.append(caracter(numero))
            i += numerica.value.length
            continue
        }
        val nombrada = NOMBRADA.matchAt(texto, i)
        val nombre = nombrada?.groupValues?.get(1)
        val conPuntoYComa = nombrada?.groupValues?.get(2) == ";"
        val reemplazo = nombre?.let { ENTIDADES[it] }
        if (reemplazo != null && (conPuntoYComa || nombre in SIN_PUNTO_Y_COMA)) {
            salida.append(reemplazo)
            i += nombrada.value.length
            continue
        }
        salida.append(c); i++
    }
    return salida.toString()
}

private val NUMERICA = Regex("&#(?:[xX]([0-9a-fA-F]+)|([0-9]+));?")
private val NOMBRADA = Regex("&([a-zA-Z][a-zA-Z0-9]*)(;?)")

// Python maps the invalid code points like browsers do (windows-1252 for 0x80-0x9F, U+FFFD otherwise)
private val WINDOWS_1252 = mapOf(
    0x80 to '€', 0x82 to '‚', 0x83 to 'ƒ', 0x84 to '„', 0x85 to '…', 0x86 to '†', 0x87 to '‡', 0x88 to 'ˆ',
    0x89 to '‰', 0x8A to 'Š', 0x8B to '‹', 0x8C to 'Œ', 0x8E to 'Ž', 0x91 to '‘', 0x92 to '’', 0x93 to '“',
    0x94 to '”', 0x95 to '•', 0x96 to '–', 0x97 to '—', 0x98 to '˜', 0x99 to '™', 0x9A to 'š', 0x9B to '›',
    0x9C to 'œ', 0x9E to 'ž', 0x9F to 'Ÿ',
)

private fun caracter(numero: Long?): String {
    if (numero == null || numero > 0x10FFFF || numero in 0xD800..0xDFFF || numero == 0L) return "�"
    WINDOWS_1252[numero.toInt()]?.let { return it.toString() }
    val n = numero.toInt()
    return if (n < 0x10000) n.toChar().toString()
    else {
        val v = n - 0x10000
        charArrayOf(((v shr 10) + 0xD800).toChar(), ((v and 0x3FF) + 0xDC00).toChar()).concatToString()
    }
}

private val SIN_PUNTO_Y_COMA = setOf("amp", "lt", "gt", "quot", "nbsp", "copy", "reg", "AMP", "LT", "GT", "QUOT")

private val ENTIDADES = mapOf(
    "amp" to "&", "AMP" to "&", "lt" to "<", "LT" to "<", "gt" to ">", "GT" to ">", "quot" to "\"", "QUOT" to "\"",
    "apos" to "'", "nbsp" to " ", "copy" to "©", "reg" to "®", "trade" to "™", "hellip" to "…",
    "mdash" to "—", "ndash" to "–", "lsquo" to "‘", "rsquo" to "’", "sbquo" to "‚", "ldquo" to "“", "rdquo" to "”",
    "bdquo" to "„", "laquo" to "«", "raquo" to "»", "lsaquo" to "‹", "rsaquo" to "›", "middot" to "·", "bull" to "•",
    "deg" to "°", "times" to "×", "divide" to "÷", "plusmn" to "±", "frac12" to "½", "frac14" to "¼", "frac34" to "¾",
    "sup2" to "²", "sup3" to "³", "iexcl" to "¡", "iquest" to "¿", "sect" to "§", "para" to "¶", "dagger" to "†",
    "Dagger" to "‡", "prime" to "′", "Prime" to "″", "euro" to "€", "pound" to "£", "yen" to "¥", "cent" to "¢",
    "shy" to "­", "zwj" to "‍", "zwnj" to "‌", "thinsp" to " ", "ensp" to " ", "emsp" to " ",
    "star" to "☆", "hearts" to "♥", "rarr" to "→", "larr" to "←", "uarr" to "↑", "darr" to "↓", "harr" to "↔",
    "aacute" to "á", "Aacute" to "Á", "eacute" to "é", "Eacute" to "É", "iacute" to "í", "Iacute" to "Í",
    "oacute" to "ó", "Oacute" to "Ó", "uacute" to "ú", "Uacute" to "Ú", "ntilde" to "ñ", "Ntilde" to "Ñ",
    "uuml" to "ü", "Uuml" to "Ü", "auml" to "ä", "Auml" to "Ä", "ouml" to "ö", "Ouml" to "Ö", "euml" to "ë",
    "iuml" to "ï", "agrave" to "à", "egrave" to "è", "igrave" to "ì", "ograve" to "ò", "ugrave" to "ù",
    "acirc" to "â", "ecirc" to "ê", "icirc" to "î", "ocirc" to "ô", "ucirc" to "û", "ccedil" to "ç", "Ccedil" to "Ç",
    "atilde" to "ã", "otilde" to "õ", "aring" to "å", "aelig" to "æ", "oslash" to "ø", "szlig" to "ß",
    "ordf" to "ª", "ordm" to "º", "acute" to "´", "uml" to "¨", "cedil" to "¸", "macr" to "¯",
    "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ", "omega" to "ω", "Omega" to "Ω", "mu" to "μ",
    "pi" to "π", "spades" to "♠", "clubs" to "♣", "diams" to "♦", "infin" to "∞", "ne" to "≠",
    "le" to "≤", "ge" to "≥", "minus" to "−", "lowast" to "∗", "sim" to "∼", "asymp" to "≈",
)
