package kaori.nucleo.texto

/** Comparing series titles across sources, as Kaori 1's integrations/compare.py does. */

const val SIMILITUD_MINIMA = 0.6

/** Unicode canonical decomposition (NFD): "ó" -> "o" + combining accent. */
expect fun descomponer(texto: String): String

/** Python's str.casefold(), close enough for titles. */
fun pliegue(texto: String): String = texto.lowercase().replace("ß", "ss").replace("ſ", "s")

/** Python's \w: letters and numbers of any script, and "_". */
fun esPalabra(c: Char): Boolean = c == '_' || when (c.category) {
    CharCategory.UPPERCASE_LETTER, CharCategory.LOWERCASE_LETTER, CharCategory.TITLECASE_LETTER,
    CharCategory.MODIFIER_LETTER, CharCategory.OTHER_LETTER, CharCategory.DECIMAL_DIGIT_NUMBER,
    CharCategory.LETTER_NUMBER, CharCategory.OTHER_NUMBER -> true
    else -> false
}

/** re.findall(r"\w+", texto) */
fun palabras(texto: String): List<String> {
    val salida = mutableListOf<String>()
    val actual = StringBuilder()
    for (c in texto) {
        if (esPalabra(c)) actual.append(c)
        else if (actual.isNotEmpty()) {
            salida += actual.toString()
            actual.clear()
        }
    }
    if (actual.isNotEmpty()) salida += actual.toString()
    return salida
}

/** Lower case, punctuation and spaces folded to one space. */
fun normalizar(titulo: String?): String = palabras(pliegue(titulo ?: "")).joinToString(" ")

fun quitarAcentos(texto: String): String =
    descomponer(texto).filter { it.category != CharCategory.NON_SPACING_MARK && it.category != CharCategory.ENCLOSING_MARK }

/** How alike two titles are (0-1); one containing the other counts as at least 0.8. */
fun similitud(a: String, b: String): Double {
    val x = normalizar(a)
    val y = normalizar(b)
    if (x.isEmpty() || y.isEmpty()) return 0.0
    val ratio = Comparador.ratio(x, y)
    return if (x in y || y in x) maxOf(0.8, ratio) else ratio
}

/** Title likeness ignoring word order: "Seré la matriarca en esta vida" = "En esta vida seré la matriarca". */
fun similitudSinOrden(a: String, b: String): Double {
    val x = normalizar(a)
    val y = normalizar(b)
    val enOrden = Comparador.ratio(x, y)
    val cualquierOrden = Comparador.ratio(
        x.split(' ').filter { it.isNotEmpty() }.sorted().joinToString(" "),
        y.split(' ').filter { it.isNotEmpty() }.sorted().joinToString(" "),
    )
    return maxOf(enOrden, cualquierOrden)
}

/** The result from one source that most looks like what was searched, if any is close enough.
 *  [nombres]: every name the series goes by. Containing a name qualifies; the closest one wins. */
fun <T> mejorCoincidencia(nombres: List<String>, resultados: List<T>, titulo: (T) -> String): T? {
    val candidatos = resultados.filter { r ->
        nombres.any { similitud(it, titulo(r)) >= SIMILITUD_MINIMA || coincidenciaFlexible(it, titulo(r)) }
    }
    return candidatos.maxByOrNull { r -> nombres.maxOf { similitudSinOrden(it, titulo(r)) } }
}

// --- Accent-tolerant search ---
// Sites match the query literally: "operacion" doesn't find "Operación". When a search comes back empty,
// try it without accents, then a stem of its longest word (cut before the last vowel, where Spanish accents
// sit: "operacion" -> "operaci"), keeping only titles with every word typed.
private const val VOCALES = "aeiou"
private const val RAIZ_MINIMA = 4

fun raiz(palabra: String): String {
    val p = quitarAcentos(pliegue(palabra))
    for (i in p.length - 1 downTo 0) {
        if (p[i] in VOCALES && i >= RAIZ_MINIMA) return p.substring(0, i)
    }
    return p
}

/** Alternative queries to try, as (query, needs filtering). */
fun consultasFlexibles(consulta: String?): List<Pair<String, Boolean>> {
    val texto = (consulta ?: "").trim()
    val alternativas = mutableListOf<Pair<String, Boolean>>()
    val plano = quitarAcentos(texto)
    if (plano != texto) alternativas += plano to false
    val largas = palabras(plano).filter { it.length > RAIZ_MINIMA }
    if (largas.isNotEmpty()) {
        val r = raiz(largas.maxBy { it.length })
        if (r.isNotEmpty() && r != pliegue(plano)) alternativas += r to true
    }
    return alternativas
}

/**
 * Without its words of one or two letters ("Shuumatsu mo Heijitsu" -> "Shuumatsu Heijitsu"), or null when there are
 * none (or nothing would be left). Some sites (NHentai.to, sites searching with MySQL full text) find nothing
 * when the query has such a word: they don't index them, yet ask for every word.
 */
fun sinPalabrasCortas(consulta: String?): String? {
    val trozos = (consulta ?: "").trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    val quedan = trozos.filterNot { t -> t.length <= 2 && t.all { it.isLetter() } }
    if (quedan.size == trozos.size || quedan.isEmpty()) return null
    return quedan.joinToString(" ")
}

/** Kaori 1's [consultasFlexibles], then (Kaori 2) the query without short words, keeping titles with every word typed. */
fun consultasMasFlexibles(consulta: String?): List<Pair<String, Boolean>> =
    consultasFlexibles(consulta) + listOfNotNull(sinPalabrasCortas(consulta)?.let { it to true })

/** Every word typed (stemmed, without accents) starts a word of the title. Words of one or two letters
 *  ("a", "un", "de") are skipped: translations vary them. */
fun coincidenciaFlexible(consulta: String, titulo: String?): Boolean {
    val delTitulo = palabras(quitarAcentos(pliegue(titulo ?: "")))
    val escritas = palabras(consulta).filter { it.length > 2 }.ifEmpty { palabras(consulta) }
    return escritas.all { palabra -> val r = raiz(palabra); delTitulo.any { it.startsWith(r) } }
}

// --- Messages and image facts (source comparison) ---

fun motorWebTrabado(error: String) = "Timed out waiting for WebView" in error

fun errorAmigable(error: String?, esTiempoAgotado: Boolean = false): String {
    val texto = error ?: ""
    return when {
        motorWebTrabado(texto) -> "Esta fuente usa un navegador oculto para buscar y se quedó trabado (el sitio pidió una " +
            "verificación o tardó demasiado). Reiniciar el servidor lo destraba."
        esTiempoAgotado || texto.isBlank() -> "La fuente tardó demasiado en responder; prueba de nuevo más tarde"
        "No chapters found" in texto -> "La fuente no devolvió capítulos para esta serie"
        "Cloudflare" in texto -> "El sitio está protegido por Cloudflare y bloqueó la consulta"
        "timeout" in texto.lowercase() || "timed out" in texto.lowercase() -> "La fuente tardó demasiado en responder"
        "404" in texto -> "La fuente ya no tiene esta serie (error 404)"
        else -> texto.take(120)
    }
}

/** The network didn't reach the site at all (no internet, DNS, a dropped connection): worth one more try. */
fun sinConexion(error: String?): Boolean {
    val t = error.orEmpty()
    return listOf("Failed to connect", "Unable to resolve host", "UnknownHost", "No address associated", "Connection reset",
        "Network is unreachable", "connection abort", "Software caused connection abort").any { it in t }
}

/**
 * Kaori 2: [errorAmigable], and what it lets through raw (the server's "Exception while fetching data (…) :"
 * wrapper with its Java trace, a site that is down) said in words. For the comparison and the sources' ranking.
 */
fun errorFuente(error: String?, esTiempoAgotado: Boolean = false): String {
    if (sinConexion(error)) return "No se pudo conectar con el sitio: revisa la conexión a internet o prueba de nuevo"
    // The extension's own hidden browser (Ikigai searches with one) gave up: the site's anti-bot check took too long
    if (error?.contains("Timed out waiting for WebView") == true)
        return "El sitio pidió su verificación anti-bots y el navegador de la extensión no terminó a tiempo; prueba de nuevo en un momento"
    val amigable = errorAmigable(error, esTiempoAgotado)
    if (amigable != (error ?: "").take(120)) return amigable
    val texto = error.orEmpty()
    for (codigo in listOf("429", "500", "502", "503", "504", "520", "521", "522", "523", "524")) {
        if ("HTTP error $codigo" in texto) return "El sitio no responde ahora mismo (error $codigo); prueba de nuevo más tarde"
    }
    return texto.substringAfter(") : ", texto).lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().trim().take(120)
}

fun formatoImagen(datos: ByteArray): String {
    fun empieza(vararg bytes: Int) = datos.size >= bytes.size && bytes.indices.all { datos[it] == bytes[it].toByte() }
    fun en(desde: Int, texto: String) = datos.size >= desde + texto.length &&
        texto.indices.all { datos[desde + it] == texto[it].code.toByte() }
    return when {
        en(0, "RIFF") && en(8, "WEBP") -> "WEBP"
        empieza(0xFF, 0xD8, 0xFF) -> "JPG"
        empieza(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) -> "PNG"
        en(4, "ftypavif") || en(4, "ftypavis") -> "AVIF"
        en(0, "GIF") -> "GIF"
        else -> "?"
    }
}

/** Webtoon pages are usually 690-800 px wide; HD scans go well above 1000. */
fun etiquetaCalidad(ancho: Int) = when {
    ancho >= 1200 -> "Alta"
    ancho >= 760 -> "Media"
    ancho > 0 -> "Baja"
    else -> "?"
}

fun formatoActualizado(marcaSegundos: Double, ahoraSegundos: Double): String {
    if (marcaSegundos == 0.0) return "fecha desconocida"
    val dias = ((ahoraSegundos - marcaSegundos) / 86400).toLong()
    return when {
        dias <= 0 -> "actualizado hoy"
        dias == 1L -> "actualizado ayer"
        dias < 60 -> "actualizado hace $dias días"
        else -> "actualizado hace ${dias / 30} meses"
    }
}
