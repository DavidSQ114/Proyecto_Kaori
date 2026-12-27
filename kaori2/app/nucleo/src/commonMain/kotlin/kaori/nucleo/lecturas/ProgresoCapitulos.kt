package kaori.nucleo.lecturas

import kaori.nucleo.almacen.Almacen
import kaori.nucleo.red.Reloj
import kaori.nucleo.red.RelojSistema
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

/** How far one chapter was read. */
@Serializable
data class ProgresoCapitulo(
    @SerialName("number") val numero: Double = 0.0,
    @SerialName("name") val nombre: String = "",
    /** 1-based page reached the last time it was open. */
    @SerialName("page") val pagina: Int = 1,
    @SerialName("page_count") val paginas: Int = 0,
    /** Read to its last page once (or marked by hand); reading it again doesn't undo it. */
    @SerialName("read") val leido: Boolean = false,
    /** Seconds since 1970. */
    @SerialName("at") val cuando: Double = 0.0,
)

/**
 * Every chapter's progress, per series (Tus Lecturas only keeps the last place): which chapters were read, where
 * each one was left, and how far the series went — so going back to an earlier chapter to remember something never
 * loses where you were. Kaori 2's own (usuario\progreso-capitulos.json): the server's read marks are shared with
 * Kaori 1 and Kaori 2 leaves them alone; what the server says is read counts too (see [leido]).
 */
class ProgresoCapitulos(
    private val datos: Almacen?,
    private val alcance: CoroutineScope,
    private val reloj: Reloj = RelojSistema,
) {
    private val serializador = MapSerializer(String.serializer(), MapSerializer(String.serializer(), ProgresoCapitulo.serializer()))
    private val series: MutableMap<String, MutableMap<String, ProgresoCapitulo>> =
        datos?.leer(ARCHIVO, serializador)?.mapValues { it.value.toMutableMap() }?.toMutableMap() ?: mutableMapOf()
    private val _version = MutableStateFlow(0)
    /** Changes whenever something is recorded (screens redraw). */
    val version: StateFlow<Int> = _version
    private var guardado: Job? = null

    /** chapter id → its progress, for one series. */
    fun de(mangaId: Int): Map<Int, ProgresoCapitulo> =
        series[mangaId.toString()].orEmpty().mapKeys { it.key.toInt() }

    /** Page [pagina] (1-based) of a chapter is being read now; reaching the last page marks it read. */
    fun registrar(mangaId: Int, capituloId: Int, numero: Double, nombre: String, pagina: Int, paginas: Int) {
        val deSerie = series.getOrPut(mangaId.toString()) { mutableMapOf() }
        val antes = deSerie[capituloId.toString()]
        deSerie[capituloId.toString()] = ProgresoCapitulo(
            numero, nombre, pagina, paginas,
            leido = (antes?.leido == true) || (paginas > 0 && pagina >= paginas),
            cuando = reloj.epochMs() / 1000.0,
        )
        cambio()
    }

    /** By hand (the chapter list's menu). */
    fun marcar(mangaId: Int, capitulos: List<Triple<Int, Double, String>>, leido: Boolean) {
        val deSerie = series.getOrPut(mangaId.toString()) { mutableMapOf() }
        val ahora = reloj.epochMs() / 1000.0
        for ((id, numero, nombre) in capitulos) {
            val antes = deSerie[id.toString()]
            deSerie[id.toString()] = (antes ?: ProgresoCapitulo(numero, nombre, cuando = ahora)).copy(leido = leido)
        }
        cambio()
    }

    /**
     * Where the series went furthest: the most advanced chapter (by number) opened or read. When it's ahead of the
     * last chapter opened, you were re-reading an earlier one.
     */
    fun masLejos(mangaId: Int): Pair<Int, ProgresoCapitulo>? =
        de(mangaId).entries.maxWithOrNull(compareBy({ it.value.numero }, { it.value.cuando }))?.toPair()

    private fun cambio() {
        _version.value++
        if (guardado?.isActive == true) return
        guardado = alcance.launch {
            delay(ESPERA_GUARDADO_MS)
            guardar()
        }
    }

    fun guardar() {
        guardado?.cancel()
        guardado = null
        datos?.escribir(ARCHIVO, serializador, series)
    }

    companion object {
        const val ARCHIVO = "progreso-capitulos.json"
        const val ESPERA_GUARDADO_MS = 2000L
    }
}
