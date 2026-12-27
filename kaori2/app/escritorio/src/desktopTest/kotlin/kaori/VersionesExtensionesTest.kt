package kaori

import kaori.app.VersionExtension
import java.io.File
import java.net.URLClassLoader
import java.sql.Driver
import java.util.Properties
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Kept versions of extensions: an update keeps the old jar, and going back swaps the jar and fixes the server's row,
 * on a copy of a real server database (the one saved before Ikigai went back to 1.6.41: Ikigai at 1.6.44 there).
 */
class VersionesExtensionesTest {
    // Inside the build folder (never C:)
    private val raiz = File("build/tmp/versiones-prueba").absoluteFile.apply { deleteRecursively(); mkdirs() }
    private val extensiones = File(raiz, "servidor/extensions").apply { mkdirs() }
    private val base = File(raiz, "servidor/database")
    private val respaldos = File(raiz, "respaldos")
    private val jarServidor = File("../../Kaori2/servidor/Suwayomi-Server.jar").absoluteFile
    private val baseReal = File("../../respaldos/extensiones-2026-12-06/database-antes-ikigai.mv.db").absoluteFile
    private val versiones = VersionesExtensiones(respaldos, extensiones, base, jarServidor)

    private val ikigai = "eu.kanade.tachiyomi.extension.es.ikigaimangas"
    private fun version(v: String, codigo: Long) = VersionExtension(ikigai, "Ikigai Mangas", "tachiyomi-es.ikigaimangas-v$v.apk", v, codigo)

    @AfterTest
    fun limpiar() { raiz.deleteRecursively() }

    /** A jar like the server's: with the class it opens the extension by (or without it). */
    private fun jar(nombre: String, conClase: Boolean = true, relleno: String = nombre): File = File(extensiones, nombre).apply {
        ZipOutputStream(outputStream()).use { z ->
            z.putNextEntry(ZipEntry(if (conClase) "keiyoushi/source/Generated.class" else "otra/Cosa.class"))
            z.write(relleno.toByteArray())
            z.closeEntry()
        }
    }

    private fun fila(): Triple<String, String, Long> {
        val cargador = URLClassLoader(arrayOf(jarServidor.toURI().toURL()), ClassLoader.getPlatformClassLoader())
        val driver = cargador.loadClass("org.h2.Driver").getDeclaredConstructor().newInstance() as Driver
        driver.connect("jdbc:h2:${base.path.replace('\\', '/')};IFEXISTS=TRUE", Properties().apply { put("user", ""); put("password", "") }).use { c ->
            c.prepareStatement("SELECT APK_NAME, VERSION_NAME, VERSION_CODE FROM EXTENSION WHERE PKG_NAME = ?").use { s ->
                s.setString(1, ikigai)
                s.executeQuery().use { r -> r.next(); return Triple(r.getString(1), r.getString(2), r.getLong(3)) }
            }
        }
    }

    @Test
    fun guardaLaAnteriorYSoloLasUltimas() {
        for ((v, c) in listOf("1.6.40" to 106040L, "1.6.41" to 106041L, "1.6.42" to 106042L, "1.6.43" to 106043L)) {
            jar("tachiyomi-es.ikigaimangas-v$v.jar")
            assertTrue(versiones.guardar(version(v, c)))
        }
        assertEquals(listOf("1.6.43", "1.6.42", "1.6.41"), versiones.guardadas(ikigai).map { it.version })
        // One not there can't be kept
        assertFalse(versiones.guardar(version("1.6.99", 106099)))
    }

    @Test
    fun vuelveALaAnteriorAntesDeArrancar() {
        if (!jarServidor.isFile || !baseReal.isFile) return  // only on the PC with Kaori 2's server
        baseReal.copyTo(File(base.path + ".mv.db"))
        assertEquals("1.6.44", fila().second)
        // 1.6.41 kept (as an update would), 1.6.44 installed
        jar("tachiyomi-es.ikigaimangas-v1.6.41.jar", relleno = "vieja")
        versiones.guardar(version("1.6.41", 106041))
        File(extensiones, "tachiyomi-es.ikigaimangas-v1.6.41.jar").delete()
        jar("tachiyomi-es.ikigaimangas-v1.6.44.jar", relleno = "nueva")

        versiones.programar(version("1.6.41", 106041))
        assertEquals("1.6.41", versiones.programada(ikigai)?.version)
        val avisos = versiones.aplicarPendientes()

        assertTrue(avisos.single().contains("volvió a la v1.6.41"), avisos.toString())
        assertEquals(Triple("tachiyomi-es.ikigaimangas-v1.6.41.apk", "1.6.41", 106041L), fila())
        assertTrue(File(extensiones, "tachiyomi-es.ikigaimangas-v1.6.41.jar").isFile)
        assertFalse(File(extensiones, "tachiyomi-es.ikigaimangas-v1.6.44.jar").exists())
        // The newer one kept in turn, the database copied first, nothing left to do
        assertEquals(listOf("1.6.44", "1.6.41"), versiones.guardadas(ikigai).map { it.version })
        assertTrue(File(respaldos, "database-antes-de-volver.mv.db").isFile)
        assertNull(versiones.programada(ikigai))
        assertTrue(versiones.aplicarPendientes().isEmpty())
    }

    @Test
    fun sinLaClaseNoTocaNada() {
        if (!jarServidor.isFile || !baseReal.isFile) return
        baseReal.copyTo(File(base.path + ".mv.db"))
        jar("tachiyomi-es.ikigaimangas-v1.6.41.jar", conClase = false)
        versiones.guardar(version("1.6.41", 106041))
        File(extensiones, "tachiyomi-es.ikigaimangas-v1.6.41.jar").delete()
        jar("tachiyomi-es.ikigaimangas-v1.6.44.jar")

        versiones.programar(version("1.6.41", 106041))
        val avisos = versiones.aplicarPendientes()

        assertTrue(avisos.single().startsWith("No se pudo volver"), avisos.toString())
        assertEquals("1.6.44", fila().second)
        assertTrue(File(extensiones, "tachiyomi-es.ikigaimangas-v1.6.44.jar").isFile)
        assertFalse(File(extensiones, "tachiyomi-es.ikigaimangas-v1.6.41.jar").exists())
        assertNull(versiones.programada(ikigai))
    }
}
