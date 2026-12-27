package kaori.ui.comun

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/** Movement before a press counts as dragging instead of a click (Kaori 1's DRAG_THRESHOLD). */
val UMBRAL_ARRASTRE = 8.dp

/**
 * Kaori 1's grab and drag: holding the left mouse button and dragging scrolls — rows sideways, lists, grids and
 * the reader up and down. Past [UMBRAL_ARRASTRE] it's a drag, not a click, so the card under the pointer doesn't
 * open on release. A row inside a list keeps the sideways drags and the list the vertical ones (the row sees the
 * pointer first and takes it). Touch screens and touchpads already scroll by themselves.
 */
fun Modifier.arrastrable(estado: ScrollableState, horizontal: Boolean = false): Modifier = composed {
    var agarrando by remember { mutableStateOf(false) }
    pointerHoverIcon(if (agarrando) PointerIcon.Hand else PointerIcon.Default).pointerInput(estado, horizontal) {
        val umbral = UMBRAL_ARRASTRE.toPx()
        awaitEachGesture {
            val abajo = awaitFirstDown(requireUnconsumed = false)
            if (abajo.type != PointerType.Mouse || !currentEvent.buttons.isPrimaryPressed) return@awaitEachGesture
            var recorrido = Offset.Zero
            try {
                while (true) {
                    val c = awaitPointerEvent().changes.firstOrNull { it.id == abajo.id } ?: return@awaitEachGesture
                    if (!c.pressed) {
                        if (agarrando) c.consume()  // the release isn't a click either
                        return@awaitEachGesture
                    }
                    if (!agarrando && c.isConsumed) return@awaitEachGesture  // something inside took it (a row, a slider)
                    val d = c.positionChange()
                    if (agarrando) {
                        estado.dispatchRawDelta(-(if (horizontal) d.x else d.y))
                        c.consume()
                        continue
                    }
                    recorrido += d
                    val propio = if (horizontal) recorrido.x else recorrido.y
                    val otro = if (horizontal) recorrido.y else recorrido.x
                    when {
                        abs(propio) > umbral && abs(propio) >= abs(otro) -> {
                            agarrando = true
                            estado.dispatchRawDelta(-propio)
                            c.consume()
                        }
                        abs(otro) > umbral * 2 -> return@awaitEachGesture  // dragging the other way: someone else's
                    }
                }
            } finally {
                agarrando = false
            }
        }
    }
}
