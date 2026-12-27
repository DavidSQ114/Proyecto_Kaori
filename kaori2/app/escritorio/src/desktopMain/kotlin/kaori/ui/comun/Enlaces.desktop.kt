package kaori.ui.comun

import java.awt.Desktop
import java.awt.Image
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.io.File
import java.net.URI
import javax.imageio.ImageIO

actual fun abrirEnlace(url: String) {
    runCatching { Desktop.getDesktop().browse(URI(url)) }.onFailure { println("[enlace] no se pudo abrir $url: $it") }
}

actual fun copiarImagen(ruta: String): Boolean = runCatching {
    val imagen = ImageIO.read(File(ruta)) ?: return false
    Toolkit.getDefaultToolkit().systemClipboard.setContents(object : Transferable {
        override fun getTransferDataFlavors() = arrayOf(DataFlavor.imageFlavor)
        override fun isDataFlavorSupported(flavor: DataFlavor) = flavor == DataFlavor.imageFlavor
        override fun getTransferData(flavor: DataFlavor): Image =
            if (flavor == DataFlavor.imageFlavor) imagen else throw UnsupportedFlavorException(flavor)
    }, null)
    true
}.getOrDefault(false)

actual val hayCarpetas: Boolean = true

actual fun mostrarEnCarpeta(ruta: String) {
    runCatching { ProcessBuilder("explorer.exe", "/select,", File(ruta).absolutePath).start() }
}
