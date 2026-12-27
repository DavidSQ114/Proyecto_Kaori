package kaori.ui.comun

import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.input.ImeAction
import kotlin.time.TimeSource

/**
 * «Search» on a one-line field: Enter (the main one or the keypad's) and the phone keyboard's search key. Give a field
 * [teclado], [acciones] and [modificador]; [pulsar] runs the search once even if two of them fire for one press.
 */
class Intro internal constructor(private val accion: () -> Unit) {
    private var ultima: TimeSource.Monotonic.ValueTimeMark? = null

    fun pulsar() {
        val antes = ultima
        if (antes != null && antes.elapsedNow().inWholeMilliseconds < 400) return
        ultima = TimeSource.Monotonic.markNow()
        accion()
    }

    val teclado = KeyboardOptions(imeAction = ImeAction.Search)
    val acciones = KeyboardActions(onSearch = { pulsar() }, onDone = { pulsar() }, onGo = { pulsar() })
    val modificador: Modifier = Modifier.onKeyEvent {
        if (it.type == KeyEventType.KeyUp && (it.key == Key.Enter || it.key == Key.NumPadEnter)) { pulsar(); true } else false
    }
}

@Composable
fun recordarIntro(accion: () -> Unit): Intro {
    val actual by rememberUpdatedState(accion)
    return remember { Intro { actual() } }
}
