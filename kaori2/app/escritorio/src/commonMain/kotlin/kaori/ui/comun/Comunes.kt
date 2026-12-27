package kaori.ui.comun

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import kotlinx.coroutines.delay
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.size.Size

/** A cover: decoded at the size it's drawn (Coil), blurred while not hovered when it's +18 in discreet mode. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun Portada(url: String?, descripcion: String?, modifier: Modifier = Modifier, difuminar: Boolean = false, anchoMaximo: Int? = null) {
    var encima by remember { mutableStateOf(false) }
    var intento by remember(url) { mutableIntStateOf(0) }
    var fallo by remember(url) { mutableStateOf(false) }
    LaunchedEffect(fallo) {
        if (!fallo) return@LaunchedEffect
        delay(if (intento == 0) 3_000 else 8_000)
        fallo = false
        intento++
    }
    val contexto = LocalPlatformContext.current
    val peticion = remember(url, anchoMaximo) {
        ImageRequest.Builder(contexto).data(url).apply { anchoMaximo?.let { size(Size(it, it * 3 / 2)) } }.build()
    }
    Box(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .onPointerEvent(PointerEventType.Enter) { encima = true }
            .onPointerEvent(PointerEventType.Exit) { encima = false },
    ) {
        // A cover that fails (the server still starting, a site's hiccup) is asked again twice, 3 and 8 s later:
        // Coil doesn't keep failures, so a fresh AsyncImage (new key) asks again
        key(intento) {
            AsyncImage(
                model = peticion,
                contentDescription = descripcion,
                contentScale = ContentScale.Crop,
                onError = { if (intento < REINTENTOS_PORTADA) fallo = true },
                modifier = Modifier.fillMaxSize().then(if (difuminar && !encima) Modifier.blur(18.dp) else Modifier),
            )
        }
    }
}

private const val REINTENTOS_PORTADA = 2

/** A series card: cover, title, a line under it and an optional badge (new chapters…). */
@OptIn(ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun TarjetaManga(
    titulo: String,
    portada: String?,
    modifier: Modifier = Modifier,
    subtitulo: String? = null,
    insignia: String? = null,
    progreso: Float? = null,
    difuminar: Boolean = false,
    alPulsar: () -> Unit = {},
    alClicDerecho: (() -> Unit)? = null,
    /** The title as a link of its own (Tus Lecturas: the card continues reading, the name opens the series). */
    alPulsarTitulo: (() -> Unit)? = null,
) {
    // Hover: the cover grows a little and the card lifts on a soft panel, as in other readers' libraries
    var encima by remember { mutableStateOf(false) }
    val escala by animateFloatAsState(if (encima) 1.045f else 1f, tween(160))
    val fondo by animateColorAsState(
        if (encima) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f) else Color.Transparent, tween(160))
    // Titles sit over the user's background picture: on a dark theme a faint shadow keeps them readable on a bright image
    val oscuro = MaterialTheme.colorScheme.onSurface.luminance() > 0.5f
    val sombra = if (oscuro) Shadow(Color.Black.copy(alpha = 0.75f), Offset(0f, 1f), 4f) else null
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(fondo)
            .onPointerEvent(PointerEventType.Enter) { encima = true }
            .onPointerEvent(PointerEventType.Exit) { encima = false }
            // Touch: holding a card is the PC's right click
            .combinedClickable(onLongClick = alClicDerecho, onClick = alPulsar)
            .onPointerEvent(PointerEventType.Press) { e ->
                if (e.boton == BotonPuntero.Secundario) alClicDerecho?.invoke()
            }
            .padding(6.dp),
    ) {
        Box(Modifier.shadow(if (encima) 10.dp else 3.dp, RoundedCornerShape(10.dp))) {
            Portada(portada, titulo, Modifier.fillMaxWidth().aspectRatio(0.7f).graphicsLayer { scaleX = escala; scaleY = escala },
                difuminar, anchoMaximo = 480)
            if (insignia != null) {
                Text(
                    insignia,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
                        .shadow(4.dp, RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp)).padding(horizontal = 7.dp, vertical = 2.dp),
                )
            }
            if (progreso != null) {
                LinearProgressIndicator(
                    progress = { progreso },
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(8.dp).height(5.dp).clip(CircleShape),
                    trackColor = Color.Black.copy(alpha = 0.55f),
                )
            }
        }
        Text(titulo, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall.copy(shadow = sombra),
            fontWeight = FontWeight.SemiBold,
            color = if (encima) MaterialTheme.colorScheme.primary else Color.Unspecified,
            modifier = Modifier.padding(top = 7.dp).then(if (alPulsarTitulo != null) Modifier.clickable(onClick = alPulsarTitulo) else Modifier))
        if (!subtitulo.isNullOrEmpty()) {
            Text(subtitulo, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall.copy(shadow = sombra),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A titled horizontal row (Inicio, Para ti…). Clicking the title opens the whole list. */
@Composable
fun <T> FilaHorizontal(
    titulo: String,
    elementos: List<T>,
    clave: (T) -> Any,
    detalle: String? = null,
    alPulsarTitulo: (() -> Unit)? = null,
    contenido: @Composable (T) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(
            Modifier.padding(horizontal = 20.dp).then(if (alPulsarTitulo != null) Modifier.clickable(onClick = alPulsarTitulo) else Modifier),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(titulo, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (alPulsarTitulo != null) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
            if (detalle != null) {
                Text(detalle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 10.dp))
            }
        }
        val fila = rememberLazyListState()
        LazyRow(Modifier.arrastrable(fila, horizontal = true), fila, PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            items(elementos, key = clave) { Box(Modifier.width(158.dp)) { contenido(it) } }
        }
    }
}

@Composable
fun Cabecera(titulo: String, detalle: String = "", alVolver: (() -> Unit)? = null, acciones: @Composable () -> Unit = {}) {
    // A phone upright: the title on its own line, the actions under it (sliding sideways if they don't fit)
    if (LocalEstrecha.current) {
        Column(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (alVolver != null) IconButton(onClick = alVolver) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") }
                Text(titulo, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 6.dp).weight(1f))
            }
            if (detalle.isNotEmpty()) Text(detalle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp, bottom = 2.dp))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) { acciones() }
        }
        return
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // The title whole (up to half the width); the actions in what's left, sliding sideways if they don't fit
        val maximo = maxWidth * 0.5f
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (alVolver != null) ConAyuda("Volver") { IconButton(onClick = alVolver) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") } }
            Text(titulo, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 6.dp).widthIn(max = maximo))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    if (detalle.isNotEmpty()) {
                        Text(detalle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp))
                    }
                    acciones()
                }
            }
        }
    }
}

@Composable
fun Cargando(texto: String? = null, modifier: Modifier = Modifier.fillMaxSize()) {
    Column(modifier, verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator()
        if (texto != null) Text(texto, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 14.dp))
    }
}

/** An empty or error state, with an optional action ("Reintentar"). */
@Composable
fun Aviso(
    titulo: String, texto: String? = null, accion: String? = null, alPulsar: () -> Unit = {}, modifier: Modifier = Modifier.fillMaxSize(),
    secundaria: String? = null, alSecundaria: () -> Unit = {}, tercera: String? = null, alTercera: () -> Unit = {},
) {
    Column(modifier.padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(titulo, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        if (texto != null) {
            Text(texto, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp).widthIn(max = 560.dp))
        }
        if (accion != null || secundaria != null) {
            Row(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (accion != null) Button(onClick = alPulsar) { Text(accion) }
                if (secundaria != null) androidx.compose.material3.OutlinedButton(onClick = alSecundaria) { Text(secundaria) }
            }
        }
        if (tercera != null) androidx.compose.material3.TextButton(onClick = alTercera, modifier = Modifier.padding(top = 6.dp)) { Text(tercera) }
    }
}

/** A small rounded label (genres, source). */
@Composable
fun Etiqueta(texto: String, modifier: Modifier = Modifier, alPulsar: (() -> Unit)? = null) {
    Text(
        texto,
        style = MaterialTheme.typography.labelMedium,
        modifier = modifier.clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f))
            .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(8.dp))
            .then(if (alPulsar != null) Modifier.clickable(onClick = alPulsar) else Modifier)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

/** Toggle group like Kaori 1's ("Todos / Sin leer / Descargados"). */
@Composable
fun Selector(opciones: List<String>, elegida: Int, alElegir: (Int) -> Unit, modifier: Modifier = Modifier) {
    // Too many for the width (a phone): it slides sideways; an option never breaks into a letter per line.
    // Not when it already sits in something that slides (a header's row of actions): that has no width to fill
    BoxWithConstraints(modifier) {
    Row(Modifier.clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
        .then(if (constraints.hasBoundedWidth) Modifier.horizontalScroll(rememberScrollState()) else Modifier).padding(3.dp)) {
        opciones.forEachIndexed { i, o ->
            Text(
                o,
                style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false,
                color = if (i == elegida) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.clip(RoundedCornerShape(8.dp))
                    .background(if (i == elegida) MaterialTheme.colorScheme.primary else Color.Transparent)
                    .clickable { alElegir(i) }.padding(horizontal = 14.dp, vertical = 7.dp),
            )
        }
    }
}
}

/** A choice shown as a button with its current value that opens the list (Kaori 1's drop-downs). */
@Composable
fun Desplegable(opciones: List<Pair<String, String>>, elegida: String, alElegir: (String) -> Unit, modifier: Modifier = Modifier) {
    var abierto by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(
            Modifier.clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                .clickable { abierto = true }.padding(start = 14.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(opciones.firstOrNull { it.first == elegida }?.second ?: opciones.first().second, style = MaterialTheme.typography.labelLarge)
            Icon(Icons.Filled.ArrowDropDown, null, Modifier.size(20.dp))
        }
        DropdownMenu(abierto, { abierto = false }) {
            for ((clave, texto) in opciones) {
                DropdownMenuItem({ Text(texto, fontWeight = if (clave == elegida) FontWeight.Bold else null) }, onClick = { abierto = false; alElegir(clave) })
            }
        }
    }
}

/** A small label over a cover (#1, +18, BL, GL, new chapters). */
@Composable
fun Insignia(texto: String, modifier: Modifier = Modifier, fondo: Color = MaterialTheme.colorScheme.primary, color: Color = MaterialTheme.colorScheme.onPrimary) {
    Text(
        texto, style = MaterialTheme.typography.labelSmall, color = color, fontWeight = FontWeight.Bold,
        modifier = modifier.padding(6.dp).background(fondo, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

val ESPACIADO_PAGINA = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)

@Composable
fun Punto(color: Color, modifier: Modifier = Modifier) = Box(modifier.size(8.dp).clip(CircleShape).background(color))

/** How opaque the glass behind text is over the user's background image (Apariencia › Opacidad de los paneles). */
val LocalAlfaPanel = compositionLocalOf { 0.62f }

/** A narrow window: a phone upright (under 600 dp wide). Screens stack what sits side by side on the PC. */
val LocalEstrecha = compositionLocalOf { false }
/** A low window: a phone on its side (under 520 dp high). */
val LocalBaja = compositionLocalOf { false }
/** A touch screen (Android): no pointer resting on things, so what the PC shows on hover is always shown or a tap away. */
val LocalTactil = compositionLocalOf { false }

/** The glass's colour: the theme's base at the chosen opacity. */
val colorPanel: Color @Composable get() = MaterialTheme.colorScheme.surface.copy(alpha = LocalAlfaPanel.current)

/** That glass: text on it reads well whatever the background image (series page, AniList page, Apariencia). */
@Composable
fun Modifier.panel(forma: Shape = RoundedCornerShape(16.dp)): Modifier =
    clip(forma).background(colorPanel, forma).border(1.dp, Color.White.copy(alpha = 0.05f), forma)

/**
 * [texto] shown when the pointer rests on [contenido] (an icon-only button: what it does, and its key). The icon
 * buttons already carried it for screen readers; now it's visible too.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ConAyuda(texto: String, contenido: @Composable () -> Unit) {
    androidx.compose.material3.TooltipBox(
        positionProvider = androidx.compose.material3.TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(texto) } },
        state = androidx.compose.material3.rememberTooltipState(),
        content = contenido,
    )
}
