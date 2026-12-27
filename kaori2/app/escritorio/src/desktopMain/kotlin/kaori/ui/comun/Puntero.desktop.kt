package kaori.ui.comun

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent as eventoDeEscritorio

@OptIn(ExperimentalComposeUiApi::class)
actual fun Modifier.onPointerEvent(
    eventType: PointerEventType,
    pass: PointerEventPass,
    onEvent: AwaitPointerEventScope.(event: PointerEvent) -> Unit,
): Modifier = eventoDeEscritorio(eventType, pass, onEvent)

@OptIn(ExperimentalComposeUiApi::class)
actual val esTactil: Boolean = false

@androidx.compose.runtime.Composable
actual fun tecladoVisible(): Boolean = false

@androidx.compose.runtime.Composable
actual fun SinBarrasDelSistema() {}

@OptIn(ExperimentalComposeUiApi::class)
actual val PointerEvent.boton: BotonPuntero?
    get() = when (button) {
        PointerButton.Primary -> BotonPuntero.Principal
        PointerButton.Secondary -> BotonPuntero.Secundario
        PointerButton.Tertiary -> BotonPuntero.Central
        else -> null
    }
