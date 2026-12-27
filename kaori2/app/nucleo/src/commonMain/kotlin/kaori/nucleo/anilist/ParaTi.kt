package kaori.nucleo.anilist

import kaori.nucleo.identidad.Identificacion
import kaori.nucleo.lecturas.EntradaHistorial
import kaori.nucleo.texto.regexUnicode
import kaori.nucleo.texto.similitudSinOrden
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min

/** A recommendation of Para ti, with the titles of your series that led to it (most weight first). */
data class Recomendacion(val entrada: EntradaAniList, val razones: List<String>, val puntos: Double)

/** Someone who wrote or drew what you read: how much (weight), because of which series, as what. */
data class Candidato(val id: Int, val peso: Double, val porque: List<String>, val roles: Set<String>)

/** An author's panel: their other works you don't read yet. */
data class GrupoCreador(val id: Int, val nombre: String, val rol: String, val porque: List<String>, val obras: List<EntradaAniList>)

/** A series of Tus Lecturas and what it is in AniList / MangaUpdates (null: not recognised). */
typealias Identificada = Pair<EntradaHistorial, Identificacion?>

/**
 * "Para ti" (Kaori 1's integrations/for_you.py): recommendations from everything in Tus Lecturas. Every series
 * you read (once identified in AniList) votes for its community recommendations; a vote weighs more the longer
 * you read that series and if you read it lately, and more readers backing a recommendation make it stronger.
 * What you already read is left out. The AniList calls come as functions (the real ones, or fakes in tests).
 */
object ParaTi {
    const val MAX_HORAS = 6.0  // reading time stops adding weight after this: one binge shouldn't drown the rest
    const val DIAS_RECIENTES = 14
    const val MISMO_TITULO = 0.9
    const val CREADORES_POR_SERIE = 2  // story + art: one long series shouldn't fill the whole section
    const val OBRAS_POR_CREADOR = 10

    /** [ahora]: seconds since 1970. */
    fun peso(e: EntradaHistorial, ahora: Double): Double {
        val horas = min(e.segundos / 3600, MAX_HORAS)
        val reciente = ahora - e.leidoEn < DIAS_RECIENTES * 86400
        return 1 + horas + if (reciente) 1 else 0
    }

    /** [modo]: no / only / all (+18). */
    fun adultoOk(e: EntradaAniList, modo: String) = when (modo) {
        "only" -> e.adulto
        "no" -> !e.adulto
        else -> true
    }

    /** The BL / GL filter: all / no-bl (no yaoi) / none (no yaoi nor yuri). */
    fun romanceOk(e: EntradaAniList, modo: String) = when (modo) {
        "no-bl" -> !e.bl
        "none" -> !(e.bl || e.gl)
        else -> true
    }

    private fun idAniList(i: Identificacion?) = i?.anilistId?.takeIf { it != 0 }

    fun leyendo(identificadas: List<Identificada>): Set<Int> = identificadas.mapNotNull { idAniList(it.second) }.toSet()

    /** Series known only by MangaUpdates (no AniList id) are left out by their English title:
     *  "Brave New World (GOSONJAK)" -> "Brave New World". */
    private fun titulosLeidos(identificadas: List<Identificada>) =
        identificadas.mapNotNull { it.second?.title?.takeIf(String::isNotEmpty) }.map { PARENTESIS.replace(it, "") }

    private val PARENTESIS = regexUnicode("""\s*\(.*?\)""", ignorarMayusculas = false)

    /** Each series with what it is, identifying the ones not looked up yet (the identity service is rate-limited). */
    suspend fun identificarHistorial(
        historial: List<EntradaHistorial>,
        descripciones: suspend (List<Int>) -> Map<Int, String>,
        identificar: suspend (Int, String, String) -> Identificacion?,
        progreso: (Int, Int) -> Unit = { _, _ -> },
    ): List<Identificada> {
        val textos = runCatching { descripciones(historial.map { it.mangaId }) }.getOrDefault(emptyMap())
        return historial.mapIndexed { i, e ->
            progreso(i, historial.size)
            e to runCatching { identificar(e.mangaId, e.titulo, textos[e.mangaId].orEmpty()) }.getOrNull()
        }
    }

    /** Ranked recommendations. [recomendacionesDe]: (AniList id, include +18) -> its community recommendations. */
    suspend fun recomendar(
        identificadas: List<Identificada>,
        modoAdulto: String,
        ahora: Double,
        recomendacionesDe: suspend (Int, Boolean) -> List<EntradaAniList>,
    ): List<Recomendacion> {
        val leidas = leyendo(identificadas)
        val titulos = titulosLeidos(identificadas)
        val fuentes = identificadas.filter { idAniList(it.second) != null }
        val listas = coroutineScope {
            fuentes.map { (_, i) -> async { runCatching { recomendacionesDe(idAniList(i)!!, modoAdulto != "no") }.getOrDefault(emptyList()) } }.awaitAll()
        }
        val puntos = LinkedHashMap<Int, Double>()
        val entradas = HashMap<Int, EntradaAniList>()
        val razones = HashMap<Int, MutableList<Pair<Double, String>>>()
        for ((par, recs) in fuentes.zip(listas)) {
            val peso = peso(par.first, ahora)
            for (rec in recs) {
                if (rec.id in leidas || !adultoOk(rec, modoAdulto)) continue
                if (titulos.any { similitudSinOrden(rec.titulo, it) >= MISMO_TITULO }) continue
                puntos[rec.id] = (puntos[rec.id] ?: 0.0) + peso * log2(2.0 + max(rec.votos ?: 0, 0))
                entradas[rec.id] = rec
                razones.getOrPut(rec.id) { mutableListOf() } += peso to par.first.titulo
            }
        }
        return puntos.map { (id, p) ->
            val rec = entradas.getValue(id)
            val calidad = 0.6 + (rec.nota?.takeIf { it != 0 } ?: 60) / 150.0  // a well-rated series edges out a weak one
            // Python's sorted(reverse=True) on (weight, title): by weight, then title, both descending
            val porque = razones.getValue(id).sortedWith(compareByDescending<Pair<Double, String>> { it.first }.thenByDescending { it.second }).map { it.second }
            Recomendacion(rec, porque, p * calidad)
        }.sortedByDescending { it.puntos }
    }

    /** (what's rising right now in a country — manhwa Korea, manga Japan, manhua China, all — minus what you read;
     *  more pages?) from AniList's trending. */
    suspend fun tendencias(
        modoAdulto: String,
        leidas: Set<Int>,
        pagina: Int = 1,
        pais: String = "manhwa",
        ranking: suspend (orden: String, pais: String, pagina: Int, adulto: String) -> Pair<List<EntradaAniList>, Boolean>,
    ): Pair<List<EntradaAniList>, Boolean> {
        val (entradas, hayMas) = runCatching { ranking("trending", pais, pagina, modoAdulto) }.getOrElse { return emptyList<EntradaAniList>() to false }
        return entradas.filter { it.id !in leidas } to hayMas
    }

    /** Everyone who wrote or drew your recognised series, the ones behind what you read most first. */
    suspend fun candidatosCreadores(
        identificadas: List<Identificada>,
        ahora: Double,
        creadoresDe: suspend (Int) -> List<Creador>,
    ): List<Candidato> {
        val fuentes = identificadas.filter { idAniList(it.second) != null }.sortedByDescending { peso(it.first, ahora) }
        val pesos = LinkedHashMap<Int, Double>()
        val porque = HashMap<Int, MutableList<String>>()
        val roles = HashMap<Int, MutableSet<String>>()
        for ((e, i) in fuentes) {
            val equipo = runCatching { creadoresDe(idAniList(i)!!) }.getOrElse { continue }
            for (persona in equipo.take(CREADORES_POR_SERIE)) {
                pesos[persona.id] = (pesos[persona.id] ?: 0.0) + peso(e, ahora)
                porque.getOrPut(persona.id) { mutableListOf() } += e.titulo
                roles.getOrPut(persona.id) { mutableSetOf() } += persona.rol
            }
        }
        return pesos.map { (id, p) -> Candidato(id, p, porque.getValue(id), roles.getValue(id)) }.sortedByDescending { it.peso }
    }

    /** One person's panel, or null when they made nothing else to show. [obrasDe]: (staff id, include +18) -> (name, works). */
    suspend fun grupoCreador(
        persona: Candidato,
        identificadas: List<Identificada>,
        modoAdulto: String,
        obrasDe: suspend (Int, Boolean) -> Pair<String, List<EntradaAniList>>,
    ): GrupoCreador? {
        val leidas = leyendo(identificadas)
        val titulos = titulosLeidos(identificadas)
        val (nombre, obras) = runCatching { obrasDe(persona.id, modoAdulto != "no") }.getOrElse { return null }
        val quedan = obras.filter { w ->
            w.id !in leidas && adultoOk(w, modoAdulto) && titulos.none { similitudSinOrden(w.titulo, it) >= MISMO_TITULO }
        }
        if (quedan.isEmpty()) return null
        return GrupoCreador(persona.id, nombre, persona.roles.sorted().joinToString(" y "), persona.porque, quedan.take(OBRAS_POR_CREADOR))
    }

    /** "Porque lees A", "Porque lees A y B", "Porque lees A, B y 3 más". */
    fun porque(titulos: List<String>): String = when (titulos.size) {
        0 -> ""
        1 -> "Porque lees ${titulos[0]}"
        2 -> "Porque lees ${titulos[0]} y ${titulos[1]}"
        else -> "Porque lees ${titulos[0]}, ${titulos[1]} y ${titulos.size - 2} más"
    }
}
