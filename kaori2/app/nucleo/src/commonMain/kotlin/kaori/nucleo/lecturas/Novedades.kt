package kaori.nucleo.lecturas

import kaori.nucleo.servidor.Suwayomi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** New chapters found for one series. */
data class Novedad(val mangaId: Int, val titulo: String, val nuevos: Int, val ultimo: String)

/**
 * Looks for new chapters of the series in Tus Lecturas (Kaori 1's updates.py): the most recently read 30,
 * two at a time (gentle with the sites). The interface decides when (2 min after opening, then every few hours)
 * and shows the result inside Kaori only.
 */
object Novedades {
    const val ESPERA_INICIAL_S = 120
    const val MAX_SERIES = 30
    const val A_LA_VEZ = 2

    /** [solo]: just these series (the calendar's watch on their usual day); else the most recent [MAX_SERIES]. */
    suspend fun buscar(historial: Historial, servidor: Suwayomi, solo: Set<Int>? = null): List<Novedad> = coroutineScope {
        val turno = Semaphore(A_LA_VEZ)
        historial.entradas().take(MAX_SERIES).filter { solo == null || it.mangaId in solo }.map { entrada ->
            async {
                val manga = try {
                    turno.withPermit { servidor.manga(entrada.mangaId) }
                } catch (e: Exception) {
                    return@async null
                }
                val capitulos = manga.capitulos
                if (capitulos.isEmpty()) return@async null
                val masNuevo = capitulos.maxWith(compareBy({ it.numero }, { it.orden }))
                val nuevos = historial.actualizarCapitulos(entrada.mangaId, capitulos.size, masNuevo.nombre)
                if (nuevos > 0) Novedad(entrada.mangaId, entrada.titulo, nuevos, masNuevo.nombre) else null
            }
        }.awaitAll().filterNotNull()
    }

    /** (heading, body) of the notice inside Kaori. */
    fun aviso(encontradas: List<Novedad>): Pair<String, String> {
        if (encontradas.size == 1) {
            val n = encontradas.single()
            val titulo = if (n.nuevos == 1) "Nuevo capítulo de ${n.titulo}" else "${n.nuevos} capítulos nuevos de ${n.titulo}"
            return titulo to "Ya salió: ${n.ultimo}"
        }
        var cuerpo = encontradas.take(4).joinToString(", ") { "${it.titulo} (+${it.nuevos})" }
        if (encontradas.size > 4) cuerpo += "…"
        return "Capítulos nuevos en ${encontradas.size} series" to cuerpo
    }
}
