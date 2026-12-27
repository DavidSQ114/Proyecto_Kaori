package kaori

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowState
import kaori.ui.ControlVentana
import java.awt.Rectangle

/**
 * Full screen that really is (Kaori 1's F11): the whole monitor, without the title bar or the taskbar.
 * Compose's own `WindowPlacement.Fullscreen` on Windows keeps the frame's title bar, so here the window loses its
 * frame for a moment (removeNotify → undecorated → addNotify) and covers the monitor it is on; leaving puts the
 * frame back and the window as it was (maximized or where it was).
 */
class PantallaCompleta(private val estado: WindowState) : ControlVentana {
    var ventana: ComposeWindow? = null
    private var completa by mutableStateOf(false)
    private var antes: Rectangle? = null
    private var estabaMaximizada = true

    override val pantallaCompleta get() = completa

    override fun ponerPantallaCompleta(si: Boolean) {
        val w = ventana ?: return
        if (si == completa) return
        if (si) {
            estabaMaximizada = estado.placement == WindowPlacement.Maximized
            antes = w.bounds
            val monitor = w.graphicsConfiguration.bounds
            cambiarMarco(w, sinMarco = true)
            w.extendedState = java.awt.Frame.NORMAL
            w.bounds = monitor
        } else {
            cambiarMarco(w, sinMarco = false)
            if (estabaMaximizada) {
                w.extendedState = java.awt.Frame.MAXIMIZED_BOTH
                estado.placement = WindowPlacement.Maximized
            } else antes?.let { w.bounds = it }
        }
        completa = si
        w.isVisible = true
        w.toFront()
        w.requestFocus()
    }

    /** A frame can only gain or lose its title bar while it has no native window. */
    private fun cambiarMarco(w: ComposeWindow, sinMarco: Boolean) {
        if (w.isUndecorated == sinMarco) return
        w.removeNotify()
        w.isUndecorated = sinMarco
        w.addNotify()
    }
}
