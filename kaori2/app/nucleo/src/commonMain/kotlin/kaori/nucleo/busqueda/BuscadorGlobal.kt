package kaori.nucleo.busqueda

import kaori.nucleo.identidad.NombresSerie
import kaori.nucleo.modelos.Fuente
import kaori.nucleo.modelos.Manga
import kaori.nucleo.modelos.TipoListado
import kaori.nucleo.red.Reloj
import kaori.nucleo.red.RelojSistema
import kaori.nucleo.servidor.Servidor
import kaori.nucleo.texto.SIMILITUD_MINIMA
import kaori.nucleo.texto.coincidenciaFlexible
import kaori.nucleo.texto.consultasMasFlexibles
import kaori.nucleo.texto.normalizar
import kaori.nucleo.texto.similitud
import kaori.nucleo.texto.similitudSinOrden
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout

/** What happens during a global search, for the screen to show as it arrives. */
sealed interface EventoBusqueda {
    data class Buscando(val fuente: Fuente) : EventoBusqueda
    data class Encontrado(val fuente: Fuente, val mangas: List<Manga>) : EventoBusqueda
    data class Terminado(val fuente: Fuente, val sinRespuesta: Boolean = false) : EventoBusqueda
    data class SegundaRonda(val nombres: List<String>, val fuentes: Int) : EventoBusqueda
}

/**
 * Search every source for a series (Kaori 1's widgets/pages/search.py). A known series is searched with all its
 * names (English, Spanish, translations): each source tries them in order until one gives results that look
 * like the series; results show as they arrive; a source that doesn't answer in [TIEMPO_FUENTE_MS] found
 * nothing. Free text is one plain search, accent-tolerant.
 */
class BuscadorGlobal(private val servidor: Servidor, private val reloj: Reloj = RelojSistema) {
    // Source id -> the ids it returns for any query (some broken searches always give "featured" series)
    private val fijos = HashMap<String, CompletableDeferred<Set<Int>>>()
    private val cerrojo = Mutex()

    /** [nombres]: one text (free search) or every name of a series. */
    suspend fun buscar(nombres: List<String>, fuentes: List<Fuente>, evento: suspend (EventoBusqueda) -> Unit) = coroutineScope {
        val nombresUnicos = nombres.filter { it.isNotEmpty() }.distinct().take(MAX_NOMBRES)
        if (nombresUnicos.isEmpty()) return@coroutineScope
        val conocida = nombresUnicos.size > 1
        val encontrados = LinkedHashMap<String, List<Manga>>()  // in answer order, like Kaori 1
        val cerrojoEncontrados = Mutex()

        suspend fun unaFuente(f: Fuente, consultas: List<String>, relevantes: List<String>?, conservar: Boolean) {
            evento(EventoBusqueda.Buscando(f))
            var sinRespuesta = false
            try {
                withTimeout(TIEMPO_FUENTE_MS) {
                    val mangas = buscarNombres(f, consultas, relevantes)
                    if (mangas.isNotEmpty() || !conservar) {
                        cerrojoEncontrados.withLock { encontrados[f.id] = mangas }
                        evento(EventoBusqueda.Encontrado(f, mangas))
                    }
                }
            } catch (e: TimeoutCancellationException) {
                sinRespuesta = true
                println("[search] ${f.nombre}: sin respuesta en ${TIEMPO_FUENTE_MS / 1000} s, se da por vacía")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The source failed (down, Cloudflare): nothing from it
            }
            evento(EventoBusqueda.Terminado(f, sinRespuesta))
        }

        coroutineScope {
            for (f in fuentes) launch { unaFuente(f, nombresUnicos, if (conocida) nombresUnicos else null, conservar = false) }
        }
        if (!conocida) return@coroutineScope

        // Second round: the names some sources answered with ("Cambio de trabajo" for "Ctrl+Alt+Resign"), asked to
        // the sources that found nothing. One round only, never a name already tried.
        val probados = nombresUnicos.map(::normalizar).toSet()
        val cuentas = LinkedHashMap<String, Int>()
        val originales = HashMap<String, String>()
        for (mangas in encontrados.values) for (m in mangas) {
            val clave = normalizar(m.titulo)
            if (clave.isNotEmpty() && clave !in probados && esRelevante(m.titulo, nombresUnicos)) {
                cuentas[clave] = (cuentas[clave] ?: 0) + 1
                originales.getOrPut(clave) { m.titulo.trim(' ', '.') }
            }
        }
        val nuevos = cuentas.entries.sortedByDescending { it.value }.take(NOMBRES_SEGUNDA_RONDA).map { originales.getValue(it.key) }
        val vacias = fuentes.filter { f -> encontrados[f.id].orEmpty().none { esRelevante(it.titulo, nombresUnicos) } }
        if (nuevos.isEmpty() || vacias.isEmpty()) return@coroutineScope
        evento(EventoBusqueda.SegundaRonda(nuevos, vacias.size))
        coroutineScope {
            for (f in vacias) launch { unaFuente(f, nuevos, nombresUnicos + nuevos, conservar = true) }
        }
    }

    /** One source with several names: it keeps trying until one gives results there (Spanish scans list series
     *  under their own names). */
    private suspend fun buscarNombres(f: Fuente, consultas: List<String>, relevantes: List<String>?): List<Manga> {
        val relevantesA = relevantes ?: if (consultas.size > 1) consultas else null
        var mangas = emptyList<Manga>()
        var consulta = consultas.first()
        val inicio = reloj.monotonicoMs()
        for ((i, q) in consultas.withIndex()) {
            consulta = q
            if (i > 0 && reloj.monotonicoMs() - inicio > PRESUPUESTO_FUENTE_MS) break  // a slow source doesn't get every name
            // Accent / stem retries only where they pay off: the typed text and the Spanish names
            val flexible = consultas.size == 1 || NombresSerie.pareceEspanol(q)
            mangas = buscarUna(f, q, flexible)
            // Several names: keep only what looks like one of them ("Ctrl+Alt+Resign" answered with "Yuri Is My Job"
            // hasn't found it), else try the next name
            if (relevantesA != null) mangas = mangas.filter { esRelevante(it.titulo, relevantesA) }
            if (mangas.isNotEmpty()) break
        }
        val fijas = if (mangas.isNotEmpty()) resultadosFijos(f) else emptySet()
        // Drop the source's fixed block unless an item really matches what was searched
        return mangas.filter { it.id !in fijas || similitud(consulta, it.titulo) >= SIMILITUD_MINIMA }
    }

    private suspend fun buscarUna(f: Fuente, q: String, flexible: Boolean): List<Manga> {
        var mangas = servidor.paginaFuente(f.id, TipoListado.SEARCH, 1, q).mangas
        if (mangas.isEmpty() && flexible) {
            // Nothing for the exact text: retry without accents / with a word stem ("operacion" -> "Operación")
            for ((alternativa, filtrar) in consultasMasFlexibles(q)) {
                val otra = try { servidor.paginaFuente(f.id, TipoListado.SEARCH, 1, alternativa).mangas } catch (e: CancellationException) { throw e } catch (e: Exception) { continue }
                mangas = if (filtrar) otra.filter { coincidenciaFlexible(q, it.titulo) } else otra
                if (mangas.isNotEmpty()) break
            }
        }
        return mangas
    }

    /** The ids a source returns for a nonsense query (once per session). */
    private suspend fun resultadosFijos(f: Fuente): Set<Int> {
        var propia = false
        val promesa = cerrojo.withLock { fijos.getOrPut(f.id) { propia = true; CompletableDeferred() } }
        if (propia) {
            promesa.complete(
                try { servidor.paginaFuente(f.id, TipoListado.SEARCH, 1, CONSULTA_CANARIO).mangas.map { it.id }.toSet() }
                catch (e: CancellationException) { cerrojo.withLock { fijos.remove(f.id) }; throw e }
                catch (e: Exception) { emptySet() },
            )
        }
        return promesa.await()
    }

    companion object {
        const val PRESUPUESTO_FUENTE_MS = 25_000L  // a source may spend trying further names
        // A source that is down or rate-limited (Nexus, EternalMangas) counts as "nothing" instead of holding the search
        const val TIEMPO_FUENTE_MS = 40_000L
        const val NOMBRES_SEGUNDA_RONDA = 2
        const val MAX_NOMBRES = 7
        const val CONSULTA_CANARIO = "zqxjvkaori"
        const val PALABRAS_NOMBRE_CORTO = 2
        const val SIMILITUD_NOMBRE_CORTO = 0.8

        /** The result looks like one of the series' names. A one- or two-word name ("Preparación", "Set Up") has
         *  to resemble the whole title: "Academia de preparación" merely contains it. */
        fun esRelevante(titulo: String, nombres: List<String>): Boolean = nombres.any { nombre ->
            if (normalizar(nombre).split(' ').count { it.length > 2 } <= PALABRAS_NOMBRE_CORTO) similitudSinOrden(nombre, titulo) >= SIMILITUD_NOMBRE_CORTO
            else similitud(nombre, titulo) >= SIMILITUD_MINIMA || coincidenciaFlexible(nombre, titulo)
        }
    }
}
