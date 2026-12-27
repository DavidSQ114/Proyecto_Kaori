package kaori.app

import kaori.nucleo.almacen.Almacen
import kaori.nucleo.anilist.AniList
import kaori.nucleo.anilist.PortadasAniList
import kaori.nucleo.busqueda.Salud
import kaori.nucleo.filtros.Adulto
import kaori.nucleo.filtros.ClaseFuente
import kaori.nucleo.filtros.FiltroContenido
import kaori.nucleo.filtros.ModoRomance
import kaori.nucleo.identidad.Identidad
import kaori.nucleo.identidad.NombresSerie
import kaori.nucleo.identidad.Sinopsis
import kaori.nucleo.importar.ImportarKaori1
import kaori.nucleo.lecturas.BuzonAvisos
import kaori.nucleo.lecturas.Calendario
import kaori.nucleo.lecturas.Capturas
import kaori.nucleo.lecturas.ProgresoCapitulos
import kaori.nucleo.lecturas.diaSemana
import kaori.nucleo.lecturas.hoyLocal
import kaori.nucleo.lecturas.Historial
import kaori.nucleo.lecturas.Novedades
import kaori.nucleo.red.epochMs
import kaori.nucleo.lecturas.Tracker
import kaori.nucleo.modelos.Extension
import kaori.nucleo.modelos.Fuente
import kaori.nucleo.modelos.Manga
import kaori.nucleo.red.ColaAniList
import kaori.nucleo.servidor.Servidor
import kaori.nucleo.servidor.Suwayomi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import okio.FileSystem
import okio.Path

/** Tries for the sources and the library when the server is slow to answer right after starting. */
private const val ARRANQUE_INTENTOS = 7

/**
 * Right after starting, the server may still be busy (loading extensions, the update of the library…) and the
 * first request times out. It used to be tried once: Inicio then stayed without its sources' rows (no covers)
 * until Kaori was reopened. Now it is asked again after 2, 4, 8, 16, 30 and 30 s. True if it got there.
 */
internal suspend fun conReintentos(que: String, intentos: Int = ARRANQUE_INTENTOS, bloque: suspend () -> Unit): Boolean {
    var espera = 2_000L
    for (intento in 1..intentos) {
        val fallo = runCatching { bloque() }.exceptionOrNull()
        if (fallo == null) {
            if (intento > 1) println("[arranque] $que: cargado al intento $intento")
            return true
        }
        if (fallo is kotlinx.coroutines.CancellationException) throw fallo
        println("[arranque] $que (intento $intento de $intentos): ${fallo.message}")
        if (intento < intentos) delay(espera)
        espera = minOf(espera * 2, 30_000L)
    }
    return false
}

/**
 * Everything Kaori 2 runs on, created once: the server, AniList and friends, the user's data. The screens get
 * it from [LocalKaori]. [alcance] runs on the interface's thread.
 */
class Kaori(
    private val sistema: FileSystem,
    val carpetaDatos: Path,
    urlServidor: String,
    val alcance: CoroutineScope,
    /** Kaori's own server (PC); null: the server at [urlServidor] is someone else's to run. */
    private val servidorPropio: ServidorPropio? = null,
    /** Kaori 2 updating itself (PC); null: this copy isn't updated that way. */
    val actualizaciones: Actualizaciones? = null,
    /** The server's page cache kept in check (PC); null: nothing to keep. */
    val cachePaginas: CachePaginas? = null,
    /** The background music (PC); null: none. */
    val musica: Musica? = null,
    /** Where the series come from; null: the Suwayomi server at [urlServidor] (PC). Android gives its own engine. */
    motor: Servidor? = null,
) {
    /** Android: the extensions run inside Kaori (no server to connect to). */
    private val conMotorPropio = motor != null
    private val textoArranque = if (conMotorPropio) "Preparando las extensiones…" else "Conectando con el servidor…"
    private val _estadoServidor = MutableStateFlow<EstadoServidor>(EstadoServidor.Arrancando(textoArranque))
    /** Until it's [EstadoServidor.Listo] the window shows the start screen (Kaori 1's splash). */
    val estadoServidor: StateFlow<EstadoServidor> = _estadoServidor
    /** Whether Kaori 2 runs the server itself (Apariencia › Reiniciar el servidor). */
    val servidorEsPropio: Boolean get() = servidorPropio?.propio == true
    /** The door for other devices of the user's network (the PC only). */
    val accesoRed: AccesoRed? get() = servidorPropio?.accesoRed
    val servidorInterno: Boolean get() = servidorPropio?.interno == true
    /** Extensions are Kaori 1's too (Explorar › Extensiones says so). */
    val servidorDeKaori1: Boolean get() = servidorPropio?.deKaori1 == true

    private val cache = Almacen(sistema, carpetaDatos / "cache")
    private val cacheAniList = Almacen(sistema, carpetaDatos / "cache" / "anilist")
    private val usuario = Almacen(sistema, carpetaDatos / "usuario")

    val ajustes = Ajustes(usuario)
    val servidor: Servidor = motor ?: Suwayomi(urlServidor)
    private val colaAniList = ColaAniList()
    val anilist = AniList(colaAniList, cacheAniList)
    val portadasHd = PortadasAniList(colaAniList, cache, alcance)
    val identidad = Identidad(colaAniList, cache)
    val nombres = NombresSerie(identidad, cache)
    val sinopsis = Sinopsis(cache)
    val adulto = Adulto(cache)
    val historial = Historial(usuario, alcance)
    /** Notices of new chapters, inside Kaori (the bell in the side bar). */
    val buzon = BuzonAvisos(usuario)
    /** Every chapter's progress (read, where each was left, how far each series went). */
    val progreso = ProgresoCapitulos(usuario, alcance)
    val tracker = Tracker(usuario)
    val capturas = Capturas(sistema, carpetaDatos / "usuario" / "capturas")
    /** How well each source works (Explorar › Ranking de fuentes), measured once a day. */
    val salud = Salud(servidor, cache)

    private val _fuentes = MutableStateFlow<List<Fuente>>(emptyList())
    /** The sources of the languages chosen in Explorar ("es" also takes "es-419"), by name. */
    val fuentes: StateFlow<List<Fuente>> = _fuentes
    // replay = 1: a notice given before the window listens (bringing Kaori 1's data at startup) still shows
    private val _avisos = MutableSharedFlow<String>(replay = 1, extraBufferCapacity = 8)
    /** Notices for the user, shown inside Kaori only (never Windows notifications). */
    val avisos: SharedFlow<String> = _avisos
    fun avisar(texto: String) { _avisos.tryEmit(texto) }

    private val _comprobando = MutableStateFlow(false)
    val comprobando: StateFlow<Boolean> = _comprobando
    private val _ultimaComprobacion = MutableStateFlow(0L)
    val ultimaComprobacion: StateFlow<Long> = _ultimaComprobacion

    private val _biblioteca = MutableStateFlow<List<Manga>?>(null)
    val biblioteca: StateFlow<List<Manga>?> = _biblioteca

    val filtro = FiltroContenido(
        cache, usuario, adulto, servidor, alcance,
        modo = { ModoRomance.de(ajustes.actuales.modoRomance) },
        ocultarAdulto = { ajustes.actuales.contenidoAdulto == "ocultar" },
        nombreFuente = { id -> _fuentes.value.firstOrNull { it.id == id }?.nombre.orEmpty() },
    )

    /** "MangaDex (ES-419)" when two visible sources share a name. */
    fun nombreFuente(id: String?): String {
        val fuente = _fuentes.value.firstOrNull { it.id == id } ?: return ""
        return fuente.titulo(_fuentes.value)
    }

    fun esAdulta(manga: Manga): Boolean = filtro.esAdulta(manga)

    init {
        adulto.claseElegida = { ClaseFuente.de(ajustes.actuales.clasesFuente[it]) }
        adulto.marcaDe = { ajustes.actuales.marcasAdulto[it]?.adulto }
    }

    /** General / mixed / adult-only, as Kaori sees the source (Explorar lets the user change it). */
    fun claseFuente(f: Fuente): ClaseFuente = adulto.claseDe(f.nombre)

    fun cambiarClaseFuente(f: Fuente, clase: ClaseFuente) {
        val clave = Adulto.claveFuente(f.nombre)
        ajustes.cambiar { a ->
            a.copy(clasesFuente = if (clase == Adulto.clasePorDefecto(f.nombre)) a.clasesFuente - clave else a.clasesFuente + (clave to clase.clave))
        }
        filtro.avisarCambio()
    }

    /** With +18 hidden, an adult-only source isn't offered anywhere (Explorar, Buscar, Descubrir). */
    fun fuenteOculta(f: Fuente): Boolean = ajustes.actuales.contenidoAdulto == "ocultar" && claseFuente(f) == ClaseFuente.ADULTA

    /** The user's mark for a series, by title (the same series in any source): true +18, false general, null none. */
    fun marcaSerie(titulo: String): Boolean? = ajustes.actuales.marcasAdulto[Adulto.normalizar(titulo)]?.adulto

    fun marcarSerie(titulo: String, adulta: Boolean?) {
        val clave = Adulto.normalizar(titulo)
        if (clave.isEmpty()) return
        ajustes.cambiar { a ->
            a.copy(marcasAdulto = if (adulta == null) a.marcasAdulto - clave else a.marcasAdulto + (clave to MarcaAdulto(titulo, adulta)))
        }
        filtro.avisarCambio()
    }

    private val _infoMangas = MutableStateFlow<Map<Int, Manga>>(emptyMap())
    /** Title, genres and source of the series in Tus Lecturas, by id (their +18, without asking the sites). */
    val infoMangas: StateFlow<Map<Int, Manga>> = _infoMangas

    suspend fun cargarInfo(ids: List<Int>) {
        val faltan = ids.filter { it !in _infoMangas.value }
        if (faltan.isEmpty()) return
        try {
            _infoMangas.value += servidor.mangasPorId(faltan).associateBy { it.id }
            _infoFallo.value = false
        } catch (e: Exception) {
            _infoFallo.value = true
            throw e
        }
    }

    /** The server didn't give the series' info: [ocultaEnListas] then judges by title (marks, remembered titles). */
    private val _infoFallo = MutableStateFlow(false)
    val infoFallo: StateFlow<Boolean> = _infoFallo

    /**
     * With +18 set to «Ocultar», a +18 series leaves the user's own lists too (Tus Lecturas and its «Continuar»,
     * Calendario, Biblioteca, the new-chapter counts and the bell). Until its genres and source arrive it stays out
     * (privacy first), unless the server can't give them: then the title decides (the user's mark, remembered titles).
     */
    fun ocultaEnListas(mangaId: Int, titulo: String): Boolean {
        if (ajustes.actuales.contenidoAdulto != "ocultar") return false
        val m = _infoMangas.value[mangaId] ?: return if (_infoFallo.value) esAdulta(Manga(mangaId, titulo)) else true
        return esAdulta(m)
    }

    /** What +18 was before Ctrl+Shift+H hid it (to go back to «Difuminar» if it was that). */
    private var adultoAntesDeOcultar = "mostrar"

    /** Ctrl+Shift+H: +18 hidden at once, and back as it was (Mostrar or Difuminar) the next time. */
    fun alternarAdulto() {
        val actual = ajustes.actuales.contenidoAdulto
        val ocultar = actual != "ocultar"
        if (ocultar) adultoAntesDeOcultar = actual
        ajustes.cambiar { it.copy(contenidoAdulto = if (ocultar) "ocultar" else adultoAntesDeOcultar) }
        filtro.avisarCambio()
        avisar(if (ocultar) "Contenido +18 oculto" else "Contenido +18 visible")
    }

    suspend fun cargarFuentes() {
        val todas = servidor.fuentes()
        val idiomas = runCatching { servidor.idiomasExplorar() }.getOrNull() ?: listOf("es")
        _fuentes.value = Servidor.fuentesVisibles(todas, idiomas).filter { it.id != Fuente.LOCAL }.sortedBy { it.nombre.lowercase() }
        // Some extensions hide +18 series behind their own settings: open them (Kaori decides what is seen)
        for (f in _fuentes.value.filter { it.configurable }) alcance.launch {
            runCatching { servidor.desbloquearAdulto(f) }.getOrNull()?.forEach { println("[fuentes] ${f.nombre}: $it") }
        }
    }

    /** When and from where Kaori 1's data was brought (null: never). */
    fun importacion(): ImportarKaori1.Marca? = ImportarKaori1.marca(sistema, carpetaDatos)

    /** Kaori 1's data folder near Kaori 2, if there is one. */
    fun buscarKaori1(): Path? = ImportarKaori1.buscar(sistema, carpetaDatos)

    /**
     * Brings Kaori 1's data again with Kaori 2 open (Apariencia): merged with what's here, then read again by the
     * services that keep it in memory. [conAjustes]: Kaori 1's settings too (the first time).
     */
    fun importarKaori1(carpeta: Path, conAjustes: Boolean): ImportarKaori1.Resultado? {
        val origen = ImportarKaori1.carpetaDatos(sistema, carpeta) ?: return null
        historial.guardar()  // what's not saved yet would be lost on reading the file again
        val r = ImportarKaori1.importar(sistema, origen, carpetaDatos, epochMs() / 1000.0)
        historial.recargar()
        tracker.recargar()
        filtro.recargarOcultas()
        capturas.recargar()
        if (conAjustes) ajustes.cambiar { it.conKaori1(r.ajustes, r.fondo?.toString()) }
        return r
    }

    suspend fun cargarBiblioteca() {
        _biblioteca.value = servidor.biblioteca()
    }

    /** At startup: the server (started if none answers), then sources, library and AniList's BL/GL titles. */
    fun arrancar() {
        alcance.launch { if (prepararServidor(reiniciar = false)) cargarTodo() }
    }

    /** After a failed start (the start screen's «Reintentar»). */
    fun reintentarServidor() = arrancar()

    /** Restarts Kaori's own server (unsticks a source whose hidden browser hung, like Kaori 1's button). */
    suspend fun reiniciarServidor(): Boolean {
        if (!servidorEsPropio) return false
        val listo = prepararServidor(reiniciar = true)
        if (listo) runCatching { cargarFuentes() }
        return listo
    }

    private suspend fun prepararServidor(reiniciar: Boolean): Boolean {
        val s = servidorPropio ?: run { _estadoServidor.value = EstadoServidor.Listo; return true }
        _estadoServidor.value = EstadoServidor.Arrancando(if (reiniciar) "Reiniciando el servidor…" else textoArranque)
        val avance: (String) -> Unit = { _estadoServidor.value = EstadoServidor.Arrancando(it) }
        val error = runCatching { if (reiniciar) s.reiniciar(avance) else s.asegurar(avance) }.getOrElse { it.message ?: it.toString() }
        if (error != null) {
            _estadoServidor.value = EstadoServidor.Fallo(error)
            return false
        }
        _estadoServidor.value = EstadoServidor.Listo
        s.avisosDeArranque().forEach(::avisar)
        alcance.launch { runCatching { s.despuesDeArrancar(servidor) }.onFailure { println("[servidor] después de arrancar: $it") } }
        return true
    }

    // --- Kept versions of extensions (Explorar › Extensiones) ---

    /** Whether this PC's server keeps the version an update replaces (only Kaori's own, with its folder). */
    val guardaVersionesExtensiones: Boolean get() = servidorPropio != null

    /** Keeps [e]'s installed version before updating it. False when it couldn't (the update still goes on). */
    suspend fun guardarVersionExtension(e: Extension): Boolean = withContext(Dispatchers.Default) {
        val apk = e.apkNombre ?: return@withContext false
        runCatching { servidorPropio?.guardarVersion(VersionExtension(e.paquete, e.nombre, apk, e.version, e.codigo)) }
            .onFailure { println("[extensiones] no se pudo guardar ${e.paquete} ${e.version}: $it") }.getOrNull() == true
    }

    /** The newest kept version older than the installed one: what «Volver a la anterior» offers. */
    fun versionAnterior(e: Extension): VersionExtension? =
        runCatching { servidorPropio?.versionesGuardadas(e.paquete) }.getOrNull().orEmpty().firstOrNull { it.codigo < e.codigo }

    fun vueltaProgramada(paquete: String): VersionExtension? = servidorPropio?.vueltaProgramada(paquete)

    /** [v] back on the next start, pinned so «Actualizar todas» leaves it. */
    fun programarVuelta(v: VersionExtension) {
        servidorPropio?.programarVuelta(v) ?: return
        ajustes.cambiar { it.copy(extensionesFijadas = it.extensionesFijadas + (v.paquete to v.version)) }
    }

    private var cargado = false

    private fun cargarTodo() {
        alcance.launch { conReintentos("fuentes") { cargarFuentes() } }
        alcance.launch { conReintentos("biblioteca") { cargarBiblioteca() } }
        if (cargado) return  // a retry: the rest is already running
        cargado = true
        alcance.launch {
            runCatching { anilist.titulosRomance() }.getOrNull()?.let { (bl, gl) -> filtro.ponerTitulosAniList(bl, gl) }
        }
        // Their genres and source: with +18 hidden, Tus Lecturas and the counts need them to show the general ones
        alcance.launch { runCatching { cargarInfo(historial.entradas().map { it.mangaId }) } }
        alcance.launch { traerLecturas() }
        programarNovedades()
        programarActualizaciones()
        // The server's page cache: what's older than a week, or past 1 GB, out
        cachePaginas?.let { c -> alcance.launch { runCatching { c.limpiar() }.onFailure { println("[cache] ${it.message}") } } }
    }

    /**
     * New chapters of the series in Tus Lecturas (Kaori 1's updates.py), or only of [solo] (the calendar's watch,
     * with why it was looking in [motivos]). What's found goes to the bell's notices and, once, to a notice on screen.
     */
    /** What another device read by the server's web (Acceso desde tu red) into Tus Lecturas; nothing if it fails. */
    suspend fun traerLecturas() {
        runCatching { historial.traerDelServidor(servidor.ultimasLecturas()) }
    }

    fun buscarNovedades(solo: Set<Int>? = null, motivos: Map<Int, String> = emptyMap()) {
        if (_comprobando.value) return
        _comprobando.value = true
        alcance.launch {
            try {
                val encontradas = Novedades.buscar(historial, servidor, solo)
                historial.guardar()
                val portadas = historial.entradas().associate { it.mangaId to it.portada }
                val nuevas = buzon.agregar(encontradas, portadas, motivos).map { a -> encontradas.first { it.mangaId == a.mangaId } }
                // +18 hidden: the notice on screen names only general series (the bell keeps the rest for «Mostrar»)
                runCatching { cargarInfo(nuevas.map { it.mangaId }) }
                val visibles = nuevas.filterNot { ocultaEnListas(it.mangaId, it.titulo) }
                if (visibles.isNotEmpty()) {
                    val (titulo, cuerpo) = Novedades.aviso(visibles)
                    avisar("$titulo · $cuerpo")
                }
            } finally {
                _comprobando.value = false
                _ultimaComprobacion.value = epochMs()
            }
        }
    }

    private fun programarNovedades() {
        alcance.launch {
            delay(Novedades.ESPERA_INICIAL_S * 1000L)  // after opening, so startup stays fast
            while (true) {
                buscarNovedades()
                val horas = ajustes.actuales.horasNovedades
                if (horas <= 0) break
                delay(horas * 3_600_000L)
            }
        }
        alcance.launch {
            delay(Novedades.ESPERA_INICIAL_S * 1000L + VIGILANCIA_MS / 2)
            while (true) {
                runCatching { vigilarCalendario() }.onFailure { println("[avisos] vigilancia: ${it.message}") }
                delay(VIGILANCIA_MS)
            }
        }
    }

    /**
     * The calendar's watch: on the day a series usually comes out (or while it's late), Kaori looks at just those
     * series every [VIGILANCIA_MS] instead of every few hours — so the notice arrives soon after the scan uploads it.
     * The weekdays are the ones Calendario learned from each series' own chapter dates.
     */
    internal suspend fun vigilarCalendario() {
        if (ajustes.actuales.horasNovedades <= 0) return  // the checks are off (Apariencia)
        val ids = historial.entradas().take(Novedades.MAX_SERIES).map { it.mangaId }
        if (ids.isEmpty()) return
        val hoy = hoyLocal(epochMs())
        val dia = diaSemana(hoy)
        val motivos = servidor.datosCalendario(ids).mapNotNull { s ->
            val h = Calendario.analizar(s.capitulos, s.estado, hoy)
            when {
                h.ultimo == hoy -> null  // already out today
                h.estado == "retrasada" -> s.id to "Venía con retraso: Kaori la vigilaba"
                h.dia == dia || h.tambien == dia -> s.id to "La esperaba hoy, ${Calendario.DIAS[dia]}"
                else -> null
            }
        }.toMap()
        println("[avisos] el calendario esperaba hoy ${motivos.size} series")
        if (motivos.isNotEmpty()) buscarNovedades(motivos.keys, motivos)
    }

    fun cerrar() {
        historial.guardar()
        progreso.guardar()
        servidorPropio?.apagar()  // only if Kaori 2 started it: Kaori 1's own server stays
        musica?.cerrar()
    }

    /** Updates (Kaori 1's rhythm): a while after opening, then once a day; a ready one is said once, inside Kaori. */
    private fun programarActualizaciones() {
        val a = actualizaciones ?: return
        alcance.launch {
            delay(ESPERA_ACTUALIZACION_MS)
            while (true) {
                runCatching { a.buscar(manual = false) }.onFailure { println("[actualizar] ${it.message}") }
                (a.estado.value as? EstadoActualizacion.Lista)?.let {
                    avisar("Kaori 2 se actualizó a la versión ${it.version}: ${a.comoSeInstala} (o en Apariencia › Actualizaciones)")
                    return@launch
                }
                delay(24 * 3_600_000L)
            }
        }
    }

    companion object {
        /** After opening, so the first check never slows the start (Kaori 1: 90 s). */
        const val ESPERA_ACTUALIZACION_MS = 90_000L
        /** How often the calendar's watch looks at the series due today. */
        const val VIGILANCIA_MS = 30 * 60_000L
    }
}
