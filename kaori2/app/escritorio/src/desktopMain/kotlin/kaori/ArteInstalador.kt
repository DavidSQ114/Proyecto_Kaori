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
import org.jetbrains.skia.Shader
import org.jetbrains.skia.Surface
import org.jetbrains.skia.TextLine
import java.io.File
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * The installer's look (Inno Setup, dark style): the same night as Kaori 2's icon — indigo sky, a pink moon, sakura
 * and seigaiha waves — drawn here like the icon (no image files to keep), at the sizes Inno asks for each DPI.
 *   fondo-*.png    behind every page (596x432 at 100 %); kept dark on the left, where the texts go
 *   lateral-*.png  left of the welcome and finished pages (202x386 at 100 %): the logo, the name, 香り
 *   pequena-*.png  top right of the other pages: the icon
 */
fun generarArteInstalador(carpeta: File) {
    carpeta.mkdirs()
    fun guardar(nombre: String, imagen: Image) = File(carpeta, nombre).writeBytes(imagen.encodeToData(EncodedImageFormat.PNG)!!.bytes)
    for ((w, h) in listOf(596 to 432, 994 to 720, 1630 to 1148)) guardar("fondo-$w.png", dibujarFondoInstalador(w, h))
    for ((w, h) in listOf(202 to 386, 336 to 643, 534 to 1022)) guardar("lateral-$w.png", dibujarLateralInstalador(w, h))
    for (t in listOf(58, 97, 159)) guardar("pequena-$t.png", dibujarIcono(t))
    println("[instalador] arte en $carpeta")
}

private fun lienzo(w: Int, h: Int, dibujar: (Canvas) -> Unit): Image {
    val s = Surface.makeRasterN32Premul(w, h)
    dibujar(s.canvas)
    return s.makeImageSnapshot()
}

private fun letraJaponesa(estilo: FontStyle = FontStyle.BOLD) =
    listOf("Yu Mincho", "Yu Gothic", "Meiryo", "MS Gothic").firstNotNullOfOrNull { FontMgr.default.matchFamilyStyle(it, estilo) }
        ?: FontMgr.default.matchFamilyStyleCharacter(null, estilo, arrayOf("ja"), '香'.code)

private fun letraLatina(estilo: FontStyle = FontStyle.BOLD) =
    listOf("Segoe UI Variable Display", "Segoe UI", "Arial").firstNotNullOfOrNull { FontMgr.default.matchFamilyStyle(it, estilo) }

/** Seigaiha: rows of concentric half circles, the classic Japanese wave pattern, faint. */
private fun seigaiha(c: Canvas, ancho: Float, desdeY: Float, hastaY: Float, radio: Float, color: Int) {
    val trazo = Paint().apply { isAntiAlias = true; mode = PaintMode.STROKE; strokeWidth = radio * 0.07f; this.color = color }
    var fila = 0
    var y = hastaY
    while (y > desdeY - radio) {
        var x = if (fila % 2 == 0) 0f else radio
        while (x < ancho + radio) {
            for (k in 1..4) {
                val r = radio * k / 4f
                c.drawArc(x - r, y - r, x + r, y + r, 180f, 180f, false, trazo)
            }
            x += radio * 2
        }
        y -= radio * 0.5f
        fila++
    }
}

/** A sakura flower: five notched petals around a golden centre. */
private fun flor(c: Canvas, x: Float, y: Float, tam: Float, giro: Float, color: Int) {
    for (k in 0 until 5) {
        val a = Math.toRadians((giro + k * 72).toDouble())
        petalo(c, x + (cos(a) * tam * 0.42).toFloat(), y + (sin(a) * tam * 0.42).toFloat(), tam * 0.62f, giro + k * 72 + 90, color)
    }
    c.drawCircle(x, y, tam * 0.13f, pintura(0xFFFFD27A.toInt()))
}

/** A dark branch with its flowers, from a corner. */
private fun rama(c: Canvas, escala: Float, desde: Point, puntos: List<Point>, flores: List<Triple<Float, Float, Float>>) {
    val p = Path().apply {
        moveTo(desde.x, desde.y)
        for (i in puntos.indices step 3) cubicTo(puntos[i].x, puntos[i].y, puntos[i + 1].x, puntos[i + 1].y, puntos[i + 2].x, puntos[i + 2].y)
    }
    c.drawPath(p, Paint().apply { isAntiAlias = true; mode = PaintMode.STROKE; strokeWidth = 9f * escala; color = 0xFF2A1730.toInt(); strokeCap = org.jetbrains.skia.PaintStrokeCap.ROUND })
    for ((x, y, t) in flores) flor(c, x, y, t * escala, x * 7 % 72, 0xFFFFB7CF.toInt())
}

fun dibujarFondoInstalador(w: Int, h: Int): Image = lienzo(w, h) { c ->
    val e = w / 596f  // everything is laid out on the 100 % size
    c.scale(e, e)
    val W = 596f
    val H = h / e
    // Night sky: deep indigo, a little plum towards the bottom
    c.drawRect(org.jetbrains.skia.Rect.makeWH(W, H), Paint().apply {
        shader = Shader.makeLinearGradient(Point(0f, 0f), Point(W * 0.4f, H), intArrayOf(0xFF130D27.toInt(), 0xFF1F1240.toInt(), 0xFF2B1235.toInt()), floatArrayOf(0f, 0.6f, 1f))
    })
    // Stars
    val azar = Random(17)
    repeat(70) {
        val x = azar.nextFloat() * W
        val y = azar.nextFloat() * H * 0.7f
        c.drawCircle(x, y, 0.4f + azar.nextFloat() * 0.9f, pintura((((40 + azar.nextInt(90)) shl 24) or 0xFFFFFF)))
    }
    // The pink moon, low on the right, with its glow
    val (mx, my) = 540f to H - 95f
    c.drawCircle(mx, my, 130f, Paint().apply { isAntiAlias = true; shader = Shader.makeRadialGradient(Point(mx, my), 130f, intArrayOf(0x44FF6F91, 0x00FF6F91)) })
    c.drawCircle(mx, my, 62f, Paint().apply {
        isAntiAlias = true
        shader = Shader.makeLinearGradient(Point(mx, my - 62f), Point(mx, my + 62f), intArrayOf(0x99FF9BB4.toInt(), 0x99D9476A.toInt()))
    })
    // Waves at the bottom
    seigaiha(c, W, H - 70f, H + 12f, 26f, 0x22B79CFF)
    c.drawRect(org.jetbrains.skia.Rect.makeXYWH(0f, H - 90f, W, 90f), Paint().apply {
        shader = Shader.makeLinearGradient(Point(0f, H - 90f), Point(0f, H), intArrayOf(0x00000000, 0x66140C22))
    })
    // A sakura branch from the top right corner, petals drifting down
    rama(c, 1f, Point(W + 10f, -10f),
        listOf(Point(575f, 20f), Point(555f, 28f), Point(530f, 40f), Point(515f, 48f), Point(505f, 60f), Point(492f, 66f)),
        listOf(Triple(530f, 40f, 15f), Triple(494f, 64f, 12f), Triple(565f, 18f, 13f)))
    listOf(Triple(575f, 150f, 30f), Triple(470f, 330f, -40f), Triple(30f, 380f, 60f), Triple(380f, 395f, 15f), Triple(560f, 250f, -20f))
        .forEach { (x, y, g) -> petalo(c, x, y, 11f, g, 0x77FFC2D6) }
    // Darker on the left, where Inno writes: the text must read well
    c.drawRect(org.jetbrains.skia.Rect.makeWH(W, H), Paint().apply {
        shader = Shader.makeLinearGradient(Point(0f, 0f), Point(W, 0f), intArrayOf(0xC0100A1E.toInt(), 0x99100A1E.toInt(), 0x30100A1E), floatArrayOf(0f, 0.7f, 1f))
    })
}

fun dibujarLateralInstalador(w: Int, h: Int): Image = lienzo(w, h) { c ->
    val e = w / 202f
    c.scale(e, e)
    val W = 202f
    val H = h / e
    // A soft panel of light behind the logo
    c.drawRect(org.jetbrains.skia.Rect.makeWH(W, H), Paint().apply {
        shader = Shader.makeLinearGradient(Point(0f, 0f), Point(0f, H), intArrayOf(0x40B79CFF, 0x10B79CFF, 0x30FF8FA8))
    })
    // The icon's sun with 香 and its book, small
    c.save()
    c.translate(W / 2 - 80f, 46f)
    c.scale(160f / 512f, 160f / 512f)
    sol(c)
    libro(c)
    c.restore()
    // The name
    letraLatina()?.let { f ->
        val kaori = TextLine.make("Kaori", Font(f, 40f))
        val dos = TextLine.make(" 2", Font(f, 40f))
        val x = W / 2 - (kaori.width + dos.width) / 2
        c.drawTextLine(kaori, x, 262f, pintura(0xFFF4EEFF.toInt()))
        c.drawTextLine(dos, x + kaori.width, 262f, pintura(0xFFB79CFF.toInt()))
        letraLatina(FontStyle.NORMAL)?.let { n ->
            val sub = TextLine.make("manga · manhwa · manhua", Font(n, 11.5f))
            c.drawTextLine(sub, W / 2 - sub.width / 2, 284f, pintura(0xFFC9BEDF.toInt()))
        }
    }
    // 香り (kaori) written down the side, faint
    letraJaponesa()?.let { f ->
        val fuente = Font(f, 30f)
        listOf("香", "り").forEachIndexed { i, s ->
            val t = TextLine.make(s, fuente)
            c.drawTextLine(t, W / 2 - t.width / 2, 330f + i * 34f, pintura(0x66FFB7CF))
        }
    }
    // Petals around
    listOf(Triple(28f, 40f, 30f), Triple(176f, 70f, -35f), Triple(20f, 230f, 60f), Triple(184f, 300f, 10f), Triple(40f, H - 30f, -50f), Triple(160f, H - 50f, 40f))
        .forEach { (x, y, g) -> petalo(c, x, y, 15f, g, 0xCCFFC2D6.toInt()) }
}
