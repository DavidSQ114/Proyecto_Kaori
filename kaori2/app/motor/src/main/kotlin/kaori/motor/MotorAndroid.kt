package kaori.motor

import android.app.Application
import android.content.Context
import android.webkit.WebSettings
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.source.ConfigurableSource
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.online.HttpSource
import kaori.nucleo.modelos.Capitulo
import kaori.nucleo.modelos.CapituloCalendario
import kaori.nucleo.modelos.ConexionCapitulos
import kaori.nucleo.modelos.EstadoDescargas
import kaori.nucleo.modelos.Extension
import kaori.nucleo.modelos.ExtensionBreve
import kaori.nucleo.modelos.FechaObtenido
import kaori.nucleo.modelos.FechaSubida
import kaori.nucleo.modelos.Filtro
import kaori.nucleo.modelos.Fuente
import kaori.nucleo.modelos.Manga
import kaori.nucleo.modelos.PaginaFuente
import kaori.nucleo.modelos.PaginasCapitulo
import kaori.nucleo.modelos.PreferenciaFuente
import kaori.nucleo.modelos.SerieCalendario
import kaori.nucleo.modelos.SerieDescargada
import kaori.nucleo.modelos.TipoListado
import kaori.nucleo.servidor.ErrorServidor
import kaori.nucleo.servidor.Servidor
import kaori.nucleo.servidor.FILTRO_ADULTOS
import kaori.nucleo.servidor.FUENTE_QUITADA
import kaori.nucleo.servidor.OPCION_TODO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import okhttp3.Request
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.addSingleton
import java.io.File
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap

/**
 * Kaori 2's engine on Android: what Kaori's Suwayomi server does on the PC, inside the app. The extensions are
 * Keiyoushi's (the same ones), run by the app itself ([Extensiones]); the series, chapters and what was read are
 * kept in its own database ([Datos]); the pictures are served on the phone itself ([Imagenes]). The screens see
 * a [Servidor] like on the PC.
 *
 * Downloads: [Descargas] (while Kaori is open).
 */
class MotorAndroid(private val app: Application) : Servidor {

    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private val datos = Datos(app)
    // Asked the first time a request needs it (off the start): it loads the phone's WebView, which can take seconds,
    // and on the main thread at start Android may close Kaori for not starting in time
    private val agente: String by lazy { runCatching { navegador(WebSettings.getDefaultUserAgent(app)) }.getOrDefault(AGENTE_RESERVA) }
    val red = NetworkHelper(app) { agente }
    private val extensiones = Extensiones(app, red)
    private val preferencias = Preferencias(app)

    // Each chapter's pages, as its source gave them (kept while the app runs: asked again after)
    private val paginas = ConcurrentHashMap<Int, List<Page>>()
    private val cerrojoPaginas = Mutex()
    private val filtrosBusqueda = ConcurrentHashMap<String, JsonArray>()

    private val imagenes: Imagenes
    private val descargas: Descargas

    init {
        // What the extensions ask Injekt for, as in Mihon
        Injekt.addSingleton<Application>(app)
        Injekt.addSingleton<Context>(app)
        Injekt.addSingleton<NetworkHelper>(red)
        Injekt.addSingleton<Json>(Json { ignoreUnknownKeys = true; explicitNulls = false })
        val clave = datos.meta(META_CLAVE) ?: ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
            .also { datos.ponerMeta(META_CLAVE, it) }
        imagenes = Imagenes(datos.meta(META_PUERTO)?.toIntOrNull() ?: 0, clave, ::imagenPortada, ::imagenPagina)
        datos.ponerMeta(META_PUERTO, imagenes.puerto.toString())
        descargas = Descargas(File(app.filesDir, "descargas"), datos, contar = { paginasDe(it).size }, bajar = ::imagenDelSitio)
    }

    // --- Sources and extensions ---

    private suspend fun todasLasFuentes(): Map<Long, Pair<Source, Instalada>> =
        extensiones.instaladas().flatMap { e -> e.fuentes.map { it.id to (it to e) } }.toMap()

    private suspend fun fuente(id: String): Source =
        id.toLongOrNull()?.let { todasLasFuentes()[it]?.first } ?: throw ErrorServidor("La fuente $id no está instalada")

    private suspend fun fuente(id: Long): Source? = todasLasFuentes()[id]?.first

    /** The engine's database copied whole (the phone's daily backup: library, chapters read). */
    fun copiarDatos(destino: java.io.File) = datos.copiarA(destino)

    override suspend fun fuentes(): List<Fuente> {
        val iconos = runCatching { extensiones.repositorio(deNuevo = false) }.getOrDefault(emptyList()).associate { it.paquete to it.icono }
        return todasLasFuentes().values.map { (s, e) ->
            Fuente(
                id = s.id.toString(), nombre = s.name, idioma = idioma(s), icono = iconos[e.paquete],
                configurable = s is ConfigurableSource, adultos = e.aviso == "NSFW",
                extension = ExtensionBreve(e.paquete, e.nombre),
            )
        }
    }

    @Suppress("DEPRECATION")
    private fun idioma(s: Source) = s.lang.ifEmpty { Extensiones.idiomaAntiguo(s.language) }

    override suspend fun extensiones(): List<Extension> {
        val instaladas = extensiones.instaladas().associateBy { it.paquete }
        val repo = runCatching { extensiones.repositorio() }.getOrElse {
            if (instaladas.isEmpty()) throw ErrorServidor("No se pudo leer el repositorio de extensiones: ${it.message}")
            emptyList()
        }
        val enRepo = repo.associateBy { it.paquete }
        val lista = repo.map { d ->
            val i = instaladas[d.paquete]
            Extension(
                paquete = d.paquete, icono = d.icono, nombre = d.nombre, idioma = d.idioma,
                version = i?.version ?: d.version, codigo = i?.codigo ?: d.codigo, apk = d.apk,
                instalada = i != null, adultos = d.aviso == "NSFW", aviso = d.aviso,
                actualizable = i != null && i.codigo < d.codigo,
            )
        } + instaladas.values.filter { it.paquete !in enRepo }.map { i ->
            Extension(
                paquete = i.paquete, nombre = i.nombre, idioma = i.fuentes.map(::idioma).toSet().singleOrNull() ?: "all",
                version = i.version, codigo = i.codigo, instalada = true, adultos = i.aviso == "NSFW", aviso = i.aviso, obsoleta = true,
            )
        }
        return lista
    }

    override suspend fun cambiarExtension(paquete: String, instalar: Boolean, actualizar: Boolean, desinstalar: Boolean): Extension {
        when {
            desinstalar -> extensiones.desinstalar(paquete)
            instalar || actualizar -> extensiones.instalar(paquete)
        }
        return extensiones().firstOrNull { it.paquete == paquete } ?: Extension(paquete)
    }

    /** First start: these extensions (the ones the PC's installer brings) installed from the repository. Returns
     *  those that failed, with why. */
    suspend fun instalarDeInicio(paquetes: List<String>): List<String> {
        if (datos.meta(META_INICIO) != null) return emptyList()
        val ya = extensiones.instaladas().map { it.paquete }.toSet()
        val fallos = paquetes.filter { it !in ya }.mapNotNull { p ->
            runCatching { extensiones.instalar(p) }.exceptionOrNull()?.let { "$p: ${it.message}" }
        }
        if (fallos.isEmpty()) datos.ponerMeta(META_INICIO, "1")
        return fallos
    }

    override suspend fun idiomasExplorar(): List<String>? =
        datos.meta(META_IDIOMAS)?.let { runCatching { json.decodeFromString(ListSerializer(String.serializer()), it) }.getOrNull() }

    override suspend fun ponerIdiomasExplorar(idiomas: List<String>) =
        datos.ponerMeta(META_IDIOMAS, json.encodeToString(ListSerializer(String.serializer()), idiomas))

    override suspend fun filtrosFuente(fuenteId: String): List<Filtro> = aFiltros(fuente(fuenteId).getFilterList())

    /** As on the PC: a search opens the source's adult filter when it starts out hiding those series. */
    private suspend fun filtrosBusqueda(fuenteId: String): JsonArray? {
        filtrosBusqueda[fuenteId]?.let { return it.takeIf { it.isNotEmpty() } }
        val cambios = runCatching {
            buildJsonArray {
                filtrosFuente(fuenteId).forEachIndexed { posicion, f ->
                    if (f.tipo != "SelectFilter" || f.valores.isEmpty() || !FILTRO_ADULTOS.containsMatchIn(f.nombre)) return@forEachIndexed
                    val defecto = (f.defecto as? JsonPrimitive)?.intOrNull ?: 0
                    if (defecto < f.valores.size && OPCION_TODO.containsMatchIn(f.valores[defecto])) return@forEachIndexed
                    val incluyente = f.valores.indexOfFirst { OPCION_TODO.containsMatchIn(it) }
                    if (incluyente >= 0) add(buildJsonObject { put("position", posicion); put("selectState", incluyente) })
                }
            }
        }.getOrNull() ?: return null
        filtrosBusqueda[fuenteId] = cambios
        return cambios.takeIf { it.isNotEmpty() }
    }

    override suspend fun paginaFuente(fuenteId: String, tipo: TipoListado, pagina: Int, texto: String?, filtros: JsonArray?): PaginaFuente {
        val s = fuente(fuenteId)
        val resultado = withContext(Dispatchers.IO) {
            when (tipo) {
                TipoListado.POPULAR -> s.getPopularManga(pagina)
                TipoListado.LATEST -> s.getLatestUpdates(pagina)
                TipoListado.SEARCH -> {
                    val lista = s.getFilterList()
                    val cambios = if (filtros.isNullOrEmpty()) filtrosBusqueda(fuenteId) else filtros
                    cambios?.let { aplicarFiltros(lista, it) }
                    s.getSearchManga(pagina, texto.orEmpty(), FilterList(lista))
                }
            }
        }
        val filas = withContext(Dispatchers.IO) {
            resultado.mangas.distinctBy { it.url }.map { m -> datos.idManga(s.id, m.url, m.title, m.thumbnail_url) }.let(datos::mangas)
        }
        val porId = filas.associateBy { it.id }
        val capitulos = withContext(Dispatchers.IO) { datos.capitulosDe(porId.keys) }
        val orden = resultado.mangas.distinctBy { it.url }.mapNotNull { m -> filas.firstOrNull { it.url == m.url && it.fuente == s.id } }
        return PaginaFuente(orden.map { aManga(it, capitulos[it.id].orEmpty(), soloTotal = true) }, resultado.hasNextPage)
    }

    override suspend fun preferenciasFuente(fuenteId: String): List<PreferenciaFuente> {
        val s = fuente(fuenteId) as? ConfigurableSource ?: return emptyList()
        return withContext(Dispatchers.Main) { preferencias.aKaori(preferencias.de(s)) }
    }

    override suspend fun cambiarPreferencia(fuenteId: String, posicion: Int, tipo: String, valor: JsonElement) {
        val s = fuente(fuenteId) as? ConfigurableSource ?: throw ErrorServidor("La fuente no tiene ajustes")
        withContext(Dispatchers.Main) {
            val p = preferencias.de(s).getOrNull(posicion) ?: throw ErrorServidor("Ajuste no encontrado")
            preferencias.cambiar(p, valor)
        }
        filtrosBusqueda.remove(fuenteId)
    }

    // --- Series ---

    private fun estado(e: Int) = when (e) {
        SManga.ONGOING -> "ONGOING"
        SManga.COMPLETED -> "COMPLETED"
        SManga.LICENSED -> "LICENSED"
        SManga.PUBLISHING_FINISHED -> "PUBLISHING_FINISHED"
        SManga.CANCELLED, SManga.DROPPED -> "CANCELLED"
        SManga.ON_HIATUS -> "ON_HIATUS"
        else -> "UNKNOWN"
    }

    private fun aCapitulo(c: FilaCapitulo) = Capitulo(
        id = c.id, orden = c.orden, numero = c.numero, nombre = c.nombre, paginas = c.paginas, fechaSubida = c.fecha.toString(),
        marcado = c.marcado, descargado = descargas.descargado(c.id), leido = c.leido, ultimaPaginaLeida = c.ultimaPagina, obtenidoEn = c.obtenido.toString(),
    )

    /** [soloTotal]: the chapters' count only (lists), not the chapters themselves. */
    private suspend fun aManga(f: FilaManga, caps: List<FilaCapitulo>, soloTotal: Boolean = false): Manga {
        val s = fuente(f.fuente)
        val porOrden = caps.sortedBy { it.orden }
        return Manga(
            id = f.id, titulo = f.titulo, autor = f.autor, artista = f.artista, descripcion = f.descripcion, generos = f.generos,
            estado = estado(f.estado), inicializada = f.inicializada, enBiblioteca = f.biblioteca, sinLeer = caps.count { !it.leido },
            urlReal = (s as? HttpSource)?.let { runCatching { it.getMangaUrl(sManga(f)) }.getOrNull() },
            portada = f.portada?.let { imagenes.portada(f.id, Integer.toHexString(it.hashCode())) },
            fuenteId = f.fuente.toString(),
            primerSinLeer = porOrden.firstOrNull { !it.leido }?.let(::aCapitulo),
            ultimoLeido = porOrden.lastOrNull { it.leido }?.let(::aCapitulo),
            enBibliotecaDesde = f.bibliotecaDesde?.toString(),
            conexionCapitulos = if (soloTotal) ConexionCapitulos(emptyList(), caps.size) else ConexionCapitulos(porOrden.map(::aCapitulo), caps.size),
            ultimoSubido = caps.maxOfOrNull { it.fecha }?.let { FechaSubida(it.toString()) },
            ultimoObtenido = caps.maxOfOrNull { it.obtenido }?.let { FechaObtenido(it.toString()) },
        )
    }

    private fun sManga(f: FilaManga) = SManga.create().apply {
        url = f.url; title = f.titulo; author = f.autor; artist = f.artista; description = f.descripcion
        genres = f.generos; status = f.estado; thumbnail_url = f.portada; initialized = f.inicializada
        f.memo?.let { m -> runCatching { memo = json.decodeFromString(JsonObject.serializer(), m) } }
    }

    @Suppress("DEPRECATION")
    private fun sCapitulo(c: FilaCapitulo) = SChapter.create().apply {
        url = c.url; name = c.nombre; date_upload = c.fecha
        if (c.numero >= 0) chapter_number = c.numero.toFloat()
        scanlator = c.scan
        c.memo?.let { m -> runCatching { memo = json.decodeFromString(JsonObject.serializer(), m) } }
    }

    private suspend fun fila(id: Int): FilaManga = withContext(Dispatchers.IO) { datos.manga(id) } ?: throw ErrorServidor("Serie $id desconocida")

    /** Asks the site for the series' details and/or chapters, and saves them. */
    @Suppress("DEPRECATION")
    private suspend fun actualizar(id: Int, detalles: Boolean, capitulos: Boolean): FilaManga {
        val f = fila(id)
        val s = fuente(f.fuente) ?: throw ErrorServidor("La fuente de esta serie ya no está instalada")
        withContext(Dispatchers.IO) {
            val guardados = datos.capitulos(id)
            val r = s.getMangaUpdate(sManga(f), guardados.map(::sCapitulo), fetchDetails = detalles, fetchChapters = capitulos)
            if (detalles) {
                val m = r.manga()
                datos.guardarDetalles(id, m.title, m.author, m.artist, m.description, m.genres, m.status, m.thumbnail_url,
                    m.memo.takeIf { it.isNotEmpty() }?.toString())
            }
            if (capitulos) {
                val serie = sManga(datos.manga(id)!!)
                val lista = r.chapters().onEach { c -> (s as? HttpSource)?.let { runCatching { it.prepareNewChapter(c, serie) } } }
                datos.guardarCapitulos(id, lista.distinctBy { it.url }.map { c ->
                    CapituloSitio(
                        url = c.url, nombre = c.name,
                        numero = c.chapter_number.toDouble().takeIf { it >= 0 } ?: NumeroCapitulo.de(c.name, f.titulo),
                        fecha = c.date_upload, scan = c.scanlator, memo = c.memo.takeIf { it.isNotEmpty() }?.toString(),
                    )
                })
            }
        }
        return fila(id)
    }

    override suspend fun manga(id: Int): Manga {
        val f = actualizar(id, detalles = true, capitulos = true)
        return aManga(f, withContext(Dispatchers.IO) { datos.capitulos(id) })
    }

    override suspend fun mangaGuardada(id: Int): Manga? = mangaBD(id)?.takeIf { it.capitulos.isNotEmpty() }

    override suspend fun mangaBD(id: Int): Manga? {
        val f = withContext(Dispatchers.IO) { datos.manga(id) } ?: return null
        return aManga(f, withContext(Dispatchers.IO) { datos.capitulos(id) })
    }

    override suspend fun capitulosGuardados(mangaId: Int): ConexionCapitulos {
        val caps = withContext(Dispatchers.IO) { datos.capitulos(mangaId) }.map(::aCapitulo)
        return ConexionCapitulos(caps, caps.size)
    }

    override suspend fun biblioteca(): List<Manga> {
        val filas = withContext(Dispatchers.IO) { datos.biblioteca() }
        val caps = withContext(Dispatchers.IO) { datos.capitulosDe(filas.map { it.id }) }
        return filas.map { aManga(it, caps[it.id].orEmpty(), soloTotal = true) }
    }

    override suspend fun ponerEnBiblioteca(id: Int, enBiblioteca: Boolean): Manga {
        withContext(Dispatchers.IO) { datos.ponerEnBiblioteca(id, enBiblioteca) }
        return aManga(fila(id), withContext(Dispatchers.IO) { datos.capitulos(id) }, soloTotal = true)
    }

    override suspend fun capitulosDescargados(): List<SerieDescargada> = withContext(Dispatchers.IO) {
        val caps = descargas.descargados().mapNotNull { datos.capitulo(it) }
        val series = datos.mangas(caps.map { it.manga }.toSet()).associateBy { it.id }
        caps.groupBy { it.manga }.mapNotNull { (id, lista) ->
            val f = series[id] ?: return@mapNotNull null
            SerieDescargada(id, f.titulo, fuente(f.fuente)?.name.orEmpty(), lista.sortedBy { it.orden }.map(::aCapitulo))
        }.sortedBy { it.titulo.lowercase() }
    }

    override suspend fun datosCalendario(ids: List<Int>): List<SerieCalendario> {
        val filas = withContext(Dispatchers.IO) { datos.mangas(ids) }
        val caps = withContext(Dispatchers.IO) { datos.capitulosDe(ids) }
        val nombres = todasLasFuentes().mapValues { it.value.first.name }
        return filas.map { f ->
            SerieCalendario(
                id = f.id, titulo = f.titulo, estado = estado(f.estado),
                portada = f.portada?.let { imagenes.portada(f.id, Integer.toHexString(it.hashCode())) },
                fuente = nombres[f.fuente] ?: FUENTE_QUITADA,
                capitulos = caps[f.id].orEmpty().map { CapituloCalendario(it.numero, it.fecha.toString(), it.obtenido.toString()) },
            )
        }
    }

    override suspend fun descripciones(ids: List<Int>): Map<Int, String> =
        withContext(Dispatchers.IO) { datos.mangas(ids) }.associate { it.id to it.descripcion.orEmpty() }

    override suspend fun fuentesDeMangas(ids: List<Int>): Map<Int, String> =
        withContext(Dispatchers.IO) { datos.mangas(ids) }.associate { it.id to it.fuente.toString() }

    override suspend fun mangasPorId(ids: List<Int>): List<Manga> {
        val filas = withContext(Dispatchers.IO) { datos.mangas(ids) }
        return filas.map { aManga(it, emptyList(), soloTotal = true) }
    }

    override suspend fun generosPorFuente(): List<Pair<String, List<String>>> =
        withContext(Dispatchers.IO) { datos.todasLasSeries() }.map { it.fuente.toString() to it.generos }

    override suspend fun titulosYGeneros(): List<Pair<String, List<String>>> =
        withContext(Dispatchers.IO) { datos.todasLasSeries() }.map { it.titulo to it.generos }

    override suspend fun generosDe(mangaId: Int): List<String> = actualizar(mangaId, detalles = true, capitulos = false).generos

    // --- Reading ---

    private suspend fun paginasDe(capituloId: Int): List<Page> {
        paginas[capituloId]?.let { return it }
        return cerrojoPaginas.withLock {
            paginas[capituloId] ?: run {
                val c = withContext(Dispatchers.IO) { datos.capitulo(capituloId) } ?: throw ErrorServidor("Capítulo $capituloId desconocido")
                val f = fila(c.manga)
                val s = fuente(f.fuente) ?: throw ErrorServidor("La fuente de esta serie ya no está instalada")
                val lista = withContext(Dispatchers.IO) { s.getPageList(sCapitulo(c)) }
                if (lista.isEmpty()) throw ErrorServidor("La fuente no dio páginas para este capítulo")
                withContext(Dispatchers.IO) { datos.cambiarCapitulo(capituloId, null, null, null, paginas = lista.size) }
                lista.also { paginas[capituloId] = it }
            }
        }
    }

    override suspend fun paginasCapitulo(capituloId: Int): PaginasCapitulo {
        val c = withContext(Dispatchers.IO) { datos.capitulo(capituloId) } ?: throw ErrorServidor("Capítulo $capituloId desconocido")
        // Downloaded: from the phone, without asking the site (reads with no internet)
        val guardadas = withContext(Dispatchers.IO) { descargas.archivos(capituloId) }
        val n = if (guardadas.isNotEmpty()) guardadas.size else paginasDe(capituloId).size
        return PaginasCapitulo(
            urls = (0 until n).map { imagenes.pagina(capituloId, it) }, paginas = n, descargado = guardadas.isNotEmpty(),
            mangaId = c.manga, descargasDeLaSerie = withContext(Dispatchers.IO) { descargas.cuantosDe(c.manga) },
        )
    }

    /** The User-Agent of every request: the browser the user opens must send the same one (Cloudflare ties its cookie to it). */
    val agenteWeb: String get() = agente

    override suspend fun paginaWeb(mangaId: Int, capituloId: Int?): String? {
        val f = withContext(Dispatchers.IO) { datos.manga(mangaId) } ?: return null
        val c = capituloId?.let { withContext(Dispatchers.IO) { datos.capitulo(it) } }
        val s = fuente(f.fuente) as? HttpSource ?: return null
        return runCatching { if (c != null) s.getChapterUrl(sCapitulo(c)) else s.getMangaUrl(sManga(f)) }.getOrNull()
    }

    override suspend fun cambiarCapitulo(id: Int, leido: Boolean?, marcado: Boolean?, ultimaPagina: Int?): Pair<Capitulo, Int> =
        withContext(Dispatchers.IO) {
            datos.cambiarCapitulo(id, leido, marcado, ultimaPagina)
            val c = datos.capitulo(id) ?: throw ErrorServidor("Capítulo $id desconocido")
            aCapitulo(c) to datos.sinLeer(c.manga)
        }

    override suspend fun cambiarCapitulos(ids: List<Int>, leido: Boolean): List<Capitulo> = withContext(Dispatchers.IO) {
        ids.forEach { datos.cambiarCapitulo(it, leido, null, null) }
        ids.mapNotNull { datos.capitulo(it)?.let(::aCapitulo) }
    }

    // --- Pictures ---

    override fun url(ruta: String?): String? = when {
        ruta.isNullOrBlank() -> null
        ruta.startsWith("http://") || ruta.startsWith("https://") -> ruta
        else -> imagenes.base + "/" + ruta.trimStart('/')
    }

    override suspend fun bytes(direccion: String): ByteArray = withContext(Dispatchers.IO) {
        red.client.newCall(Request.Builder().url(url(direccion) ?: direccion).build()).execute().use { r ->
            if (!r.isSuccessful) throw ErrorServidor("La fuente respondió ${r.code}")
            r.body.bytes()
        }
    }

    private suspend fun imagenPortada(mangaId: Int): Imagen {
        val f = withContext(Dispatchers.IO) { datos.manga(mangaId) } ?: throw ErrorServidor("Serie desconocida")
        val direccion = f.portada ?: throw ErrorServidor("Sin portada")
        val s = fuente(f.fuente) as? HttpSource
        return withContext(Dispatchers.IO) {
            // First as the source asks for its pictures (a page's request: some image servers refuse a request that
            // looks like a web page, Ikigai's answers 502), then as a plain request with the source's headers
            val comoPagina = s?.let { runCatching { it.getImage(Page(0, "", direccion)).use { r -> Imagen(r.body.bytes(), r.header("Content-Type")?.takeIf { t -> t.startsWith("image/") }) } } }
            comoPagina?.getOrNull() ?: run {
                val peticion = if (s != null) GET(direccion, s.headers) else GET(direccion)
                (s?.client ?: red.client).newCall(peticion).awaitSuccess().use { r -> Imagen(r.body.bytes(), r.header("Content-Type")?.takeIf { it.startsWith("image/") }) }
            }
        }
    }

    private suspend fun imagenPagina(capituloId: Int, indice: Int): Imagen =
        withContext(Dispatchers.IO) { descargas.pagina(capituloId, indice) } ?: imagenDelSitio(capituloId, indice)

    private suspend fun imagenDelSitio(capituloId: Int, indice: Int): Imagen {
        val lista = paginasDe(capituloId)
        val p = lista.getOrNull(indice) ?: throw ErrorServidor("Página $indice desconocida")
        val c = withContext(Dispatchers.IO) { datos.capitulo(capituloId) }!!
        val s = fuente(fila(c.manga).fuente) as? HttpSource ?: throw ErrorServidor("La fuente no da imágenes")
        return withContext(Dispatchers.IO) {
            if (p.imageUrl.isNullOrBlank()) p.imageUrl = s.getImageUrl(p)
            s.getImage(p).use { r -> Imagen(r.body.bytes(), r.header("Content-Type")?.takeIf { it.startsWith("image/") }) }
        }
    }

    // --- Downloads (fase 5) ---

    override suspend fun estadoDescargas(): EstadoDescargas = descargas.estado()
    override suspend fun encolar(capituloId: Int) = descargas.encolar(listOf(capituloId))
    override suspend fun encolarVarios(ids: List<Int>) = descargas.encolar(ids)
    override suspend fun quitarDeCola(capituloId: Int) = descargas.quitar(capituloId)
    override suspend fun reordenar(capituloId: Int, posicion: Int) = descargas.reordenar(capituloId, posicion)
    override suspend fun vaciarCola() = descargas.vaciar()
    override suspend fun iniciarDescargas() = descargas.iniciar()
    override suspend fun pararDescargas() = descargas.parar()
    override suspend fun borrarDescarga(capituloId: Int): Int = withContext(Dispatchers.IO) { descargas.borrar(capituloId) }

    private companion object {
        const val META_CLAVE = "imagenes.clave"
        const val META_PUERTO = "imagenes.puerto"
        const val META_IDIOMAS = "explorar.idiomas"
        const val META_INICIO = "extensiones.inicio"
        const val AGENTE_RESERVA = "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/149.0.0.0 Mobile Safari/537.36"

        /** The WebView's own User-Agent as Chrome on Android gives it (no "wv", no "Version/4.0"), as Mihon does. */
        fun navegador(webview: String) = webview
            .replace("; wv)", ")")
            .replace(Regex("Version/[\\d.]+ "), "")
    }
}
