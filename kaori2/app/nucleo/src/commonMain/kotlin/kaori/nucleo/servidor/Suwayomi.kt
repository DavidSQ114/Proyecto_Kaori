package kaori.nucleo.servidor

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kaori.nucleo.modelos.Capitulo
import kaori.nucleo.modelos.CapituloCalendario
import kaori.nucleo.modelos.ConexionCapitulos
import kaori.nucleo.modelos.EstadoDescargas
import kaori.nucleo.modelos.Extension
import kaori.nucleo.modelos.Filtro
import kaori.nucleo.modelos.Fuente
import kaori.nucleo.modelos.Manga
import kaori.nucleo.modelos.PaginaFuente
import kaori.nucleo.modelos.PaginasCapitulo
import kaori.nucleo.modelos.PreferenciaFuente
import kaori.nucleo.modelos.SerieCalendario
import kaori.nucleo.modelos.SerieDescargada
import kaori.nucleo.modelos.TipoListado
import kaori.nucleo.texto.pliegue
import kaori.nucleo.texto.regexUnicode
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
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
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** The server answered with an error (a site down, Cloudflare, no chapters…). The text is the server's,
 *  so the screens can recognise the cases as Kaori 1 does ("Cloudflare", "timeout", "No chapters found"). */
class ErrorServidor(mensaje: String) : Exception(mensaje)

/** Source settings that hide adult series (see [Suwayomi.desbloquearAdulto]). */
private val PREF_CLASIFICACION = regexUnicode("content.?rating|clasificaci[oó]n de contenido")
private val PREF_ADULTOS = regexUnicode("nsfw|\\+18|adult|er[oó]tic|hentai|madur")
private val PREF_OCULTAR = regexUnicode("ocultar|hide|esconder|block|bloquear")
// Some sources hide adult series from searches unless their own filter says otherwise (LectorXD's
// "Contenido +18" starts at "Solo general"): searches pick the option that includes everything
private val FILTRO_ADULTOS = regexUnicode("\\+?18|adult|nsfw|er[oó]tic|madur|mature|hentai|smut")
private val OPCION_TODO = regexUnicode("^\\s*(todo|todos|all|ambos|both|any|cualquiera|incluir|mostrar todo|show all)\\s*$")

/** What a series whose source is no longer installed shows as its source. */
const val FUENTE_QUITADA = "Fuente ya no instalada"

/** Kaori's connection to its Suwayomi server (GraphQL at /api/graphql), as Kaori 1's integrations/suwayomi.py. */
class Suwayomi(
    val base: String = "http://127.0.0.1:4567",
    http: HttpClient? = null,
) {
    private val http = (http ?: HttpClient()).config {
        // A slow source (Ikigai listing 200+ chapters) needs more than the usual 10 s
        install(HttpTimeout) { requestTimeoutMillis = 60_000 }
    }
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }
    private val filtrosBusqueda = HashMap<String, JsonArray>()
    private val cerrojoFiltros = Mutex()

    /** "/api/v1/manga/1/thumbnail" -> "http://127.0.0.1:4567/api/v1/manga/1/thumbnail". */
    fun url(ruta: String?): String? = when {
        ruta.isNullOrBlank() -> null
        ruta.startsWith("http://") || ruta.startsWith("https://") -> ruta
        else -> base.trimEnd('/') + "/" + ruta.trimStart('/')
    }

    suspend fun consulta(texto: String, variables: JsonObject = JsonObject(emptyMap())): JsonObject {
        val cuerpo = buildJsonObject {
            put("query", texto)
            put("variables", variables)
        }
        val respuesta = http.post(base.trimEnd('/') + "/api/graphql") {
            contentType(ContentType.Application.Json)
            setBody(cuerpo.toString())
        }.bodyAsText()
        val resultado = json.parseToJsonElement(respuesta).jsonObject
        val errores = resultado["errors"] as? JsonArray
        if (!errores.isNullOrEmpty()) {
            val mensaje = errores.joinToString(" | ") {
                (it as? JsonObject)?.get("message")?.jsonPrimitive?.contentOrNull ?: it.toString()
            }
            throw ErrorServidor(mensaje)
        }
        return resultado["data"]?.jsonObject ?: throw ErrorServidor("El servidor no devolvió datos")
    }

    private fun vars(bloque: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit) = buildJsonObject(bloque)

    /** A page (or any file the server gives) as it comes: to measure image quality. */
    suspend fun bytes(direccion: String): ByteArray {
        val r = http.get(url(direccion) ?: direccion)
        if (r.status.value !in 200..299) throw ErrorServidor("La fuente respondió ${r.status.value}")
        return r.bodyAsBytes()
    }

    private fun manga(nodo: JsonElement): Manga {
        val m = json.decodeFromJsonElement(Manga.serializer(), nodo)
        return m.copy(portada = url(m.portada))
    }

    private fun capitulos(nodos: JsonElement?): List<Capitulo> =
        nodos?.let { json.decodeFromJsonElement(ListSerializer(Capitulo.serializer()), it) }.orEmpty()

    // --- Series ---

    suspend fun biblioteca(): List<Manga> =
        consulta(Consultas.BIBLIOTECA).obj("mangas").arr("nodes").map(::manga)

    /** The series with its chapters, asked to its site (the server saves both). */
    suspend fun manga(id: Int): Manga {
        val datos = consulta(Consultas.MANGA, vars { put("id", id) }).obj("fetchMangaAndChapters")
        val serie = manga(datos.getValue("manga"))
        val lista = capitulos(datos["chapters"])
        return serie.copy(conexionCapitulos = ConexionCapitulos(lista, lista.size))
    }

    /** The series and its chapters as the server last saw them, without asking the site (no internet,
     *  site down). Null if the server never loaded its chapters. */
    suspend fun mangaGuardada(id: Int): Manga? = mangaBD(id)?.takeIf { it.capitulos.isNotEmpty() }

    /** The series as the server's database has it (its chapters may be none yet). Null if unknown. */
    suspend fun mangaBD(id: Int): Manga? {
        val nodo = consulta(Consultas.MANGA_GUARDADA, vars { put("id", id) })["manga"] as? JsonObject ?: return null
        val serie = manga(nodo)
        return serie.copy(conexionCapitulos = ConexionCapitulos(serie.capitulos, serie.capitulos.size))
    }

    /** The chapters the server has saved (no request to the site). */
    suspend fun capitulosGuardados(mangaId: Int): ConexionCapitulos =
        json.decodeFromJsonElement(
            ConexionCapitulos.serializer(),
            consulta(Consultas.CAPITULOS, vars { put("mangaId", mangaId) }).getValue("chapters"),
        )

    suspend fun capitulosDescargados(): List<SerieDescargada> {
        val porSerie = LinkedHashMap<Int, Triple<String, String, MutableList<Capitulo>>>()
        for (nodo in consulta(Consultas.CAPITULOS_DESCARGADOS).obj("chapters").arr("nodes")) {
            val o = nodo.jsonObject
            val m = o["manga"]?.jsonObject ?: continue
            val id = m.getValue("id").jsonPrimitive.int
            val entrada = porSerie.getOrPut(id) {
                Triple(
                    m.texto("title").orEmpty(),
                    nombreFuente(m),
                    mutableListOf(),
                )
            }
            entrada.third += json.decodeFromJsonElement(Capitulo.serializer(), JsonObject(o - "manga"))
        }
        return porSerie.map { (id, t) ->
            SerieDescargada(id, t.first, t.second, t.third.sortedWith(compareBy({ it.numero }, { it.orden })))
        }.sortedBy { pliegue(it.titulo) }
    }

    suspend fun datosCalendario(ids: List<Int>): List<SerieCalendario> {
        if (ids.isEmpty()) return emptyList()
        val nodos = consulta(Consultas.CALENDARIO, vars { put("ids", buildJsonArray { ids.forEach { add(JsonPrimitive(it)) } }) })
            .obj("mangas").arr("nodes")
        // One odd series (a source no longer installed…) must not leave the whole Calendario empty
        return nodos.mapNotNull { nodo -> runCatching {
            val o = nodo.jsonObject
            SerieCalendario(
                id = o.getValue("id").jsonPrimitive.int,
                titulo = o.texto("title").orEmpty(),
                estado = o.texto("status").orEmpty(),
                portada = url(o.texto("thumbnailUrl")),
                fuente = nombreFuente(o),
                capitulos = o.obj("chapters").arr("nodes").map {
                    val c = it.jsonObject
                    CapituloCalendario(
                        c["chapterNumber"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull() ?: 0.0,
                        c.texto("uploadDate").orEmpty(),
                        c.texto("fetchedAt").orEmpty(),
                    )
                },
            )
        }.onFailure { println("[calendario] serie saltada (${nodo}): $it".take(400)) }.getOrNull() }
    }

    /** The source's name, or a note when the series' source is gone (its extension was removed, or an update gave it
     *  a new id: Aedex 1.6.81 did): the server then answers `source: null`. */
    private fun nombreFuente(o: JsonObject): String =
        (o["source"] as? JsonObject)?.texto("displayName")?.replace(" (ES)", "") ?: FUENTE_QUITADA

    suspend fun ponerEnBiblioteca(id: Int, enBiblioteca: Boolean): Manga =
        manga(consulta(Consultas.EN_BIBLIOTECA, vars { put("id", id); put("inLibrary", enBiblioteca) }).obj("updateManga").getValue("manga"))

    suspend fun descripciones(ids: List<Int>): Map<Int, String> {
        if (ids.isEmpty()) return emptyMap()
        return consulta(Consultas.DESCRIPCIONES, vars { put("ids", enteros(ids)) }).obj("mangas").arr("nodes")
            .associate { it.jsonObject.getValue("id").jsonPrimitive.int to it.jsonObject.texto("description").orEmpty() }
    }

    /** Which source each series comes from (server database, no network). */
    suspend fun fuentesDeMangas(ids: List<Int>): Map<Int, String> {
        if (ids.isEmpty()) return emptyMap()
        return consulta(Consultas.FUENTES_DE_MANGAS, vars { put("ids", enteros(ids)) }).obj("mangas").arr("nodes")
            .associate { it.jsonObject.getValue("id").jsonPrimitive.int to it.jsonObject.texto("sourceId").orEmpty() }
    }

    /** Title, genres and source of these series as the server has them (no request to the sites). */
    suspend fun mangasPorId(ids: List<Int>): List<Manga> {
        if (ids.isEmpty()) return emptyList()
        return consulta(Consultas.MANGAS_POR_ID, vars { put("ids", enteros(ids)) }).obj("mangas").arr("nodes").map(::manga)
    }

    /** {id, name, displayName} of a series' source. */
    suspend fun fuenteDeManga(id: Int): JsonObject? =
        (consulta(Consultas.FUENTE_DE_MANGA, vars { put("id", id) })["manga"] as? JsonObject)?.get("source") as? JsonObject

    /** Every series the server knows with its genres: (source id, genres). For the +18 statistics. */
    suspend fun generosPorFuente(): List<Pair<String, List<String>>> =
        consulta(Consultas.GENEROS).obj("mangas").arr("nodes").map {
            val o = it.jsonObject
            o.texto("sourceId").orEmpty() to o.lista("genre")
        }

    /** Every series the server knows: (title, genres). For learning BL/GL titles. */
    suspend fun titulosYGeneros(): List<Pair<String, List<String>>> =
        consulta(Consultas.TITULOS_Y_GENEROS).obj("mangas").arr("nodes").map {
            val o = it.jsonObject
            o.texto("title").orEmpty() to o.lista("genre")
        }

    /** Asks the series' site for its genres (the server keeps them). Note: like Kaori 1, this marks the
     *  series as loaded without its chapters; the series page asks for them when there are none. */
    suspend fun generosDe(mangaId: Int): List<String> =
        ((consulta(Consultas.GENEROS_DE, vars { put("id", mangaId) })["fetchManga"] as? JsonObject)
            ?.get("manga") as? JsonObject)?.lista("genre").orEmpty()

    // --- Sources ---

    suspend fun fuentes(): List<Fuente> =
        consulta(Consultas.FUENTES).obj("sources").arr("nodes")
            .map { json.decodeFromJsonElement(Fuente.serializer(), it) }
            .map { it.copy(icono = url(it.icono)) }

    /** The languages chosen in Explorar (kept on the server, like Kaori 1); null if never chosen. */
    suspend fun idiomasExplorar(): List<String>? =
        metasGlobales()[CLAVE_IDIOMAS]?.let { runCatching { json.decodeFromString(ListSerializer(String.serializer()), it) }.getOrNull() }

    suspend fun ponerIdiomasExplorar(idiomas: List<String>) =
        ponerMetaGlobal(CLAVE_IDIOMAS, json.encodeToString(ListSerializer(String.serializer()), idiomas))

    /** One page of a source. Searches get the source's adult filter opened (see [filtrosBusqueda]). */
    suspend fun paginaFuente(
        fuenteId: String,
        tipo: TipoListado = TipoListado.POPULAR,
        pagina: Int = 1,
        texto: String? = null,
        filtros: JsonArray? = null,
    ): PaginaFuente {
        val cambios = if (tipo == TipoListado.SEARCH && filtros.isNullOrEmpty()) filtrosBusqueda(fuenteId) else filtros
        val datos = consulta(Consultas.PAGINA_FUENTE, vars {
            put("source", fuenteId)
            put("type", tipo.name)
            put("page", pagina)
            put("query", texto)
            put("filters", if (cambios.isNullOrEmpty()) JsonNull else cambios)
        }).obj("fetchSourceManga")
        return PaginaFuente(
            mangas = datos.arr("mangas").map(::manga),
            hayMas = datos["hasNextPage"]?.jsonPrimitive?.booleanOrNull ?: false,
        )
    }

    suspend fun filtrosFuente(fuenteId: String): List<Filtro> =
        consulta(Consultas.FILTROS_FUENTE, vars { put("id", fuenteId) }).obj("source").arr("filters").map(::filtro)

    private fun filtro(nodo: JsonElement): Filtro {
        val o = nodo.jsonObject
        // Each filter type has its own default field (aliased in the query): checkBoxDefault, selectDefault…
        val defecto = o.entries.firstOrNull { it.key.endsWith("Default") }?.value
        return Filtro(
            tipo = o.texto("type").orEmpty(),
            nombre = o.texto("name").orEmpty(),
            defecto = defecto,
            valores = o.lista("values"),
            hijos = (o["filters"] as? JsonArray)?.map(::filtro).orEmpty(),
        )
    }

    /** Filter changes every search of this source needs: its adult-content filter set to the option that
     *  includes everything, when it starts out excluding it. Worked out once per source. */
    suspend fun filtrosBusqueda(fuenteId: String): JsonArray? {
        cerrojoFiltros.withLock { filtrosBusqueda[fuenteId] }?.let { return it.takeIf { it.isNotEmpty() } }
        val cambios = try {
            buildJsonArray {
                filtrosFuente(fuenteId).forEachIndexed { posicion, f ->
                    if (f.tipo != "SelectFilter" || f.valores.isEmpty() || !FILTRO_ADULTOS.containsMatchIn(f.nombre)) return@forEachIndexed
                    val defecto = (f.defecto as? JsonPrimitive)?.intOrNull ?: 0
                    if (defecto < f.valores.size && OPCION_TODO.containsMatchIn(f.valores[defecto])) return@forEachIndexed
                    val incluyente = f.valores.indexOfFirst { OPCION_TODO.containsMatchIn(it) }
                    if (incluyente >= 0) add(buildJsonObject { put("position", posicion); put("selectState", incluyente) })
                }
            }
        } catch (e: Exception) {
            return null  // not remembered: try again next search
        }
        cerrojoFiltros.withLock { filtrosBusqueda[fuenteId] = cambios }
        return cambios.takeIf { it.isNotEmpty() }
    }

    suspend fun preferenciasFuente(fuenteId: String): List<PreferenciaFuente> =
        consulta(Consultas.PREFERENCIAS_FUENTE, vars { put("id", fuenteId) }).obj("source").arr("preferences")
            .mapIndexed { posicion, nodo ->
                val o = nodo.jsonObject
                val valor = listOf("switchValue", "checkValue", "listValue", "textValue", "multiValue").firstNotNullOfOrNull { o[it] }
                    ?.takeIf { it !is JsonNull }
                val defecto = listOf("switchDefault", "checkDefault", "listDefault", "textDefault", "multiDefault").firstNotNullOfOrNull { o[it] }
                PreferenciaFuente(
                    tipo = o.texto("__typename").orEmpty(),
                    posicion = posicion,
                    clave = o.texto("key"),
                    titulo = o.texto("title").orEmpty(),
                    resumen = o.texto("summary").orEmpty(),
                    valor = valor ?: defecto,
                    entradas = o.lista("entries"),
                    valoresEntradas = o.lista("entryValues"),
                    visible = (o["visible"] as? JsonPrimitive)?.booleanOrNull ?: true,
                )
            }

    suspend fun cambiarPreferencia(fuenteId: String, posicion: Int, tipo: String, valor: JsonElement) {
        val campo = when (tipo) {
            "SwitchPreference" -> "switchState"
            "CheckBoxPreference" -> "checkBoxState"
            "ListPreference" -> "listState"
            "EditTextPreference" -> "editTextState"
            "MultiSelectListPreference" -> "multiSelectState"
            else -> throw IllegalArgumentException("Preferencia desconocida: $tipo")
        }
        consulta(Consultas.CAMBIAR_PREFERENCIA, vars {
            put("source", fuenteId)
            put("change", buildJsonObject { put("position", posicion); put(campo, valor) })
        })
    }

    /** Some extensions hide +18 series behind their own settings (Ikigai "Mostrar contenido NSFW", MangaDex
     *  "Clasificación de contenido" without Erótico/Pornográfico, MangaOni "Ocultar contenido +18"): turn
     *  everything on, so every source lists all its series and Kaori's own +18 setting decides what is seen.
     *  Returns what it changed, for the log. */
    suspend fun desbloquearAdulto(fuente: Fuente): List<String> {
        val cambios = mutableListOf<String>()
        for (pref in preferenciasFuente(fuente.id)) {
            val titulo = "${pref.titulo} ${pref.clave.orEmpty()}"
            if (pref.tipo == "MultiSelectListPreference" && PREF_CLASIFICACION.containsMatchIn(titulo)) {
                val todo = pref.valoresEntradas
                val actual = (pref.valor as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
                if (todo.isNotEmpty() && actual.toSet() != todo.toSet()) {
                    cambiarPreferencia(fuente.id, pref.posicion, pref.tipo, JsonArray(todo.map(::JsonPrimitive)))
                    cambios += "«${pref.titulo}» con todo el contenido"
                }
            } else if ((pref.tipo == "SwitchPreference" || pref.tipo == "CheckBoxPreference") && PREF_ADULTOS.containsMatchIn(titulo)) {
                val deseado = !PREF_OCULTAR.containsMatchIn(titulo)  // "mostrar +18" on, "ocultar +18" off
                if ((pref.valor as? JsonPrimitive)?.booleanOrNull != deseado) {
                    cambiarPreferencia(fuente.id, pref.posicion, pref.tipo, JsonPrimitive(deseado))
                    cambios += "«${pref.titulo}» = $deseado"
                }
            }
        }
        return cambios
    }

    // --- Extensions ---

    /** Asks the extension repositories again and lists everything (installed or not). */
    suspend fun extensiones(): List<Extension> =
        consulta(Consultas.EXTENSIONES).obj("fetchExtensions").arr("extensions")
            .map { json.decodeFromJsonElement(Extension.serializer(), it) }
            .map { it.copy(icono = url(it.icono)) }

    suspend fun cambiarExtension(paquete: String, instalar: Boolean = false, actualizar: Boolean = false, desinstalar: Boolean = false): Extension {
        val nodo = consulta(Consultas.CAMBIAR_EXTENSION, vars {
            put("pkgName", paquete)
            if (instalar) put("install", true)
            if (actualizar) put("update", true)
            if (desinstalar) put("uninstall", true)
        }).obj("updateExtension").getValue("extension")
        return json.decodeFromJsonElement(Extension.serializer(), nodo).let { it.copy(icono = url(it.icono)) }
    }

    // --- Reading ---

    suspend fun paginasCapitulo(capituloId: Int): PaginasCapitulo {
        val datos = consulta(Consultas.PAGINAS_CAPITULO, vars { put("chapterId", capituloId) }).obj("fetchChapterPages")
        val capitulo = datos.obj("chapter")
        val manga = capitulo.obj("manga")
        return PaginasCapitulo(
            urls = datos.lista("pages").mapNotNull { url(it) },
            paginas = capitulo["pageCount"]?.jsonPrimitive?.intOrNull ?: 0,
            descargado = capitulo["isDownloaded"]?.jsonPrimitive?.booleanOrNull ?: false,
            mangaId = manga.getValue("id").jsonPrimitive.int,
            descargasDeLaSerie = manga["downloadCount"]?.jsonPrimitive?.intOrNull ?: 0,
        )
    }

    /** Read / bookmarked / last page read of one chapter; returns it with the series' unread count. */
    suspend fun cambiarCapitulo(id: Int, leido: Boolean? = null, marcado: Boolean? = null, ultimaPagina: Int? = null): Pair<Capitulo, Int> {
        val nodo = consulta(Consultas.CAMBIAR_CAPITULO, vars {
            put("id", id)
            leido?.let { put("isRead", it) }
            marcado?.let { put("isBookmarked", it) }
            ultimaPagina?.let { put("lastPageRead", it) }
        }).obj("updateChapter").obj("chapter")
        val sinLeer = nodo.obj("manga")["unreadCount"]?.jsonPrimitive?.intOrNull ?: 0
        return json.decodeFromJsonElement(Capitulo.serializer(), JsonObject(nodo - "manga")) to sinLeer
    }

    /** Several chapters read / unread in one request. */
    suspend fun cambiarCapitulos(ids: List<Int>, leido: Boolean): List<Capitulo> {
        if (ids.isEmpty()) return emptyList()
        return capitulos(consulta(Consultas.CAMBIAR_CAPITULOS, vars { put("ids", enteros(ids)); put("isRead", leido) })
            .obj("updateChapters")["chapters"])
    }

    // --- Downloads ---

    suspend fun estadoDescargas(): EstadoDescargas =
        json.decodeFromJsonElement(EstadoDescargas.serializer(), consulta(Consultas.ESTADO_DESCARGAS).getValue("downloadStatus"))

    suspend fun encolar(capituloId: Int) { consulta(Consultas.ENCOLAR, vars { put("id", capituloId) }) }
    suspend fun encolarVarios(ids: List<Int>) { if (ids.isNotEmpty()) consulta(Consultas.ENCOLAR_VARIOS, vars { put("ids", enteros(ids)) }) }
    suspend fun quitarDeCola(capituloId: Int) { consulta(Consultas.QUITAR_DE_COLA, vars { put("id", capituloId) }) }
    suspend fun reordenar(capituloId: Int, posicion: Int) { consulta(Consultas.REORDENAR, vars { put("chapterId", capituloId); put("to", posicion) }) }
    suspend fun vaciarCola() { consulta(Consultas.VACIAR_COLA) }
    suspend fun iniciarDescargas() { consulta(Consultas.INICIAR_DESCARGAS) }
    suspend fun pararDescargas() { consulta(Consultas.PARAR_DESCARGAS) }

    /** Deletes a downloaded chapter from disk; returns how many downloads its series keeps. */
    suspend fun borrarDescarga(capituloId: Int): Int =
        consulta(Consultas.BORRAR_DESCARGA, vars { put("id", capituloId) }).obj("deleteDownloadedChapter").obj("chapters")
            .obj("manga")["downloadCount"]?.jsonPrimitive?.intOrNull ?: 0

    // --- Settings kept on the server ---

    suspend fun metasGlobales(): Map<String, String> = metas(consulta(Consultas.METAS_GLOBALES).obj("metas").arr("nodes"))

    /** The reader settings of one series: global ones overridden by the series' own. */
    suspend fun metasLector(mangaId: Int): Map<String, String> {
        val datos = consulta(Consultas.METAS_LECTOR, vars { put("id", mangaId) })
        return metas(datos.obj("metas").arr("nodes")) + metas(datos.obj("manga").arr("meta"))
    }

    suspend fun ponerMeta(mangaId: Int, clave: String, valorJson: String) {
        consulta(Consultas.PONER_META, vars { put("mangaId", mangaId); put("key", clave); put("value", valorJson) })
    }

    suspend fun ponerMetaGlobal(clave: String, valorJson: String) {
        consulta(Consultas.PONER_META_GLOBAL, vars { put("key", clave); put("value", valorJson) })
    }

    suspend fun ajustesServidor(): JsonObject = consulta(Consultas.AJUSTES_SERVIDOR).obj("settings")

    suspend fun cambiarAjustes(ajustes: JsonObject): JsonObject =
        consulta(Consultas.CAMBIAR_AJUSTES, vars { put("settings", ajustes) }).obj("setSettings").obj("settings")

    private fun metas(nodos: JsonArray) = nodos.associate {
        val o = it.jsonObject
        o.texto("key").orEmpty() to o.texto("value").orEmpty()
    }

    companion object {
        const val CLAVE_MODO_LECTURA = "webUI_readingMode"
        const val CLAVE_DIRECCION = "webUI_readingDirection"
        const val CLAVE_IDIOMAS = "webUI_browseLanguages"

        /** The sources Kaori shows: the chosen languages ("es" also takes "es-419"), plus the local source. */
        fun fuentesVisibles(todas: List<Fuente>, idiomas: List<String>): List<Fuente> =
            todas.filter { it.idioma in idiomas || it.idioma.substringBefore('-') in idiomas || it.id == Fuente.LOCAL }
    }
}

// --- Small JSON helpers ---

internal fun JsonObject.obj(clave: String): JsonObject = getValue(clave).jsonObject
internal fun JsonObject.arr(clave: String): JsonArray = (get(clave) as? JsonArray) ?: JsonArray(emptyList())
internal fun JsonObject.texto(clave: String): String? = (get(clave) as? JsonPrimitive)?.contentOrNull
internal fun JsonObject.lista(clave: String): List<String> =
    (get(clave) as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
private fun enteros(ids: List<Int>) = JsonArray(ids.map(::JsonPrimitive))
