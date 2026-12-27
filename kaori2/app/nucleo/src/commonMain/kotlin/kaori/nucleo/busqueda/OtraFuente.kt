package kaori.nucleo.busqueda

import kaori.nucleo.modelos.Capitulo
import kaori.nucleo.modelos.Fuente
import kaori.nucleo.modelos.Manga
import kaori.nucleo.servidor.Servidor
import kaori.nucleo.texto.mejorCoincidencia
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlin.math.abs

/** The same chapter in another source: where to read it when its own site won't give it. */
data class CapituloEnOtraFuente(val fuente: Fuente, val manga: Manga, val capitulo: Capitulo)

/**
 * «Leer en otra fuente»: the series searched in every other source by all its names (the global search), the
 * closest result of each opened, and the chapter with the same number looked for in it. Gentle with the sites:
 * at most [CONSULTAS_A_LA_VEZ] chapter lists at a time, and it stops once [maximo] sources have the chapter.
 */
class OtraFuente(private val servidor: Servidor, private val buscador: BuscadorGlobal = BuscadorGlobal(servidor)) {

    /**
     * [excepto]: the source that failed (left out). [numero]: the chapter's number; 0 or less is a chapter without one
     * (a «Novela», an extra), which can't be matched: nothing is searched. [alAvanzar]: sources answered / total.
     */
    suspend fun buscar(
        nombres: List<String>,
        fuentes: List<Fuente>,
        excepto: String?,
        numero: Double,
        maximo: Int = 3,
        alAvanzar: suspend (Int, Int) -> Unit = { _, _ -> },
        alEncontrar: suspend (CapituloEnOtraFuente) -> Unit,
    ) {
        if (numero <= 0.0 || nombres.isEmpty()) return
        val otras = fuentes.filter { it.id != excepto }
        if (otras.isEmpty()) return
        val turno = Semaphore(CONSULTAS_A_LA_VEZ)
        val cerrojo = Mutex()
        var encontradas = 0
        var terminadas = 0
        var total = otras.size
        var bastan = false
        try {
            coroutineScope {
                val ambito = this
                buscador.buscar(nombres, otras) { e ->
                    when (e) {
                        is EventoBusqueda.Encontrado -> {
                            val m = mejorCoincidencia(nombres, e.mangas) { it.titulo } ?: return@buscar
                            launch {
                                val c = turno.withPermit {
                                    if (cerrojo.withLock { encontradas >= maximo }) null else capitulo(m.id, numero)
                                } ?: return@launch
                                val (seguir, ultima) = cerrojo.withLock {
                                    val s = encontradas < maximo
                                    if (s) encontradas++
                                    s to (encontradas >= maximo)
                                }
                                if (!seguir) return@launch
                                alEncontrar(CapituloEnOtraFuente(e.fuente, m, c))
                                // Enough sources have it: the searches still running are stopped
                                if (ultima) { bastan = true; ambito.cancel() }
                            }
                        }
                        is EventoBusqueda.Terminado -> {
                            val (hechas, de) = cerrojo.withLock { ++terminadas to total }
                            alAvanzar(hechas, de)
                        }
                        is EventoBusqueda.SegundaRonda -> cerrojo.withLock { total += e.fuentes }
                        is EventoBusqueda.Buscando -> Unit
                    }
                }
            }
        } catch (e: CancellationException) {
            if (!bastan) throw e
            currentCoroutineContext().ensureActive()  // stopped from outside too: that one goes on
        }
    }

    /** The chapter numbered [numero] in that series: from its site, else as the server last saw it. */
    private suspend fun capitulo(mangaId: Int, numero: Double): Capitulo? {
        val capitulos = try {
            servidor.manga(mangaId).capitulos
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            runCatching { servidor.mangaGuardada(mangaId)?.capitulos }.getOrNull().orEmpty()
        }
        return capitulos.filter { abs(it.numero - numero) < 0.001 }.maxByOrNull { it.orden }
    }

    companion object {
        const val CONSULTAS_A_LA_VEZ = 2
    }
}
