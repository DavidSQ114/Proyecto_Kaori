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

/** A chapter read on the server (by its web on another device): [pagina] 0-based, [leidoEn] in seconds. */
data class LecturaServidor(
    val mangaId: Int, val titulo: String, val portada: String?,
    val capituloId: Int, val capituloNombre: String, val pagina: Int, val paginas: Int,
    val leido: Boolean, val leidoEn: Long, val capitulosDeLaSerie: Int = 0,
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

    /**
     * Brings in what was read on the server after Kaori's own entry (the server's web on a phone or tablet): that
     * series' chapter, page and time, or a new entry. The time spent there isn't known (the web doesn't keep it).
     * A few seconds of margin: with «Progreso en el servidor» Kaori itself writes there as it reads. Returns how many
     * entries changed.
     */
    fun traerDelServidor(lecturas: List<LecturaServidor>): Int {
        var cambios = 0
        for (l in lecturas) {
            if (l.leidoEn <= 0 || l.leidoEn > ahora() + MARGEN_SERVIDOR_S) continue
            val clave = l.mangaId.toString()
            val anterior = entradas[clave]
            if (anterior != null && l.leidoEn <= anterior.leidoEn + MARGEN_SERVIDOR_S) {
                // Version 24 kept the server's cover path ("/api/v1/manga/1/thumbnail"), which shows nothing: mend it
                if (anterior.portada?.startsWith("/") == true && l.portada?.startsWith("http") == true) {
                    entradas[clave] = anterior.copy(portada = l.portada); cambios++
                }
                continue
            }
            val base = anterior ?: EntradaHistorial(l.mangaId)
            entradas[clave] = base.copy(
                titulo = l.titulo.ifBlank { base.titulo }, portada = l.portada ?: base.portada,
                capituloId = l.capituloId, capituloNombre = l.capituloNombre,
                // Finished there: on its last page (Continuar goes on to the next one)
                pagina = if (l.leido && l.paginas > 0) l.paginas else (l.pagina + 1).coerceAtLeast(1),
                paginas = l.paginas.takeIf { it > 0 } ?: base.paginas, leidoEn = l.leidoEn.toDouble(),
                capitulosNuevos = if (anterior == null) 0 else base.capitulosNuevos,
                capitulosConocidos = base.capitulosConocidos ?: l.capitulosDeLaSerie.takeIf { it > 0 },
            )
            cambios++
        }
        if (cambios > 0) { recortar(); guardarPronto() }
        return cambios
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
        const val MARGEN_SERVIDOR_S = 5
    }
}
