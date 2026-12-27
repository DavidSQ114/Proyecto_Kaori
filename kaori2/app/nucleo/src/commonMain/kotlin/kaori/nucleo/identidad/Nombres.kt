package kaori.nucleo.identidad

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import kaori.nucleo.almacen.Almacen
import kaori.nucleo.anilist.EntradaAniList
import kaori.nucleo.red.clienteServicio
import kaori.nucleo.texto.normalizar
import kaori.nucleo.texto.pliegue
import kaori.nucleo.texto.regexUnicode
import kaori.nucleo.texto.similitudSinOrden
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject

/** names.json, same shape as Kaori 1's. */
@Serializable
private data class CacheNombres(
    val translations: MutableMap<String, String?> = mutableMapOf(),
    val associated: MutableMap<String, List<String>> = mutableMapOf(),
    val typed: MutableMap<String, List<String>> = mutableMapOf(),
    val mangadex: MutableMap<String, List<String>> = mutableMapOf(),
)

/**
 * Names to look a series up by in the Spanish sources (Kaori 1's integrations/names.py). AniList knows a series
 * by its English / romaji names, but Spanish scans list it under their own ("I Killed the Main Player" is
 * "Yo maté al jugador de la Academia"). Gathered: the English names AniList and MangaUpdates know, the Spanish
 * names MangaUpdates has, the Spanish titles MangaDex lists (the scans' own names), and a machine translation
 * of the English names (MyMemory, free and keyless). Cached in names.json.
 */
class NombresSerie(
    private val identidad: Identidad,
    private val cache: Almacen?,
    http: HttpClient? = null,
    private val urlTraductor: String = "https://api.mymemory.translated.net/get",
    private val urlMangaDex: String = "https://api.mangadex.org/manga",
) {
    private val http = clienteServicio(http, 15, "Kaori/2.0 (manga reader)")
    private val json = Json { ignoreUnknownKeys = true }
    private val datos: CacheNombres = cache?.leer(ARCHIVO, CacheNombres.serializer()) ?: CacheNombres()

    /** Names to search for an AniList entry (ranking, Para ti, recommendations). */
    suspend fun paraEntrada(entrada: EntradaAniList): List<String> = paraEntrada(entrada.titulo, entrada.titulosBusqueda, entrada.id)

    suspend fun paraEntrada(principal: String, titulosBusqueda: List<String>, anilistId: Int?): List<String> {
        val ingles = titulosBusqueda.filter { LATINO.containsMatchIn(it) }.toMutableList()
        val asociados = asociados(principal)
        // Other alternative names only in plain ASCII: MangaUpdates also lists Turkish, Vietnamese… names in
        // Latin script (ı, ş, ơ), noise to search and garbage to translate
        ingles += asociados.filter { t -> t.all { it.code < 128 } && !pareceEspanol(t) }
        val espanol = mangadexEspanol(principal, anilistId, listOf(principal) + ingles).toMutableList()
        espanol += asociados.filter { LATINO.containsMatchIn(it) && pareceEspanol(it) }
        // Translations go after the names people recorded, and only of titles of 3+ words: a short title
        // translates to something generic ("SET UP" -> "PREPARACIÓN"), while "Job-Change Log" ->
        // "cambios de trabajo" is how the scans find it
        val porTraducir = ingles.distinct().filter { t -> pareceIngles(t) && normalizar(t).split(' ').count { it.length > 2 } >= 3 }
        for (titulo in porTraducir.take(MAX_TRADUCCIONES)) {
            val traducido = traducir(titulo) ?: continue
            espanol += traducido
            nucleo(traducido)?.let { espanol += it }
        }
        val unicos = (listOf(principal) + espanol + ingles).filter { it.isNotEmpty() }.distinct()
        // Drop near-duplicates ("I Killed the Academy Player" / "I Killed an Academy Player")
        val quedan = mutableListOf<String>()
        for (t in unicos) if (quedan.none { normalizar(t) == normalizar(it) }) quedan += t
        return quedan.take(MAX_NOMBRES)
    }

    /** What the user typed, plus the series' other names when MangaUpdates recognises it as a known series
     *  ("Ctrl+Alt+Resign" -> "Cambio de trabajo"…). Just [texto] otherwise. */
    suspend fun paraTexto(texto: String): List<String> {
        val clave = normalizar(texto)
        datos.typed[clave]?.let { return it }
        val erroresAntes = identidad.errores
        val hallada = identidad.mejorMangaUpdates(texto)
        val nombres = if (hallada != null) paraEntrada(texto, listOf(texto, hallada.titulo), null) else listOf(texto)
        if (identidad.errores == erroresAntes) {  // don't remember an answer a network failure produced
            datos.typed[clave] = nombres
            guardar()
        }
        return nombres
    }

    /** Spanish titles MangaDex has for this series. Its entry must be the same series: the same AniList id
     *  when known, else one of its titles close to one of ours. */
    suspend fun mangadexEspanol(titulo: String, anilistId: Int?, conocidos: List<String>): List<String> {
        val clave = "${anilistId ?: ""}|${normalizar(titulo)}"
        datos.mangadex[clave]?.let { return it }
        val resultados = try {
            val texto = http.get(urlMangaDex) {
                parameter("title", titulo)
                parameter("limit", 5)
                listOf("safe", "suggestive", "erotica", "pornographic").forEach { parameter("contentRating[]", it) }
            }.also { if (it.status.value !in 200..299) throw IllegalStateException("MangaDex ${it.status.value}") }.bodyAsText()
            (json.parseToJsonElement(texto).jsonObject["data"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        } catch (e: Exception) {
            return emptyList()  // not cached: try again next time
        }
        fun atributos(m: JsonObject) = m["attributes"] as? JsonObject
        fun enlaceAl(m: JsonObject) = ((atributos(m)?.get("links") as? JsonObject)?.get("al") as? JsonPrimitive)?.contentOrNull.orEmpty()
        // Several entries can share a short name: the one AniList links, else a Korean one first
        val ordenados = resultados.sortedWith(compareBy(
            { enlaceAl(it) != (anilistId?.toString() ?: "-") },
            { (atributos(it)?.get("originalLanguage") as? JsonPrimitive)?.contentOrNull != "ko" },
        ))
        var espanol = emptyList<String>()
        for (m in ordenados) {
            val a = atributos(m) ?: JsonObject(emptyMap())
            val alternativos = (a["altTitles"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
            val titulos = (a["title"] as? JsonObject).orEmpty().values.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } +
                alternativos.flatMap { alt -> alt.values.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } }
            val misma = (anilistId != null && anilistId != 0 && anilistId.toString() == enlaceAl(m)) ||
                conocidos.any { nuestro -> titulos.any { it.isNotEmpty() && similitudSinOrden(nuestro, it) >= MISMA_SERIE } }
            if (misma) {
                espanol = alternativos.flatMap { alt -> alt.entries.filter { it.key == "es" || it.key == "es-la" }.mapNotNull { (it.value as? JsonPrimitive)?.contentOrNull } }
                break
            }
        }
        datos.mangadex[clave] = espanol
        guardar()
        return espanol
    }

    suspend fun asociados(titulo: String): List<String> {
        val clave = normalizar(titulo)
        datos.associated[clave]?.let { return it }
        val nombres = try {
            // The best match only (ties go to the manhwa): mixing the names of every series called "Set Up"
            // would search for all of them
            val coincidencias = identidad.coincidenciasMangaUpdates(titulo)
            if (coincidencias.isNotEmpty()) identidad.nombresAsociados(coincidencias.first().id) else emptyList()
        } catch (e: Exception) {
            return emptyList()  // not cached: try again next time
        }
        datos.associated[clave] = nombres
        guardar()
        return nombres
    }

    suspend fun traducir(titulo: String): String? {
        if (titulo in datos.translations) return datos.translations[titulo]
        val respuesta = try {
            json.parseToJsonElement(http.get(urlTraductor) {
                parameter("q", titulo)
                parameter("langpair", "en|es")
            }.bodyAsText()).jsonObject
        } catch (e: Exception) {
            return null
        }
        if ((respuesta["responseStatus"] as? JsonPrimitive)?.intOrNull != 200) return null
        val texto = ((respuesta["responseData"] as? JsonObject)?.get("translatedText") as? JsonPrimitive)?.contentOrNull.orEmpty()
        val resultado = texto.takeIf { it.isNotEmpty() && normalizar(it) != normalizar(titulo) }
        datos.translations[titulo] = resultado
        guardar()
        return resultado
    }

    private fun guardar() = cache?.escribir(ARCHIVO, CacheNombres.serializer(), datos)

    companion object {
        const val ARCHIVO = "names.json"
        const val MISMA_SERIE = 0.86  // a MangaDex entry is this series if one of its titles is this close to one of ours
        const val MAX_NOMBRES = 7
        const val MAX_TRADUCCIONES = 3
        val PALABRAS_ESPANOLAS = "el la los las de del y en un una mi tu su que con por para al lo es se no".split(" ").toSet()
        private val FINALES_ROMANIZADOS = listOf("eu", "reul", "eul", "neun", "eun", "yeo", "seyo", "hae", "dda", "tda")
        /** Latin script only (skips Korean, Japanese, Thai…). \p{M}: accents written apart ("e" + "´") are \W
         *  for Python but part of a word for Java's Unicode \w. */
        val LATINO = regexUnicode("^[\\x00-\\u024F\\s\\W\\d\\p{M}]+$", ignorarMayusculas = false)
        private val LETRAS_ESPANOLAS = Regex("[áéíóúñ¿¡]")

        /** Worth translating: Latin script and not romanized Korean ("Ijik Logeu", "Player-reul Jugyeotda"). */
        fun pareceIngles(titulo: String): Boolean {
            val palabras = normalizar(titulo).split(' ').filter { it.isNotEmpty() }
            return palabras.isNotEmpty() && palabras.none { p -> FINALES_ROMANIZADOS.any { p.endsWith(it) } }
        }

        fun pareceEspanol(titulo: String): Boolean =
            LETRAS_ESPANOLAS.containsMatchIn(pliegue(titulo)) || normalizar(titulo).split(' ').toSet().intersect(PALABRAS_ESPANOLAS).isNotEmpty()

        /** "Registro de cambios de trabajo" -> "cambios de trabajo": machine translations of "Noun-Noun Log"-style
         *  titles put a head noun first that the scans usually drop. Only a one-word head. */
        fun nucleo(traducido: String): String? {
            val palabras = traducido.trim().split(ESPACIOS).filter { it.isNotEmpty() }
            if (palabras.size >= 4 && " de " in traducido) {
                val cabeza = traducido.substringBefore(" de ")
                val resto = traducido.substringAfter(" de ")
                if (cabeza.trim().split(ESPACIOS).count { it.isNotEmpty() } == 1 && resto.trim().split(ESPACIOS).count { it.isNotEmpty() } >= 2) return resto
            }
            return null
        }

        private val ESPACIOS = regexUnicode("\\s+", ignorarMayusculas = false)
    }
}
