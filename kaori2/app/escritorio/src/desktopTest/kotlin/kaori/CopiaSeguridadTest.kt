package kaori

import java.io.File
import java.time.LocalDate
import java.util.zip.ZipFile
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The daily copy of the user's data: what goes in, once a day, and only the last seven kept. */
class CopiaSeguridadTest {
    // Inside the build folder (never C:)
    private val datos = File("build/tmp/copia-prueba").absoluteFile.apply { deleteRecursively(); mkdirs() }

    @AfterTest
    fun limpiar() { datos.deleteRecursively() }

    private fun escribir(ruta: String, texto: String) = File(datos, "usuario/$ruta").apply { parentFile.mkdirs(); writeText(texto) }

    @Test
    fun unaAlDiaYSieteComoMucho() {
        escribir("history.json", "[1]")
        escribir("ajustes.json", "{}")
        escribir("capturas/395/a.png", "png")
        escribir("fondo/fondo.jpg", "jpg")
        escribir("tracker.json.tmp", "a medias")
        val dia = LocalDate.of(2026, 12, 1)
        val copia = assertNotNull(CopiaSeguridad.hacerSiToca(datos, dia))
        val dentro = ZipFile(copia).use { z -> z.entries().toList().map { it.name }.toSet() }
        assertEquals(setOf("history.json", "ajustes.json", "capturas/395/a.png"), dentro, "sin el fondo ni los .tmp")
        assertNull(CopiaSeguridad.hacerSiToca(datos, dia), "una sola copia al día")
        for (n in 1L..9L) CopiaSeguridad.hacerSiToca(datos, dia.plusDays(n))
        val quedan = File(datos, "copias").list().orEmpty().sorted()
        assertEquals(CopiaSeguridad.COPIAS, quedan.size)
        assertEquals("kaori2-2026-12-10.zip", quedan.last())
        assertFalse("kaori2-2026-12-01.zip" in quedan, "las más viejas se van")
        assertTrue(quedan.none { it.endsWith(".tmp") })
    }

    @Test
    fun sinDatosNoHaceNada() {
        assertNull(CopiaSeguridad.hacerSiToca(datos))
    }
}
