package kaori

import java.io.File
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * The user's own data (Tus Lecturas, progress, tracker, notices, hidden series, settings, captures) copied once a day
 * into `<datos>\copias\kaori2-AAAA-MM-DD.zip`, the last [COPIAS] kept: none of it can be fetched again if a file
 * breaks. The background image (a copy of a picture of theirs) stays out. Captures go in while they're small: past
 * [LIMITE_CAPTURAS], only the lists (the images would make every copy huge).
 */
object CopiaSeguridad {
    const val COPIAS = 7
    private const val LIMITE_CAPTURAS = 200L * 1024 * 1024
    private val FUERA = setOf("fondo")

    /** Today's copy, if there isn't one yet. Returns the file made, or null. */
    fun hacerSiToca(datos: File, hoy: LocalDate = LocalDate.now()): File? {
        val usuario = File(datos, "usuario")
        if (!usuario.isDirectory) return null
        val carpeta = File(datos, "copias").apply { mkdirs() }
        val destino = File(carpeta, "kaori2-$hoy.zip")
        if (destino.exists()) return null
        val archivos = usuario.walkTopDown().filter { it.isFile && !it.name.endsWith(".tmp") }
            .filter { f -> f.relativeTo(usuario).invariantSeparatorsPath.substringBefore('/') !in FUERA }.toList()
        val capturas = archivos.filter { it.relativeTo(usuario).invariantSeparatorsPath.startsWith("capturas/") && !it.name.endsWith(".json") }
        val sinImagenes = capturas.sumOf { it.length() } > LIMITE_CAPTURAS
        val incluidos = if (sinImagenes) archivos - capturas.toSet() else archivos
        val temporal = File(carpeta, destino.name + ".tmp")
        ZipOutputStream(temporal.outputStream().buffered()).use { zip ->
            for (f in incluidos) {
                // A file being written right now is skipped rather than stopping the copy
                val datosArchivo = runCatching { f.readBytes() }.getOrNull() ?: continue
                zip.putNextEntry(ZipEntry(f.relativeTo(usuario).invariantSeparatorsPath).apply { time = f.lastModified() })
                zip.write(datosArchivo)
                zip.closeEntry()
            }
        }
        if (!temporal.renameTo(destino)) { temporal.delete(); return null }
        // The oldest go: the last COPIAS stay
        carpeta.listFiles { f -> f.isFile && f.name.matches(Regex("""kaori2-\d{4}-\d{2}-\d{2}\.zip""")) }.orEmpty()
            .sortedByDescending { it.name }.drop(COPIAS).forEach { it.delete() }
        println("[copia] ${destino.name}: ${incluidos.size} archivos${if (sinImagenes) " (capturas sin imágenes: pasan de 200 MB)" else ""}")
        return destino
    }
}
