package kaori.nucleo.lecturas

import kaori.nucleo.almacen.Almacen
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

/** Leyendo / Pendiente / Completada / Abandonada (Kaori 1's tracker.py ids, kept in tracker.json). */
enum class EstadoLectura(val clave: String, val nombre: String) {
    LEYENDO("reading", "Leyendo"),
    PENDIENTE("plan", "Pendiente"),
    COMPLETADA("completed", "Completada"),
    ABANDONADA("dropped", "Abandonada");

    companion object {
        fun de(clave: String?) = entries.firstOrNull { it.clave == clave }
    }
}

/** How far into a series the user is, from where Tus Lecturas left it and the chapters the server knows. */
data class Progreso(val capitulosPorDelante: Int, val fraccionLeida: Double) {
    companion object {
        val NINGUNO = Progreso(0, 0.0)

        /** [actual]: the number of the chapter the user is at; [numeros]: every chapter's number. */
        fun de(actual: Double?, numeros: Collection<Double?>): Progreso {
            val conocidos = numeros.filterNotNull().filter { it >= 0 }.toSortedSet()
            if (actual == null || conocidos.isEmpty()) return NINGUNO
            return Progreso(conocidos.count { it > actual }, conocidos.count { it <= actual }.toDouble() / conocidos.size)
        }

        private val NUMERO = Regex("(\\d+(?:[.,]\\d+)?)")

        /** The number of the chapter a Tus Lecturas entry is at: the chapter's own number when known
         *  (>= 0), else the first number in its name ("Capítulo 47,5" -> 47.5). */
        fun numeroCapitulo(numeroConocido: Double?, nombre: String?): Double? {
            if (numeroConocido != null && numeroConocido >= 0) return numeroConocido
            return NUMERO.find(nombre ?: "")?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()
        }
    }
}

/**
 * The library as a tracker (Kaori 1's tracker.py). What the user chooses is kept; series never set get one
 * guessed: completed when every chapter is read and the series has finished, reading when it is in Tus
 * Lecturas, pending otherwise (in the library, not started).
 */
class Tracker(private val datos: Almacen?) {
    private val serializador = MapSerializer(String.serializer(), String.serializer())
    private val elegidos: MutableMap<String, String> = datos?.leer(ARCHIVO, serializador)?.toMutableMap() ?: mutableMapOf()
    private val _version = MutableStateFlow(0)
    /** Changes every time a status is set (for the screens to refilter). */
    val version: StateFlow<Int> = _version

    fun estadoDe(mangaId: Int, estadoSerie: String?, enTusLecturas: Boolean, progreso: Progreso): EstadoLectura {
        EstadoLectura.de(elegidos[mangaId.toString()])?.let { return it }
        if (enTusLecturas && progreso.capitulosPorDelante == 0 && progreso.fraccionLeida >= 0.99 && (estadoSerie ?: "") in TERMINADAS) {
            return EstadoLectura.COMPLETADA
        }
        return if (enTusLecturas) EstadoLectura.LEYENDO else EstadoLectura.PENDIENTE
    }

    fun elegido(mangaId: Int) = mangaId.toString() in elegidos

    /** Null goes back to the guessed status. */
    fun ponerEstado(mangaId: Int, estado: EstadoLectura?) {
        if (estado == null) elegidos.remove(mangaId.toString()) else elegidos[mangaId.toString()] = estado.clave
        datos?.escribir(ARCHIVO, serializador, elegidos)
        _version.value++
    }

    /** Reads the file again (after bringing Kaori 1's statuses in). */
    fun recargar() {
        elegidos.clear()
        datos?.leer(ARCHIVO, serializador)?.let { elegidos.putAll(it) }
        _version.value++
    }

    companion object {
        const val ARCHIVO = "tracker.json"
        val TERMINADAS = setOf("COMPLETED", "PUBLISHING_FINISHED", "CANCELLED")
    }
}
