package kaori.ui.comun

import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerInput

actual fun Modifier.onPointerEvent(
    eventType: PointerEventType,
    pass: PointerEventPass,
    onEvent: AwaitPointerEventScope.(event: PointerEvent) -> Unit,
): Modifier = pointerInput(eventType, pass, onEvent) {
    awaitPointerEventScope {
        while (true) {
            val evento = awaitPointerEvent(pass)
            if (evento.type == eventType) onEvent(evento)
        }
    }
}

actual val esTactil: Boolean = true

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@androidx.compose.runtime.Composable
actual fun tecladoVisible(): Boolean = WindowInsets.isImeVisible

@androidx.compose.runtime.Composable
actual fun SinBarrasDelSistema() {
    val vista = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.DisposableEffect(vista) {
        val ventana = (vista.context as? android.app.Activity)?.window
        val control = ventana?.let { androidx.core.view.WindowCompat.getInsetsController(it, vista) }
        control?.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        control?.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        onDispose { control?.show(androidx.core.view.WindowInsetsCompat.Type.systemBars()) }
    }
}

actual val PointerEvent.boton: BotonPuntero?
    get() = when {
        buttons.isSecondaryPressed -> BotonPuntero.Secundario
        buttons.isTertiaryPressed -> BotonPuntero.Central
        buttons.isPrimaryPressed -> BotonPuntero.Principal
        else -> null
    }
