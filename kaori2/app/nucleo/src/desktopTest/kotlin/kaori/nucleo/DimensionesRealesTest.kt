package kaori.nucleo

import kaori.nucleo.busqueda.dimensionesImagen
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Real pages of the user's sources measured as Kaori 1 measures them (Gdk.Texture), against dimensionesImagen,
 * which only reads the header. Made by paridad\paginas_reales.py (needs the server); skipped when not there.
 */
class DimensionesRealesTest {
    @Test
    fun comoLasMideKaori1() {
        val carpeta = File(System.getProperty("user.dir"), "../../herramientas/tmp/paginas-reales")
        val medidas = File(carpeta, "medidas.json")
        if (!medidas.exists()) {
            println("Sin páginas reales: ejecuta paridad\\paginas_reales.py con el servidor en marcha")
            return
        }
        val fallos = mutableListOf<String>()
        var casos = 0
        for ((archivo, valor) in Json.parseToJsonElement(medidas.readText()).jsonObject) {
            val esperado = valor.jsonArray.let { it[0].jsonPrimitive.int to it[1].jsonPrimitive.int }
            val obtenido = dimensionesImagen(File(carpeta, archivo).readBytes())
            casos++
            if (obtenido != esperado) fallos += "$archivo (${valor.jsonArray[2]}): Kaori 1 = $esperado, Kaori 2 = $obtenido"
        }
        println("Dimensiones reales: $casos páginas")
        assertTrue(casos > 0)
        assertEquals(emptyList(), fallos)
    }
}
