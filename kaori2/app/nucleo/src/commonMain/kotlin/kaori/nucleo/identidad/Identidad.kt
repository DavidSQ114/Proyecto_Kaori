package kaori.nucleo.identidad

import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kaori.nucleo.almacen.Almacen
import kaori.nucleo.anilist.CONSULTA_PERSONAJES
import kaori.nucleo.anilist.CONSULTA_POR_TITULO
import kaori.nucleo.red.ColaAniList
import kaori.nucleo.red.Reloj
import kaori.nucleo.red.RelojSistema
import kaori.nucleo.red.clienteServicio
import kaori.nucleo.texto.pliegue
import kaori.nucleo.texto.quitarAcentos
import kaori.nucleo.texto.redondear2
import kaori.nucleo.texto.regexUnicode
import kaori.nucleo.texto.similitudSinOrden
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/** What a series is: its AniList and MangaUpdates ids (Kaori 1's identity.json entries, same keys). */
@Serializable
data class Identificacion(
    val checked: Double = 0.0,
    val version: Int? = null,
    @kotlinx.serialization.SerialName("anilist_id") val anilistId: Int? = null,
    @kotlinx.serialization.SerialName("mu_id") val muId: Long? = null,
    @kotlinx.serialization.SerialName("mu_url") val muUrl: String? = null,
    val title: String? = null,
    /** mangaupdates / personajes / manual */
    val method: String? = null,
) {
    val encontrada get() = anilistId != null || muId != null
}

/** A MangaUpdates match: its id, address, name and type (Manhwa, Manga…). */
data class SerieMangaUpdates(val id: Long, val url: String?, val titulo: String, val tipo: String?)

/**
 * Which real series a manga from a source is, whatever the scan called it (Kaori 1's integrations/identity.py).
 * Spanish scans rename series freely ("Ricky ricon coreano" is Reborn Rich), so, in order of reliability:
 * 1. MangaUpdates title search (it keeps many alternative names, Spanish scan titles too), also with the
 *    "Alternative: …" names some synopses carry;
 * 2. character names from the synopsis ("Jin Dojun") looked up in AniList's characters.
 * Cached per manga in identity.json (misses retried after a week).
 */
class Identidad(
    private val cola: ColaAniList,
    private val cache: Almacen?,
    http: HttpClient? = null,
    private val reloj: Reloj = RelojSistema,
    private val urlMangaUpdates: String = "https://api.mangaupdates.com/v1",
) {
    private val http = clienteServicio(http, 20)
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private val serializador = MapSerializer(String.serializer(), Identificacion.serializer())
    private val conocidas: MutableMap<String, Identificacion> = cache?.leer(ARCHIVO, serializador)?.toMutableMap() ?: mutableMapOf()
    private val cerrojoMu = Mutex()
    private var ultimaMu: Long? = null
    private val enCurso = HashMap<Int, CompletableDeferred<Identificacion?>>()
    private val cerrojoEnCurso = Mutex()

    /** Failed requests: a miss after errors isn't a real miss (and isn't remembered). */
    var errores = 0
        private set

    /** The cached identity, if a lookup already found one. */
    fun conocida(mangaId: Int): Identificacion? = conocidas[mangaId.toString()]?.takeIf { it.encontrada }

    /** The series' identity or null. Concurrent calls for one manga share the lookup. */
    suspend fun identificar(mangaId: Int, titulo: String, descripcion: String): Identificacion? {
        conocidas[mangaId.toString()]?.let { e ->
            val vigente = e.anilistId != null || (e.version == VERSION && (e.muId != null ||
                reloj.epochMs() / 1000.0 - e.checked < REINTENTAR_FALLO))
            if (vigente) return e.takeIf { it.encontrada }
        }
        var propia = false
        val promesa = cerrojoEnCurso.withLock {
            enCurso.getOrPut(mangaId) { propia = true; CompletableDeferred() }
        }
        if (propia) {
            try {
                promesa.complete(buscar(mangaId, titulo, descripcion))
            } catch (e: Throwable) {
                promesa.completeExceptionally(e)
            } finally {
                cerrojoEnCurso.withLock { enCurso.remove(mangaId) }
            }
        }
        return promesa.await()
    }

    /** Set by hand (the user picked the series in AniList). */
    fun vincular(mangaId: Int, anilistId: Int, titulo: String) {
        conocidas[mangaId.toString()] = Identificacion(reloj.epochMs() / 1000.0, null, anilistId, null, null, titulo, "manual")
        guardar()
    }

    private suspend fun buscar(mangaId: Int, titulo: String, descripcion: String): Identificacion? {
        val erroresAntes = errores
        var hallada: Hallazgo? = null
        for (candidato in listOf(titulo) + titulosAlternativos(descripcion)) {
            hallada = porMangaUpdates(candidato)
            if (hallada != null) break
        }
        if (hallada == null) hallada = porPersonajes(descripcion)
        if (hallada != null && hallada.anilistId == null) {
            // MangaUpdates' name isn't always AniList's ("Private Debtors"): the synopsis' alternative names
            // too, the original one (사채지간) first, the least ambiguous
            val alternativos = titulosAlternativos(descripcion)
            val candidatos = (alternativos.filter(::esNativo) + hallada.titulo + hallada.nombres + alternativos).distinct()
            for (candidato in candidatos) {
                hallada.anilistId = anilistPara(candidato)
                if (hallada.anilistId != null) break
            }
        }
        if (hallada != null && hallada.muId == null) {
            val mu = porMangaUpdates(hallada.titulo, estricto = true)
            hallada.muId = mu?.muId
            hallada.muUrl = mu?.muUrl
        }
        val resultado = hallada?.let { Identificacion(0.0, null, it.anilistId, it.muId, it.muUrl, it.titulo, it.metodo) }
        if (errores > erroresAntes && resultado?.anilistId == null) {
            // The services failed (offline, rate limit): use what was found, but look again next time
            return resultado
        }
        val entrada = (resultado ?: Identificacion()).copy(checked = reloj.epochMs() / 1000.0, version = VERSION)
        conocidas[mangaId.toString()] = entrada
        guardar()
        return entrada.takeIf { resultado != null }
    }

    private class Hallazgo(
        var anilistId: Int? = null,
        var muId: Long? = null,
        var muUrl: String? = null,
        val titulo: String,
        val nombres: List<String> = emptyList(),
        val metodo: String,
    )

    // --- Requests ---

    private suspend fun pedirMu(peticion: suspend HttpClient.() -> HttpResponse): JsonElement {
        val respuesta = cerrojoMu.withLock {
            ultimaMu?.let { val espera = it + PAUSA_MS - reloj.monotonicoMs(); if (espera > 0) delay(espera) }
            try {
                http.peticion()
            } catch (e: Exception) {
                errores++
                throw e
            } finally {
                ultimaMu = reloj.monotonicoMs()
            }
        }
        if (respuesta.status.value != 200) {
            errores++
            throw IllegalStateException("MangaUpdates respondió ${respuesta.status.value}")
        }
        return json.parseToJsonElement(respuesta.bodyAsText())
    }

    private suspend fun pedirAniList(consulta: String, busqueda: String): JsonObject {
        val r = cola.post(buildJsonObject {
            put("query", consulta)
            put("variables", buildJsonObject { put("search", busqueda) })
        })
        if (r.estado != 200) {
            errores++
            throw IllegalStateException("AniList respondió ${r.estado}")
        }
        return r.json().jsonObject.getValue("data").jsonObject
    }

    /** Every MangaUpdates series whose name matches, best first. Short names are ambiguous: "Set Up" is a
     *  series and so is "Set Up (Kim Mundo)" (the author in brackets), the manhwa. */
    suspend fun coincidenciasMangaUpdates(titulo: String): List<SerieMangaUpdates> {
        val datos = pedirMu {
            post("$urlMangaUpdates/series/search") {
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject { put("search", titulo); put("perpage", 8) }.toString())
            }
        }.jsonObject
        val necesaria = if (titulo.codePointCount() < TITULO_CORTO) MINIMA_CORTO else MINIMA_TITULO
        val coincidencias = mutableListOf<Pair<Double, JsonObject>>()
        for (h in (datos["results"] as? JsonArray).orEmpty()) {
            val hit = h.jsonObject
            val registro = hit.getValue("record").jsonObject
            val nombres = listOf(hit.cadena("hit_title").orEmpty(), registro.cadena("title").orEmpty())
            val todos = nombres + nombres.map { it.replace(ENTRE_PARENTESIS, "") }
            val validos = todos.filter { it.isNotEmpty() }
            if (validos.isEmpty()) throw IllegalStateException("MangaUpdates: resultado sin nombre")  // Python's max() of nothing
            val puntaje = validos.maxOf { similitudSinOrden(titulo, it) }
            if (puntaje >= necesaria) coincidencias += puntaje to registro
        }
        // Same name, same score: the manhwa first (what the Spanish scans publish most)
        return coincidencias.sortedWith(compareBy({ -redondear2(it.first) }, { it.second.cadena("type") != "Manhwa" }))
            .map { (_, r) -> SerieMangaUpdates(r.getValue("series_id").jsonPrimitive().content.toLong(), r.cadena("url"), r.cadena("title").orEmpty(), r.cadena("type")) }
    }

    /** The other names MangaUpdates lists for a series ("associated"). */
    suspend fun nombresAsociados(serie: Long): List<String> =
        (pedirMu { get("$urlMangaUpdates/series/$serie") }.jsonObject["associated"] as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonObject)?.cadena("title")?.takeIf { t -> t.isNotEmpty() } }

    private suspend fun porMangaUpdates(titulo: String, estricto: Boolean = false): Hallazgo? {
        val coincidencias = try {
            coincidenciasMangaUpdates(titulo)
        } catch (e: Exception) {
            return null
        }
        val r = coincidencias.firstOrNull() ?: return null
        return Hallazgo(muId = r.id, muUrl = r.url, titulo = r.titulo, nombres = listOf(r.titulo), metodo = "mangaupdates")
    }

    /** Público para nombres alternativos: la mejor coincidencia de MangaUpdates (o null). */
    suspend fun mejorMangaUpdates(titulo: String): SerieMangaUpdates? =
        try { coincidenciasMangaUpdates(titulo).firstOrNull() } catch (e: Exception) { null }

    private suspend fun porPersonajes(descripcion: String): Hallazgo? {
        val votos = LinkedHashMap<Int, Pair<Int, String?>>()
        for (nombre in nombresPersonajes(descripcion)) {
            val datos = try {
                pedirAniList(CONSULTA_PERSONAJES, nombre)
            } catch (e: Exception) {
                continue
            }
            for (p in datos.getValue("Page").jsonObject.getValue("characters").jsonArray) {
                val personaje = p.jsonObject
                val n = personaje.getValue("name").jsonObject
                val nombres = listOf(n.cadena("full")) + (n["alternative"] as? JsonArray).orEmpty().map { (it as? JsonPrimitive)?.contentOrNull }
                if (nombres.none { it != null && it.isNotEmpty() && aplastar(it) == aplastar(nombre) }) continue
                for (m in personaje.getValue("media").jsonObject.getValue("nodes").jsonArray) {
                    val media = m.jsonObject
                    val id = (media["id"] as? JsonPrimitive)?.intOrNull ?: continue
                    val t = media["title"] as? JsonObject
                    val titulo = t?.cadena("english")?.takeIf { it.isNotEmpty() } ?: t?.cadena("romaji")
                    val (cuenta, tituloPrevio) = votos[id] ?: (0 to titulo)
                    votos[id] = cuenta + 1 to tituloPrevio
                }
                break  // the first exact character is the one
            }
        }
        val (id, voto) = votos.entries.maxByOrNull { it.value.first }?.toPair() ?: return null
        return Hallazgo(anilistId = id, titulo = voto.second.orEmpty(), metodo = "personajes")
    }

    private suspend fun anilistPara(titulo: String): Int? {
        val datos = try {
            pedirAniList(CONSULTA_POR_TITULO, titulo)
        } catch (e: Exception) {
            return null
        }
        for (m in datos.getValue("Page").jsonObject.getValue("media").jsonArray) {
            val media = m.jsonObject
            val t = media["title"] as? JsonObject
            val titulos = listOf("english", "romaji", "native").map { t?.cadena(it) } +
                (media["synonyms"] as? JsonArray).orEmpty().map { (it as? JsonPrimitive)?.contentOrNull }
            if (titulos.any { it != null && it.isNotEmpty() && similitudSinOrden(titulo, it) >= MINIMA_TITULO }) {
                return (media["id"] as? JsonPrimitive)?.intOrNull
            }
        }
        return null
    }

    private fun guardar() = cache?.escribir(ARCHIVO, serializador, conocidas)

    companion object {
        const val ARCHIVO = "identity.json"
        const val MINIMA_TITULO = 0.86
        const val MINIMA_CORTO = 0.95  // titles under 20 letters: "Electricidad" is not "Bielectricidad"
        const val TITULO_CORTO = 20
        const val REINTENTAR_FALLO = 7 * 86400.0
        const val VERSION = 2  // a better lookup retries what the last one missed (2: AniList by alternative names)
        const val PAUSA_MS = 700L  // between requests to MangaUpdates (it rate-limits)

        private val ENTRE_PARENTESIS = Regex("\\s*\\(.*?\\)")
        val LINEA_ALTERNATIVOS = regexUnicode(
            "(?:alternativ[eo]s?(?:\\s+(?:names?|titles?|nombres?|t[ií]tulos?))?|" +
                "nombres? alternativos?|otros nombres|t[ií]tulos? alternativos?|also known as|aka)" +
                "\\s*[:：]\\s*(.+)",
        )
        val NOMBRE = regexUnicode("\\b([A-ZÁÉÍÓÚÑ][a-záéíóúñ]+(?:[\\s-][A-ZÁÉÍÓÚÑ]?[a-záéíóúñ]+){1,2})\\b", ignorarMayusculas = false)
        val NO_NOMBRES = ("el la los las un una pero cuando sin con para por que qué su sus este esta ese esa del al y en de " +
            "es lo le se si mi tu yo él ella hoy ahora después antes tras como cómo dónde quién así todo toda nada sólo solo grupo " +
            "academia imperio reino ciudad mundo torre casa familia corea japón seúl").split(" ").toSet()
        private val SEPARADORES = Regex("[,;/|]| - ")
        private val ESPACIO_O_GUION = regexUnicode("[\\s-]", ignorarMayusculas = false)
        private val LETRAS = Regex("[a-z]+")

        /** Name for comparing people: no accents, case, hyphens or spaces, words sorted ("Do-Jun Jin" = "Jin Dojun"). */
        fun aplastar(nombre: String?): String =
            LETRAS.findAll(pliegue(quitarAcentos(nombre ?: "")).replace("-", "")).map { it.value }.sorted().joinToString("")

        fun titulosAlternativos(descripcion: String?): List<String> {
            val titulos = mutableListOf<String>()
            for (linea in LINEA_ALTERNATIVOS.findAll(descripcion ?: "")) {
                for (parte in linea.groupValues[1].split(SEPARADORES)) {
                    val p = parte.trim(' ', '.', '"', '\'', '«', '»')
                    if (p.codePointCount() in 3..120) titulos += p
                }
            }
            return titulos
        }

        /** Written in Korean, Japanese or Chinese: the series' original title. */
        fun esNativo(nombre: String) = nombre.any { it in '぀'..'ヿ' || it in '㐀'..'鿿' || it in '가'..'힯' }

        fun nombresPersonajes(descripcion: String?): List<String> =
            NOMBRE.findAll(descripcion ?: "").map { it.groupValues[1] }
                .filter { nombre -> nombre.split(ESPACIO_O_GUION).none { pliegue(it) in NO_NOMBRES } }
                .distinct().take(5).toList()
    }
}

/** Python's len(): code points, not UTF-16 units. */
internal fun String.codePointCount(): Int = count { !it.isLowSurrogate() }

internal fun JsonObject.cadena(clave: String) = (get(clave) as? JsonPrimitive)?.contentOrNull
internal fun JsonElement.jsonPrimitive() = this as JsonPrimitive
