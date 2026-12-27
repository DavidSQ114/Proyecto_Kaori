package kaori.ui.comun

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType

/**
 * Pointer events of one type (enter, exit, move, press, scroll…). Compose's own `onPointerEvent` exists only on the
 * desktop: this one is the same there, and on Android listens to the events itself.
 */
expect fun Modifier.onPointerEvent(
    eventType: PointerEventType,
    pass: PointerEventPass = PointerEventPass.Main,
    onEvent: AwaitPointerEventScope.(event: PointerEvent) -> Unit,
): Modifier

/** The mouse button an event is about. */
enum class BotonPuntero { Principal, Secundario, Central }

/** Which button was pressed or released (desktop: Compose's `button`; Android: the one held). Null: none / a finger. */
expect val PointerEvent.boton: BotonPuntero?

/** Android: fingers, not a mouse (see LocalTactil). */
expect val esTactil: Boolean

/** The on-screen keyboard is up (Android). */
@androidx.compose.runtime.Composable
expect fun tecladoVisible(): Boolean

/** Android: while composed (the reader), the status and navigation bars hide; a swipe brings them back a moment. */
@androidx.compose.runtime.Composable
expect fun SinBarrasDelSistema()
