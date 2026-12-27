package kaori.ui.lector

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A site answering with its bot check is asked once per page, and after three such answers not at all for a while. */
class FrenoBloqueoTest {
    private lateinit var servidor: HttpServer
    private val peticiones = AtomicInteger()
    private var estado = 429
    private var cuerpo = "HTTP error 429: Too Many Requests"

    @BeforeTest
    fun arrancar() {
        servidor = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { t ->
                peticiones.incrementAndGet()
                val b = cuerpo.toByteArray()
                t.responseHeaders.add("Content-Type", "text/plain")
                t.sendResponseHeaders(estado, b.size.toLong())
                t.responseBody.use { it.write(b) }
            }
            start()
        }
    }

    @AfterTest
    fun parar() = servidor.stop(0)

    private fun url(n: Int) = "http://127.0.0.1:${servidor.address.port}/api/v1/manga/1/chapter/1/page/$n"

    @Test
    fun noReintentaUnBloqueoYLuegoSePausa() = runBlocking {
        val c = CargadorPaginas()
        repeat(3) { n ->
            val e = runCatching { c.original(url(n)) }.exceptionOrNull()
            assertNotNull(e)
            assertTrue("frenando" in e.message.orEmpty(), e.message)
        }
        assertEquals(3, peticiones.get(), "un bloqueo no se reintenta")
        assertNotNull(c.segundosDePausa())
        val e = runCatching { c.original(url(9)) }.exceptionOrNull()
        assertTrue("deja de pedirle" in e?.message.orEmpty(), e?.message)
        assertEquals(3, peticiones.get(), "en pausa no se pide nada al sitio")
        c.precargar(url(10))
        assertEquals(3, peticiones.get(), "ni siquiera por adelantado")
        c.cerrar()
    }

    @Test
    fun unFalloCorrienteSigueReintentandose() = runBlocking {
        estado = 404; cuerpo = "not found"
        val c = CargadorPaginas()
        assertNotNull(runCatching { c.original(url(0)) }.exceptionOrNull())
        assertEquals(4, peticiones.get(), "lo de siempre: cuatro intentos")
        assertNull(c.segundosDePausa())
        c.cerrar()
    }
}
