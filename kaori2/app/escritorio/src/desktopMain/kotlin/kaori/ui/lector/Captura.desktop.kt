package kaori.ui.lector

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode

actual suspend fun componerCaptura(partes: List<ParteCaptura>, ancho: Int, alto: Int, fondo: Int): ByteArray = withContext(Dispatchers.Default) {
    val bitmap = Bitmap()
    bitmap.allocN32Pixels(maxOf(1, ancho), maxOf(1, alto))
    val originales = partes.map { it.datos }.distinct().associateWith { Image.makeFromEncoded(it) }
    try {
        Canvas(bitmap).use { lienzo ->
            lienzo.clear(fondo)
            for (p in partes) {
                val o = p.origen
                val d = p.destino
                lienzo.drawImageRect(originales.getValue(p.datos), Rect(o.left, o.top, o.right, o.bottom), Rect(d.left, d.top, d.right, d.bottom),
                    SamplingMode.MITCHELL, Paint(), true)
            }
        }
        Image.makeFromBitmap(bitmap).use { it.encodeToData(EncodedImageFormat.JPEG, 92)?.bytes ?: ByteArray(0) }
    } finally {
        originales.values.forEach { it.close() }
        bitmap.close()
    }
}
