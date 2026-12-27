package kaori.nucleo.busqueda

import kaori.nucleo.servidor.Servidor
import kaori.nucleo.texto.coincidenciaFlexible
import kaori.nucleo.texto.etiquetaCalidad
import kaori.nucleo.texto.formatoImagen
import kaori.nucleo.texto.normalizar
import kaori.nucleo.texto.similitudSinOrden
import kotlin.math.roundToInt

/** What one source has of a series: chapters, newest one, last update and how sharp its images are. */
data class Analisis(
    val capitulos: Int = 0,
    val ultimo: Double = 0.0,
    /** Seconds since 1970 of the newest chapter (0: the site gives no dates). */
    val actualizado: Double = 0.0,
    val ancho: Int = 0,
    val alto: Int = 0,
    val kb: Int = 0,
    val formato: String = "?",
    val calidad: String = "?",
)

/**
 * Comparing the same series across sources (Kaori 1's integrations/compare.py and pages/compare.py): chapter
 * count, freshness and image quality side by side, other series (sequels, spin-offs) flagged, best first.
 */
object Comparar {
    const val PAGINAS_MUESTRA = 2
    const val TOLERANCIA_CAPITULOS = 0.97  // within 3% of the most chapters counts as "complete"
    /** Below this vs. the most common title a result is flagged as another series: "Solo L3vel1ng" (0.85) is the
     *  same series under a mangled name, "Solo Leveling: Ragnarok" (0.74) the sequel. */
    const val SIMILITUD_OTRA_SERIE = 0.80

    /** Asks the source for the chapter list and samples a couple of pages of its newest chapter. */
    suspend fun analizar(servidor: Servidor, mangaId: Int): Analisis {
        val capitulos = servidor.manga(mangaId).capitulos
        if (capitulos.isEmpty()) return Analisis()
        val numeros = capitulos.map { it.numero }.filter { it > 0 }
        val fechas = capitulos.mapNotNull { c -> c.fechaSubida.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }?.toLongOrNull() }
        var r = Analisis(
            capitulos = capitulos.size,
            ultimo = numeros.maxOrNull() ?: 0.0,
            actualizado = fechas.maxOrNull()?.let { it / 1000.0 } ?: 0.0,
        )
        val nuevo = capitulos.maxWith(compareBy({ it.numero }, { it.orden }))
        val paginas = servidor.paginasCapitulo(nuevo.id).urls
        // The first page is often a credits banner
        val muestra = paginas.drop(1).take(PAGINAS_MUESTRA).ifEmpty { paginas.take(PAGINAS_MUESTRA) }
        val anchos = mutableListOf<Int>()
        val altos = mutableListOf<Int>()
        val tamanos = mutableListOf<Int>()
        val formatos = mutableListOf<String>()
        for (pagina in muestra) {
            val datos = servidor.bytes(pagina)
            val (w, h) = dimensionesImagen(datos) ?: continue
            anchos += w; altos += h; tamanos += datos.size; formatos += formatoImagen(datos)
        }
        if (anchos.isNotEmpty()) {
            val ancho = redondearPython(anchos.average())
            r = r.copy(
                ancho = ancho, alto = redondearPython(altos.average()), kb = redondearPython(tamanos.average() / 1024),
                // Python's max(set(formats), key=formats.count): the most common one
                formato = formatos.groupingBy { it }.eachCount().maxBy { it.value }.key, calidad = etiquetaCalidad(ancho),
            )
        }
        return r
    }

    /** Python's round(): halves to the even neighbour. */
    private fun redondearPython(x: Double): Int {
        val abajo = kotlin.math.floor(x)
        val resto = x - abajo
        return when {
            resto > 0.5 -> abajo.toInt() + 1
            resto < 0.5 -> abajo.toInt()
            else -> if (abajo.toInt() % 2 == 0) abajo.toInt() else abajo.toInt() + 1
        }
    }

    /**
     * Which results are probably another series: their title differs from what most sources call it. A
     * different language isn't another series ("Mago Infinito" is one of [nombres]).
     */
    fun otraSerie(titulos: List<String>, nombres: List<String>): List<Boolean> {
        val sinMarcar = titulos.map { false }
        val normalizados = titulos.map(::normalizar)
        if (normalizados.size < 3) return sinMarcar
        // Python's max(set(titles), key=titles.count): the most repeated; on a tie, the one first in the set's
        // order, which isn't the list's: any of the tied ones is as good, but it must be repeated
        val cuentas = normalizados.groupingBy { it }.eachCount()
        val maximo = cuentas.values.max()
        if (maximo < 2) return sinMarcar
        val empatados = cuentas.filterValues { it == maximo }.keys
        return titulos.mapIndexed { i, titulo ->
            if (nombres.any { similitudSinOrden(titulo, it) >= SIMILITUD_OTRA_SERIE || coincidenciaFlexible(it, titulo) }) false
            else empatados.all { similitudSinOrden(normalizados[i], it) < SIMILITUD_OTRA_SERIE }
        }
    }

    enum class Insignia(val texto: String) {
        RECOMENDADA("Recomendada"), MAS_CAPITULOS("Más capítulos"), MEJOR_CALIDAD("Mejor calidad"),
        MAS_ACTUALIZADO("Más actualizado"), OTRA_SERIE("Otra serie"),
    }

    /** One source's row: its analysis once done (null: not yet, or failed) and whether it looks like another series. */
    data class Fila(val analisis: Analisis?, val otraSerie: Boolean)

    /**
     * Best first: the complete ones (within [TOLERANCIA_CAPITULOS] of the most chapters: a few chapters of
     * difference shouldn't beat twice the resolution), then the sharpest and freshest; and each row's badges.
     * Returns the rows' indices in order and the badges by index.
     */
    fun ordenar(filas: List<Fila>): Pair<List<Int>, Map<Int, List<Insignia>>> {
        val insignias = filas.indices.associateWith { i -> if (filas[i].otraSerie) mutableListOf(Insignia.OTRA_SERIE) else mutableListOf() }
        val analizadas = filas.indices.filter { filas[it].analisis != null && !filas[it].otraSerie }
        if (analizadas.isEmpty()) return filas.indices.toList() to insignias
        val mas = analizadas.maxOf { filas[it].analisis!!.capitulos }
        val nitida = analizadas.maxOf { filas[it].analisis!!.ancho }
        val reciente = analizadas.maxOf { filas[it].analisis!!.actualizado }
        for (i in analizadas) {
            val a = filas[i].analisis!!
            if (a.capitulos == mas) insignias.getValue(i) += Insignia.MAS_CAPITULOS
            if (nitida > 0 && a.ancho == nitida) insignias.getValue(i) += Insignia.MEJOR_CALIDAD
            if (reciente > 0 && a.actualizado == reciente) insignias.getValue(i) += Insignia.MAS_ACTUALIZADO
        }
        // Python sorts (False/True, …) tuples descending, stable: the same key keeps the original order
        val clave = compareByDescending<Int> { i -> filas[i].analisis != null && !filas[i].otraSerie }
            .thenByDescending { i -> val a = filas[i].analisis; if (a == null || filas[i].otraSerie) a != null else a.capitulos >= mas * TOLERANCIA_CAPITULOS }
            .thenByDescending { i -> filas[i].analisis.takeIf { !filas[i].otraSerie }?.ancho ?: 0 }
            .thenByDescending { i -> filas[i].analisis.takeIf { !filas[i].otraSerie }?.actualizado ?: 0.0 }
            .thenByDescending { i -> filas[i].analisis.takeIf { !filas[i].otraSerie }?.capitulos ?: 0 }
        val orden = filas.indices.sortedWith(clave)
        val primera = orden.first()
        val a = filas[primera].analisis
        if (a != null && a.capitulos > 0 && !filas[primera].otraSerie) insignias.getValue(primera) += Insignia.RECOMENDADA
        return orden to insignias
    }
}

/**
 * Width and height of an image from its first bytes, without decoding it (JPEG, PNG, GIF, WEBP, AVIF): what the
 * comparison and the sources' ranking need to tell sharp scans from blurry ones. Null for anything else.
 */
fun dimensionesImagen(d: ByteArray): Pair<Int, Int>? {
    fun u8(i: Int) = d[i].toInt() and 0xFF
    fun be16(i: Int) = (u8(i) shl 8) or u8(i + 1)
    fun le16(i: Int) = u8(i) or (u8(i + 1) shl 8)
    fun le24(i: Int) = u8(i) or (u8(i + 1) shl 8) or (u8(i + 2) shl 16)
    fun be32(i: Int) = (u8(i) shl 24) or (u8(i + 1) shl 16) or (u8(i + 2) shl 8) or u8(i + 3)
    fun ascii(i: Int, n: Int) = if (i + n <= d.size) d.copyOfRange(i, i + n).decodeToString() else ""
    return try {
        when {
            d.size >= 24 && u8(0) == 0x89 && ascii(1, 3) == "PNG" -> be32(16) to be32(20)
            d.size >= 10 && ascii(0, 3) == "GIF" -> le16(6) to le16(8)
            d.size >= 30 && ascii(0, 4) == "RIFF" && ascii(8, 4) == "WEBP" -> when (ascii(12, 4)) {
                "VP8 " -> (le16(26) and 0x3FFF) to (le16(28) and 0x3FFF)
                "VP8L" -> {
                    val b = u8(21) or (u8(22) shl 8) or (u8(23) shl 16) or (u8(24) shl 24)
                    ((b and 0x3FFF) + 1) to (((b ushr 14) and 0x3FFF) + 1)
                }
                "VP8X" -> (le24(24) + 1) to (le24(27) + 1)
                else -> null
            }
            d.size >= 4 && u8(0) == 0xFF && u8(1) == 0xD8 -> {
                var i = 2
                var r: Pair<Int, Int>? = null
                while (i + 9 < d.size) {
                    if (u8(i) != 0xFF) { i++; continue }
                    val marca = u8(i + 1)
                    if (marca == 0xFF) { i++; continue }
                    // SOF0-SOF15 carry the size; C4 (huffman), C8 and CC (arithmetic tables) don't
                    if (marca in 0xC0..0xCF && marca != 0xC4 && marca != 0xC8 && marca != 0xCC) {
                        r = be16(i + 7) to be16(i + 5)
                        break
                    }
                    if (marca == 0xD8 || marca == 0x01 || marca in 0xD0..0xD7) { i += 2; continue }
                    i += 2 + be16(i + 2)
                }
                r
            }
            d.size >= 12 && ascii(4, 4) == "ftyp" && ascii(8, 4).startsWith("avi") -> {
                // The image's size is in its "ispe" box (within the first few KB)
                val limite = minOf(d.size - 16, 65536)
                (0..limite).firstOrNull { ascii(it, 4) == "ispe" }?.let { be32(it + 8) to be32(it + 12) }
            }
            else -> null
        }?.takeIf { it.first > 0 && it.second > 0 }
    } catch (e: IndexOutOfBoundsException) {
        null
    }
}
