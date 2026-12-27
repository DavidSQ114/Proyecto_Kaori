package kaori.nucleo

import kaori.nucleo.importar.ImportarKaori1
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toOkioPath
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Phase 3: Kaori 1's data into Kaori 2, merged, repeatable, and Kaori 1's folder untouched. */
class ImportarKaori1Test {
    private val fs = FileSystem.SYSTEM

    private fun escribir(p: Path, texto: String) {
        p.parent?.let { fs.createDirectories(it) }
        fs.write(p) { writeUtf8(texto) }
    }

    private fun leer(p: Path) = fs.read(p) { readUtf8() }

    /** Every file of a folder and its bytes, to check nothing changed. */
    private fun huella(carpeta: Path): Map<String, List<Byte>> =
        fs.listRecursively(carpeta).filter { fs.metadata(it).isRegularFile }.associate { it.toString() to fs.read(it) { readByteArray() }.toList() }

    @Test
    fun traeYUneSinTocarKaori1() {
        val raiz = Files.createTempDirectory("kaori-fase3").toOkioPath()
        val kaori1 = raiz / "Proyectos" / "kaori" / "data"
        val datos2 = raiz / "Proyectos" / "kaori_Version_2.0" / "datos"
        // Kaori 1, as it keeps things
        escribir(kaori1 / "share" / "kaori" / "history.json", """{
          "1": {"manga_id": 1, "title": "Una", "seconds": 50, "last_read": 100.5, "chapter_id": 10, "page": 3, "extra": "de Kaori 1"},
          "2": {"manga_id": 2, "title": "Dos (Kaori 1)", "last_read": 300}}""")
        escribir(kaori1 / "share" / "kaori" / "tracker.json", """{"1": "reading", "2": "plan"}""")
        escribir(kaori1 / "share" / "kaori" / "hidden.json", """{"ids": [5], "titles": ["serie oculta"]}""")
        escribir(kaori1 / "share" / "kaori" / "capturas" / "captures.json",
            """[{"id": "111", "file": "1\\111.jpg", "manga_id": 1, "title": "Una", "page": 2, "created": 1.5}]""")
        escribir(kaori1 / "share" / "kaori" / "capturas" / "1" / "111.jpg", "jpeg")
        escribir(kaori1 / "share" / "kaori" / "fondo" / "fondo-1.jpg", "imagen")
        escribir(kaori1 / "cache" / "kaori" / "identity.json", """{"1": {"anilist_id": 77, "method": "manual"}}""")
        escribir(kaori1 / "cache" / "kaori" / "adult_titles.json", """["a", "b"]""")
        escribir(kaori1 / "cache" / "kaori" / "anilist" / "media-77.json", """{"id": 77}""")
        escribir(kaori1 / "config" / "glib-2.0" / "settings" / "keyfile", """
            [io/github/riyaniii/Kaori]
            theme-image='C:\\Users\\alguien\\fondo-1.jpg'
            theme-image-dim=48
            romance-filter='no-bl'
            discreet-mode=true

            [org/gtk/gtk4/settings/color-chooser]
            selected-color=(true, 0.4, 1.0, 0.9, 1.0)""".trimIndent())
        // Kaori 2, already used a little
        escribir(datos2 / "usuario" / "history.json", """{"2": {"manga_id": 2, "title": "Dos (Kaori 2)", "last_read": 400}, "3": {"manga_id": 3, "last_read": 200}}""")
        escribir(datos2 / "usuario" / "tracker.json", """{"2": "completed"}""")
        escribir(datos2 / "cache" / "identity.json", """{"2": {"anilist_id": 88}}""")
        escribir(datos2 / "cache" / "adult_titles.json", """["b", "c"]""")
        val antes = huella(kaori1)

        val encontrada = ImportarKaori1.buscar(fs, datos2)
        assertEquals(kaori1, encontrada, "Kaori 1 junto a Kaori 2")
        val r = ImportarKaori1.importar(fs, kaori1, datos2, 1000.0)

        val historial = leer(datos2 / "usuario" / "history.json")
        assertTrue("Una" in historial && "Dos (Kaori 2)" in historial && "\"3\"" in historial && "Dos (Kaori 1)" !in historial, historial)
        assertEquals("""{"1":"reading","2":"completed"}""", leer(datos2 / "usuario" / "tracker.json"))
        assertEquals("""{"ids":[5],"titles":["serie oculta"]}""", leer(datos2 / "usuario" / "hidden.json"))
        assertEquals("jpeg", leer(datos2 / "usuario" / "capturas" / "1" / "111.jpg"))
        assertTrue("\"111\"" in leer(datos2 / "usuario" / "capturas" / "captures.json"))
        val identidades = leer(datos2 / "cache" / "identity.json")
        assertTrue("77" in identidades && "88" in identidades, identidades)
        assertEquals("""["b","c","a"]""", leer(datos2 / "cache" / "adult_titles.json"))
        assertEquals("""{"id": 77}""", leer(datos2 / "cache" / "anilist" / "media-77.json"))
        assertEquals(datos2 / "usuario" / "fondo" / "fondo-1.jpg", r.fondo)
        assertEquals("imagen", leer(r.fondo!!))
        assertEquals("C:\\Users\\alguien\\fondo-1.jpg", r.ajustes["theme-image"])
        assertEquals("no-bl", r.ajustes["romance-filter"])
        assertEquals("48", r.ajustes["theme-image-dim"])
        assertTrue("selected-color" !in r.ajustes, "solo los ajustes de Kaori")
        assertNotNull(ImportarKaori1.marca(fs, datos2))
        assertTrue(r.resumen.any { "2 series de Tus Lecturas" in it } && r.resumen.any { "1 captura" in it }, r.resumen.toString())

        // Again: nothing repeated, nothing lost
        val r2 = ImportarKaori1.importar(fs, kaori1, datos2, 2000.0)
        assertEquals(1, Regex("\"111\"").findAll(leer(datos2 / "usuario" / "capturas" / "captures.json")).count())
        assertEquals(historial, leer(datos2 / "usuario" / "history.json"))
        assertTrue(r2.resumen.none { "captura" in it }, r2.resumen.toString())
        // Kaori 1 exactly as it was
        assertEquals(antes, huella(kaori1))
    }

    @Test
    fun ajustesRealesDeKaori1() {
        // As the user's Kaori 1 writes them (GSettings keyfile, GVariant text)
        val texto = """
            [io/github/riyaniii/Kaori]
            suwayomi-mode='local'
            scroll-speed=3.0
            foryou-adult='no'
            theme-primary='#B18CFF'
            theme-image='D:\\Dev\\Proyectos\\kaori\\data\\share\\kaori\\fondo\\fondo-1792557019.jpg'
            theme-image-dim=48
            calendar-scope='reading'
            discreet-mode=false
            library-sort='updated'
            updates-last-check=1792558326
            auto-read-speed=10
            romance-filter='no-bl'
            hide-adult=false
            trends-country='manhwa'
        """.trimIndent()
        val a = ImportarKaori1.leerAjustes(texto)
        assertEquals("D:\\Dev\\Proyectos\\kaori\\data\\share\\kaori\\fondo\\fondo-1792557019.jpg", a["theme-image"])
        assertEquals("#B18CFF", a["theme-primary"])
        assertEquals("10", a["auto-read-speed"])
        assertEquals("false", a["discreet-mode"])
        assertEquals(14, a.size)
    }
}
