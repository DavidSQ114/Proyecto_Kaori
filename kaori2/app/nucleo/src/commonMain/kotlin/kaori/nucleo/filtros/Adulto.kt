package kaori.nucleo.filtros

import kaori.nucleo.almacen.Almacen
import kaori.nucleo.texto.pliegue
import kaori.nucleo.texto.quitarAcentos
import kaori.nucleo.texto.regexUnicode
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer

/**
 * Which series are for adults (Kaori 1's integrations/adult.py, plus the user's source classes and series marks).
 * Sites mark it unevenly, so in mixed sources several signs count:
 * - adult genres ("+18", "Adulto", "Smut", "Ecchi"…);
 * - adult-only sources (Manhwa18, ManhwaClub, WebtoonScan);
 * - the title: once seen as adult anywhere, the same title counts as adult in sources that list it without
 *   genres (remembered in adult_titles.json);
 * - the source: when most of a source's series with known genres are adult, its series without genres too.
 */
/**
 * What a source is, as the user sees it (Explorar): the extensions' own "+18" mark is useless (nearly every Spanish
 * scanlation site has it because some of its series are adult).
 */
enum class ClaseFuente(val clave: String, val texto: String) {
    GENERAL("general", "General"),
    MIXTA("mixta", "Mixta"),
    ADULTA("adulta", "Solo +18");

    companion object {
        fun de(clave: String?) = entries.firstOrNull { it.clave == clave }
    }
}

class Adulto(private val almacen: Almacen?) {
    /** The user's choice for a source (by name, see [claveFuente]); null: [clasePorDefecto]. */
    var claseElegida: (String) -> ClaseFuente? = { null }
    /** The user's mark for a series (by [normalizar]d title): true +18, false general, null none. */
    var marcaDe: (String) -> Boolean? = { null }

    fun claseDe(nombreFuente: String): ClaseFuente =
        if (nombreFuente.isEmpty()) ClaseFuente.MIXTA else claseElegida(claveFuente(nombreFuente)) ?: clasePorDefecto(nombreFuente)

    private var titulos: MutableSet<String>? = null
    private val estadisticas = HashMap<String, IntArray>()  // source id -> [adult, with genres]
    var estadisticasListas = false
        private set

    private fun recordados(): MutableSet<String> = titulos ?: (
        almacen?.leer(ARCHIVO, ListSerializer(String.serializer()))?.toMutableSet() ?: mutableSetOf()
        ).also { titulos = it }

    private fun recordar(clave: String) {
        val conjunto = recordados()
        if (clave.isNotEmpty() && conjunto.add(clave)) {
            almacen?.escribir(ARCHIVO, ListSerializer(String.serializer()), conjunto.sorted())
        }
    }

    /** How adult each source is, from every series the server knows the genres of: (source id, genres). */
    fun cargarEstadisticas(series: List<Pair<String, List<String>>>) {
        estadisticas.clear()
        for ((fuente, generos) in series) {
            if (generos.isEmpty()) continue
            val cuenta = estadisticas.getOrPut(fuente) { IntArray(2) }
            cuenta[1]++
            if (generos.any { GENEROS.containsMatchIn(it) }) cuenta[0]++
        }
        estadisticasListas = true
    }

    fun fuenteMayormenteAdulta(fuenteId: String): Boolean {
        val (adultas, conocidas) = estadisticas[fuenteId] ?: return false
        return conocidas >= MIN_CONOCIDAS && adultas.toDouble() / conocidas > MAYORIA
    }

    /**
     * The user's mark for the series wins; then the source's class: a general source's series are general, an
     * adult-only source's are adult; a mixed source's are judged one by one (genres, remembered title, source share).
     */
    fun esAdulto(titulo: String, generos: List<String>?, nombreFuente: String = "", fuenteId: String = ""): Boolean {
        val clave = normalizar(titulo)
        marcaDe(clave)?.let { return it }
        when (claseDe(nombreFuente)) {
            ClaseFuente.GENERAL -> return false
            ClaseFuente.ADULTA -> { recordar(clave); return true }
            ClaseFuente.MIXTA -> {}
        }
        if (generos.orEmpty().any { GENEROS.containsMatchIn(it) }) {
            recordar(clave)
            return true
        }
        // The remembered title and the source's share only stand in for genres the site didn't give: a series whose
        // genres are known and clean is general (Kaori 1 also applied the title with genres, and a title wrongly seen
        // +18 once — «Conquistando la Academia…» — stayed +18 everywhere)
        if (!generos.isNullOrEmpty()) return false
        if (clave.isNotEmpty() && clave in recordados()) return true
        return fuenteId.isNotEmpty() && fuenteMayormenteAdulta(fuenteId)
    }

    companion object {
        /** "Ikigai Mangas" -> "ikigai mangas": the same for every language of a source (3Hentai ES and ALL). */
        fun claveFuente(nombre: String) = nombre.trim().lowercase()

        /** Sources with no adult series at all (checked by the user, 2026-12-15). */
        val GENERALES = setOf("eternalmangas", "ikigai mangas", "olympus scanlation", "ragna scans", "ravenmanga", "webtoons.com")

        /** Adult-only sources by name (Manhwa18, 3Hentai, NHentai, ManhwaClub, WebtoonScan); the listed general ones;
         *  the rest are mixed. */
        fun clasePorDefecto(nombre: String): ClaseFuente = when {
            FUENTES.containsMatchIn(nombre.replace(" ", "").lowercase()) -> ClaseFuente.ADULTA
            claveFuente(nombre) in GENERALES -> ClaseFuente.GENERAL
            else -> ClaseFuente.MIXTA
        }

        const val ARCHIVO = "adult_titles.json"
        val GENEROS = regexUnicode(
            "(^|\\b)(\\+18|18\\+|adult[oa]?|mature|madur[oa]|smut|hentai|ecchi|milf|netorare|netori|" +
                "er[oó]tic[oa]?|porn\\w*|fetiche?s?|rape|violaci[oó]n|nsfw|sexual)(\\b|$)",
        )  // Kaori 2 adds porn…: MangaDex says "Clasificación: Pornográfico", which Kaori 1 lets through
        val FUENTES = regexUnicode("18|hentai|manhwaclub|webtoonscan")
        const val MIN_CONOCIDAS = 10  // series with known genres a source needs before its share counts
        const val MAYORIA = 0.5  // share of adult series above which its unknown ones count as adult

        /** No accents, case or punctuation: "¡Amor Puro y Perverso!" -> "amor puro y perverso". */
        fun normalizar(titulo: String?): String =
            pliegue(quitarAcentos(titulo ?: "")).replace(NO_ALFANUMERICO, " ").trim()

        private val NO_ALFANUMERICO = Regex("[^a-z0-9]+")
    }
}
