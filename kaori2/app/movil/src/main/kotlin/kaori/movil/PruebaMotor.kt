package kaori.movil

import android.content.Context
import android.content.pm.ApplicationInfo
import kaori.nucleo.modelos.TipoListado
import kaori.nucleo.servidor.Servidor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File

/**
 * Debug builds only: every installed source tried as the user would (popular, a search, a series, its chapters,
 * a page of the first chapter, the cover), each step timed, into `files/prueba-motor.txt` and logcat ("[prueba]").
 * Started with `adb shell am start -n …/kaori.movil.MainActivity --ez prueba true` (optionally `--es fuentes "Ikigai,Olympus"`).
 */
object PruebaMotor {
    fun disponible(contexto: Context) = contexto.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

    suspend fun correr(contexto: Context, servidor: Servidor, solo: List<String>) = withContext(Dispatchers.IO) {
        val salida = File(contexto.filesDir, "prueba-motor.txt")
        val lineas = mutableListOf<String>()
        fun anotar(t: String) { println("[prueba] $t"); synchronized(lineas) { lineas += t } }
        // The languages chosen in Explorar (es + en by default), as the screens show them
        val idiomas = servidor.idiomasExplorar() ?: listOf("es", "en")
        val fuentes = Servidor.fuentesVisibles(servidor.fuentes(), idiomas).filter { it.id != "0" }
            .filter { f -> solo.isEmpty() || solo.any { f.nombre.contains(it, ignoreCase = true) } }
        anotar("${fuentes.size} fuentes (${idiomas.joinToString()})")
        val turno = Semaphore(4)
        val resultados = coroutineScope {
            fuentes.map { f ->
                async {
                    turno.withPermit {
                        val pasos = mutableListOf<String>()
                        suspend fun <T> paso(nombre: String, bloque: suspend () -> T): T {
                            val inicio = System.currentTimeMillis()
                            try {
                                val r = withTimeout(90_000) { bloque() }
                                pasos += "$nombre ok ${System.currentTimeMillis() - inicio}ms"
                                return r
                            } catch (e: Throwable) {
                                pasos += "$nombre FALLO ${System.currentTimeMillis() - inicio}ms: ${e::class.simpleName}: ${e.message?.take(160)}"
                                throw e
                            }
                        }
                        val ok = runCatching {
                            val populares = paso("populares") { servidor.paginaFuente(f.id, TipoListado.POPULAR, 1) }
                            pasos += "  ${populares.mangas.size} series, hayMas=${populares.hayMas}"
                            runCatching { paso("recientes") { servidor.paginaFuente(f.id, TipoListado.LATEST, 1) }.also { pasos += "  ${it.mangas.size} series" } }
                            val primera = populares.mangas.firstOrNull() ?: error("sin series")
                            val palabra = primera.titulo.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= 4 }.maxByOrNull { it.length }
                                ?: primera.titulo.take(6)
                            runCatching {
                                val b = paso("buscar «$palabra»") { servidor.paginaFuente(f.id, TipoListado.SEARCH, 1, palabra) }
                                pasos += "  ${b.mangas.size} resultados" + if (b.mangas.none { it.id == primera.id }) " (sin la de origen)" else ""
                            }
                            runCatching { paso("portada") { servidor.bytes(servidor.url(primera.portada) ?: error("sin portada")) }.also { pasos += "  ${it.size} bytes" } }
                            val serie = paso("ficha") { servidor.manga(primera.id) }
                            pasos += "  «${serie.titulo}» ${serie.capitulos.size} capítulos, ${serie.generos.size} géneros, estado ${serie.estado}"
                            val capitulo = serie.capitulos.minByOrNull { it.orden } ?: error("sin capítulos")
                            val paginas = paso("páginas cap. ${capitulo.numero}") { servidor.paginasCapitulo(capitulo.id) }
                            pasos += "  ${paginas.urls.size} páginas"
                            val imagen = paso("página 1") { servidor.bytes(servidor.url(paginas.urls.first()) ?: paginas.urls.first()) }
                            pasos += "  ${imagen.size} bytes"
                            runCatching { paso("filtros") { servidor.filtrosFuente(f.id) }.also { pasos += "  ${it.size} filtros" } }
                            runCatching { paso("ajustes") { servidor.preferenciasFuente(f.id) }.also { pasos += "  ${it.size} ajustes" } }
                        }.isSuccess
                        anotar("${if (ok) "BIEN" else "MAL "} ${f.nombre} (${f.idioma})")
                        pasos.forEach { anotar("    $it") }
                        salida.writeText(synchronized(lineas) { lineas.joinToString("\n") })
                        Triple(f.nombre, ok, pasos)
                    }
                }
            }.awaitAll()
        }
        anotar("Resumen: ${resultados.count { it.second }} bien, ${resultados.count { !it.second }} mal: " +
            resultados.filter { !it.second }.joinToString { it.first })
        salida.writeText(lineas.joinToString("\n"))
    }
}
