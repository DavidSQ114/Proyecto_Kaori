package kaori.ui.pantallas

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.horizontalScroll
import kaori.ui.comun.LocalTactil
import kaori.ui.comun.LocalEstrecha
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import kaori.ui.comun.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.size.Size
import kaori.app.Lectura
import kaori.app.Navegacion
import kaori.app.Pantalla
import kaori.app.Seccion
import kaori.app.ambiente
import kaori.nucleo.lecturas.Captura
import kaori.nucleo.lecturas.desfaseLocalSegundos
import kaori.ui.LocalKaori
import kaori.ui.LocalNavegacion
import kaori.ui.comun.Aviso
import kaori.ui.comun.Cabecera
import kaori.ui.comun.ConAyuda
import kaori.ui.comun.Desplegable
import kaori.ui.comun.ESPACIADO_PAGINA
import kaori.ui.comun.arrastrable
import kaori.ui.comun.copiarImagen
import kaori.ui.comun.mostrarEnCarpeta
import kaori.ui.comun.hayCarpetas
import kaori.ui.comun.abrirEnlace
import kaori.ui.comun.panel
import kaori.ui.datosImagen
import kaori.ui.difuminada
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

private const val COLUMNAS = 6
private const val FILAS = 4
private const val POR_PAGINA = COLUMNAS * FILAS  // a visual novel's gallery page: 6 × 4

private fun plural(n: Int, palabra: String) = "$n $palabra${if (n != 1) "s" else ""}"

/** "Cap. 12 · pág. 4" (Kaori 1's capture_caption). */
private fun pie(c: Captura): String = listOfNotNull(
    c.capituloNombre.replace("Capítulo", "Cap.").replace("Capitulo", "Cap.").ifEmpty { "Capítulo desconocido" },
    c.pagina.takeIf { it > 0 }?.let { "pág. $it" },
).joinToString(" · ")

/** "21/10/2026 02:43" in the PC's time zone. */
fun fechaHora(segundos: Double): String {
    val s = segundos.toLong()
    val local = s + desfaseLocalSegundos(s)
    val dia = local.floorDiv(86400L)
    val enDia = local - dia * 86400
    val (a, m, d) = civil(dia.toInt())
    fun dos(n: Number) = n.toString().padStart(2, '0')
    return "${dos(d)}/${dos(m)}/$a ${dos(enDia / 3600)}:${dos(enDia % 3600 / 60)}"
}

/** What the gallery keeps while you visit other sections: the tab, each tab's page, the series filter. */
class EstadoGaleria {
    var pestana by mutableIntStateOf(0)
    var pagina by mutableIntStateOf(0)
    var paginaIlustraciones by mutableIntStateOf(0)
    var serie by mutableStateOf<Int?>(null)
    /** AniList's illustration of each series (null: it has none), found as their page is shown. */
    val banners = mutableStateMapOf<Int, String?>()
}

/** For the script: the gallery's tab and page. */
internal var galeriaDePrueba: ((Int, Int) -> Unit)? = null

/** Galería › Música, from the title's little player. */
fun abrirSalaMusica(navegacion: Navegacion) {
    navegacion.ir(Seccion.GALERIA)
    while (navegacion.actual != null) navegacion.volver()
    navegacion.guardado("${Seccion.GALERIA.clave}/0/raiz#galeria") { EstadoGaleria() }.pestana = 2
}

/** One picture of the viewer: a capture (a file) or an illustration (a web address). */
private data class Imagen(val datos: String, val titulo: String, val detalle: String, val mangaId: Int, val captura: Captura? = null)

/**
 * Galería as a visual novel's «Extra»: tabs on top (Capturas, Ilustraciones, Música), pages of 6 × 4 thumbnails
 * numbered at the bottom, and a viewer over the screen (arrows, zoom, use as the title's background).
 */
@Composable
fun PantallaGaleria() {
    val estado = kaori.ui.recordar("galeria") { EstadoGaleria() }
    galeriaDePrueba = { p, n -> estado.pestana = p; if (p == 1) estado.paginaIlustraciones = n else estado.pagina = n }
    var vista by remember { mutableStateOf<Pair<List<Imagen>, Int>?>(null) }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            // «Extra» on the left, the tabs on the right, as in a visual novel
            val estrecha = LocalEstrecha.current
            val margen = if (estrecha) 16.dp else 28.dp
            val pestanas = @Composable {
                listOf(Triple("Capturas", Icons.Outlined.PhotoCamera, 0), Triple("Ilustraciones", Icons.Outlined.Palette, 1), Triple("Música", Icons.Outlined.MusicNote, 2))
                    .forEach { (nombre, icono, i) -> PestanaExtra(nombre, icono, estado.pestana == i) { estado.pestana = i } }
            }
            // A phone upright: «Extra» on its line, the tabs under it
            if (estrecha) Column(Modifier.fillMaxWidth().padding(start = margen, end = margen, top = 12.dp, bottom = 4.dp)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("Extra", fontSize = 36.sp, fontWeight = FontWeight.Light, letterSpacing = 5.sp, color = MaterialTheme.colorScheme.primary)
                    Text("  Galería", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 6.dp))
                }
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp)) { pestanas() }
            } else Row(Modifier.fillMaxWidth().padding(start = margen, end = margen, top = 18.dp, bottom = 6.dp), verticalAlignment = Alignment.Bottom) {
                Text("Extra", fontSize = 44.sp, fontWeight = FontWeight.Light, letterSpacing = 6.sp, color = MaterialTheme.colorScheme.primary)
                Text("  Galería", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp).weight(1f))
                pestanas()
            }
            Box(Modifier.padding(horizontal = margen).fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)))
            when (estado.pestana) {
                0 -> PestanaCapturas(estado) { lista, i -> vista = lista to i }
                1 -> PestanaIlustraciones(estado) { lista, i -> vista = lista to i }
                else -> SalaMusica()
            }
        }
        vista?.let { (lista, i) -> Visor(lista, i) { vista = null } }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun PestanaExtra(nombre: String, icono: androidx.compose.ui.graphics.vector.ImageVector, elegida: Boolean, alPulsar: () -> Unit) {
    var encima by remember { mutableStateOf(false) }
    val color by animateColorAsState(if (elegida || encima) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, tween(150))
    Column(
        Modifier.padding(start = if (LocalEstrecha.current) 0.dp else 26.dp).clip(RoundedCornerShape(10.dp)).clickable(onClick = alPulsar)
            .onPointerEvent(PointerEventType.Enter) { encima = true }.onPointerEvent(PointerEventType.Exit) { encima = false }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icono, null, tint = color, modifier = Modifier.size(22.dp))
            Text("  $nombre", color = color, fontSize = 19.sp, letterSpacing = 1.5.sp)
        }
        Box(Modifier.padding(top = 4.dp).height(2.dp).width(if (elegida) 90.dp else 0.dp).background(MaterialTheme.colorScheme.primary))
    }
}

/** The page's thumbnails: always 6 × 4 places (the empty ones stay as faint frames, like a gallery still to fill). */
@Composable
private fun <T> Paginas(lista: List<T>, pagina: Int, alCambiar: (Int) -> Unit, miniatura: @Composable (T, Int, Modifier) -> Unit) {
    val total = ((lista.size + POR_PAGINA - 1) / POR_PAGINA).coerceAtLeast(1)
    val actual = pagina.coerceIn(0, total - 1)
    val desplazamiento = rememberScrollState()
    Column(Modifier.fillMaxSize().verticalScroll(desplazamiento).arrastrable(desplazamiento).padding(horizontal = 28.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 1500.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            // A phone upright: 3 × 8 (the same 24 a page)
            val columnas = if (LocalEstrecha.current) 3 else COLUMNAS
            for (fila in 0 until POR_PAGINA / columnas) Row(horizontalArrangement = Arrangement.spacedBy(if (columnas < COLUMNAS) 8.dp else 14.dp)) {
                for (col in 0 until columnas) {
                    val i = actual * POR_PAGINA + fila * columnas + col
                    val m = Modifier.weight(1f).aspectRatio(16f / 9f)
                    if (i < lista.size) miniatura(lista[i], i, m)
                    else Box(m.clip(RoundedCornerShape(6.dp)).border(1.dp, Color.White.copy(alpha = 0.07f), RoundedCornerShape(6.dp)))
                }
            }
        }
        // 01 02 03… with the arrows
        Row(Modifier.padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconButton(onClick = { alCambiar((actual - 1).coerceAtLeast(0)) }, enabled = actual > 0) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Página anterior") }
            for (n in 0 until total) {
                val elegida = n == actual
                Text((n + 1).toString().padStart(2, '0'), fontWeight = if (elegida) FontWeight.Bold else null, letterSpacing = 1.sp,
                    color = if (elegida) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp))
                        .background(if (elegida) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface.copy(alpha = 0.55f))
                        .border(1.dp, if (elegida) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.15f), RoundedCornerShape(6.dp))
                        .clickable { alCambiar(n) }.padding(horizontal = 12.dp, vertical = 6.dp))
            }
            IconButton(onClick = { alCambiar((actual + 1).coerceAtMost(total - 1)) }, enabled = actual < total - 1) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Página siguiente") }
        }
    }
}

/** A thumbnail with a thin frame that grows a little under the pointer; its caption shows then. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Marco(datos: String?, titulo: String, detalle: String, difuminar: Boolean, modifier: Modifier, ancho: Int = 420, alPulsar: () -> Unit) {
    val contexto = LocalPlatformContext.current
    var encima by remember { mutableStateOf(false) }
    val escala by animateFloatAsState(if (encima) 1.05f else 1f, tween(160))
    val borde by animateColorAsState(if (encima) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.28f), tween(160))
    val forma = RoundedCornerShape(6.dp)
    Box(
        modifier.zIndex(if (encima) 1f else 0f).graphicsLayer { scaleX = escala; scaleY = escala }.clip(forma)
            .background(MaterialTheme.colorScheme.surfaceVariant).border(1.5.dp, borde, forma)
            .onPointerEvent(PointerEventType.Enter) { encima = true }.onPointerEvent(PointerEventType.Exit) { encima = false }
            .clickable(onClick = alPulsar),
    ) {
        if (datos != null) {
            val peticion = remember(datos, ancho) { ImageRequest.Builder(contexto).data(datosImagen(datos)).size(Size(ancho, ancho)).build() }
            AsyncImage(peticion, titulo, contentScale = ContentScale.Crop, alignment = Alignment.TopCenter,
                modifier = Modifier.fillMaxSize().then(if (difuminar && !encima) Modifier.blur(18.dp) else Modifier))
        }
        if (encima) Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Color.Black.copy(alpha = 0.62f)).padding(horizontal = 8.dp, vertical = 5.dp)) {
            Text(titulo, color = Color.White, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (detalle.isNotEmpty()) Text(detalle, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
    }
}

@Composable
private fun PestanaCapturas(estado: EstadoGaleria, alAbrir: (List<Imagen>, Int) -> Unit) {
    val kaori = LocalKaori.current
    val todas by kaori.capturas.lista.collectAsState()
    if (todas.isEmpty()) {
        Aviso("Tu Galería está vacía", if (LocalTactil.current) "Mientras lees, toca la cámara de la barra y arrastra sobre una viñeta para guardarla aquí"
            else "Mientras lees, pulsa C y arrastra sobre una viñeta para guardarla aquí")
        return
    }
    val grupos = remember(todas) { kaori.capturas.porSerie() }
    val lista = remember(todas, estado.serie) {
        (if (estado.serie == null) todas else todas.filter { it.mangaId == estado.serie }).sortedByDescending { it.creada }
    }
    val imagenes = lista.map { c -> Imagen(kaori.capturas.ruta(c).toString(), c.titulo, "${pie(c)} · ${fechaHora(c.creada)}", c.mangaId, c) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(start = 28.dp, end = 28.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Desplegable(listOf("" to "Todas las series") + grupos.map { (id, cs) -> id.toString() to "${cs.first().titulo} (${cs.size})" },
                estado.serie?.toString() ?: "", { estado.serie = it.toIntOrNull(); estado.pagina = 0 })
            Text("${plural(lista.size, "captura")} · ${plural(grupos.size, "serie")}", style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Paginas(lista, estado.pagina, { estado.pagina = it }) { c, i, m ->
            Marco(kaori.capturas.ruta(c).toString(), c.titulo, pie(c), difuminadaId(c.mangaId, c.titulo), m) { alAbrir(imagenes, i) }
        }
    }
}

/** The illustrations of your series: AniList's wide one when it has one, its cover when not. */
@Composable
private fun PestanaIlustraciones(estado: EstadoGaleria, alAbrir: (List<Imagen>, Int) -> Unit) {
    val kaori = LocalKaori.current
    val biblioteca by kaori.biblioteca.collectAsState()
    val historial by kaori.historial.lista.collectAsState()
    val ajustes by kaori.ajustes.valores.collectAsState()
    // What you read lately first, then the rest of your library
    val series = remember(biblioteca, historial, ajustes.contenidoAdulto) {
        val deBiblioteca = biblioteca.orEmpty().associateBy { it.id }
        (historial.map { Triple(it.mangaId, it.titulo, deBiblioteca[it.mangaId]?.portada ?: it.portada) } +
            biblioteca.orEmpty().map { Triple(it.id, it.titulo, it.portada) })
            .distinctBy { it.first }
            .filter { (id, _, _) -> ajustes.contenidoAdulto != "ocultar" || kaori.infoMangas.value[id]?.let { kaori.esAdulta(it) } != true }
    }
    if (series.isEmpty()) {
        Aviso("Todavía no hay ilustraciones", "Aparecen las de las series de tu biblioteca y de Tus Lecturas")
        return
    }
    val total = (series.size + POR_PAGINA - 1) / POR_PAGINA
    val pagina = estado.paginaIlustraciones.coerceIn(0, (total - 1).coerceAtLeast(0))
    // Only this page's series are asked to AniList (a few seconds the first time; kept afterwards)
    LaunchedEffect(pagina, series) {
        for ((id, titulo, _) in series.drop(pagina * POR_PAGINA).take(POR_PAGINA)) {
            if (id in estado.banners) continue
            estado.banners[id] = runCatching {
                val manga = kaori.infoMangas.value[id]
                val anilist = kaori.identidad.identificar(id, titulo, manga?.descripcion.orEmpty())?.anilistId ?: return@runCatching null
                (kaori.anilist.detalles(anilist)["bannerImage"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
            }.getOrNull()
        }
    }
    val imagenes = series.map { (id, titulo, portada) ->
        val banner = estado.banners[id]
        Imagen(banner ?: portada.orEmpty(), titulo, if (banner != null) "Ilustración de AniList" else "Portada", id)
    }
    Column(Modifier.fillMaxSize()) {
        val conIlustracion = estado.banners.values.count { it != null }
        Text("${plural(series.size, "serie")} · $conIlustracion con ilustración de AniList (las demás muestran su portada)",
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 28.dp, top = 14.dp))
        Paginas(series, pagina, { estado.paginaIlustraciones = it }) { (id, titulo, portada), i, m ->
            val banner = estado.banners[id]
            Marco(banner ?: portada, titulo, if (banner != null) "Ilustración" else if (id in estado.banners) "Portada" else "Buscando ilustración…",
                difuminadaId(id, titulo), m, ancho = if (banner != null) 640 else 420) { alAbrir(imagenes, i) }
        }
    }
}

/**
 * The viewer over the gallery: the picture whole, ← → (or the arrows) for the others, the wheel or + − to zoom and
 * dragging to look around, Esc to close.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Visor(lista: List<Imagen>, inicial: Int, alCerrar: () -> Unit) {
    val kaori = LocalKaori.current
    val navegacion = LocalNavegacion.current
    var i by remember { mutableIntStateOf(inicial.coerceIn(0, lista.lastIndex)) }
    var zoom by remember(i) { mutableFloatStateOf(1f) }
    var desvio by remember(i) { mutableStateOf(Offset.Zero) }
    var borrar by remember { mutableStateOf(false) }
    val img = lista.getOrNull(i) ?: run { alCerrar(); return }
    val enfoque = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { enfoque.requestFocus() } }
    fun ir(d: Int) { i = (i + d).coerceIn(0, lista.lastIndex) }
    Box(
        Modifier.fillMaxSize().zIndex(5f).background(Color.Black.copy(alpha = 0.92f))
            .clickable(remember { MutableInteractionSource() }, indication = null) {}
            .focusRequester(enfoque).focusable()
            .onKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (e.key) {
                    Key.DirectionLeft -> { ir(-1); true }
                    Key.DirectionRight -> { ir(1); true }
                    Key.Escape -> { alCerrar(); true }
                    Key.Plus, Key.Equals, Key.NumPadAdd -> { zoom = (zoom * 1.25f).coerceAtMost(6f); true }
                    Key.Minus, Key.NumPadSubtract -> { zoom = (zoom / 1.25f).coerceAtLeast(1f); if (zoom == 1f) desvio = Offset.Zero; true }
                    else -> false
                }
            },
    ) {
        val contexto = LocalPlatformContext.current
        val peticion = remember(img.datos) { ImageRequest.Builder(contexto).data(datosImagen(img.datos)).size(Size.ORIGINAL).build() }
        AsyncImage(peticion, img.titulo, contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().padding(start = 70.dp, end = 70.dp, top = 70.dp, bottom = 96.dp)
                .onPointerEvent(PointerEventType.Scroll) { e ->
                    val d = e.changes.first().scrollDelta.y
                    zoom = (if (d < 0) zoom * 1.15f else zoom / 1.15f).coerceIn(1f, 6f)
                    if (zoom == 1f) desvio = Offset.Zero
                }
                .pointerInput(i) { detectDragGestures { cambio, d -> cambio.consume(); if (zoom > 1f) desvio += d } }
                .graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = desvio.x; translationY = desvio.y })
        // Top: what it is
        Row(Modifier.align(Alignment.TopStart).fillMaxWidth().padding(horizontal = 24.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(img.titulo, color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${img.detalle}  ·  ${i + 1} de ${lista.size}" + if (zoom > 1f) "  ·  zoom ${(zoom * 100).toInt()} %" else "",
                    color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelMedium)
            }
            ConAyuda("Cerrar (Esc)") { IconButton(onClick = alCerrar) { Icon(Icons.Default.Close, "Cerrar", tint = Color.White) } }
        }
        // The arrows on the sides
        if (i > 0) IconButton(onClick = { ir(-1) }, modifier = Modifier.align(Alignment.CenterStart).padding(12.dp).size(52.dp)) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Anterior (←)", tint = Color.White, modifier = Modifier.size(44.dp))
        }
        if (i < lista.lastIndex) IconButton(onClick = { ir(1) }, modifier = Modifier.align(Alignment.CenterEnd).padding(12.dp).size(52.dp)) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Siguiente (→)", tint = Color.White, modifier = Modifier.size(44.dp))
        }
        // Bottom: what to do with it
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 26.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val c = img.captura
            if (c != null) Button(onClick = { alCerrar(); navegacion.leer(Lectura(c.mangaId, c.capituloId, (c.pagina - 1).coerceAtLeast(0))) }) { Text("Ir a la página") }
            else Button(onClick = { alCerrar(); navegacion.abrir(Pantalla.Serie(img.mangaId, img.titulo)) }) { Text("Ver la serie") }
            OutlinedButton(onClick = {
                kaori.ajustes.cambiar { a ->
                    a.copy(ambientes = a.ambientes + ("titulo" to a.ambiente("titulo").copy(fondo = "propio", fondoPropio = img.datos)))
                }
                kaori.avisar("Será el fondo de la pantalla de título")
            }) { Text("Usar en el título") }
            OutlinedButton(onClick = { kaori.ajustes.cambiar { it.copy(fondo = img.datos) }; kaori.avisar("Será el fondo de Kaori") }) { Text("Usar de fondo") }
            if (c != null) {
                OutlinedButton(onClick = { kaori.avisar(if (copiarImagen(img.datos)) "Imagen copiada al portapapeles" else "No se pudo copiar la imagen") }) { Text("Copiar") }
                OutlinedButton(onClick = { mostrarEnCarpeta(img.datos) }) { Text(if (hayCarpetas) "Abrir carpeta" else "Compartir") }
                OutlinedButton(onClick = { borrar = true }) { Text("Borrar", color = MaterialTheme.colorScheme.error) }
            } else OutlinedButton(onClick = { abrirEnlace(img.datos) }) { Text("Abrir en el navegador") }
        }
    }
    if (borrar) AlertDialog(
        onDismissRequest = { borrar = false },
        title = { Text("¿Borrar esta captura?") },
        text = { Text("La imagen se elimina de tu disco.") },
        confirmButton = { TextButton(onClick = {
            borrar = false
            img.captura?.let { kaori.capturas.quitar(it.id) }
            kaori.avisar("Captura borrada")
            alCerrar()
        }) { Text("Borrar") } },
        dismissButton = { TextButton(onClick = { borrar = false }) { Text("Cancelar") } },
    )
}

/** Galería › Música: the music room. The tracks in your folder, what sounds now, and the music's settings. */
@Composable
private fun SalaMusica() {
    val kaori = LocalKaori.current
    val m = kaori.musica ?: run { Aviso("La música no está disponible en esta copia de Kaori"); return }
    val a by kaori.ajustes.valores.collectAsState()
    val estado by m.estado.collectAsState()
    var version by remember { mutableIntStateOf(0) }
    val pistas = remember(version, estado.pista) { m.pistas() }
    var quitar by remember { mutableStateOf<String?>(null) }
    val desplazamiento = rememberScrollState()
    Column(Modifier.fillMaxSize().verticalScroll(desplazamiento).arrastrable(desplazamiento).padding(horizontal = 28.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(Modifier.fillMaxWidth().panel().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(a.musica, { v -> kaori.ajustes.cambiar { it.copy(musica = v) } })
                Column(Modifier.padding(start = 12.dp).weight(1f)) {
                    Text("Música de fondo", fontWeight = FontWeight.Bold)
                    Text(if (!a.musica) "Apagada" else estado.pista?.let { (if (estado.pausada) "En pausa: " else "Suena: ") + it.substringBeforeLast('.') }
                        ?: estado.error ?: "Preparando…", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (a.musica) {
                    OutlinedButton(onClick = { m.anterior() }) { Text("Anterior") }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(onClick = { m.alternarPausa() }) { Text(if (estado.pausada) "Seguir" else "Pausa") }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(onClick = { m.siguiente() }) { Text("Siguiente") }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Volumen: ${(a.volumenMusica * 100).toInt()} %", style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(130.dp))
                Slider(a.volumenMusica.toFloat(), { v -> kaori.ajustes.cambiar { it.copy(volumenMusica = v.toDouble()) } }, modifier = Modifier.widthIn(max = 300.dp))
                Switch(a.musicaAleatoria, { v -> kaori.ajustes.cambiar { it.copy(musicaAleatoria = v) } })
                Text("Orden aleatorio")
            }
            Text("Tecla M: pausa o sigue (fuera de los cuadros de texto). Al minimizar Kaori se calla; al leer baja al 30 % " +
                "(Apariencia › Ambiente lo cambia por pantalla).", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = {
                m.elegirYAnadir { n ->
                    version++
                    kaori.avisar(if (n == 0) "No se añadió música nueva" else "${plural(n, "pista")} añadida${if (n != 1) "s" else ""}")
                }
            }) { Text("Añadir música…") }
            if (hayCarpetas) OutlinedButton(onClick = { abrirEnlace("file:///" + m.carpeta.replace('\\', '/').replace(" ", "%20")) }) { Text("Abrir la carpeta") }
            OutlinedButton(onClick = { version++ }) { Text("Volver a mirar") }
            Text(if (hayCarpetas) "MP3, M4A, OGG, FLAC, WAV y AIFF (no WEBM). Kaori no trae ni descarga música: pon la tuya."
                else "MP3, M4A, OGG, FLAC y WAV. Kaori no trae ni descarga música: pon la tuya.",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (pistas.isEmpty()) Text("La carpeta está vacía: añade música con el botón o copiándola en ${m.carpeta}",
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        val enTitulo = a.ambiente("titulo").let { if (it.musica == "pista") it.pista else null }
        pistas.forEachIndexed { n, p ->
            val suena = p == estado.pista
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                    .background(if (suena) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surface.copy(alpha = 0.45f))
                    .clickable { kaori.ajustes.cambiar { it.copy(musica = true) }; m.tocar(p) }.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text((n + 1).toString().padStart(2, '0'), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, modifier = Modifier.width(40.dp))
                Icon(if (suena) Icons.Outlined.MusicNote else Icons.Default.PlayArrow, null,
                    tint = if (suena) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                val problema = remember(p, version) { m.problema(p) }
                Column(Modifier.padding(start = 12.dp).weight(1f)) {
                    Text(p.substringBeforeLast('.'), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (suena) FontWeight.Bold else null)
                    if (problema != null) Text(problema, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
                }
                Text(p.substringAfterLast('.').uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = {
                    kaori.ajustes.cambiar { x ->
                        val t = x.ambiente("titulo")
                        x.copy(ambientes = x.ambientes + ("titulo" to if (enTitulo == p) t.copy(musica = "general", pista = null) else t.copy(musica = "pista", pista = p)))
                    }
                }) { Text(if (enTitulo == p) "Quitar del título" else "Solo en el título") }
                ConAyuda("Borrar del disco") { IconButton(onClick = { quitar = p }) { Icon(Icons.Outlined.Delete, "Borrar") } }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
    quitar?.let { p ->
        AlertDialog(
            onDismissRequest = { quitar = null },
            title = { Text("¿Borrar «${p.substringBeforeLast('.')}»?") },
            text = { Text("El archivo se elimina de la carpeta de música de Kaori.") },
            confirmButton = { TextButton(onClick = { m.quitar(p); quitar = null; version++ }) { Text("Borrar") } },
            dismissButton = { TextButton(onClick = { quitar = null }) { Text("Cancelar") } },
        )
    }
}

/** Every capture of one series, in reading order. */
@Composable
fun PantallaCapturasDeSerie(p: Pantalla.CapturasDeSerie) {
    val kaori = LocalKaori.current
    val rejillaSerie = rememberLazyGridState()
    val navegacion = LocalNavegacion.current
    val lista by kaori.capturas.lista.collectAsState()
    val capturas = remember(lista) { kaori.capturas.deSerie(p.mangaId) }
    var vista by remember { mutableStateOf<Int?>(null) }
    val imagenes = capturas.map { c -> Imagen(kaori.capturas.ruta(c).toString(), c.titulo, "${pie(c)} · ${fechaHora(c.creada)}", c.mangaId, c) }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Cabecera(p.titulo, alVolver = { navegacion.volver() }) {
                OutlinedButton(onClick = { navegacion.abrir(Pantalla.Serie(p.mangaId, p.titulo)) }) { Text("Ver la serie") }
            }
            if (capturas.isEmpty()) Aviso("No quedan capturas de esta serie")
            else LazyVerticalGrid(GridCells.Adaptive(220.dp), Modifier.fillMaxSize().arrastrable(rejillaSerie), rejillaSerie, contentPadding = ESPACIADO_PAGINA,
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(capturas.size, key = { capturas[it].id }) { n ->
                    val c = capturas[n]
                    Marco(kaori.capturas.ruta(c).toString(), c.titulo, pie(c), difuminadaId(c.mangaId, c.titulo), Modifier.aspectRatio(16f / 9f)) { vista = n }
                }
            }
        }
        vista?.let { Visor(imagenes, it) { vista = null } }
    }
}
