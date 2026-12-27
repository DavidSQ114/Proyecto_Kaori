package kaori.ui.lector

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Codec
import org.jetbrains.skia.Data
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import kotlin.math.roundToInt

actual suspend fun decodificarPagina(datos: ByteArray, ancho: Int): PaginaDecodificada = withContext(Dispatchers.Default) {
    val imagen = Image.makeFromEncoded(datos)
    try {
        val w = minOf(imagen.width, maxOf(1, ancho))
        val escala = w.toFloat() / imagen.width
        val h = maxOf(1, (imagen.height * escala).roundToInt())
        val tiras = ArrayList<ImageBitmap>()
        var y = 0
        while (y < h) {
            val alto = minOf(ALTO_TIRA, h - y)
            val bitmap = Bitmap()
            bitmap.allocN32Pixels(w, alto)
            Canvas(bitmap).use { lienzo ->
                // The strip's part of the original, scaled with a good filter (Mitchell) so text stays sharp
                val origen = Rect.makeXYWH(0f, y / escala, imagen.width.toFloat(), alto / escala)
                lienzo.drawImageRect(imagen, origen, Rect.makeWH(w.toFloat(), alto.toFloat()), SamplingMode.MITCHELL, Paint(), true)
            }
            bitmap.setImmutable()
            tiras += bitmap.asComposeImageBitmap()
            y += alto
        }
        PaginaDecodificada(tiras, w, h, imagen.width, imagen.height)
    } finally {
        imagen.close()
    }
}

actual fun codificarJpeg(imagen: ImageBitmap, calidad: Int): ByteArray {
    val skia = Image.makeFromBitmap(imagen.asSkiaBitmap())
    return skia.encodeToData(EncodedImageFormat.JPEG, calidad)?.bytes ?: ByteArray(0)
}

actual fun medirPagina(datos: ByteArray): Float? = runCatching {
    Data.makeFromBytes(datos).use { d -> Codec.makeFromData(d).use { it.width.toFloat() / it.height } }
}.getOrNull()?.takeIf { it.isFinite() && it > 0f }
