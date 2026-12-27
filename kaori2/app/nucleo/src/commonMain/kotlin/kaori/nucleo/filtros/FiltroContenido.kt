package kaori.nucleo.filtros

import kaori.nucleo.almacen.Almacen
import kaori.nucleo.modelos.Manga
import kaori.nucleo.servidor.Servidor
import kaori.nucleo.texto.pliegue
import kaori.nucleo.texto.quitarAcentos
import kaori.nucleo.texto.regexUnicode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/** BL / BL and GL / nothing left out (Apariencia › Qué mostrar). */
enum class ModoRomance(val clave: String, val texto: String) {
    TODOS("all", "BL y GL: todo"),
    SIN_BL("no-bl", "Sin BL (yaoi)"),
    NINGUNO("none", "Sin BL ni GL");

    companion object {
        fun de(clave: String) = entries.firstOrNull { it.clave == clave } ?: TODOS
    }
}

enum class Romance { BL, GL }

@Serializable
private data class TitulosRomance(val bl: List<String> = emptyList(), val gl: List<String> = emptyList())

@Serializable
internal data class Ocultos(val ids: List<Int> = emptyList(), val titles: List<String> = emptyList())

/**
 * What Inicio, Explorar, Buscar and Para ti leave out (Kaori 1's integrations/romance.py): +18 series (if
 * chosen), BL / GL series (if chosen) and the series hidden by hand ("No mostrar esta serie").
 *
 * BL / GL is recognised by the genres sites give (BL, Boys Love, Yaoi… / Yuri, GL…). Lists often come
 * without genres, so also: titles seen as BL / GL anywhere are remembered; AniList's most popular BL / GL
 * titles (set with [ponerTitulosAniList]); and series shown without genres get them asked to their site in
 * the background, sites taking turns so every row improves at once.
 *
 * Used from one thread (the interface's): [alcance] must run there too.
 */
class FiltroContenido(
    private val cache: Almacen?,
    private val datos: Almacen?,
    private val adulto: Adulto,
    private val servidor: Servidor?,
    private val alcance: CoroutineScope,
    private val modo: () -> ModoRomance,
    private val ocultarAdulto: () -> Boolean,
    private val nombreFuente: (String) -> String = { "" },
) {
    private val conocidos = mapOf(Romance.BL to mutableSetOf<String>(), Romance.GL to mutableSetOf())
    private var deAniList = mapOf(Romance.BL to emptySet<String>(), Romance.GL to emptySet())
    private val idsOcultos = mutableSetOf<Int>()
    private val titulosOcultos = mutableSetOf<String>()
    private var aprendido = false
    private var aprendiendo: Job? = null
    private var cargandoEstadisticas = false

    // Asking sites for missing genres: per source, the series waiting, one request per site at a time
    private val porPedir = LinkedHashMap<String, ArrayDeque<Int>>()
    private val sitiosOcupados = mutableSetOf<String>()
    private val yaPedidos = mutableSetOf<Int>()
    private var trabajadores = 0
    private val generosNuevos = HashMap<Int, List<String>>()

    private val _cambios = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    /** Something that hides series changed: the lists should filter again. */
    val cambios: SharedFlow<Unit> = _cambios
    private var avisoPendiente: Job? = null

    init {
        cache?.leer(ARCHIVO_TITULOS, TitulosRomance.serializer())?.let {
            conocidos.getValue(Romance.BL) += it.bl
            conocidos.getValue(Romance.GL) += it.gl
        }
        leerOcultas()
    }

    private fun leerOcultas() {
        datos?.leer(ARCHIVO_OCULTOS, Ocultos.serializer())?.let {
            idsOcultos += it.ids
            titulosOcultos += it.titles
        }
    }

    /** Reads the hidden series again (after bringing Kaori 1's in). */
    fun recargarOcultas() {
        idsOcultos.clear()
        titulosOcultos.clear()
        leerOcultas()
        avisarCambio()
    }

    private val _version = MutableStateFlow(0)
    /** Grows with every change of what is hidden or blurred: cards draw again with it. */
    val version: StateFlow<Int> = _version

    fun avisarCambio() {
        _version.value++
        _cambios.tryEmit(Unit)
    }

    /** Many series learnt in a row: the lists filter again once, a moment later. */
    private fun avisarPronto() {
        if (avisoPendiente?.isActive == true) return
        avisoPendiente = alcance.launch {
            delay(1200)
            avisarCambio()
        }
    }

    /** The genres asked to the site in the background, newer than what the list came with. */
    fun generosActuales(manga: Manga): List<String> = generosNuevos[manga.id] ?: manga.generos

    // --- Recognising BL / GL ---

    fun tipos(titulo: String, generos: List<String>?, descripcion: String? = null): Set<Romance> {
        val encontrados = mutableSetOf<Romance>()
        if (generosReales(generos).isEmpty() && !descripcion.isNullOrEmpty() && OMEGAVERSE.containsMatchIn(descripcion)) {
            encontrados += Romance.BL
        }
        for (genero in generos.orEmpty()) {
            if (GENEROS_BL.containsMatchIn(genero)) encontrados += Romance.BL
            if (GENEROS_GL.containsMatchIn(genero)) encontrados += Romance.GL
        }
        val clave = normalizar(titulo)
        if (encontrados.isNotEmpty()) {
            recordar(clave, encontrados)
            return encontrados
        }
        if (clave.isEmpty()) return encontrados
        return Romance.entries.filter { clave in conocidos.getValue(it) || clave in deAniList.getValue(it) }.toSet()
    }

    private fun recordar(clave: String, tipos: Set<Romance>) {
        if (clave.isEmpty()) return
        var nuevo = false
        for (tipo in tipos) nuevo = conocidos.getValue(tipo).add(clave) || nuevo
        if (nuevo) guardarTitulos()
    }

    /** Once per session: every title the server knows as BL / GL (one query to its database). */
    fun aprender() {
        if (aprendido || aprendiendo?.isActive == true || servidor == null) return
        aprendiendo = alcance.launch {
            val series = try {
                servidor.titulosYGeneros()
            } catch (e: Exception) {
                return@launch  // the server isn't ready yet: tried again the next time a list is filtered
            }
            aprendido = true
            val antes = conocidos.values.sumOf { it.size }
            for ((titulo, generos) in series) if (generos.isNotEmpty()) tipos(titulo, generos)
            if (conocidos.values.sumOf { it.size } != antes) avisarCambio()
        }
    }

    /** AniList's most popular BL / GL titles with every name they go by (already normalised or not). */
    fun ponerTitulosAniList(bl: Collection<String>, gl: Collection<String>) {
        deAniList = mapOf(
            Romance.BL to bl.map(::normalizar).filter { it.length >= 3 }.toSet(),
            Romance.GL to gl.map(::normalizar).filter { it.length >= 3 }.toSet(),
        )
        avisarPronto()
    }

    // --- Asking sites for missing genres ---

    /** A series listed without genres: ask its site in the background. */
    fun pedirGeneros(manga: Manga) {
        if (manga.id == 0 || servidor == null || !yaPedidos.add(manga.id)) return
        porPedir.getOrPut(manga.fuenteId ?: "?") { ArrayDeque() }.addFirst(manga.id)  // what was shown last (on screen now) first
        while (trabajadores < A_LA_VEZ) {
            trabajadores++
            alcance.launch { trabajar() }
        }
    }

    /** The next series of a site nobody is asking right now; that site goes to the back of the line. */
    private fun siguiente(): Pair<String, Int>? {
        for (fuente in porPedir.keys.toList()) {
            val cola = porPedir.getValue(fuente)
            if (fuente !in sitiosOcupados && cola.isNotEmpty()) {
                val id = cola.removeFirst()
                porPedir.remove(fuente)
                porPedir[fuente] = cola
                return fuente to id
            }
        }
        return null
    }

    val pendientes: Int get() = porPedir.values.sumOf { it.size }

    private suspend fun trabajar() {
        try {
            while (true) {
                val (fuente, id) = siguiente() ?: return
                sitiosOcupados += fuente
                val generos = try {
                    generosReales(servidor!!.generosDe(id))
                } catch (e: Exception) {
                    continue
                } finally {
                    sitiosOcupados -= fuente
                }
                if (generos.isEmpty()) continue
                generosNuevos[id] = generos
                titulosPorId[id]?.let { titulo ->
                    if (tipos(titulo, generos).isNotEmpty() || ocultarAdulto() || adulto.esAdulto(titulo, generos)) avisarPronto()
                }
            }
        } finally {
            trabajadores--
        }
    }

    private val titulosPorId = HashMap<Int, String>()

    // --- What to leave out ---

    fun bloqueada(manga: Manga): Boolean {
        titulosPorId[manga.id] = manga.titulo
        if (manga.id in idsOcultos || normalizar(manga.titulo) in titulosOcultos) return true
        val generos = generosReales(generosActuales(manga))
        if (ocultarAdulto()) {
            prepararAdulto()
            if (generos.isEmpty()) pedirGeneros(manga)  // once they arrive, a series wrongly guessed +18 comes back
            val fuente = manga.fuenteId.orEmpty()
            if (adulto.esAdulto(manga.titulo, generos, nombreFuente(fuente), fuente)) return true
        }
        val modo = modo()
        if (modo == ModoRomance.TODOS) return false
        aprender()
        val encontrados = tipos(manga.titulo, generosActuales(manga), manga.descripcion)
        if (encontrados.isEmpty() && generos.isEmpty()) pedirGeneros(manga)
        return if (modo == ModoRomance.NINGUNO) encontrados.isNotEmpty() else Romance.BL in encontrados
    }

    /**
     * +18, to blur its cover (Kaori 1's discreet mode: genres, source, remembered title, the source's share).
     * Kaori 2 also asks the site for the genres of a series listed without them, so it gets blurred once they arrive.
     */
    fun esAdulta(manga: Manga): Boolean {
        prepararAdulto()
        titulosPorId[manga.id] = manga.titulo
        val generos = generosActuales(manga)
        if (generosReales(generos).isEmpty()) pedirGeneros(manga)
        val fuente = manga.fuenteId.orEmpty()
        return adulto.esAdulto(manga.titulo, generos, nombreFuente(fuente), fuente)
    }

    /** How adult each source is (for series listed without genres): loaded once, then the lists refilter. */
    private fun prepararAdulto() {
        if (adulto.estadisticasListas || cargandoEstadisticas || servidor == null) return
        cargandoEstadisticas = true
        alcance.launch {
            try {
                adulto.cargarEstadisticas(servidor.generosPorFuente())
                avisarPronto()
            } catch (e: Exception) {
                cargandoEstadisticas = false
            }
        }
    }

    fun ocultar(manga: Manga) {
        idsOcultos += manga.id
        normalizar(manga.titulo).takeIf { it.isNotEmpty() }?.let { titulosOcultos += it }
        guardarOcultos()
        avisarCambio()
    }

    fun mostrarTodas() {
        idsOcultos.clear()
        titulosOcultos.clear()
        guardarOcultos()
        avisarCambio()
    }

    val cantidadOcultas: Int get() = titulosOcultos.size.takeIf { it > 0 } ?: idsOcultos.size

    private fun guardarTitulos() = cache?.escribir(
        ARCHIVO_TITULOS, TitulosRomance.serializer(),
        TitulosRomance(conocidos.getValue(Romance.BL).sorted(), conocidos.getValue(Romance.GL).sorted()),
    )

    private fun guardarOcultos() =
        datos?.escribir(ARCHIVO_OCULTOS, Ocultos.serializer(), Ocultos(idsOcultos.sorted(), titulosOcultos.sorted()))

    companion object {
        const val ARCHIVO_TITULOS = "romance_titles.json"
        const val ARCHIVO_OCULTOS = "hidden.json"
        const val A_LA_VEZ = 4  // site requests at the same time for missing genres (never two to the same site)

        val GENEROS_BL = regexUnicode("(^|\\b)(bl|boys?'? ?love|yaoi|shounen[ -]?ai|sh[oō]nen[ -]?ai)(\\b|$)")
        val GENEROS_GL = regexUnicode("(^|\\b)(gl|girls?'? ?love|yuri|shoujo[ -]?ai|sh[oō]jo[ -]?ai)(\\b|$)")
        // Omegaverse (alfas y omegas) stories are nearly always BL: a hint when a site gives no genres
        val OMEGAVERSE = regexUnicode(
            "omegaverse|\\b(alfa|alpha)s?\\b.{0,400}\\bomegas?\\b|\\bomegas?\\b.{0,400}\\b(alfa|alpha)s?\\b",
            puntoTodo = true,
        )

        /** Some sites send [""] for "no genres". */
        fun generosReales(generos: List<String>?): List<String> = generos.orEmpty().filter { it.isNotBlank() }

        /** For comparing titles: no accents, case, punctuation or bracketed extras ("Jinx (2022)" = "Jinx"). */
        fun normalizar(titulo: String?): String {
            val plano = quitarAcentos(titulo ?: "").replace(ENTRE_PARENTESIS, " ")
            return pliegue(plano).replace(NO_ALFANUMERICO, " ").trim()
        }

        private val ENTRE_PARENTESIS = Regex("\\([^)]*\\)|\\[[^\\]]*]")
        private val NO_ALFANUMERICO = Regex("[^a-z0-9]+")
    }
}
