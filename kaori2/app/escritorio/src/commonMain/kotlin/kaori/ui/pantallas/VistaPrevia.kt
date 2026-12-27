package kaori.ui.pantallas

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Button
import kaori.ui.comun.LocalEstrecha
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kaori.nucleo.modelos.Capitulo
import kaori.ui.LocalKaori
import kaori.ui.comun.arrastrable
import kaori.ui.comun.panel
import kaori.ui.lector.CargadorPaginas
import kaori.ui.lector.PaginaDecodificada
import kotlinx.coroutines.CancellationException

/** Kaori 1's preview: the first pages of the first chapter, as fixed tiles cropped to fill them. */
private const val PAGINAS_VISTA_PREVIA = 10
private val ANCHO_TESELA = 170.dp
private val ALTO_TESELA = 250.dp
private val ANCHO_TESELA_MOVIL = 128.dp
private val ALTO_TESELA_MOVIL = 190.dp
/** Narrower originals are scanlation stamps, not art. */
private const val ANCHO_MINIMO_ORIGINAL = 300

/**
 * A peek at the first chapter's art, to know whether you'll like it without opening it: a strip of its first pages
 * (drag it sideways), skipping the group's credit banners; a page opens the reader there. Open for series you
 * haven't started, folded once you read it (as in Kaori 1).
 */
@Composable
fun VistaPrevia(capitulo: Capitulo, abiertaAlInicio: Boolean, difuminar: Boolean, alAbrir: (pagina: Int) -> Unit, modifier: Modifier = Modifier) {
    val kaori = LocalKaori.current
    var abierta by remember(capitulo.id) { mutableStateOf(abiertaAlInicio) }
    var urls by remember(capitulo.id) { mutableStateOf<List<String>?>(null) }
    var fallo by remember(capitulo.id) { mutableStateOf<String?>(null) }
    // Decoded small: the first strip of each page is all a tile shows; null = it failed or isn't art
    val paginas = remember(capitulo.id) { mutableStateMapOf<Int, PaginaDecodificada?>() }
    val cargador = remember { CargadorPaginas(limiteBytes = 64L * 1024 * 1024) }
    DisposableEffect(cargador) { onDispose { cargador.cerrar() } }
    LaunchedEffect(capitulo.id, abierta) {
        if (!abierta || urls != null) return@LaunchedEffect
        try {
            val todas = kaori.servidor.paginasCapitulo(capitulo.id).urls
            if (todas.isEmpty()) fallo = "Este capítulo no tiene páginas"
            urls = todas.take(PAGINAS_VISTA_PREVIA)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            fallo = "No se pudo cargar la vista previa"
        }
    }

    val estrecha = LocalEstrecha.current
    val ancho = if (estrecha) ANCHO_TESELA_MOVIL else ANCHO_TESELA
    val alto = if (estrecha) ALTO_TESELA_MOVIL else ALTO_TESELA
    Column(modifier.fillMaxWidth().panel().padding(horizontal = if (estrecha) 14.dp else 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Outlined.AutoStories, null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text("VISTA PREVIA", style = MaterialTheme.typography.labelMedium, letterSpacing = 1.2.sp, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(capitulo.nombre, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (!estrecha) {
                TextButton(onClick = { alAbrir(0) }) { Text("Leer desde el inicio") }
                TextButton(onClick = { abierta = !abierta }) { Text(if (abierta) "Ocultar" else "Ver vista previa") }
            }
        }
        // A phone: the strip first (as a webtoon app's first-episode peek), then one wide button to start
        if (estrecha) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { alAbrir(0) }, Modifier.weight(1f)) {
                Icon(Icons.Filled.PlayArrow, null, Modifier.size(18.dp)); Text("  Leer desde el inicio", maxLines = 1)
            }
            OutlinedButton(onClick = { abierta = !abierta }) { Text(if (abierta) "Ocultar" else "Ver páginas", maxLines = 1) }
        }
        AnimatedVisibility(abierta, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            val lista = urls
            when {
                fallo != null -> Text(fallo!!, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 12.dp))
                lista == null -> Box(Modifier.fillMaxWidth().height(alto), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                else -> {
                    val anchoPx = with(LocalDensity.current) { ancho.roundToPx() }
                    val visibles = visibles(lista.size, paginas)
                    val fila = rememberLazyListState()
                    LazyRow(Modifier.fillMaxWidth().height(alto + 8.dp).arrastrable(fila, horizontal = true), fila,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(visibles, key = { it }) { i ->
                            LaunchedEffect(lista[i]) {
                                if (i in paginas) return@LaunchedEffect
                                paginas[i] = try { cargador.cargar(lista[i], anchoPx) } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
                            }
                            Tesela(paginas[i], i + 1, cargando = i !in paginas, difuminar = difuminar, ancho = ancho, alto = alto) { alAbrir(i) }
                        }
                    }
                }
            }
        }
    }
}

/** The pages worth showing: not failed, not stamps; the leading landscape ones (credits, recruiting) skipped
 *  while a later page is known — as Kaori 1 does, keeping at least one. */
private fun visibles(total: Int, paginas: Map<Int, PaginaDecodificada?>): List<Int> {
    var r = (0 until total).filter { i -> i !in paginas || paginas[i]?.let { it.anchoOriginal >= ANCHO_MINIMO_ORIGINAL } == true }
    while (r.size > 1) {
        val p = paginas[r[0]] ?: break  // still loading: wait to know its shape
        if (p.altoOriginal < p.anchoOriginal) r = r.drop(1) else break
    }
    return r
}

@Composable
private fun Tesela(p: PaginaDecodificada?, numero: Int, cargando: Boolean, difuminar: Boolean, ancho: Dp, alto: Dp, alPulsar: () -> Unit) {
    val fuente = remember { MutableInteractionSource() }
    val encima by fuente.collectIsHoveredAsState()
    val escala by animateFloatAsState(if (encima) 1.04f else 1f)
    val forma = RoundedCornerShape(12.dp)
    Box(
        Modifier.padding(4.dp).size(ancho, alto)
            .graphicsLayer { scaleX = escala; scaleY = escala }
            .clip(forma).background(MaterialTheme.colorScheme.surfaceVariant)
            .border(if (encima) 2.dp else 1.dp, if (encima) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.08f), forma)
            .hoverable(fuente).clickable(fuente, null, onClick = alPulsar),
    ) {
        if (p != null) {
            // The top of the page: a tall webtoon page shows how it starts, a manga page shows whole-ish
            Image(p.tiras[0], "Página $numero", contentScale = ContentScale.Crop, alignment = Alignment.TopCenter,
                modifier = Modifier.fillMaxSize().then(if (difuminar && !encima) Modifier.blur(24.dp) else Modifier))
        } else if (cargando) CircularProgressIndicator(Modifier.align(Alignment.Center).size(28.dp), strokeWidth = 3.dp)
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(48.dp)
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f)))))
        Text(if (encima) "Leer desde aquí" else "$numero", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
            color = Color.White, modifier = Modifier.align(Alignment.BottomStart).padding(10.dp))
    }
}
