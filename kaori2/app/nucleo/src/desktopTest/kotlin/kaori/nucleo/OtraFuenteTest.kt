package kaori.nucleo

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kaori.nucleo.busqueda.CapituloEnOtraFuente
import kaori.nucleo.busqueda.OtraFuente
import kaori.nucleo.modelos.Fuente
import kaori.nucleo.servidor.Suwayomi
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.Collections
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** «Leer en otra fuente» against a fake server: which sources are asked, which series opened, which chapter offered. */
class OtraFuenteTest {
    private val fuentes = listOf(Fuente("1", "Rota"), Fuente("2", "Buena"), Fuente("3", "SinEse"), Fuente("4", "Distinta"), Fuente("5", "Otra buena"))

    // What each source answers to a search, and each series' chapter numbers
    private val resultados = mapOf("1" to listOf(10 to "Mi Serie"), "2" to listOf(20 to "Mi Serie"), "3" to listOf(30 to "Mi serie!"),
        "4" to listOf(40 to "Una cosa completamente distinta"), "5" to listOf(50 to "Mi Serie"))
    private val capitulos = mapOf(20 to listOf(4.0, 5.0, 6.0), 30 to listOf(1.0, 2.0, 3.0), 40 to listOf(5.0), 50 to listOf(5.0))

    private val buscadas = Collections.synchronizedList(mutableListOf<String>())
    private val abiertas = Collections.synchronizedList(mutableListOf<Int>())

    private fun servidor() = Suwayomi(http = HttpClient(MockEngine { s ->
        val cuerpo = Json.parseToJsonElement((s.body as TextContent).text).jsonObject
        val q = cuerpo.getValue("query").jsonPrimitive.content
        val v = cuerpo["variables"]?.jsonObject
        val respuesta = when {
            "fetchSourceManga" in q -> {
                val fuente = v!!.getValue("source").jsonPrimitive.content
                val texto = v["query"]?.jsonPrimitive?.content.orEmpty()
                if (texto != "zqxjvkaori") buscadas += fuente
                val lista = if (texto == "zqxjvkaori") emptyList() else resultados[fuente].orEmpty()
                """{"data":{"fetchSourceManga":{"hasNextPage":false,"mangas":[${lista.joinToString(",") { (id, t) -> """{"id":$id,"title":"$t","sourceId":"$fuente","chapters":{"totalCount":1}}""" }}]}}}"""
            }
            "fetchMangaAndChapters" in q -> {
                val id = v!!.getValue("id").jsonPrimitive.content.toInt()
                abiertas += id
                val caps = capitulos[id].orEmpty().mapIndexed { i, n -> """{"id":${id * 100 + i},"sourceOrder":$i,"chapterNumber":$n,"name":"Capítulo $n"}""" }
                """{"data":{"fetchMangaAndChapters":{"manga":{"id":$id,"title":"Mi Serie"},"chapters":[${caps.joinToString(",")}]}}}"""
            }
            "filters" in q -> """{"data":{"source":{"filters":[]}}}"""
            else -> """{"data":{}}"""
        }
        respond(respuesta, headers = headersOf(HttpHeaders.ContentType, "application/json"))
    }))

    @Test
    fun encuentraElMismoCapituloSinPreguntarALaFuenteRota() = runBlocking {
        val hallados = Collections.synchronizedList(mutableListOf<CapituloEnOtraFuente>())
        var avance = 0 to 0
        OtraFuente(servidor()).buscar(listOf("Mi Serie"), fuentes, excepto = "1", numero = 5.0, alAvanzar = { a, b -> avance = a to b }) { hallados += it }
        assertFalse("1" in buscadas, "la fuente que falló no se consulta")
        assertEquals(setOf("2", "5"), hallados.map { it.fuente.id }.toSet())
        assertTrue(hallados.all { it.capitulo.numero == 5.0 })
        assertFalse(40 in abiertas, "una serie que no se parece no se abre")
        assertTrue(30 in abiertas)  // se parece, pero no tiene el capítulo 5: no se ofrece
        assertEquals(4 to 4, avance)
    }

    @Test
    fun paraCuandoYaHayBastantes() = runBlocking {
        val hallados = Collections.synchronizedList(mutableListOf<CapituloEnOtraFuente>())
        OtraFuente(servidor()).buscar(listOf("Mi Serie"), fuentes, excepto = "1", numero = 5.0, maximo = 1) { hallados += it }
        assertEquals(1, hallados.size)
    }

    @Test
    fun sinNumeroNoBusca() = runBlocking {
        val hallados = mutableListOf<CapituloEnOtraFuente>()
        OtraFuente(servidor()).buscar(listOf("Mi Serie"), fuentes, excepto = "1", numero = 0.0) { hallados += it }
        assertTrue(hallados.isEmpty())
        assertTrue(buscadas.isEmpty(), "sin número de capítulo no se pregunta a ningún sitio")
    }
}
