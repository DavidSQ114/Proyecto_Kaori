package kaori.nucleo

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kaori.nucleo.almacen.Almacen
import kaori.nucleo.anilist.AniList
import kaori.nucleo.red.ColaAniList
import kaori.nucleo.red.Reloj
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** AniList's queue and caches with a simulated AniList and virtual time (no waiting, no internet). */
class AniListSimuladoTest {
    private fun TestScope.reloj() = object : Reloj {
        override fun monotonicoMs() = testScheduler.currentTime
        override fun epochMs() = System.currentTimeMillis() + testScheduler.currentTime
    }

    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    @Test
    fun espaciaLasPeticionesYEsperaCuandoAniListPideCalma() = runTest {
        val momentos = mutableListOf<Long>()
        var veces = 0
        val motor = MockEngine {
            momentos += testScheduler.currentTime
            veces++
            if (veces == 2) respond("", HttpStatusCode.TooManyRequests, headersOf(HttpHeaders.RetryAfter, "5"))
            else respond("""{"data":{}}""", headers = json)
        }
        val cola = ColaAniList(HttpClient(motor), reloj())
        (1..3).map { async { cola.post(buildJsonObject { put("q", it) }) } }.awaitAll()
        // 1st at 0; 2nd 0.8 s later gets 429 and waits the 5 s it was told (holding the queue); its retry at 5.8 s;
        // the 3rd, 0.8 s after that
        assertEquals(listOf(0L, 800L, 5800L, 6600L), momentos)
    }

    @Test
    fun rankingGuardaYNoGuardaRespuestasVacias() = runTest {
        val carpeta = Files.createTempDirectory("kaori2-anilist").toFile()
        val cache = Almacen(FileSystem.SYSTEM, carpeta.toOkioPath())
        var vacio = false
        var pedidos = 0
        val motor = MockEngine {
            pedidos++
            val media = if (vacio) "" else """{"id":1,"title":{"english":"Solo Leveling","romaji":"Na Honjaman Level Up"},"synonyms":["SL"],
                "averageScore":85,"popularity":900,"countryOfOrigin":"KR","isAdult":false,"genres":["Action"],
                "tags":[{"name":"Boys' Love","rank":10}],"coverImage":{"large":"https://x/1.jpg"}}"""
            respond("""{"data":{"Page":{"pageInfo":{"hasNextPage":true},"media":[$media]}}}""", headers = json)
        }
        val reloj = reloj()
        val anilist = AniList(ColaAniList(HttpClient(motor), reloj), cache, reloj)

        val (entradas, hayMas) = anilist.ranking("popularity")
        assertEquals("Solo Leveling", entradas.single().titulo)
        assertEquals(listOf("Solo Leveling", "Na Honjaman Level Up", "SL"), entradas.single().titulosBusqueda)
        assertEquals("Manhwa", entradas.single().tipo)
        assertTrue(hayMas && !entradas.single().bl)
        // Fresh in the cache: no second request
        anilist.ranking("popularity")
        assertEquals(1, pedidos)

        // A day later AniList answers empty for a while: yesterday's ranking is kept, nothing is overwritten
        File(carpeta, "v2-popularity-all-no-all-1.json").setLastModified(0)
        vacio = true
        assertEquals("Solo Leveling", anilist.ranking("popularity").first.single().titulo)
        assertEquals(2, pedidos)
        // With no cache at all, an empty page 1 is an error to show (with Reintentar), never a blank ranking
        assertFailsWith<IllegalStateException> { anilist.ranking("trending") }
        assertTrue(!File(carpeta, "v2-trending-all-no-all-1.json").exists())
        carpeta.deleteRecursively()
    }
}
