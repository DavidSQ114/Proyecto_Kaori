package kaori.ui.comun

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import kaori.Android
import java.io.File

actual fun abrirEnlace(url: String) {
    runCatching {
        Android.contexto.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure { println("[enlace] no se pudo abrir $url: $it") }
}

/** A file of the app for other apps (the clipboard, sharing): through the app's FileProvider (`<paquete>.archivos`). */
private fun direccion(ruta: String): Uri? = runCatching {
    val c = Android.contexto
    FileProvider.getUriForFile(c, c.packageName + ".archivos", File(ruta))
}.onFailure { println("[archivos] $ruta: $it") }.getOrNull()

actual fun copiarImagen(ruta: String): Boolean {
    val u = direccion(ruta) ?: return false
    return runCatching {
        val c = Android.contexto
        (c.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newUri(c.contentResolver, "Imagen de Kaori", u))
    }.isSuccess
}

actual val hayCarpetas: Boolean = false

/** The phone has no Explorer: the picture is shared (save it, send it…) with Android's chooser. */
actual fun mostrarEnCarpeta(ruta: String) {
    val u = direccion(ruta) ?: return
    runCatching {
        val envio = Intent(Intent.ACTION_SEND).setType("image/*").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        Android.contexto.startActivity(Intent.createChooser(envio, "Compartir imagen").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure { println("[compartir] $it") }
}
