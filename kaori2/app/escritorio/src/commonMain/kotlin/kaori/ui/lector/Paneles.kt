package kaori.ui.lector

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.widthIn
import kaori.ui.comun.ConAyuda
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kaori.app.ANCHO_WEBTOON_MAX
import kaori.app.ANCHO_WEBTOON_MIN
import kaori.nucleo.modelos.Capitulo
import kaori.ui.LocalKaori
import kaori.ui.comun.Selector
import kaori.ui.comun.arrastrable
import kotlin.math.roundToInt

/** Width of Kaori 1's chapter panel, and how close to the window's left edge the pointer must be to open it. */
val ANCHO_PANEL = 340.dp
val BORDE_PANEL = 16.dp
/** How far past the panel the pointer may wander before it closes (after [ESPERA_CIERRE_PANEL_MS]). */
val MARGEN_PANEL = 60.dp
const val ESPERA_CIERRE_PANEL_MS = 350L

/**
 * Kaori 1's left-edge panel: the series, the chapter, previous / next, a slider to jump to any page, and every
 * chapter (the one being read marked; the ones read say so) to jump to it.
 */
@Composable
internal fun PanelCapitulos(
    titulo: String, capitulos: List<Capitulo>, actual: Capitulo?, pagina: Int, paginas: Int,
    hayAnterior: Boolean, haySiguiente: Boolean,
    alAnterior: () -> Unit, alSiguiente: () -> Unit, alPagina: (Int) -> Unit, alCapitulo: (Capitulo) -> Unit,
    /** Kaori 2's own progress per chapter (read ones, and where each was left). */
    progreso: Map<Int, kaori.nucleo.lecturas.ProgresoCapitulo> = emptyMap(),
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.width(ANCHO_PANEL).fillMaxHeight().background(Color(0xF2201F27)).padding(start = 14.dp, end = 14.dp, top = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(titulo, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(actual?.nombre.orEmpty(), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = alAnterior, enabled = hayAnterior, modifier = Modifier.weight(1f)) { Text("‹ Anterior") }
            Button(onClick = alSiguiente, enabled = haySiguiente, modifier = Modifier.weight(1f)) { Text("Siguiente ›") }
        }
        Text(if (paginas > 0) "Página ${pagina + 1} de $paginas" else "Página ${pagina + 1}", style = MaterialTheme.typography.labelMedium)
        Slider(
            (pagina + 1).toFloat(), { v -> alPagina((v.roundToInt() - 1).coerceIn(0, maxOf(paginas - 1, 0))) },
            valueRange = 1f..maxOf(paginas, 2).toFloat(), enabled = paginas > 1,
        )
        Text("Capítulos", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
        val lista = rememberLazyListState()
        // Opens on the chapter being read (a few above it in sight)
        LaunchedEffect(actual?.id, capitulos.size) {
            val i = capitulos.indexOfFirst { it.id == actual?.id }
            if (i >= 0) lista.scrollToItem(maxOf(0, i - 6))
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f).arrastrable(lista), lista) {
            itemsIndexed(capitulos, key = { _, c -> c.id }) { _, c ->
                val esta = c.id == actual?.id
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 1.dp).clip(RoundedCornerShape(6.dp))
                        .background(if (esta) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else Color.Transparent)
                        .clickable { if (!esta) alCapitulo(c) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(3.dp).height(40.dp).background(if (esta) MaterialTheme.colorScheme.primary else Color.Transparent))
                    Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                        Text(c.nombre, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
                            color = if (esta) MaterialTheme.colorScheme.primary else Color.Unspecified)
                        val p = progreso[c.id]
                        val detalle = when {
                            c.leido || p?.leido == true -> "Leído"
                            p != null && p.paginas > 0 -> "Página ${p.pagina} de ${p.paginas}"
                            else -> null
                        }
                        if (detalle != null) Text(detalle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/** Kaori 1's reader settings (the gear): mode, direction, the strip's width and the scroll speeds, with resets. */
@Composable
internal fun AjustesLector(alCerrar: () -> Unit) {
    val kaori = LocalKaori.current
    val a by kaori.ajustes.valores.collectAsState()
    Dialog(onDismissRequest = alCerrar, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.widthIn(max = 440.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surface)
                .verticalScroll(rememberScrollState()).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Ajustes del lector", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                ConAyuda("Cerrar") { IconButton(onClick = alCerrar) { Icon(Icons.Default.Close, "Cerrar") } }
            }
            Titulo("Modo de lectura")
            Selector(listOf("Tira (webtoon)", "Una página", "Doble página"), MODOS_LECTOR.indexOf(a.modoLector).coerceAtLeast(0),
                { i -> kaori.ajustes.cambiar { it.copy(modoLector = MODOS_LECTOR[i]) } })
            if (a.modoLector != "webtoon") {
                Titulo("Dirección de lectura")
                Selector(listOf("Izquierda a derecha", "Derecha a izquierda (manga)"), if (a.direccionLector == "rtl") 1 else 0,
                    { i -> kaori.ajustes.cambiar { it.copy(direccionLector = if (i == 1) "rtl" else "ltr") } })
            } else {
                Titulo("Tira")
                Deslizador("Ancho de la imagen", "${(a.anchoWebtoon * 100).roundToInt()} %", a.anchoWebtoon.toFloat(),
                    ANCHO_WEBTOON_MIN.toFloat()..ANCHO_WEBTOON_MAX.toFloat(),
                    { v -> kaori.ajustes.cambiar { it.copy(anchoWebtoon = v.toDouble()) } },
                    { kaori.ajustes.cambiar { it.copy(anchoWebtoon = 1.0) } })
                Deslizador("Lectura automática (A)", "${a.velocidadLectura} px/s", a.velocidadLectura.toFloat(), VELOCIDAD_MIN.toFloat()..VELOCIDAD_MAX.toFloat(),
                    { v -> kaori.ajustes.cambiar { it.copy(velocidadLectura = v.roundToInt()) } },
                    { kaori.ajustes.cambiar { it.copy(velocidadLectura = 60) } })
            }
            Deslizador("Velocidad de desplazamiento", "${(a.velocidadRueda * 100).roundToInt()} %", a.velocidadRueda.toFloat(), 0.25f..5f,
                { v -> kaori.ajustes.cambiar { it.copy(velocidadRueda = v.toDouble()) } },
                { kaori.ajustes.cambiar { it.copy(velocidadRueda = 1.0) } })
            Text(
                "F: imagen a todo el ancho · F11: pantalla completa · Ctrl + rueda: ancho · clic central: desplazamiento automático " +
                    "(aleja el ratón para ir más rápido) · borde izquierdo: capítulos · A: lectura automática · C: captura",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun Titulo(texto: String) = Text(texto, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))

@Composable
private fun Deslizador(nombre: String, valor: String, actual: Float, rango: ClosedFloatingPointRange<Float>, alCambiar: (Float) -> Unit, alReiniciar: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.width(120.dp)) {
            Text(nombre, style = MaterialTheme.typography.labelLarge)
            Text(valor, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(actual, alCambiar, valueRange = rango, modifier = Modifier.weight(1f))
        ConAyuda("Volver al valor de siempre") { IconButton(onClick = alReiniciar) { Icon(Icons.AutoMirrored.Filled.Undo, "Volver al valor de siempre") } }
    }
}

/** The reader modes in the order the settings show them. */
val MODOS_LECTOR = listOf("webtoon", "pagina", "doble")
