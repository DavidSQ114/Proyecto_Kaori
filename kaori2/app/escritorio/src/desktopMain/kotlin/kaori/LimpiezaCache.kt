package kaori

import kaori.app.CachePaginas
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Kaori 2's own server page cache: `<datos>\tmp\Tachidesk\manga-cache` (Java's temp folder is Kaori 2's datos\tmp).
 * Kaori 1's (in its own folder) is never touched: that folder is only read.
 */
class LimpiezaCache(datos: File) : CachePaginas {
    private val carpeta = File(datos, "tmp/Tachidesk/manga-cache")

    private fun archivos(): List<File> = carpeta.walkTopDown().filter { it.isFile }.toList()

    override suspend fun tamano(): Long = withContext(Dispatchers.IO) { archivos().sumOf { it.length() } }

    override suspend fun limpiar() = withContext(Dispatchers.IO) {
        if (!carpeta.isDirectory) return@withContext
        val limite = System.currentTimeMillis() - DIAS_MAXIMOS * 86_400_000L
        var borrados = 0
        var liberados = 0L
        val quedan = archivos().filter { f ->
            if (f.lastModified() < limite) { liberados += f.length(); if (f.delete()) borrados++; false } else true
        }.sortedBy { it.lastModified() }.toMutableList()
        var total = quedan.sumOf { it.length() }
        while (total > TAMANO_MAXIMO && quedan.isNotEmpty()) {
            val f = quedan.removeAt(0)
            total -= f.length()
            liberados += f.length()
            if (f.delete()) borrados++
        }
        borrarVacias()
        if (borrados > 0) println("[cache] limpiada: $borrados páginas, ${liberados / 1_048_576} MB")
    }

    override suspend fun vaciar() = withContext(Dispatchers.IO) {
        archivos().forEach { it.delete() }
        borrarVacias()
    }

    /** The folders of chapters and series left empty. */
    private fun borrarVacias() {
        carpeta.walkBottomUp().filter { it.isDirectory && it != carpeta && it.listFiles().isNullOrEmpty() }.forEach { it.delete() }
    }

    companion object {
        const val DIAS_MAXIMOS = 7
        const val TAMANO_MAXIMO = 1024L * 1024 * 1024
    }
}
