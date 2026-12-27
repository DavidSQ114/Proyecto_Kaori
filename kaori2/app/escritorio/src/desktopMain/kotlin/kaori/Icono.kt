package kaori

import org.jetbrains.skia.Canvas
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Font
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontStyle
import org.jetbrains.skia.Image
import org.jetbrains.skia.Paint
import org.jetbrains.skia.PaintMode
import org.jetbrains.skia.Path
import org.jetbrains.skia.Point
import org.jetbrains.skia.RRect
import org.jetbrains.skia.Shader
import org.jetbrains.skia.Surface
import org.jetbrains.skia.TextLine
import java.io.ByteArrayOutputStream
import java.io.File

/** The sizes Windows asks an .exe icon for (taskbar, desktop, Explorer's views). */
private val TAMANOS_ICO = listOf(16, 20, 24, 32, 40, 48, 64, 128, 256)

/**
 * Kaori 2's icon, drawn here (no image file to keep): an open book under a rising sun with 香 ("kaori", fragrance),
 * sakura petals, on a night-indigo tile — Japan and manga, in Kaori's purple. Drawn on a 512 grid, at any size.
 */
fun dibujarIcono(tam: Int): Image {
    val superficie = Surface.makeRasterN32Premul(tam, tam)
    val c = superficie.canvas
    c.scale(tam / 512f, tam / 512f)
    fondo(c)
    sol(c)
    petalos(c)
    libro(c)
    return superficie.makeImageSnapshot()
}

internal fun pintura(color: Int) = Paint().apply { isAntiAlias = true; this.color = color }

private fun fondo(c: Canvas) {
    val p = Paint().apply {
        isAntiAlias = true
        shader = Shader.makeLinearGradient(Point(256f, 16f), Point(256f, 496f), intArrayOf(0xFF4A2C8C.toInt(), 0xFF1A1033.toInt()))
    }
    c.drawRRect(RRect.makeXYWH(16f, 16f, 480f, 480f, 112f), p)
    // A faint rim of light, as on a lacquered box
    c.drawRRect(RRect.makeXYWH(20f, 20f, 472f, 472f, 108f), Paint().apply {
        isAntiAlias = true; mode = PaintMode.STROKE; strokeWidth = 6f; color = 0x33FFFFFF
    })
}

internal fun sol(c: Canvas) {
    // The glow, then the sun itself
    c.drawCircle(256f, 200f, 170f, Paint().apply {
        isAntiAlias = true
        shader = Shader.makeRadialGradient(Point(256f, 200f), 170f, intArrayOf(0x66FF6F91, 0x00FF6F91))
    })
    c.drawCircle(256f, 200f, 128f, Paint().apply {
        isAntiAlias = true
        shader = Shader.makeLinearGradient(Point(256f, 72f), Point(256f, 328f), intArrayOf(0xFFFF8FA8.toInt(), 0xFFE0405F.toInt()))
    })
    // 香 in the sun, in a Japanese typeface when Windows has one
    val letra = listOf("Yu Mincho", "Yu Gothic", "Meiryo", "MS Gothic").firstNotNullOfOrNull { FontMgr.default.matchFamilyStyle(it, FontStyle.BOLD) }
        ?: FontMgr.default.matchFamilyStyleCharacter(null, FontStyle.BOLD, arrayOf("ja"), '香'.code)
    if (letra != null) {
        val linea = TextLine.make("香", Font(letra, 150f))
        c.drawTextLine(linea, 256f - linea.width / 2, 200f + 52f, pintura(0xFFFFF7F0.toInt()))
    }
}

/** A sakura petal: a teardrop with the notch at its tip. */
internal fun petalo(c: Canvas, x: Float, y: Float, tam: Float, giro: Float, color: Int) {
    c.save()
    c.translate(x, y)
    c.rotate(giro)
    c.scale(tam / 40f, tam / 40f)
    val p = Path().apply {
        moveTo(0f, 20f)
        cubicTo(-18f, 8f, -16f, -14f, -4f, -20f)
        lineTo(0f, -14f)
        lineTo(4f, -20f)
        cubicTo(16f, -14f, 18f, 8f, 0f, 20f)
        closePath()
    }
    c.drawPath(p, pintura(color))
    c.restore()
}

internal fun petalos(c: Canvas) {
    petalo(c, 96f, 104f, 46f, -30f, 0xFFFFC2D6.toInt())
    petalo(c, 420f, 92f, 38f, 25f, 0xFFFFD6E4.toInt())
    petalo(c, 440f, 250f, 30f, 60f, 0xCCFFC2D6.toInt())
    petalo(c, 70f, 270f, 26f, -70f, 0xBBFFD6E4.toInt())
}

internal fun libro(c: Canvas) {
    // The cover, a little bigger than the pages, in Kaori's purple
    val tapa = Path().apply {
        moveTo(256f, 448f)
        cubicTo(200f, 420f, 130f, 416f, 66f, 432f)
        lineTo(66f, 300f)
        cubicTo(130f, 288f, 200f, 296f, 256f, 324f)
        cubicTo(312f, 296f, 382f, 288f, 446f, 300f)
        lineTo(446f, 432f)
        cubicTo(382f, 416f, 312f, 420f, 256f, 448f)
        closePath()
    }
    c.drawPath(tapa, Paint().apply {
        isAntiAlias = true
        shader = Shader.makeLinearGradient(Point(256f, 290f), Point(256f, 450f), intArrayOf(0xFFB79CFF.toInt(), 0xFF7B55D6.toInt()))
    })
    // The two pages, curling up from the spine
    fun pagina(lado: Float) {
        val p = Path().apply {
            moveTo(256f, 432f)
            cubicTo(256f - lado * 54f, 404f, 256f - lado * 120f, 398f, 256f - lado * 176f, 412f)
            lineTo(256f - lado * 176f, 290f)
            cubicTo(256f - lado * 120f, 276f, 256f - lado * 54f, 284f, 256f, 312f)
            closePath()
        }
        c.drawPath(p, Paint().apply {
            isAntiAlias = true
            shader = Shader.makeLinearGradient(Point(256f, 300f), Point(256f - lado * 176f, 300f),
                intArrayOf(0xFFE9DCCB.toInt(), 0xFFFFF8EE.toInt(), 0xFFFFFBF4.toInt()), floatArrayOf(0f, 0.25f, 1f))
        })
        // Lines of text
        val trazo = Paint().apply { isAntiAlias = true; mode = PaintMode.STROKE; strokeWidth = 7f; color = 0x55705A8C }
        for (k in 0 until 4) {
            val y = 322f + k * 22f
            c.drawLine(256f - lado * 40f, y + 6f, 256f - lado * 150f, y - 4f, trazo)
        }
    }
    pagina(1f)
    pagina(-1f)
    // The spine's shadow
    c.drawLine(256f, 314f, 256f, 432f, Paint().apply { isAntiAlias = true; mode = PaintMode.STROKE; strokeWidth = 4f; color = 0x66503C70 })
}

/** Writes kaori2.png (256 px) and kaori2.ico (every size, PNG inside, as Windows Vista and later read them). */
fun generarIconos(carpeta: File) {
    carpeta.mkdirs()
    fun png(tam: Int) = dibujarIcono(tam).encodeToData(EncodedImageFormat.PNG)!!.bytes
    File(carpeta, "kaori2.png").writeBytes(png(512))
    val imagenes = TAMANOS_ICO.map { it to png(it) }
    val salida = ByteArrayOutputStream()
    fun corto(v: Int) { salida.write(v and 0xFF); salida.write(v shr 8 and 0xFF) }
    fun largo(v: Int) { corto(v and 0xFFFF); corto(v ushr 16) }
    corto(0); corto(1); corto(imagenes.size)
    var desplazamiento = 6 + 16 * imagenes.size
    for ((tam, datos) in imagenes) {
        salida.write(if (tam >= 256) 0 else tam); salida.write(if (tam >= 256) 0 else tam)
        salida.write(0); salida.write(0)
        corto(1); corto(32)
        largo(datos.size); largo(desplazamiento)
        desplazamiento += datos.size
    }
    imagenes.forEach { salida.write(it.second) }
    File(carpeta, "kaori2.ico").writeBytes(salida.toByteArray())
    println("[icono] ${File(carpeta, "kaori2.ico")} (${TAMANOS_ICO.joinToString()} px)")
}
