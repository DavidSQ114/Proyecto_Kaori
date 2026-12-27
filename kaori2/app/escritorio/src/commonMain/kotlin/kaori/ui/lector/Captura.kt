package kaori.ui.lector

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import kaori.nucleo.modelos.Capitulo
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * Capture mode of the reader (Kaori 1's widgets/reader/capture.py): drag a rectangle over a panel and keep it in
 * the Galería. The cut-out isn't a screenshot of the window: the pages under it are asked again and cut from the
 * original image, so it is as sharp as the original even though the reader draws them smaller, and a panel split
 * across two webtoon pages comes out in one piece.
 */

const val SELECCION_MINIMA = 12f  // px: a smaller drag is a slip, not a selection
const val ESCALA_MAXIMA = 4f
const val LADO_MAXIMO = 6000f  // px of the saved image

/** A piece of a page on screen: where (window px), which part of the original image it shows (its px), whose page. */
class Zona(val url: String, val pantalla: Rect, val origen: Rect, val capitulo: Capitulo, val pagina: Int)

/** Where each strip of the pages being shown is right now. */
class ZonasCaptura {
    val zonas = HashMap<Any, Zona>()
}

/** Registers this strip of a page while it's on screen. [ajustar]: the image is drawn "Fit" inside the box (page mode). */
@Composable
fun Modifier.zonaCaptura(registro: ZonasCaptura, clave: Any, url: String, origen: Rect, capitulo: Capitulo, pagina: Int, ajustar: Boolean = false): Modifier {
    DisposableEffect(clave) { onDispose { registro.zonas.remove(clave) } }
    return onGloballyPositioned { c ->
        // Not boundsInRoot: that one is cut to what's visible, and the fractions of the page would be wrong. Both
        // corners through every layer: a zoomed page (page mode) is scaled and moved by its graphics layer
        var r = Rect(c.localToRoot(Offset.Zero), c.localToRoot(Offset(c.size.width.toFloat(), c.size.height.toFloat())))
        if (ajustar && origen.width > 0 && origen.height > 0) {
            val proporcion = origen.width / origen.height
            r = if (r.width / r.height > proporcion) {
                val w = r.height * proporcion
                Rect(Offset(r.left + (r.width - w) / 2, r.top), Size(w, r.height))
            } else {
                val h = r.width / proporcion
                Rect(Offset(r.left, r.top + (r.height - h) / 2), Size(r.width, h))
            }
        }
        registro.zonas[clave] = Zona(url, r, origen, capitulo, pagina)
    }
}

/** The open reader's capture, for the self-test script (Guion's "capturar"); null when no reader is open. */
var capturaDePrueba: ((Rect) -> Unit)? = null

/** The open reader's zoom (Ctrl + wheel), for the self-test script (Guion's "zoom"). */
var zoomDePrueba: ((Float) -> Unit)? = null

/** A part of an original image and where it goes in the cut-out. */
class ParteCaptura(val datos: ByteArray, val origen: Rect, val destino: Rect)

/** What to save for a selection (window px): size, pieces, and the page most of it comes from. */
class PlanCaptura(val ancho: Int, val alto: Int, val piezas: List<Pair<Zona, Pair<Rect, Rect>>>, val principal: Zona)

fun planCaptura(registro: ZonasCaptura, seleccion: Rect): PlanCaptura? {
    val zonas = registro.zonas.values.filter { it.pantalla.overlaps(seleccion) && it.pantalla.width > 0 && it.pantalla.height > 0 }
    if (zonas.isEmpty()) return null
    // Image px per window px: the sharpest piece's, capped like Kaori 1 (and the saved image at LADO_MAXIMO)
    var escala = zonas.maxOf { it.origen.width / it.pantalla.width }.coerceIn(1f, ESCALA_MAXIMA)
    escala = max(1f, min(escala, LADO_MAXIMO / max(seleccion.width, seleccion.height)))
    val piezas = zonas.map { z ->
        val i = z.pantalla.intersect(seleccion)
        val fx = z.origen.width / z.pantalla.width
        val fy = z.origen.height / z.pantalla.height
        val origen = Rect(
            z.origen.left + (i.left - z.pantalla.left) * fx, z.origen.top + (i.top - z.pantalla.top) * fy,
            z.origen.left + (i.right - z.pantalla.left) * fx, z.origen.top + (i.bottom - z.pantalla.top) * fy,
        )
        val destino = Rect((i.left - seleccion.left) * escala, (i.top - seleccion.top) * escala,
            (i.right - seleccion.left) * escala, (i.bottom - seleccion.top) * escala)
        z to (origen to destino)
    }
    val principal = zonas.maxBy { it.pantalla.intersect(seleccion).let { r -> r.width * r.height } }
    return PlanCaptura((seleccion.width * escala).roundToInt(), (seleccion.height * escala).roundToInt(), piezas, principal)
}

/** Draws the original parts into one image of [ancho]×[alto] on [fondo] and encodes it as JPEG. Off the interface thread. */
expect suspend fun componerCaptura(partes: List<ParteCaptura>, ancho: Int, alto: Int, fondo: Int): ByteArray

/**
 * Dims the reader and lets the user drag a rectangle; [alTerminar] gets it in window px. [area] learns the whole
 * area (Enter captures everything shown).
 */
@Composable
fun SeleccionCaptura(alTerminar: (Rect) -> Unit, alCancelar: () -> Unit, area: (Rect) -> Unit) {
    var inicio by remember { mutableStateOf<Offset?>(null) }
    var fin by remember { mutableStateOf(Offset.Zero) }
    var raiz by remember { mutableStateOf(Offset.Zero) }
    val acento = MaterialTheme.colorScheme.primary
    Box(
        Modifier.fillMaxSize()
            .onGloballyPositioned { raiz = it.positionInRoot(); area(Rect(raiz, it.size.toSize())) }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { inicio = it; fin = it },
                    onDrag = { cambio, _ -> fin = cambio.position },
                    onDragEnd = {
                        val a = inicio
                        inicio = null
                        if (a == null || abs(fin.x - a.x) < SELECCION_MINIMA || abs(fin.y - a.y) < SELECCION_MINIMA) return@detectDragGestures
                        alTerminar(Rect(min(a.x, fin.x), min(a.y, fin.y), max(a.x, fin.x), max(a.y, fin.y)).translate(raiz))
                    },
                    onDragCancel = { inicio = null; alCancelar() },
                )
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val oscuro = Color.Black.copy(alpha = 0.55f)
            val a = inicio
            if (a == null) {
                drawRect(oscuro)
            } else {
                val r = Rect(min(a.x, fin.x), min(a.y, fin.y), max(a.x, fin.x), max(a.y, fin.y))
                // Dim around the selection only
                drawRect(oscuro, Offset.Zero, Size(size.width, r.top))
                drawRect(oscuro, Offset(0f, r.bottom), Size(size.width, size.height - r.bottom))
                drawRect(oscuro, Offset(0f, r.top), Size(r.left, r.height))
                drawRect(oscuro, Offset(r.right, r.top), Size(size.width - r.right, r.height))
                drawRect(acento, r.topLeft, r.size, style = Stroke(2.dp.toPx()))
            }
        }
        Text(
            "Arrastra sobre la viñeta que quieres guardar · Intro: todo lo que se ve · Esc: cancelar",
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 18.dp)
                .background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(10.dp)).padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}
