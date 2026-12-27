package kaori.ui.pantallas

import android.provider.OpenableColumns
import kaori.Android
import java.io.File

/**
 * Android's picker; the picture is copied into the app (datos\usuario\elegidas: a content:// address stops working
 * once the picker's permission ends), then its path is given.
 */
actual fun elegirImagen(alElegir: (String) -> Unit) {
    val elegir = Android.elegirArchivos ?: return
    elegir(arrayOf("image/*"), false) { uris ->
        val u = uris.firstOrNull() ?: return@elegir
        Thread({
            val c = Android.contexto
            val nombre = runCatching {
                c.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cur -> if (cur.moveToFirst()) cur.getString(0) else null }
            }.getOrNull() ?: "imagen.jpg"
            val dir = File(c.filesDir, "datos/usuario/elegidas").apply { mkdirs() }
            val destino = File(dir, "${System.currentTimeMillis()}-" + nombre.replace(Regex("[\\\\/:*?\"<>|]"), "_"))
            val bien = runCatching { c.contentResolver.openInputStream(u)!!.use { e -> destino.outputStream().use { e.copyTo(it) } } }
                .onFailure { destino.delete(); println("[imagen] no se pudo copiar: $it") }.isSuccess
            if (bien) Android.enPrincipal { alElegir(destino.absolutePath) }
        }, "copia-imagen").start()
    }
}

/** Only for bringing Kaori 1's data from a PC folder: nothing to choose on the phone. */
actual fun elegirCarpeta(titulo: String, alElegir: (String) -> Unit) {}
