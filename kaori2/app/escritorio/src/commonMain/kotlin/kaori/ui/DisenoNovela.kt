package kaori.ui

import kaori.ui.comun.esTactil
import androidx.compose.foundation.layout.widthIn
import androidx.compose.animation.Crossfade
import kaori.ui.comun.LocalBaja
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventType
import kaori.ui.comun.onPointerEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.size.Size
import kaori.app.Kaori
import kaori.app.Navegacion
import kaori.app.Pantalla
import kaori.app.Seccion
import kaori.app.EstadoActualizacion
import kaori.ui.comun.ConAyuda
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okio.Path.Companion.toPath
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** A picture given as text: a web address as it is, anything else a file on disk (as text "D:/…" reads as an address). */
fun datosImagen(s: String): Any = if (s.startsWith("http://") || s.startsWith("https://")) s else s.toPath()

/** An illustration for a screen set to «la de la serie». */
data class IlustracionSerie(val url: String, val mangaId: Int, val titulo: String, val difuminar: Boolean, val ancha: Boolean)

/**
 * AniList's wide illustration (bannerImage) of what you read lately: the most recent series that has one, those
 * without +18 first (+18 ones are skipped when hidden, blurred when set to blur). None has one: the newest one's cover, which is shown blurred.
 */
suspend fun ilustracionReciente(kaori: Kaori): IlustracionSerie? {
    val recientes = kaori.historial.lista.value.take(10)
    if (recientes.isEmpty()) return null
    val modoAdulto = kaori.ajustes.actuales.contenidoAdulto
    runCatching { kaori.cargarInfo(recientes.map { it.mangaId }) }
    fun adulta(id: Int) = kaori.infoMangas.value[id]?.let { kaori.esAdulta(it) } == true
    // The title is always on screen: a series without +18 first, even if it was read a little earlier
    val visibles = recientes.filterNot { kaori.ocultaEnListas(it.mangaId, it.titulo) }  // +18 hidden: not even blurred
    val orden = visibles.sortedBy { adulta(it.mangaId) }
    for (e in orden) {
        val manga = kaori.infoMangas.value[e.mangaId]
        val banner = runCatching {
            val id = kaori.identidad.identificar(e.mangaId, e.titulo, manga?.descripcion.orEmpty())?.anilistId ?: return@runCatching null
            (kaori.anilist.detalles(id)["bannerImage"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
        }.getOrNull() ?: continue
        return IlustracionSerie(banner, e.mangaId, e.titulo, adulta(e.mangaId) && modoAdulto == "difuminar", ancha = true)
    }
    val e = visibles.firstOrNull() ?: return null
    val portada = kaori.infoMangas.value[e.mangaId]?.portada ?: e.portada ?: return null
    val adulta = kaori.infoMangas.value[e.mangaId]?.let { kaori.esAdulta(it) } == true
    return IlustracionSerie(portada, e.mangaId, e.titulo, adulta && modoAdulto != "mostrar", ancha = false)
}

/**
 * The window's background for a screen: the chosen picture (or none), darkened so text reads. [vivo]: the title
 * screen's slow drift and zoom, as a visual novel's title does; a narrow picture (a cover) is blurred to fill.
 */
@Composable
fun FondoAmbiente(imagen: String?, desenfocar: Boolean, oscurecer: Float, vivo: Boolean, estrecha: Boolean = false, tira: Boolean = false) {
    val contexto = LocalPlatformContext.current
    Crossfade(imagen, animationSpec = tween(700), label = "fondo") { actual ->
        if (actual == null) return@Crossfade
        Box(Modifier.fillMaxSize()) {
            // At its full size: by default Coil decodes it for the size it first has on screen and keeps that blurry copy
            val peticion = remember(actual) { ImageRequest.Builder(contexto).data(datosImagen(actual)).size(Size.ORIGINAL).build() }
            val mover = if (vivo) {
                val t = rememberInfiniteTransition(label = "kenburns")
                val zoom by t.animateFloat(1.04f, 1.13f, infiniteRepeatable(tween(38_000, easing = LinearEasing), RepeatMode.Reverse), label = "zoom")
                val x by t.animateFloat(-0.018f, 0.018f, infiniteRepeatable(tween(51_000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "x")
                Modifier.graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = x * size.width }
            } else Modifier
            AsyncImage(peticion, null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().then(mover).then(if (desenfocar || estrecha || tira) Modifier.blur(if (tira) 40.dp else if (estrecha) 36.dp else 28.dp) else Modifier))
            // AniList's illustrations are wide strips (~1900 × 400): stretched to the whole window they'd look blurry, so
            // the strip goes sharp across the width, its edges melting into its own blurred copy
            if (tira && !desenfocar) Box(Modifier.fillMaxSize().then(mover)) {
                AsyncImage(peticion, null, contentScale = ContentScale.FillWidth,
                    modifier = Modifier.fillMaxWidth().align(BiasAlignment(0f, -0.3f))
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.2f to Color.Black, 0.8f to Color.Black, 1f to Color.Transparent),
                                blendMode = BlendMode.DstIn)
                        })
            }
            // With light panels the picture is lightened instead: the text is dark then
            val claro = MaterialTheme.colorScheme.background.luminance() > 0.45f
            if (vivo) {
                // The title keeps the art bright: only the edges darken, where the logo and the menu sit
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = oscurecer * 0.35f)))
                Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.45f), 0.45f to Color.Transparent)))
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.5f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.7f))))
            } else Box(Modifier.fillMaxSize().background(
                if (claro) MaterialTheme.colorScheme.background.copy(alpha = maxOf(oscurecer, 0.6f)) else Color.Black.copy(alpha = oscurecer)))
        }
    }
}

private class Petalo(val x0: Float, val y0: Float, val caida: Float, val vaiven: Float, val frecuencia: Float, val fase: Float,
                     val giro0: Float, val giro: Float, val volteo: Float, val tamano: Float, val alfa: Float, val tono: Int)

private val TONOS_PETALO = listOf(Color(0xFFFFC7DA), Color(0xFFFFD9E6), Color(0xFFF8B4CB), Color(0xFFFFE6EF))

/** A sakura petal 1 unit tall, with the notch at its tip. */
private val FORMA_PETALO = Path().apply {
    moveTo(0f, 0.5f)
    cubicTo(0.42f, 0.22f, 0.34f, -0.42f, 0.09f, -0.5f)
    lineTo(0f, -0.38f)
    lineTo(-0.09f, -0.5f)
    cubicTo(-0.34f, -0.42f, -0.42f, 0.22f, 0f, 0.5f)
    close()
}

/**
 * Sakura petals drifting down over the screen: ~30 shapes worked out from the time alone (no state per petal),
 * drawn only while the window has the focus (unfocused or minimized they stop). They never take a click.
 */
@Composable
fun Petalos(cuantos: Int = 30) {
    val petalos = remember {
        val r = Random(7)
        List(cuantos) {
            Petalo(r.nextFloat(), r.nextFloat(), 0.035f + r.nextFloat() * 0.05f, 0.015f + r.nextFloat() * 0.04f, 0.4f + r.nextFloat() * 0.8f,
                r.nextFloat() * 6.28f, r.nextFloat() * 360f, -60f + r.nextFloat() * 120f, 0.6f + r.nextFloat() * 1.4f,
                13f + r.nextFloat() * 15f, 0.55f + r.nextFloat() * 0.4f, r.nextInt(TONOS_PETALO.size))
        }
    }
    val enFoco = LocalWindowInfo.current.isWindowFocused
    var tiempo by remember { mutableLongStateOf(0L) }
    LaunchedEffect(enFoco) {
        if (!enFoco) return@LaunchedEffect
        var antes = -1L
        var cuadro = 0
        while (true) withFrameNanos { ahora ->
            // A phone: every other frame (30 a second): the petals look the same and the screen is redrawn half as often
            if (esTactil && cuadro++ % 2 == 1) return@withFrameNanos
            if (antes >= 0) tiempo += (ahora - antes).coerceAtMost(50_000_000L)  // no jump after a pause
            antes = ahora
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        val t = tiempo / 1e9f
        val alto = size.height
        val ancho = size.width
        for (p in petalos) {
            val y = ((p.y0 + t * p.caida) % 1.1f) - 0.05f
            val x = ((p.x0 + t * 0.012f + sin(t * p.frecuencia + p.fase) * p.vaiven) % 1f + 1f) % 1f
            val lado = p.tamano * density / 1.2f
            val volteo = cos(t * p.volteo + p.fase).let { if (it in -0.15f..0.15f) 0.15f * (if (it < 0) -1 else 1) else it }
            translate(x * ancho, y * alto) {
                rotate(p.giro0 + t * p.giro, Offset.Zero) {
                    scale(volteo * lado, lado, Offset.Zero) {
                        drawPath(FORMA_PETALO, TONOS_PETALO[p.tono].copy(alpha = p.alfa))
                    }
                }
            }
        }
    }
}

/** Kaori's intro: black, the logo fading in, a moment, then away. A click skips it. */
@Composable
fun IntroLogo(alTerminar: () -> Unit) {
    val logo = remember { Animatable(0f) }
    val velo = remember { Animatable(1f) }
    var saltar by remember { mutableStateOf(false) }
    LaunchedEffect(saltar) {
        if (!saltar) {
            delay(250)
            launch { logo.animateTo(1f, tween(1300, easing = FastOutSlowInEasing)) }
            delay(2500)
        }
        launch { logo.animateTo(0f, tween(450)) }
        velo.animateTo(0f, tween(if (saltar) 350 else 800))
        alTerminar()
    }
    Box(
        Modifier.fillMaxSize().zIndex(10f).graphicsLayer { alpha = velo.value }.background(Color.Black)
            .clickable(remember { MutableInteractionSource() }, indication = null) { saltar = true },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.graphicsLayer { alpha = logo.value; val s = 0.94f + 0.06f * logo.value; scaleX = s; scaleY = s }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Kaori", color = Color.White, fontSize = 72.sp, fontWeight = FontWeight.Light, letterSpacing = 6.sp)
                Text(" 2", color = MaterialTheme.colorScheme.primary, fontSize = 72.sp, fontWeight = FontWeight.Bold)
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                Box(Modifier.width(70.dp).height(1.dp).background(Color.White.copy(alpha = 0.5f)))
                Text("  香り  ·  manga · manhwa · manhua  ", color = Color.White.copy(alpha = 0.8f), fontSize = 15.sp, letterSpacing = 3.sp)
                Box(Modifier.width(70.dp).height(1.dp).background(Color.White.copy(alpha = 0.5f)))
            }
        }
    }
}

/** White text with a soft shadow, readable over any illustration. */
val SOMBRA_TEXTO = Shadow(Color.Black.copy(alpha = 0.8f), Offset(0f, 2f), 8f)
fun TextStyle.sobreImagen() = copy(shadow = SOMBRA_TEXTO, color = Color.White)

/** Option A of the new look: a narrow bar of icons that opens with the names when the pointer rests on it. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun BarraIconos(navegacion: Navegacion, modifier: Modifier = Modifier) {
    val kaori = LocalKaori.current
    val nuevos = capitulosNuevosVisibles()
    var encima by remember { mutableStateOf(false) }
    var abierta by remember { mutableStateOf(false) }
    LaunchedEffect(encima) { if (encima) { delay(260); abierta = true } else abierta = false }
    val ancho by animateDpAsState(if (abierta) 220.dp else ANCHO_BARRA_ICONOS, tween(200))
    Column(
        modifier.fillMaxHeight().width(ancho)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = if (abierta) 0.95f else 0.72f))
            .onPointerEvent(PointerEventType.Enter) { encima = true }
            .onPointerEvent(PointerEventType.Exit) { encima = false }
            // A phone on its side: the icons don't fit its height, so they slide
            .then(if (LocalBaja.current) Modifier.verticalScroll(rememberScrollState()) else Modifier)
            .padding(vertical = 12.dp, horizontal = 10.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        @Composable
        fun Elemento(icono: androidx.compose.ui.graphics.vector.ImageVector, nombre: String, elegido: Boolean, numero: Int = 0, alPulsar: () -> Unit) {
            val color = if (elegido) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            val fila = @Composable {
                Row(
                    Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(12.dp))
                        .background(if (elegido) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else Color.Transparent)
                        .clickable(onClick = alPulsar).padding(horizontal = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BadgedBox(badge = { if (numero > 0 && !abierta) Badge { Text(if (numero < 100) "$numero" else "99+") } }) { Icon(icono, nombre, tint = color) }
                    if (abierta) {
                        Text(nombre, color = if (elegido) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1, overflow = TextOverflow.Clip, modifier = Modifier.padding(start = 14.dp).weight(1f))
                        if (numero > 0) Text("$numero", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.primary).padding(horizontal = 6.dp, vertical = 1.dp))
                    }
                }
            }
            if (abierta) fila() else ConAyuda(nombre) { fila() }
        }
        Elemento(Icons.Default.Home, "Título", false) { navegacion.ir(Seccion.INICIO); if (navegacion.actual != null) navegacion.ir(Seccion.INICIO) }
        Box(Modifier.padding(vertical = 6.dp, horizontal = 8.dp).fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.08f)))
        for (s in Seccion.entries) {
            if (s == Seccion.INICIO) continue
            Elemento(s.icono, s.nombre, s == navegacion.seccion, if (s == Seccion.TUS_LECTURAS) nuevos else 0) { navegacion.ir(s) }
        }
        if (LocalBaja.current) Spacer(Modifier.height(12.dp)) else Spacer(Modifier.weight(1f))
        val ajustes by kaori.ajustes.valores.collectAsState()
        if (ajustes.musica) kaori.musica?.let { m ->
            val estado by m.estado.collectAsState()
            Elemento(if (estado.pausada) Icons.Default.PlayArrow else Icons.Default.Pause,
                (if (estado.pausada) "Seguir: " else "Pausar: ") + (estado.pista?.substringBeforeLast('.') ?: "música"), false) { m.alternarPausa() }
        }
        Box(Modifier.padding(start = 4.dp)) { CampanaAvisos(navegacion) }
        val actualizacion = kaori.actualizaciones?.estado?.collectAsState()?.value
        Elemento(Icons.Default.Palette, "Apariencia", navegacion.actual == Pantalla.Apariencia,
            if (actualizacion is EstadoActualizacion.Lista) 1 else 0) { navegacion.abrir(Pantalla.Apariencia) }
    }
}

val ANCHO_BARRA_ICONOS = 70.dp

/** The sections a phone upright keeps at hand along the bottom; the rest open from «Más». */
private val SECCIONES_ABAJO = listOf(Seccion.TUS_LECTURAS, Seccion.BIBLIOTECA, Seccion.EXPLORAR, Seccion.BUSCAR)

/**
 * The new look on a phone upright: a bar along the bottom (where the thumb is) with the title, the four sections
 * used most and «Más», a sheet with the rest, the notices, the music and Apariencia.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BarraInferior(navegacion: Navegacion) {
    val kaori = LocalKaori.current
    val nuevos = capitulosNuevosVisibles()
    var mas by remember { mutableStateOf(false) }
    val actualizacion = kaori.actualizaciones?.estado?.collectAsState()?.value
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)).padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceAround, verticalAlignment = Alignment.CenterVertically,
    ) {
        @Composable
        fun Boton(icono: androidx.compose.ui.graphics.vector.ImageVector, nombre: String, elegido: Boolean, numero: Int = 0, alPulsar: () -> Unit) {
            val color = if (elegido) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable(onClick = alPulsar).padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.clip(RoundedCornerShape(16.dp))
                        .background(if (elegido) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else Color.Transparent)
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    BadgedBox(badge = { if (numero > 0) Badge { Text(if (numero < 100) "$numero" else "99+") } }) { Icon(icono, nombre, tint = color) }
                }
                Text(nombre, style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp))
            }
        }
        Boton(Icons.Default.Home, "Título", navegacion.seccion == Seccion.INICIO && navegacion.actual == null) {
            navegacion.ir(Seccion.INICIO); if (navegacion.actual != null) navegacion.ir(Seccion.INICIO)
        }
        for (s in SECCIONES_ABAJO) {
            Boton(s.icono, if (s == Seccion.TUS_LECTURAS) "Lecturas" else s.nombre, s == navegacion.seccion,
                if (s == Seccion.TUS_LECTURAS) nuevos else 0) { navegacion.ir(s) }
        }
        val enOtra = navegacion.seccion !in SECCIONES_ABAJO && navegacion.seccion != Seccion.INICIO
        Boton(Icons.Default.Menu, "Más", enOtra || mas, if (actualizacion is EstadoActualizacion.Lista) 1 else 0) { mas = true }
    }
    if (mas) ModalBottomSheet(onDismissRequest = { mas = false }, containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Kaori", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(" 2", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                CampanaAvisos(navegacion)
                IconButton(onClick = { mas = false; navegacion.abrir(Pantalla.Apariencia) }) {
                    BadgedBox(badge = { if (actualizacion is EstadoActualizacion.Lista) Badge() }) { Icon(Icons.Default.Palette, "Apariencia") }
                }
            }
            for (s in Seccion.entries) {
                if (s == Seccion.INICIO || s in SECCIONES_ABAJO) continue
                val elegida = s == navegacion.seccion
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .background(if (elegida) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else Color.Transparent)
                        .clickable { mas = false; navegacion.ir(s) }.padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(s.icono, null, tint = if (elegida) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(s.nombre, modifier = Modifier.padding(start = 16.dp), style = MaterialTheme.typography.titleMedium,
                        color = if (elegida) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                }
            }
            val ajustes by kaori.ajustes.valores.collectAsState()
            if (ajustes.musica) kaori.musica?.let { MiniReproductor(Modifier.padding(top = 8.dp)) { mas = false; navegacion.ir(Seccion.GALERIA) } }
        }
    }
}

/** The music's little player (title screen): the track, back, pause, next. */
@Composable
fun MiniReproductor(modifier: Modifier = Modifier, alAbrirSala: () -> Unit) {
    val kaori = LocalKaori.current
    val ajustes by kaori.ajustes.valores.collectAsState()
    val m = kaori.musica ?: return
    val estado by m.estado.collectAsState()
    val estilo = MaterialTheme.typography.labelLarge.sobreImagen()
    Row(modifier.clip(RoundedCornerShape(20.dp)).background(Color.Black.copy(alpha = 0.35f)).padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(Icons.Outlined.MusicNote, null, tint = Color.White, modifier = Modifier.size(18.dp))
        if (!ajustes.musica) {
            Text("Música apagada", style = estilo, modifier = Modifier.clickable(onClick = alAbrirSala))
            return@Row
        }
        Text(estado.pista?.substringBeforeLast('.') ?: estado.error ?: "Preparando…", style = estilo, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 220.dp).clickable(onClick = alAbrirSala))
        for ((icono, que) in listOf(Icons.Default.SkipPrevious to "Anterior", (if (estado.pausada) Icons.Default.PlayArrow else Icons.Default.Pause) to "Pausa (M)",
                Icons.Default.SkipNext to "Siguiente")) {
            ConAyuda(que) {
                Icon(icono, que, tint = Color.White, modifier = Modifier.size(28.dp).clip(CircleShape).clickable {
                    when (que) { "Anterior" -> m.anterior(); "Siguiente" -> m.siguiente(); else -> m.alternarPausa() }
                }.padding(3.dp))
            }
        }
    }
}
