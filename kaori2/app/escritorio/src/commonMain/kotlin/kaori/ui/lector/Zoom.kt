package kaori.ui.lector

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size

/** Kaori 1's reader: each zoom step is ×1.25, between 1× and 4× in page mode. */
const val PASO_ZOOM = 1.25f
const val ZOOM_MAXIMO = 4f
/** The webtoon strip: "100%" of the width setting is 40% of the window (Kaori 1's BASE_WIDTH). */
const val ANCHO_BASE = 0.4
/** Mouse wheel: px per notch at speed 1, and how long each smooth scroll takes (Kaori 1's WHEEL_STEP). */
const val PASO_RUEDA_PX = 150f
const val DURACION_RUEDA_MS = 180

/**
 * Page mode's zoom: 1-4×, towards the pointer with Ctrl + wheel, moved by dragging (or the wheel), back to the
 * whole page with a double click or on turning the page.
 */
class ZoomPagina {
    var escala by mutableFloatStateOf(1f)
        private set
    var desplazamiento by mutableStateOf(Offset.Zero)
        private set
    /** The page area, in px. */
    var tamano by mutableStateOf(Size.Zero)

    fun reiniciar() {
        escala = 1f
        desplazamiento = Offset.Zero
    }

    /** Zooms by [factor] keeping the point [en] (in the page area) where it is. */
    fun zoom(factor: Float, en: Offset = Offset(tamano.width / 2, tamano.height / 2)) {
        val nueva = (escala * factor).coerceIn(1f, ZOOM_MAXIMO)
        if (nueva == escala) return
        val desdeCentro = en - Offset(tamano.width / 2, tamano.height / 2)
        // The page point under the pointer: desdeCentro = punto × escala + desplazamiento, before and after
        desplazamiento = limitar(desdeCentro - (desdeCentro - desplazamiento) * (nueva / escala), nueva)
        escala = nueva
    }

    fun mover(d: Offset) {
        desplazamiento = limitar(desplazamiento + d, escala)
    }

    /** Never further than the zoomed page's edges. */
    private fun limitar(t: Offset, z: Float): Offset {
        val mx = (z - 1) * tamano.width / 2
        val my = (z - 1) * tamano.height / 2
        return Offset(t.x.coerceIn(-mx, mx), t.y.coerceIn(-my, my))
    }
}
