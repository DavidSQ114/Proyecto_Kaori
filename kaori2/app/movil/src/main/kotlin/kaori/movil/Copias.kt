package kaori.movil

import kaori.motor.MotorAndroid
import java.io.File
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * The phone's daily backup, as the PC's (CopiaSeguridad): the user's own data (datos\usuario: Tus Lecturas,
 * progress, tracker, notices, settings, captures' lists) plus the engine's database (library, chapters read) in
 * `datos\copias\kaori2-AAAA-MM-DD.zip`, the last [COPIAS] kept. Music, chosen pictures and captures' images stay
 * out (big, and copies of the user's own files).
 */
object Copias {
    const val COPIAS = 7
    private val FUERA = setOf("fondo", "musica", "elegidas")

    fun hacerSiToca(datos: File, motor: MotorAndroid, hoy: LocalDate = LocalDate.now()): File? {
        val usuario = File(datos, "usuario")
        if (!usuario.isDirectory) return null
        val carpeta = File(datos, "copias").apply { mkdirs() }
        val destino = File(carpeta, "kaori2-$hoy.zip")
        if (destino.exists()) return null
        val base = File(carpeta, "motor.db.tmp")
        runCatching { motor.copiarDatos(base) }.onFailure { println("[copia] base del motor: $it") }
        val archivos = usuario.walkTopDown().filter { it.isFile && !it.name.endsWith(".tmp") }
            .filter { f -> f.relativeTo(usuario).invariantSeparatorsPath.substringBefore('/') !in FUERA }
            .filter { f -> !f.relativeTo(usuario).invariantSeparatorsPath.startsWith("capturas/") || f.name.endsWith(".json") }.toList()
        val temporal = File(carpeta, destino.name + ".tmp")
        ZipOutputStream(temporal.outputStream().buffered()).use { zip ->
            for (f in archivos) {
                val bytes = runCatching { f.readBytes() }.getOrNull() ?: continue
                zip.putNextEntry(ZipEntry("usuario/" + f.relativeTo(usuario).invariantSeparatorsPath).apply { time = f.lastModified() })
                zip.write(bytes)
                zip.closeEntry()
            }
            if (base.isFile) {
                zip.putNextEntry(ZipEntry("motor.db"))
                base.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        base.delete()
        if (!temporal.renameTo(destino)) { temporal.delete(); return null }
        carpeta.listFiles { f -> f.isFile && f.name.matches(Regex("""kaori2-\d{4}-\d{2}-\d{2}\.zip""")) }.orEmpty()
            .sortedByDescending { it.name }.drop(COPIAS).forEach { it.delete() }
        println("[copia] ${destino.name}: ${archivos.size} archivos + base del motor")
        return destino
    }
}
