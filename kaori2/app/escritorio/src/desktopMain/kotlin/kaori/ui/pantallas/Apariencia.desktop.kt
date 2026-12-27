package kaori.ui.pantallas

import java.awt.FileDialog
import java.awt.Frame
import java.io.File

actual fun elegirImagen(alElegir: (String) -> Unit) { elegirImagenYa()?.let(alElegir) }

private fun elegirImagenYa(): String? {
    val dialogo = FileDialog(null as Frame?, "Elegir imagen de fondo", FileDialog.LOAD)
    dialogo.setFilenameFilter { _, nombre -> nombre.lowercase().substringAfterLast('.') in setOf("jpg", "jpeg", "png", "webp", "bmp") }
    dialogo.isVisible = true
    val archivo = dialogo.file ?: return null
    return File(dialogo.directory, archivo).absolutePath
}

actual fun elegirCarpeta(titulo: String, alElegir: (String) -> Unit) { elegirCarpetaYa(titulo)?.let(alElegir) }

private fun elegirCarpetaYa(titulo: String): String? {
    val selector = javax.swing.JFileChooser().apply {
        dialogTitle = titulo
        fileSelectionMode = javax.swing.JFileChooser.DIRECTORIES_ONLY
    }
    return if (selector.showOpenDialog(null) == javax.swing.JFileChooser.APPROVE_OPTION) selector.selectedFile.absolutePath else null
}
