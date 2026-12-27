package kaori.nucleo

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kaori.nucleo.filtros.Adulto
import kaori.nucleo.filtros.FiltroContenido
import kaori.nucleo.filtros.ModoRomance
import kaori.nucleo.modelos.Manga
import kaori.nucleo.servidor.Suwayomi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.util.Collections
import java.util.concurrent.Executors
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FiltroContenidoTest {
    private fun manga(id: Int, titulo: String, generos: List<String> = emptyList(), fuente: String = "1", descripcion: String? = null) =
        Manga(id = id, titulo = titulo, generos = generos, fuenteId = fuente, descripcion = descripcion)

    @Test
    fun modosYOcultas() = runTest {
        var modo = ModoRomance.TODOS
        var adultos = false
        val filtro = FiltroContenido(null, null, Adulto(null), null, this, { modo }, { adultos })
        val bl = manga(1, "Amor entre chicos", listOf("Boys Love"))
        val gl = manga(2, "Flores", listOf("Yuri"))
        val adulta = manga(3, "Negocios", listOf("+18", "Drama"))
        val normal = manga(4, "Solo Leveling", listOf("Acción"))

        assertFalse(listOf(bl, gl, adulta, normal).any(filtro::bloqueada))
        modo = ModoRomance.SIN_BL
        assertTrue(filtro.bloqueada(bl)); assertFalse(filtro.bloqueada(gl))
        modo = ModoRomance.NINGUNO
        assertTrue(filtro.bloqueada(bl)); assertTrue(filtro.bloqueada(gl)); assertFalse(filtro.bloqueada(normal))
        adultos = true
        assertTrue(filtro.bloqueada(adulta))
        // A title seen as BL once is recognised later in a source that lists it without genres
        assertTrue(filtro.bloqueada(manga(10, "AMOR ENTRE CHICOS!!", fuente = "2")))
        // Omegaverse synopsis without genres
        assertTrue(filtro.bloqueada(manga(11, "Destino", descripcion = "Un alfa conoce a su omega.")))
        // Hidden by hand, by id and by title in any source
        filtro.ocultar(normal)
        assertTrue(filtro.bloqueada(normal)); assertTrue(filtro.bloqueada(manga(99, "Solo leveling", fuente = "7")))
        filtro.mostrarTodas()
        assertFalse(filtro.bloqueada(normal))
    }

    @Test
    fun pideGenerosTurnandoSitiosYNuncaDosAlMismo() = runBlocking {
        // The filter lives on one thread (the interface's); the fake server answers from others
        val hilo = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        val alcance = CoroutineScope(hilo)
        val pedidos = Collections.synchronizedList(mutableListOf<Int>())
        val enCurso = HashMap<Int, Int>()
        var maximoMismoSitio = 0
        val sitioDe = { id: Int -> id / 100 }  // ids 101-103: site 1; 201-202: site 2
        val motor = MockEngine { solicitud ->
            val cuerpo = Json.parseToJsonElement((solicitud.body as TextContent).text).jsonObject
            val id = cuerpo.getValue("variables").jsonObject.getValue("id").jsonPrimitive.int
            val sitio = sitioDe(id)
            synchronized(enCurso) {
                pedidos += id
                enCurso[sitio] = (enCurso[sitio] ?: 0) + 1
                maximoMismoSitio = maxOf(maximoMismoSitio, enCurso.getValue(sitio))
            }
            delay(150)
            synchronized(enCurso) { enCurso[sitio] = enCurso.getValue(sitio) - 1 }
            val genero = if (id == 202) "Yaoi" else "Acción"
            respond("""{"data":{"fetchManga":{"manga":{"id":$id,"genre":["$genero"]}}}}""",
                headers = headersOf(HttpHeaders.ContentType, "application/json"))
        }
        val servidor = Suwayomi("http://prueba", HttpClient(motor))
        val filtro = FiltroContenido(null, null, Adulto(null), servidor, alcance, { ModoRomance.SIN_BL }, { false })
        // Without genres: each one asks its site in the background
        val series = listOf(101, 102, 103, 201, 202).map { manga(it, "Serie $it", fuente = sitioDe(it).toString()) }
        withContext(hilo) { series.forEach { filtro.bloqueada(it) } }
        withTimeout(10_000) { while (withContext(hilo) { filtro.pendientes } > 0 || pedidos.size < 5) delay(50) }
        delay(500)

        assertEquals(setOf(101, 102, 103, 201, 202), pedidos.toSet())
        assertEquals(1, maximoMismoSitio, "nunca dos peticiones a la vez al mismo sitio")
        // Sites take turns, and in each one the series shown last (on screen now) goes first (Kaori 2; Kaori 1 went in order)
        assertEquals(setOf(103, 202), pedidos.take(2).toSet(), "los sitios se turnan, lo último mostrado primero")
        // Once its genres arrived, «Serie 202» is BL and leaves the list; «Serie 101» (Acción) stays
        assertTrue(withContext(hilo) { filtro.bloqueada(series[4]) })
        assertFalse(withContext(hilo) { filtro.bloqueada(series[0]) })
        hilo.close()
    }
}
