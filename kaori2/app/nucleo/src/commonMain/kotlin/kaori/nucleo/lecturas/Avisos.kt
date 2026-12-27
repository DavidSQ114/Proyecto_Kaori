package kaori.nucleo.lecturas

import kaori.nucleo.almacen.Almacen
import kaori.nucleo.red.Reloj
import kaori.nucleo.red.RelojSistema
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

/** One notice: new chapters of a series you read, found at [cuando] (epoch seconds). */
@Serializable
data class AvisoCapitulo(
    @SerialName("manga_id") val mangaId: Int,
    @SerialName("title") val titulo: String,
    @SerialName("cover") val portada: String? = null,
    @SerialName("chapter") val capitulo: String,
    @SerialName("new") val nuevos: Int = 1,
    @SerialName("at") val cuando: Double,
    /** Why Kaori was looking right then, in words ("La esperaba hoy, viernes"): the calendar's watch. */
    @SerialName("reason") val motivo: String? = null,
    @SerialName("seen") val visto: Boolean = false,
) {
    val clave: String get() = "$mangaId|$capitulo"
}

/**
 * Kaori 2's notices inside the app (never Windows'): every new chapter the update check finds, newest first, kept
 * in usuario\avisos.json (the last [MAXIMO]) until you see them. A notice for the same chapter of the same series
 * isn't repeated.
 */
class BuzonAvisos(private val datos: Almacen?, private val reloj: Reloj = RelojSistema) {
    private val serializador = ListSerializer(AvisoCapitulo.serializer())
    private val _lista = MutableStateFlow(datos?.leer(ARCHIVO, serializador).orEmpty().sortedByDescending { it.cuando })
    val lista: StateFlow<List<AvisoCapitulo>> = _lista

    fun sinVer(): Int = _lista.value.count { !it.visto }

    /** Adds what was found; returns the ones that are really new (not noticed before). */
    fun agregar(novedades: List<Novedad>, portadas: Map<Int, String?>, motivos: Map<Int, String> = emptyMap()): List<AvisoCapitulo> {
        val ya = _lista.value.map { it.clave }.toSet()
        val ahora = reloj.epochMs() / 1000.0
        val nuevos = novedades.map { n ->
            AvisoCapitulo(n.mangaId, n.titulo, portadas[n.mangaId], n.ultimo, n.nuevos, ahora, motivos[n.mangaId])
        }.filter { it.clave !in ya }
        if (nuevos.isEmpty()) return nuevos
        guardar((nuevos + _lista.value).take(MAXIMO))
        return nuevos
    }

    fun marcarVistos() {
        if (_lista.value.none { !it.visto }) return
        guardar(_lista.value.map { it.copy(visto = true) })
    }

    /** The notices of a series are seen once you open it or read it. */
    fun marcarVistosDe(mangaId: Int) {
        if (_lista.value.none { it.mangaId == mangaId && !it.visto }) return
        guardar(_lista.value.map { if (it.mangaId == mangaId) it.copy(visto = true) else it })
    }

    fun vaciar() = guardar(emptyList())

    private fun guardar(nueva: List<AvisoCapitulo>) {
        _lista.value = nueva
        datos?.escribir(ARCHIVO, serializador, nueva)
    }

    companion object {
        const val ARCHIVO = "avisos.json"
        const val MAXIMO = 100
    }
}
