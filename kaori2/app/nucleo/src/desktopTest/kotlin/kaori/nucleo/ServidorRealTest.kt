package kaori.nucleo

import kaori.nucleo.modelos.TipoListado
import kaori.nucleo.servidor.Suwayomi
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Against the real server of the user's Kaori (127.0.0.1:4567), only reading: the client must understand
 * everything the server answers. Skipped when Kaori isn't open. The expected numbers are asked to the server
 * directly, so the test doesn't depend on what the library holds today.
 */
class ServidorRealTest {
    private val base = "http://127.0.0.1:4567"

    private fun directo(consulta: String): JsonObject {
        val conexion = URI("$base/api/graphql").toURL().openConnection() as HttpURLConnection
        conexion.requestMethod = "POST"
        conexion.doOutput = true
        conexion.setRequestProperty("Content-Type", "application/json")
        conexion.outputStream.use { it.write("""{"query": ${Json.encodeToString(String.serializer(), consulta)}}""".toByteArray()) }
        return Json.parseToJsonElement(conexion.inputStream.readBytes().decodeToString()).jsonObject.getValue("data").jsonObject
    }

    private fun servidorAbierto() = runCatching { directo("{ __typename }") }.isSuccess

    private fun cuenta(consulta: String, ruta: String): Int =
        ruta.split('.').fold(directo(consulta) as kotlinx.serialization.json.JsonElement) { e, c -> e.jsonObject.getValue(c) }.jsonPrimitive.int

    @Test
    fun leeTodoLoQueKaoriUsa() = runBlocking {
        if (!servidorAbierto()) {
            println("[servidor] Kaori no está abierto: prueba omitida")
            return@runBlocking
        }
        val s = Suwayomi(base)

        val biblioteca = s.biblioteca()
        assertEquals(cuenta("{ mangas(condition:{inLibrary:true}){ totalCount } }", "mangas.totalCount"), biblioteca.size)
        assertTrue(biblioteca.all { it.titulo.isNotEmpty() && it.portada!!.startsWith(base) })
        println("[servidor] biblioteca: ${biblioteca.size} series, p. ej. «${biblioteca.first().titulo}» (${biblioteca.first().totalCapitulos} capítulos)")

        val fuentes = s.fuentes()
        assertEquals(cuenta("{ sources { totalCount } }", "sources.totalCount"), fuentes.size)
        val idiomas = s.idiomasExplorar() ?: listOf("es")
        val visibles = Suwayomi.fuentesVisibles(fuentes, idiomas)
        println("[servidor] fuentes: ${fuentes.size}; idiomas de Explorar $idiomas -> ${visibles.size} visibles")
        // Only if such a source is installed (the user may have removed MangaDex)
        if (fuentes.any { it.idioma == "es-419" }) assertTrue(visibles.any { it.idioma == "es-419" }, "MangaDex Latinoamérica (es-419) debe verse con «es»")

        val descargados = s.capitulosDescargados()
        assertEquals(cuenta("{ chapters(filter:{isDownloaded:{equalTo:true}}){ totalCount } }", "chapters.totalCount"),
            descargados.sumOf { it.capitulos.size })
        println("[servidor] descargados: ${descargados.map { "${it.titulo} (${it.capitulos.size})" }}")

        val serie = descargados.first()
        val guardada = s.mangaGuardada(serie.id)!!
        val capitulos = s.capitulosGuardados(serie.id)
        assertEquals(capitulos.totalCount, guardada.capitulos.size)
        val paginas = s.paginasCapitulo(serie.capitulos.first().id)  // downloaded: read from disk, no site
        assertTrue(paginas.descargado && paginas.urls.isNotEmpty())
        println("[servidor] «${guardada.titulo}»: ${guardada.capitulos.size} capítulos guardados; «${serie.capitulos.first().nombre}» = ${paginas.urls.size} páginas")

        val calendario = s.datosCalendario(biblioteca.take(5).map { it.id })
        assertEquals(5, calendario.size)

        // MangaDex's filters and settings, if it is installed (the user may have removed it)
        val mangadex = visibles.firstOrNull { it.nombre == "MangaDex" }
        if (mangadex == null) println("[servidor] MangaDex no está instalado: sin probar sus filtros")
        else {
            val filtros = s.filtrosFuente(mangadex.id)
            val clasificacion = filtros.first { it.nombre.startsWith("Clasificación") }
            assertEquals(listOf("Seguro", "Sugestivo", "Erótico", "Pornográfico"), clasificacion.hijos.map { it.nombre })
            val preferencias = s.preferenciasFuente(mangadex.id)
            assertTrue(preferencias.any { it.tipo == "MultiSelectListPreference" && it.valoresEntradas.size == 4 })
            // Kaori 1 already opened its +18 content: nothing left to change (and so nothing is written)
            assertEquals(emptyList(), s.desbloquearAdulto(mangadex))
            println("[servidor] MangaDex: ${filtros.size} filtros, ${preferencias.size} ajustes, +18 ya abierto")
        }

        val estado = s.estadoDescargas()
        val metas = s.metasGlobales()
        val ajustes = s.ajustesServidor()
        println("[servidor] descargas ${estado.estado} con ${estado.cola.size} en cola; ${metas.size} ajustes globales; " +
            "repositorios: ${ajustes["extensionRepos"]}")

        val generos = s.generosPorFuente()
        val titulos = s.titulosYGeneros()
        assertEquals(generos.size, titulos.size)
        println("[servidor] ${titulos.size} series conocidas por el servidor")

        val zona = visibles.firstOrNull { it.nombre.startsWith("ZonaTMO") } ?: return@runBlocking
        val pagina = runCatching { s.paginaFuente(zona.id, TipoListado.POPULAR, 1) }
        println("[servidor] ZonaTMO populares: ${pagina.getOrNull()?.mangas?.size ?: ("error: " + pagina.exceptionOrNull()?.message)}")
    }
}
