package kaori.nucleo.anilist

import kaori.nucleo.almacen.Almacen
import kaori.nucleo.red.ColaAniList
import kaori.nucleo.red.ErrorHttp
import kaori.nucleo.red.Reloj
import kaori.nucleo.red.RelojSistema
import kaori.nucleo.red.Respuesta
import kaori.nucleo.texto.normalizar
import kaori.nucleo.texto.quitarAcentos
import kaori.nucleo.texto.similitud
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/** A series as the screens show it (ranking, Para ti, recommendations). Same keys as Kaori 1's entries,
 *  so its cache files can be reused. */
@Serializable
data class EntradaAniList(
    val id: Int,
    @SerialName("rank") val puesto: Int = 0,
    @SerialName("title") val titulo: String = "",
    /** Titles to try, in order, when looking the series up in the user's sources. */
    @SerialName("search_titles") val titulosBusqueda: List<String> = emptyList(),
    @SerialName("score") val nota: Int? = null,
    @SerialName("popularity") val popularidad: Int? = null,
    /** Manga / Manhwa / Manhua */
    @SerialName("kind") val tipo: String = "Manga",
    @SerialName("adult") val adulto: Boolean = false,
    val bl: Boolean = false,
    val gl: Boolean = false,
    @SerialName("genres") val generos: List<String>? = emptyList(),
    @SerialName("cover_url") val portada: String? = "",
    /** Readers who upvoted this recommendation (recommendations only). */
    @SerialName("rating") val votos: Int? = null,
    /** "Historia", "Arte"… (an author's works only). */
    @SerialName("role") val rol: String? = null,
)

@Serializable
private data class PaginaRanking(val entries: List<EntradaAniList>, @SerialName("has_next") val hayMas: Boolean)

@Serializable
private data class TitulosRomanceCache(val bl: List<String> = emptyList(), val gl: List<String> = emptyList())

data class Creador(val id: Int, val nombre: String?, val rol: String)

/**
 * Read-only client for the public AniList API (no account or key), as Kaori 1's integrations/anilist.py.
 * Every request goes through the shared [ColaAniList]; answers are kept in [cache] (Kaori 1's anilist folder).
 */
class AniList(
    private val cola: ColaAniList,
    private val cache: Almacen?,
    private val reloj: Reloj = RelojSistema,
) {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true }

    private suspend fun post(consulta: String, variables: JsonObject): JsonObject {
        val r = cola.post(buildJsonObject { put("query", consulta); put("variables", variables) })
        if (!r.ok) throw fallo(r)
        return r.json().jsonObject.getValue("data").jsonObject
    }

    private fun edad(nombre: String) = cache?.antiguedad(nombre, reloj.epochMs())

    /** AniList's refusal in words (Kaori 2; Kaori 1 showed "AniList respondió 403"). */
    private fun fallo(r: Respuesta): ErrorHttp = ErrorHttp(r.estado, when {
        "temporarily disabled" in r.texto -> "AniList tiene su servicio apagado por ahora (problemas en sus servidores, no en Kaori). " +
            "Lo que ya estaba guardado se sigue viendo; lo nuevo volverá cuando AniList vuelva."
        r.estado == 429 -> "AniList pide esperar un poco antes de seguir. Prueba de nuevo en un minuto."
        r.estado >= 500 -> "AniList no responde ahora mismo (error ${r.estado}). Prueba de nuevo más tarde."
        else -> "AniList respondió ${r.estado}"
    })

    // --- Ranking ---

    fun archivoRanking(orden: String, pais: String, pagina: Int, adulto: String = "no", romance: String = "all") =
        "v2-$orden-$pais-$adulto-$romance-$pagina.json"  // v2: BL/GL tags

    /** (entries, has next page). [orden]: score / popularity / trending; [pais]: all / manga / manhwa / manhua;
     *  [adulto]: no / only / all; [romance]: all / bl / gl / none. */
    suspend fun ranking(orden: String = "score", pais: String = "all", pagina: Int = 1, adulto: String = "no",
                        romance: String = "all"): Pair<List<EntradaAniList>, Boolean> {
        val archivo = archivoRanking(orden, pais, pagina, adulto, romance)
        var anterior: Pair<List<EntradaAniList>, Boolean>? = null
        cache?.leer(archivo, PaginaRanking.serializer())?.takeIf { it.entries.isNotEmpty() }?.let {
            anterior = it.entries to it.hayMas
            if ((edad(archivo) ?: Double.MAX_VALUE) < CACHE_TTL) return anterior!!
        }
        val codigo = PAISES.getValue(pais)
        val variables = buildJsonObject {
            put("page", pagina)
            put("perPage", POR_PAGINA)
            put("sort", buildJsonArray { add(JsonPrimitive(ORDENES.getValue(orden))) })
            // A null countryOfOrigin would match nothing, so only add the filter when one is chosen
            codigo?.let { put("country", it) }
        }
        val resultado = try {
            post(consultaRanking(codigo != null, ADULTO.getValue(adulto), ROMANCE.getValue(romance)), variables).getValue("Page").jsonObject
        } catch (e: Exception) {
            anterior?.let { return it }  // AniList down or limiting: yesterday's ranking beats none
            throw e
        }
        val desde = (pagina - 1) * POR_PAGINA
        val entradas = resultado.getValue("media").jsonArray.mapIndexed { i, m -> entrada(m.jsonObject, desde + i + 1) }
        val hayMas = resultado.getValue("pageInfo").jsonObject["hasNextPage"]?.let { (it as JsonPrimitive).booleanOrNull } ?: false
        if (entradas.isEmpty()) {
            // An empty answer is AniList failing for a while, not a real ranking: never keep it
            anterior?.let { return it }
            if (pagina == 1) throw IllegalStateException("AniList no devolvió resultados ahora mismo. Pulsa Reintentar en un momento o prueba otros filtros.")
            return emptyList<EntradaAniList>() to false
        }
        cache?.escribir(archivo, PaginaRanking.serializer(), PaginaRanking(entradas, hayMas))
        return entradas to hayMas
    }

    // --- Details, recommendations, authors ---

    /** Synopsis, publication info and the top community reviews of one series (AniList's Media object). */
    suspend fun detalles(id: Int): JsonObject {
        val archivo = "media-$id.json"
        if ((edad(archivo) ?: Double.MAX_VALUE) < CACHE_TTL) {
            // Pages saved before Kaori 2 asked for the wide illustration (bannerImage) are asked again once
            cache?.leerTexto(archivo)?.let { t -> runCatching { json.parseToJsonElement(t).jsonObject }.getOrNull()?.takeIf { "bannerImage" in it }?.let { return it } }
        }
        val media = try {
            post(CONSULTA_DETALLES, buildJsonObject { put("id", id) }).getValue("Media").jsonObject
        } catch (e: Exception) {
            // Kaori 2: AniList down (or limiting) → the series' page as it was last seen, however old, beats none
            cache?.leerTexto(archivo)?.let { t -> runCatching { json.parseToJsonElement(t).jsonObject }.getOrNull() }?.let { return it }
            throw e
        }
        cache?.escribirTexto(archivo, media.toString())
        return media
    }

    /** An answer kept for [ttl] seconds; when AniList fails, an old one beats none. */
    suspend fun conCache(nombre: String, consulta: String, variables: JsonObject, ttl: Double = CACHE_TTL): JsonObject {
        val anterior = cache?.leerTexto(nombre)?.let { runCatching { json.parseToJsonElement(it).jsonObject }.getOrNull() }
        if (anterior != null && (edad(nombre) ?: Double.MAX_VALUE) < ttl) return anterior
        val datos = try {
            val r = cola.post(buildJsonObject { put("query", consulta); put("variables", variables) })
            when {
                r.estado == 404 -> JsonObject(mapOf("Media" to JsonNull))  // Media(search:) found nothing
                !r.ok -> throw fallo(r)
                else -> r.json().jsonObject.getValue("data").jsonObject
            }
        } catch (e: Exception) {
            if (anterior != null) return anterior
            throw e
        }
        if (paginaVacia(datos)) {
            // AniList sometimes answers empty lists for a few minutes (2026-10-20): never keep that
            return if (anterior != null && !paginaVacia(anterior)) anterior else datos
        }
        cache?.escribirTexto(nombre, datos.toString())
        return datos
    }

    /** AniList's community recommendations for a series already identified, with their votes. */
    suspend fun recomendacionesDe(anilistId: Int, incluirAdultos: Boolean = false): List<EntradaAniList> {
        val datos = conCache("rec-id3-$anilistId.json", CONSULTA_RECOMENDACIONES_ID, buildJsonObject { put("id", anilistId) }, RECS_TTL)
        val nodos = datos.objeto("Media")?.objeto("recommendations")?.lista("nodes").orEmpty()
        return nodos.mapNotNull { nodo ->
            val o = nodo as? JsonObject ?: return@mapNotNull null
            val media = o.objeto("mediaRecommendation") ?: return@mapNotNull null
            if (!incluirAdultos && media.verdadero("isAdult")) return@mapNotNull null
            entrada(media, 0).copy(votos = (o["rating"] as? JsonPrimitive)?.intOrNull ?: 0)
        }
    }

    /** Who wrote / drew a series (role in Spanish). */
    suspend fun creadoresDe(anilistId: Int): List<Creador> {
        val datos = conCache("staff-of-$anilistId.json", CONSULTA_EQUIPO, buildJsonObject { put("id", anilistId) }, STAFF_TTL)
        val creadores = LinkedHashMap<Int, Creador>()
        for (arista in datos.objeto("Media")?.objeto("staff")?.lista("edges").orEmpty()) {
            val a = arista as? JsonObject ?: continue
            val rol = rolCreador(a.texto("role")) ?: continue
            val nodo = a.objeto("node") ?: continue
            val id = (nodo["id"] as? JsonPrimitive)?.intOrNull ?: continue
            if (id in creadores) continue
            val nombre = nodo.objeto("name")
            creadores[id] = Creador(id, nombre?.texto("full")?.takeIf { it.isNotEmpty() } ?: nombre?.texto("native"), rol)
        }
        return creadores.values.toList()
    }

    /** (name, the series they wrote or drew), most popular first. */
    suspend fun obrasDe(staffId: Int, incluirAdultos: Boolean = false): Pair<String, List<EntradaAniList>> {
        val datos = conCache("staff-works-$staffId.json", CONSULTA_OBRAS, buildJsonObject { put("id", staffId) }, STAFF_TTL)
        val equipo = datos.objeto("Staff")
        val nombre = equipo?.objeto("name")?.texto("full").orEmpty()
        val vistas = mutableSetOf<Int>()
        val obras = mutableListOf<EntradaAniList>()
        for (arista in equipo?.objeto("staffMedia")?.lista("edges").orEmpty()) {
            val a = arista as? JsonObject ?: continue
            val media = a.objeto("node") ?: continue
            val rol = rolCreador(a.texto("staffRole")) ?: continue
            val id = (media["id"] as? JsonPrimitive)?.intOrNull ?: continue
            if (id in vistas || (media.verdadero("isAdult") && !incluirAdultos)) continue
            vistas += id
            obras += entrada(media, 0).copy(rol = rol)
        }
        return nombre to obras
    }

    /** Series matching a title (to link one by hand). */
    suspend fun buscar(texto: String): List<EntradaAniList> =
        post(CONSULTA_BUSCAR, buildJsonObject { put("search", texto) }).getValue("Page").jsonObject
            .getValue("media").jsonArray.map { entrada(it.jsonObject, 0) }

    /** Series like this one: (entries, how they were picked). AniList's own recommendations when it knows
     *  the series, else the most popular series of the same genres. */
    suspend fun recomendaciones(titulo: String, generos: List<String>, anilistId: Int? = null): Pair<List<EntradaAniList>, String> {
        if (anilistId != null && anilistId != 0) {
            val encontradas = recomendacionesDe(anilistId)
            if (encontradas.isNotEmpty()) return encontradas to "Recomendaciones de lectores de AniList para esta serie"
        }
        val datos = conCache("rec-${claveRecomendaciones(titulo)}.json", CONSULTA_RECOMENDACIONES, buildJsonObject { put("search", titulo) })
        datos.objeto("Media")?.let { media ->
            val t = media.objeto("title")
            val nombres = listOf("english", "romaji", "native").mapNotNull { t?.texto(it) } + media.textos("synonyms")
            if ((nombres.filter { it.isNotEmpty() }.maxOfOrNull { similitud(titulo, it) } ?: 0.0) >= COINCIDENCIA_TITULO) {
                val encontradas = media.objeto("recommendations")?.lista("nodes").orEmpty()
                    .mapNotNull { (it as? JsonObject)?.objeto("mediaRecommendation") }
                    .filter { !it.verdadero("isAdult") }
                if (encontradas.isNotEmpty()) return encontradas.map { entrada(it, 0) } to "Recomendaciones de AniList para esta serie"
            }
        }
        val mapeados = generosAniList(generos)
        if (mapeados.isEmpty()) return emptyList<EntradaAniList>() to ""
        val porGenero = conCache("genre-${mapeados.joinToString("-")}.json", CONSULTA_POR_GENERO,
            buildJsonObject { put("genres", JsonArray(mapeados.map(::JsonPrimitive))) })
        val encontradas = porGenero.getValue("Page").jsonObject.getValue("media").jsonArray.map { entrada(it.jsonObject, 0) }
        return encontradas to "Populares de " + mapeados.joinToString(" y ") + " en AniList"
    }

    /** AniList's most popular BL / GL titles with every name they go by (for the BL/GL filter), cached a week.
     *  Null when AniList couldn't be asked (try again later). */
    suspend fun titulosRomance(): Pair<Set<String>, Set<String>>? {
        val archivo = "romance_titles.json"
        if ((edad(archivo) ?: Double.MAX_VALUE) < ROMANCE_TTL) {
            cache?.leer(archivo, TitulosRomanceCache.serializer())?.let { return it.bl.toSet() to it.gl.toSet() }
        }
        val titulos = mapOf("bl" to mutableSetOf<String>(), "gl" to mutableSetOf())
        for ((tipo, etiquetaYPaginas) in PAGINAS_ROMANCE) {
            val (etiqueta, paginas) = etiquetaYPaginas
            for (pagina in 1..paginas) {
                val datos = try {
                    post(CONSULTA_ROMANCE, buildJsonObject { put("page", pagina); put("tag", etiqueta) }).getValue("Page").jsonObject
                } catch (e: Exception) {
                    return null  // not cached: tried again later
                }
                for (m in datos.getValue("media").jsonArray) {
                    val media = m.jsonObject
                    val nombres = media.objeto("title")?.values?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty() +
                        media.textos("synonyms")
                    titulos.getValue(tipo) += nombres.map { kaori.nucleo.filtros.FiltroContenido.normalizar(it) }.filter { it.length >= 3 }
                }
                if (datos.objeto("pageInfo")?.verdadero("hasNextPage") != true) break
            }
        }
        cache?.escribir(archivo, TitulosRomanceCache.serializer(), TitulosRomanceCache(titulos.getValue("bl").sorted(), titulos.getValue("gl").sorted()))
        return titulos.getValue("bl") to titulos.getValue("gl")
    }

    companion object {
        const val CACHE_TTL = 24 * 3600.0  // rankings change slowly: at most once a day
        const val RECS_TTL = 7 * 86400.0  // a series' community recommendations grow slowly
        const val STAFF_TTL = 30 * 86400.0  // who made a series and what else they made: almost never changes
        const val ROMANCE_TTL = 7 * 86400.0
        const val POR_PAGINA = 50
        const val COINCIDENCIA_TITULO = 0.75  // a title search is the same series from this similarity on

        val ORDENES = mapOf("score" to "SCORE_DESC", "popularity" to "POPULARITY_DESC", "trending" to "TRENDING_DESC")
        val PAISES = mapOf("all" to null, "manga" to "JP", "manhwa" to "KR", "manhua" to "CN")
        /** AniList's isAdult flag (explicit works). */
        val ADULTO = mapOf("no" to "false", "only" to "true", "all" to null)
        const val ETIQUETA_BL = "Boys' Love"
        const val ETIQUETA_GL = "Yuri"
        const val RANGO_MINIMO = 60  // below this relevance a BL/GL tag is just a side element
        /** Applied by AniList itself, so every page is full and the ranks are real. */
        val ROMANCE = mapOf(
            "all" to "",
            "bl" to ", tag_in: [\"$ETIQUETA_BL\"], minimumTagRank: $RANGO_MINIMO",
            "gl" to ", tag_in: [\"$ETIQUETA_GL\"], minimumTagRank: $RANGO_MINIMO",
            // Excluding works with AniList's default tag threshold; combined with minimumTagRank it lets BL through
            "none" to ", tag_not_in: [\"$ETIQUETA_BL\", \"$ETIQUETA_GL\"]",
        )
        val NOMBRES_PAIS = mapOf("JP" to "Manga", "KR" to "Manhwa", "CN" to "Manhua", "TW" to "Manhua")
        private val PAGINAS_ROMANCE = mapOf("bl" to (ETIQUETA_BL to 8), "gl" to (ETIQUETA_GL to 4))

        /** Genre names the Spanish sources use -> AniList's (normalised: lowercase, no accents). */
        val GENEROS = mapOf(
            "accion" to "Action", "action" to "Action", "aventura" to "Adventure", "adventure" to "Adventure",
            "comedia" to "Comedy", "comedy" to "Comedy", "drama" to "Drama", "ecchi" to "Ecchi",
            "fantasia" to "Fantasy", "fantasy" to "Fantasy", "terror" to "Horror", "horror" to "Horror",
            "misterio" to "Mystery", "mystery" to "Mystery", "psicologico" to "Psychological", "psychological" to "Psychological",
            "romance" to "Romance", "ciencia ficcion" to "Sci-Fi", "sci-fi" to "Sci-Fi", "sci fi" to "Sci-Fi",
            "recuentos de la vida" to "Slice of Life", "vida cotidiana" to "Slice of Life", "slice of life" to "Slice of Life",
            "deportes" to "Sports", "deporte" to "Sports", "sports" to "Sports", "sobrenatural" to "Supernatural",
            "supernatural" to "Supernatural", "suspenso" to "Thriller", "suspense" to "Thriller", "thriller" to "Thriller",
            "mecha" to "Mecha", "musica" to "Music", "music" to "Music",
        )

        /** The source's genres AniList knows, at most two ("Acción", "Comedia" -> Action, Comedy). */
        fun generosAniList(generos: List<String>?): List<String> =
            generos.orEmpty().map { quitarAcentos(normalizar(it)) }.mapNotNull { GENEROS[it] }.distinct().take(2)

        /** Name of the recommendations cache file for a title. */
        fun claveRecomendaciones(titulo: String) = normalizar(titulo).replace(NO_ALFANUMERICO, "-").take(80)

        private val NO_ALFANUMERICO = Regex("[^a-z0-9]+")

        /** "Story & Art" -> "Historia y arte", "Original Creator" -> "Obra original"; null for other roles
         *  (translators, letterers, assistants…). */
        fun rolCreador(rol: String?): String? {
            val r = kaori.nucleo.texto.pliegue(rol ?: "")
            if (listOf("story", "art", "original").none { it in r }) return null
            if ("original" in r) return "Obra original"
            if ("story" in r && "art" in r) return "Historia y arte"
            return if ("story" in r) "Historia" else "Arte"
        }

        /** A Page answer whose lists are all empty ({"Page": {"media": []}}). */
        fun paginaVacia(datos: JsonElement?): Boolean {
            val pagina = (datos as? JsonObject)?.get("Page") as? JsonObject ?: return false
            val listas = pagina.values.filterIsInstance<JsonArray>()
            return listas.isNotEmpty() && listas.all { it.isEmpty() }
        }

        /** AniList's media as Kaori's entry (as JSON, exactly Kaori 1's dict). */
        fun entradaJson(media: JsonObject, puesto: Int): JsonObject {
            val titulo = media.objeto("title")
            val principal = titulo?.texto("english")?.takeIf { it.isNotEmpty() } ?: titulo?.texto("romaji")?.takeIf { it.isNotEmpty() } ?: ""
            val candidatos = listOf(principal, titulo?.texto("romaji")) + media.textos("synonyms")
            val etiquetas = (media["tags"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
            fun etiqueta(nombre: String) = etiquetas.any {
                it.texto("name") == nombre && ((it["rank"] as? JsonPrimitive)?.intOrNull ?: 0) >= RANGO_MINIMO
            }
            return buildJsonObject {
                put("id", media.getValue("id"))
                put("rank", puesto)
                put("title", principal)
                put("search_titles", JsonArray(candidatos.filterNotNull().filter { it.isNotEmpty() }.distinct().map(::JsonPrimitive)))
                put("score", media["averageScore"] ?: JsonNull)
                put("popularity", media["popularity"] ?: JsonNull)
                put("kind", NOMBRES_PAIS[media.texto("countryOfOrigin")] ?: "Manga")
                put("adult", media.verdadero("isAdult"))
                put("bl", etiqueta(ETIQUETA_BL))
                put("gl", etiqueta(ETIQUETA_GL))
                put("genres", media["genres"] ?: JsonArray(emptyList()))
                put("cover_url", media.objeto("coverImage")?.let { it["large"] ?: JsonPrimitive("") } ?: JsonPrimitive(""))
            }
        }

        private val lector = Json { ignoreUnknownKeys = true }
        fun entrada(media: JsonObject, puesto: Int): EntradaAniList =
            lector.decodeFromJsonElement(EntradaAniList.serializer(), entradaJson(media, puesto))

        private fun consultaRanking(conPais: Boolean, adulto: String?, romance: String) = """
query (${'$'}page: Int, ${'$'}perPage: Int, ${'$'}sort: [MediaSort]${if (conPais) ", \$country: CountryCode" else ""}) {
  Page(page: ${'$'}page, perPage: ${'$'}perPage) {
    pageInfo { hasNextPage }
    media(type: MANGA, sort: ${'$'}sort${if (conPais) ", countryOfOrigin: \$country" else ""}${adulto?.let { ", isAdult: $it" } ?: ""}$romance, format_not: NOVEL) {
      id
      title { romaji english }
      synonyms
      averageScore
      popularity
      countryOfOrigin
      isAdult
      genres
      tags { name rank }
      coverImage { large }
    }
  }
}
"""
    }
}

internal fun JsonObject.objeto(clave: String) = get(clave) as? JsonObject
internal fun JsonObject.lista(clave: String) = get(clave) as? JsonArray
internal fun JsonObject.texto(clave: String) = (get(clave) as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull
internal fun JsonObject.textos(clave: String) = lista(clave).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
internal fun JsonObject.verdadero(clave: String) = (get(clave) as? JsonPrimitive)?.booleanOrNull ?: false
