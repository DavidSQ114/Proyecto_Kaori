package kaori.ui.comun

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlin.math.max
import kotlin.math.min

/** The hue bar's colours, red to red. */
private val ARCOIRIS = listOf(0f, 60f, 120f, 180f, 240f, 300f, 360f).map { Color.hsv(it, 1f, 1f) }

/** A colour as hue (0-360), saturation and value (0-1). */
private fun aHsv(c: Color): Triple<Float, Float, Float> {
    val mx = max(c.red, max(c.green, c.blue))
    val mn = min(c.red, min(c.green, c.blue))
    val d = mx - mn
    val h = when {
        d == 0f -> 0f
        mx == c.red -> 60f * (((c.green - c.blue) / d) % 6f)
        mx == c.green -> 60f * ((c.blue - c.red) / d + 2f)
        else -> 60f * ((c.red - c.green) / d + 4f)
    }.let { if (it < 0) it + 360f else it }
    return Triple(h, if (mx == 0f) 0f else d / mx, mx)
}

/** "#B79CFF" */
fun hexDe(argb: Long): String = "#" + (argb and 0xFFFFFF).toString(16).uppercase().padStart(6, '0')

/** "#B79CFF", "b79cff" or "#ABC" → ARGB opaque, or null. */
fun leerHex(texto: String): Long? {
    var t = texto.trim().removePrefix("#")
    if (t.length == 3) t = t.map { "$it$it" }.joinToString("")
    if (t.length != 6 || t.any { it.lowercaseChar() !in "0123456789abcdef" }) return null
    return 0xFF000000L or t.toLong(16)
}

/** Follows the pointer while it's pressed in the area, reporting where it is (clamped inside). */
private suspend fun PointerInputScope.seguir(alMover: (Offset) -> Unit) = awaitEachGesture {
    val abajo = awaitFirstDown()
    alMover(abajo.position)
    abajo.consume()
    while (true) {
        val c = awaitPointerEvent().changes.firstOrNull { it.id == abajo.id } ?: break
        if (!c.pressed) break
        alMover(c.position)
        c.consume()
    }
}

/**
 * Any accent colour, not only the six (Apariencia): a saturation × brightness square, a hue bar, the hex code,
 * and how it looks on a button before keeping it.
 */
@Composable
fun SelectorColor(inicial: Long, alElegir: (Long) -> Unit, alCerrar: () -> Unit, titulo: String = "Tu color de acento") {
    val (h0, s0, v0) = remember { aHsv(Color(inicial)) }
    var tono by remember { mutableFloatStateOf(h0) }
    var saturacion by remember { mutableFloatStateOf(s0) }
    var brillo by remember { mutableFloatStateOf(v0) }
    val color = Color.hsv(tono, saturacion, brillo)
    val argb = color.toArgb().toLong() and 0xFFFFFFFFL
    var texto by remember { mutableStateOf(hexDe(inicial)) }
    fun desde(nuevo: Color) { val (h, s, v) = aHsv(nuevo); tono = h; saturacion = s; brillo = v }

    Dialog(onDismissRequest = alCerrar) {
        Column(
            Modifier.widthIn(max = 340.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surface).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(titulo, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            // Saturation left to right, brightness bottom to top, of the chosen hue
            Canvas(Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(12.dp)).pointerInput(Unit) {
                seguir { p ->
                    saturacion = (p.x / size.width).coerceIn(0f, 1f)
                    brillo = 1f - (p.y / size.height).coerceIn(0f, 1f)
                    texto = hexDe(Color.hsv(tono, saturacion, brillo).toArgb().toLong())
                }
            }) {
                drawRect(Brush.horizontalGradient(listOf(Color.White, Color.hsv(tono, 1f, 1f))))
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                val punto = Offset(saturacion * size.width, (1f - brillo) * size.height)
                drawCircle(Color.White, 9.dp.toPx(), punto, style = Stroke(3.dp.toPx()))
                drawCircle(Color.Black.copy(alpha = 0.4f), 10.5.dp.toPx(), punto, style = Stroke(1.dp.toPx()))
            }
            Canvas(Modifier.fillMaxWidth().height(20.dp).clip(RoundedCornerShape(10.dp)).pointerInput(Unit) {
                seguir { p ->
                    tono = (p.x / size.width).coerceIn(0f, 1f) * 360f
                    texto = hexDe(Color.hsv(tono, saturacion, brillo).toArgb().toLong())
                }
            }) {
                drawRect(Brush.horizontalGradient(ARCOIRIS))
                drawCircle(Color.White, size.height / 2 - 1.dp.toPx(), Offset(tono / 360f * size.width, size.height / 2), style = Stroke(3.dp.toPx()))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(44.dp).clip(CircleShape).background(color).border(2.dp, Color.White.copy(alpha = 0.6f), CircleShape))
                OutlinedTextField(texto, { t -> texto = t; leerHex(t)?.let { desde(Color(it)) } }, singleLine = true,
                    label = { Text("Código") }, modifier = Modifier.weight(1f))
            }
            // How it looks where Kaori uses it
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Así se verá:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Box(Modifier.clip(RoundedCornerShape(20.dp)).background(color).padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text("Continuar", color = if (brillo > 0.6f && saturacion < 0.7f) Color.Black else Color.White, fontWeight = FontWeight.SemiBold)
                }
                Text("Tus Lecturas", color = color, fontWeight = FontWeight.Bold)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = alCerrar) { Text("Cancelar") }
                Button(onClick = { alElegir(argb or 0xFF000000L) }) { Text("Usar este color") }
            }
        }
    }
}

/** The "+" among the accent colours: a rainbow ring that opens [SelectorColor]. */
@Composable
fun BotonColorPropio(alPulsar: () -> Unit) {
    Box(
        Modifier.size(34.dp).clip(CircleShape).background(Brush.sweepGradient(ARCOIRIS)).clickable(onClick = alPulsar).padding(3.dp)
            .clip(CircleShape).background(MaterialTheme.colorScheme.surface),
        contentAlignment = Alignment.Center,
    ) { Text("+", fontWeight = FontWeight.Bold) }
}
