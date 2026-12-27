package kaori.ui.lector

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

actual suspend fun decodificarPagina(datos: ByteArray, ancho: Int): PaginaDecodificada = withContext(Dispatchers.Default) {
    val medidas = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(datos, 0, datos.size, medidas)
    val anchoOriginal = medidas.outWidth
    val altoOriginal = medidas.outHeight
    require(anchoOriginal > 0 && altoOriginal > 0) { "no es una imagen" }
    // Decoded at a power-of-two fraction still wider than needed (less memory), then scaled exactly
    var muestra = 1
    while (anchoOriginal / (muestra * 2) >= ancho) muestra *= 2
    val imagen = BitmapFactory.decodeByteArray(datos, 0, datos.size, BitmapFactory.Options().apply { inSampleSize = muestra })
        ?: error("no se pudo decodificar")
    try {
        val w = minOf(anchoOriginal, maxOf(1, ancho))
        val escala = w.toFloat() / anchoOriginal
        val h = maxOf(1, (altoOriginal * escala).roundToInt())
        val escalaMuestra = imagen.width.toFloat() / anchoOriginal
        val pincel = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val tiras = ArrayList<ImageBitmap>()
        var y = 0
        while (y < h) {
            val alto = minOf(ALTO_TIRA, h - y)
            val tira = Bitmap.createBitmap(w, alto, Bitmap.Config.ARGB_8888)
            val origenY = y / escala * escalaMuestra
            val origen = Rect(0, origenY.roundToInt(), imagen.width, ((y + alto) / escala * escalaMuestra).roundToInt().coerceAtMost(imagen.height))
            Canvas(tira).drawBitmap(imagen, origen, Rect(0, 0, w, alto), pincel)
            tiras += tira.asImageBitmap()
            y += alto
        }
        PaginaDecodificada(tiras, w, h, anchoOriginal, altoOriginal)
    } finally {
        imagen.recycle()
    }
}

actual fun codificarJpeg(imagen: ImageBitmap, calidad: Int): ByteArray =
    ByteArrayOutputStream().also { imagen.asAndroidBitmap().compress(Bitmap.CompressFormat.JPEG, calidad, it) }.toByteArray()

actual fun medirPagina(datos: ByteArray): Float? = runCatching {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(datos, 0, datos.size, o)
    o.outWidth.toFloat() / o.outHeight
}.getOrNull()?.takeIf { it.isFinite() && it > 0f }
