package kaori.nucleo

import kaori.nucleo.almacen.Almacen
import kaori.nucleo.busqueda.SaludFuente
import kaori.nucleo.filtros.Adulto
import kaori.nucleo.lecturas.Capturas
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import kaori.nucleo.servidor.Cargas
import kaori.nucleo.texto.errorFuente
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Where Kaori 2 deliberately does better than Kaori 1 (everything else must match it: see the Paridad tests). */
class MejorasKaori2Test {
    @Test
    fun mangadexPornograficoEsAdulto() {
        val adulto = Adulto(null)
        val genero = listOf("Doujinshi", "Oneshot", "Clasificación: Pornográfico", "Inglés")
        assertTrue(adulto.esAdulto("Solo Leveling - Solo Leveling: Chae Hae-In (Doujinshi)", genero))
        assertTrue(adulto.esAdulto("Otra", listOf("Content rating: Pornographic")))
        assertFalse(adulto.esAdulto("Una serie tranquila", listOf("Doujinshi", "Clasificación: Sugerente", "Inglés")))
    }

    @Test
    fun archivosConTodasLasClavesComoKaori1() {
        // Kaori 1 reads entry["score"], entry["created"]… without a fallback: a value equal to the default must be written too
        val carpeta = java.nio.file.Files.createTempDirectory("kaori2-formato").toOkioPath()
        val almacen = Almacen(FileSystem.SYSTEM, carpeta)
        almacen.escribir("source-health.json", MapSerializer(String.serializer(), SaludFuente.serializer()), mapOf("1" to SaludFuente()))
        val salud = almacen.leerTexto("source-health.json")!!
        for (clave in listOf("ok", "error", "seconds", "catalog", "catalog_more", "width", "quality", "updated", "measured", "score")) {
            assertTrue("\"$clave\"" in salud, "falta $clave en $salud")
        }
        val capturas = Capturas(FileSystem.SYSTEM, carpeta / "capturas")
        capturas.agregar(ByteArray(3), 10, 10, 5, "Serie", null, 7, "Capítulo 1", 1.0, pagina = 1)
        val indice = FileSystem.SYSTEM.read(carpeta / "capturas" / "captures.json") { readUtf8() }
        assertTrue("\"page\": 1" in indice, indice)
    }

    @Test
    fun erroresDeFuenteEnPalabras() {
        assertEquals("El sitio no responde ahora mismo (error 503); prueba de nuevo más tarde",
            errorFuente("Exception while fetching data (/fetchSourceManga) : HTTP error 503\n\neu.kanade.tachiyomi.network.HttpException: HTTP error 503"))
        assertEquals("Page list is empty", errorFuente("Exception while fetching data (/fetchChapterPages) : Page list is empty\n\tat a.b.c"))
        // What Kaori 1 already explained stays the same
        assertEquals("La fuente ya no tiene esta serie (error 404)", errorFuente("HTTP error 404"))
        assertEquals("El sitio está protegido por Cloudflare y bloqueó la consulta", errorFuente("Cloudflare bypass failed"))
        // No network (a phone between wifi and data): said in words, not the address it failed to reach
        val sinRed = "No se pudo conectar con el sitio: revisa la conexión a internet o prueba de nuevo"
        assertEquals(sinRed, errorFuente("Failed to connect to api.manhwaweb.com/104.21.10.86:443"))
        assertEquals(sinRed, errorFuente("Unable to resolve host \"www.webtoons.com\": No address associated with hostname"))
    }

    @Test
    fun capituloNoEncontradoSeExplicaSinTraza() {
        val error = "Exception while fetching data (/fetchChapterPages) : HTTP error 404\r\n\r\n" +
            "eu.kanade.tachiyomi.network.HttpException: HTTP error 404\r\n\tat keiyoushi.a.b.a(Unknown Source)"
        val texto = Cargas.explicarCapitulo("Capitulo 72", error, descargado = false)
        assertTrue("error 404" in texto && "Buscar en otras fuentes" in texto, texto)
        assertFalse("keiyoushi" in texto || "Exception" in texto, texto)
    }

    @Test
    fun capituloOtrosFallos() {
        assertTrue("Cloudflare" in Cargas.explicarCapitulo("Cap 1", "CloudflareBypassException: Failed to bypass", false))
        assertTrue("(error 503)" in Cargas.explicarCapitulo("Cap 1", "Exception while fetching data (/fetchChapterPages) : HTTP error 503", false))
        assertTrue("Sin internet" in Cargas.explicarCapitulo("Cap 1", "java.net.UnknownHostException: Unable to resolve host \"olympus.com\"", false))
        assertTrue("servidor de Kaori" in Cargas.explicarCapitulo("Cap 1", "Failed to connect to /127.0.0.1:4567", true))
        assertEquals(
            "No se pudo cargar «Cap 1» (Page list is empty). Pulsa Reintentar o prueba «Buscar en otras fuentes».",
            Cargas.explicarCapitulo("Cap 1", "Exception while fetching data (/fetchChapterPages) : Page list is empty\n\tat a.b.c", false),
        )
    }

    @Test
    fun unaExtensionInstaladaSiempreTieneFuenteVisible() {
        fun f(id: String, idioma: String, pkg: String) = kaori.nucleo.modelos.Fuente(id, "F$id", idioma, extension = kaori.nucleo.modelos.ExtensionBreve(pkg, pkg))
        val todas = listOf(
            f("1", "es", "es.ikigai"), f("2", "en", "all.webtoons"), f("3", "es", "all.webtoons"),
            f("4", "en", "all.nhentaito"), f("5", "ja", "all.nhentaito"), f("6", "ko", "all.solocoreano"),
            f("7", "all", "all.hentai3"), f("8", "es", "all.hentai3"), f("9", "all", "all.multi"), f("10", "en", "all.multi"),
        )
        val ids = kaori.nucleo.servidor.Servidor.fuentesVisibles(todas, listOf("es")).map { it.id }.toSet()
        // Spanish when there is; else «all», else English, else every one of the extension's
        kotlin.test.assertEquals(setOf("1", "3", "4", "6", "8", "9"), ids)
    }

    @Test
    fun elNavegadorDeLaExtensionAgotadoSeExplica() {
        val t = kaori.nucleo.texto.errorFuente("y4: Timed out waiting for WebView after 20s")
        kotlin.test.assertTrue("verificación anti-bots" in t, t)
    }
}
