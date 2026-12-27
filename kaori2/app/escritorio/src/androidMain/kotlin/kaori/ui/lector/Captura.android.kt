package kaori.ui.lector

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

actual suspend fun componerCaptura(partes: List<ParteCaptura>, ancho: Int, alto: Int, fondo: Int): ByteArray = withContext(Dispatchers.Default) {
    val lienzo = Bitmap.createBitmap(maxOf(1, ancho), maxOf(1, alto), Bitmap.Config.ARGB_8888)
    val originales = partes.map { it.datos }.distinct().associateWith { BitmapFactory.decodeByteArray(it, 0, it.size) }
    try {
        val c = Canvas(lienzo)
        c.drawColor(fondo)
        val pincel = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        for (p in partes) {
            val img = originales.getValue(p.datos) ?: continue
            val o = p.origen
            val d = p.destino
            c.drawBitmap(img, Rect(o.left.toInt(), o.top.toInt(), o.right.toInt(), o.bottom.toInt()), RectF(d.left, d.top, d.right, d.bottom), pincel)
        }
        ByteArrayOutputStream().also { lienzo.compress(Bitmap.CompressFormat.JPEG, 92, it) }.toByteArray()
    } finally {
        originales.values.forEach { it?.recycle() }
        lienzo.recycle()
    }
}
