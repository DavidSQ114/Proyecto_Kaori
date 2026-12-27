package kaori.ui.lector

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.setValue
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kaori.nucleo.servidor.Cargas
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * Pages for the reader: downloaded through the server (which reads downloaded chapters from disk), retried
 * after a pause like Kaori 1 (a site answering "429" while a chapter's pages load at once), decoded at the
 * width shown, and the recent ones kept in memory (at most [limiteBytes]).
 *
 * Two memories, because a decoded webtoon page can take 30 MB and the same page as the site sends it ~300 KB:
 * the whole chapter is fetched ahead as it comes ([precargar], compressed, at most [limiteComprimidas]), so scrolling
 * never waits for the site; only the few pages around the one being read are decoded ahead (the reader asks).
 * What belongs to chapters no longer in the reader is let go ([soltarExcepto]).
 */
class CargadorPaginas(
    private val limiteBytes: Long = 400L * 1024 * 1024,
    private val limiteComprimidas: Long = 160L * 1024 * 1024,
) {
    private val http = HttpClient().config { install(HttpTimeout) { requestTimeoutMillis = 60_000 } }
    private val turno = Semaphore(4)
    // Fetching ahead goes two at a time and never takes the turns the pages on screen need
    private val turnoPrecarga = Semaphore(2)
    private val cerrojo = Mutex()
    private val memoria = LinkedHashMap<String, PaginaDecodificada>(64, 0.75f, true)
    private var usados = 0L
    private val comprimidas = LinkedHashMap<String, ByteArray>(64, 0.75f, true)
    private var usadasComprimidas = 0L
    // A page being fetched: whoever asks for it meanwhile waits for that same download
    private val enCamino = HashMap<String, Deferred<ByteArray>>()
    // Each page's width / height, known as soon as it arrives: before it's decoded it already takes its real height in the
    // strip, so nothing moves when it shows up (scrolling up, a page growing from its placeholder pushed the strip)
    private val proporciones = mutableStateMapOf<String, Float>()
    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    suspend fun cargar(url: String, ancho: Int): PaginaDecodificada {
        val clave = "$ancho|$url"
        cerrojo.withLock { memoria[clave] }?.let { return it }
        val datos = bytes(url, turno)
        val pagina = decodificarPagina(datos, ancho)
        proporciones[url] = pagina.anchoOriginal.toFloat() / pagina.altoOriginal
        cerrojo.withLock {
            memoria[clave]?.let { usados -= it.bytes }
            memoria[clave] = pagina
            usados += pagina.bytes
            val it = memoria.entries.iterator()
            while (usados > limiteBytes && it.hasNext()) {
                val viejo = it.next()
                if (viejo.key == clave) continue
                usados -= viejo.value.bytes
                it.remove()
            }
        }
        return pagina
    }

    /** The page's width / height if it has arrived (read in composition: the placeholder grows to it). */
    fun proporcion(url: String): Float? = proporciones[url]

    /** Fetches [url] as the site sends it, to have it when it's shown (nothing if it's already here). */
    suspend fun precargar(url: String) {
        if (cerrojo.withLock { url in comprimidas || memoria.keys.any { it.endsWith("|$url") } }) return
        runCatching { bytes(url, turnoPrecarga) }
    }

    /** The compressed page: from memory, from a download already on its way, or fetched now. */
    private suspend fun bytes(url: String, cola: Semaphore): ByteArray {
        val trabajo = cerrojo.withLock {
            comprimidas[url]?.let { return it }
            enCamino[url] ?: alcance.async {
                // Kept by the loader itself: a page leaving the screen doesn't cancel what others wait for
                try {
                    cola.withPermit { descargar(url) }.also { d -> medirPagina(d)?.let { proporciones[url] = it }; cerrojo.withLock { guardarComprimida(url, d) } }
                } finally {
                    cerrojo.withLock { enCamino.remove(url) }
                }
            }.also { enCamino[url] = it }
        }
        return trabajo.await()
    }

    /** The reader closed: what's still downloading for it stops. */
    fun cerrar() = alcance.cancel()

    private fun guardarComprimida(url: String, datos: ByteArray) {
        if (url in comprimidas) return
        comprimidas[url] = datos
        usadasComprimidas += datos.size
        val it = comprimidas.entries.iterator()
        while (usadasComprimidas > limiteComprimidas && it.hasNext()) {
            val vieja = it.next()
            if (vieja.key == url) continue
            usadasComprimidas -= vieja.value.size
            it.remove()
        }
    }

    /** Lets go of every page (both memories) whose address isn't in [urls]: the chapters left behind. */
    suspend fun soltarExcepto(urls: Set<String>) = cerrojo.withLock {
        comprimidas.keys.filter { it !in urls }.forEach { k -> comprimidas.remove(k)?.let { usadasComprimidas -= it.size } }
        memoria.keys.filter { it.substringAfter('|') !in urls }.forEach { k -> memoria.remove(k)?.let { usados -= it.bytes } }
    }

    /** The page as the site gives it, at full size (capture mode cuts from it). */
    suspend fun original(url: String): ByteArray = bytes(url, turno)

    // The brake: a site that starts answering with its bot check (or 403 / 429 / 503) isn't asked again at once. That
    // failure isn't retried, and after a few in a row nothing more is requested from it for a while: asking on (a whole
    // chapter fetched ahead, each page retried) is what makes a site like Ragna Scans distrust the connection for hours
    private var fallosDeBloqueo = 0
    private var pausaHasta: TimeMark? = null

    /** Goes up when a pause ends: the pages that failed during it try again by themselves (the reader watches it). */
    var reanudaciones by mutableIntStateOf(0)
        private set

    fun reanudar() { reanudaciones++ }

    /** The brake as if the site had just answered with its bot check (self-test script only). */
    internal suspend fun pausarDePrueba(segundos: Long) = cerrojo.withLock { pausaHasta = TimeSource.Monotonic.markNow() + segundos.seconds }

    /** While the site is being left alone after its bot check: the seconds left, else null. */
    fun segundosDePausa(): Long? = pausaHasta?.let { m -> (-m.elapsedNow()).inWholeSeconds.takeIf { it > 0 } }

    private suspend fun descargar(url: String): ByteArray {
        var ultimo: Exception? = null
        for (espera in listOf(0L, 1_000L, 3_000L, 8_000L)) {
            if (espera > 0) delay(espera)
            segundosDePausa()?.let { throw IllegalStateException(Cargas.sitioEnPausa(it)) }
            try {
                val r = http.get(url)
                if (r.status.value !in 200..299) {
                    val detalle = runCatching { r.bodyAsText().take(2_000) }.getOrDefault("")
                    if (r.status.value in BLOQUEOS || SEÑAL_BLOQUEO.containsMatchIn(detalle)) throw Bloqueo("La fuente respondió ${r.status.value} (el sitio está frenando las descargas)")
                    throw IllegalStateException("La fuente respondió ${r.status.value}")
                }
                val datos = r.bodyAsBytes()
                // Some sites answer image requests with a web page (anti-hotlink / bot check)
                val tipo = r.headers[HttpHeaders.ContentType].orEmpty()
                if (tipo.startsWith("text/") || datos.firstOrNull { it > ' '.code.toByte() } == '<'.code.toByte()) {
                    throw Bloqueo("La fuente devolvió una página web en lugar de la imagen (posible bloqueo del sitio)")
                }
                cerrojo.withLock { fallosDeBloqueo = 0 }
                return datos
            } catch (e: CancellationException) {
                throw e
            } catch (e: Bloqueo) {
                cerrojo.withLock {
                    fallosDeBloqueo++
                    if (fallosDeBloqueo >= FALLOS_HASTA_PAUSA) {
                        pausaHasta = TimeSource.Monotonic.markNow() + PAUSA
                        fallosDeBloqueo = 0
                    }
                }
                throw IllegalStateException(e.message)
            } catch (e: Exception) {
                ultimo = e
            }
        }
        throw ultimo ?: IllegalStateException("No se pudo cargar la página")
    }

    private class Bloqueo(mensaje: String) : Exception(mensaje)

    suspend fun olvidar(url: String) = cerrojo.withLock {
        memoria.keys.filter { it.endsWith("|$url") }.forEach { k -> memoria.remove(k)?.let { usados -= it.bytes } }
        comprimidas.remove(url)?.let { usadasComprimidas -= it.size }
    }
}

private val BLOQUEOS = setOf(403, 429, 503)
// What the server passes on from the site when it's its bot check rather than a missing page
private val SEÑAL_BLOQUEO = Regex("""(403|429|503)|cloudflare|just a moment|one moment|challenge|captcha|too many requests""", RegexOption.IGNORE_CASE)
private const val FALLOS_HASTA_PAUSA = 3
private val PAUSA = 90.seconds
