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

/** One series in Tus Lecturas (Kaori 1's history.json entry, same keys). */
@Serializable
data class EntradaHistorial(
    @SerialName("manga_id") val mangaId: Int,
    /** Time spent reading it, in seconds. */
    @SerialName("seconds") val segundos: Double = 0.0,
    @SerialName("title") val titulo: String = "",
    @SerialName("thumbnail_url") val portada: String? = null,
    @SerialName("chapter_id") val capituloId: Int = 0,
    @SerialName("chapter_name") val capituloNombre: String = "",
    /** 1-based page being read. */
    @SerialName("page") val pagina: Int = 1,
    @SerialName("page_count") val paginas: Int = 0,
    /** Seconds since 1970. */
    @SerialName("last_read") val leidoEn: Double = 0.0,
    @SerialName("new_chapters") val capitulosNuevos: Int = 0,
    @SerialName("known_chapters") val capitulosConocidos: Int? = null,
    @SerialName("latest_chapter") val ultimoCapitulo: String? = null,
    @SerialName("checked") val comprobadoEn: Double? = null,
)

/**
 * Local reading history (Kaori 1's history.py): last chapter / page per series and time spent reading it,
 * newest first, at most 50. Saved 2 s after a change (reading a page changes it every few seconds).
 * Used from one thread (the interface's), like [alcance].
 */
class Historial(
    private val datos: Almacen?,
    private val alcance: CoroutineScope,
    private val reloj: Reloj = RelojSistema,
) {
    private val serializador = MapSerializer(String.serializer(), EntradaHistorial.serializer())
    private val entradas: MutableMap<String, EntradaHistorial> = datos?.leer(ARCHIVO, serializador)?.toMutableMap() ?: mutableMapOf()
    private val _lista = MutableStateFlow(ordenadas())
    /** The entries, newest first; changes when saved. */
    val lista: StateFlow<List<EntradaHistorial>> = _lista
    private var guardado: Job? = null

    private fun ahora() = reloj.epochMs() / 1000.0
    private fun ordenadas() = entradas.values.sortedByDescending { it.leidoEn }

    fun entradas(): List<EntradaHistorial> = ordenadas()
    fun de(mangaId: Int): EntradaHistorial? = entradas[mangaId.toString()]
    fun contiene(mangaId: Int) = mangaId.toString() in entradas

    /** Remember that [pagina] (1-based) of a chapter is being read now. */
    fun registrar(
        mangaId: Int, titulo: String, portada: String?,
        capituloId: Int, capituloNombre: String, pagina: Int, paginas: Int,
        capitulosDeLaSerie: Int,
    ) {
        val clave = mangaId.toString()
        val anterior = entradas[clave] ?: EntradaHistorial(mangaId)
        entradas[clave] = anterior.copy(
            titulo = titulo, portada = portada, capituloId = capituloId, capituloNombre = capituloNombre,
            pagina = pagina, paginas = paginas, leidoEn = ahora(),
            capitulosNuevos = 0,  // reading it means the new chapters were seen
            capitulosConocidos = if (capitulosDeLaSerie > 0) capitulosDeLaSerie else anterior.capitulosConocidos,
        )
        recortar()
        guardarPronto()
    }

    /** Stores the chapter count the update check found; returns how many are new since last time. */
    fun actualizarCapitulos(mangaId: Int, cuenta: Int, ultimoNombre: String): Int {
        val clave = mangaId.toString()
        val e = entradas[clave] ?: return 0
        val conocidos = e.capitulosConocidos ?: 0
        val nuevos = if (conocidos != 0) cuenta - conocidos else 0  // the first check only sets the baseline
        entradas[clave] = e.copy(
            capitulosConocidos = cuenta, ultimoCapitulo = ultimoNombre, comprobadoEn = ahora(),
            capitulosNuevos = if (nuevos > 0) e.capitulosNuevos + nuevos else e.capitulosNuevos,
        )
        guardarPronto()
        return maxOf(nuevos, 0)
    }

    fun marcarVisto(mangaId: Int) {
        val e = entradas[mangaId.toString()] ?: return
        if (e.capitulosNuevos != 0) {
            entradas[mangaId.toString()] = e.copy(capitulosNuevos = 0)
            guardarPronto()
        }
    }

    fun totalNuevos() = entradas.values.sumOf { it.capitulosNuevos }

    fun sumarTiempo(mangaId: Int, segundos: Double) {
        val e = entradas[mangaId.toString()] ?: return
        entradas[mangaId.toString()] = e.copy(segundos = e.segundos + segundos)
        guardarPronto()
    }

    fun quitar(mangaId: Int) {
        if (entradas.remove(mangaId.toString()) != null) guardarPronto()
    }

    private fun recortar() {
        for (e in ordenadas().drop(MAXIMO)) entradas.remove(e.mangaId.toString())
    }

    private fun guardarPronto() {
        if (guardado?.isActive == true) return
        guardado = alcance.launch {
            delay(ESPERA_GUARDADO_MS)
            guardar()
        }
    }

    /** Reads the file again (after bringing Kaori 1's readings in): save first, or what's not saved is lost. */
    fun recargar() {
        guardado?.cancel()
        entradas.clear()
        datos?.leer(ARCHIVO, serializador)?.let { entradas.putAll(it) }
        _lista.value = ordenadas()
    }

    /** Saves now (on closing). */
    fun guardar() {
        guardado?.cancel()
        guardado = null
        datos?.escribir(ARCHIVO, serializador, entradas)
        _lista.value = ordenadas()
    }

    companion object {
        const val ARCHIVO = "history.json"
        const val MAXIMO = 50
        const val ESPERA_GUARDADO_MS = 2000L
    }
}
