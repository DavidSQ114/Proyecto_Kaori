package kaori.ui.pantallas

import androidx.compose.animation.Crossfade
import kaori.ui.comun.LocalEstrecha
import androidx.compose.foundation.layout.widthIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.size.Size
import kaori.ui.comun.ConAyuda
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import kaori.ui.comun.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kaori.app.Lectura
import kaori.app.Pantalla
import kaori.app.Seccion
import kaori.nucleo.identidad.Sinopsis
import kaori.nucleo.lecturas.ElegidaPasarela
import kaori.nucleo.lecturas.Pasarela
import kaori.nucleo.modelos.Fuente
import kaori.nucleo.modelos.Manga
import kaori.nucleo.modelos.TipoListado
import kaori.nucleo.red.epochMs
import kotlin.random.Random
import kaori.ui.LocalKaori
import kaori.ui.LocalNavegacion
import kaori.ui.comun.colorPanel
import kaori.ui.comun.Cabecera
import kaori.ui.comun.Cargando
import kaori.ui.comun.Etiqueta
import kaori.ui.comun.FilaHorizontal
import kaori.ui.comun.Insignia
import kaori.ui.comun.Portada
import kaori.ui.comun.Selector
import kaori.ui.comun.arrastrable
import kaori.ui.difuminada
import kaori.ui.recordar
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

private const val TAMANO_FILA = 12  // series per source row (Kaori 1's ROW_SIZE)
private const val BONO_RECIENTE = 1800.0  // a source read this week counts as 30 more minutes read
private const val INTERVALO_CARRUSEL_MS = 6000L
private const val LARGO_SINOPSIS = 600

/** What Inicio loaded, kept while you visit other sections. [anteriores]: the carousel of the last session. */
class EstadoInicio(val anteriores: Set<Int> = emptySet()) {
    /** Each source's row, by "popular|<id>" or "latest|<id>". */
    val filas = mutableStateMapOf<String, List<Manga>>()
    /** Recomendados (each source's popular series) or Novedades (what it updated lately), like Kaori 1's toggle. */
    var novedades by mutableStateOf(false)
    var carrusel by mutableIntStateOf(0)
    /** The carousel's choice for this session (Pasarela): the same while Kaori is open, another one next time. */
    val semilla = Random.nextLong()
    /** Candidates to discover (a most read source's row), kept once found so the carousel doesn't jump. */
    var nuevas by mutableStateOf<List<Pair<Manga, String>>?>(null)
}

/**
 * Inicio (Kaori 1's home): a carousel (Pasarela: to go on with, to pick up again, to discover; where you left each one), then
 * a row per source — its popular series or its latest updates —, the sources you read most first.
 */
@Composable
fun PantallaInicio(titulo: String = "Inicio") {
    val kaori = LocalKaori.current
    val navegacion = LocalNavegacion.current
    val fuentes by kaori.fuentes.collectAsState()
    val historial by kaori.historial.lista.collectAsState()
    val biblioteca by kaori.biblioteca.collectAsState()
    val ajustes by kaori.ajustes.valores.collectAsState()
    val estado = recordar("inicio") { EstadoInicio(kaori.ajustes.actuales.pasarelaAnterior.toSet()) }
    var cambios by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { kaori.filtro.cambios.collect { cambios++ } }
    val modo = if (estado.novedades) TipoListado.LATEST else TipoListado.POPULAR
    val prefijo = if (estado.novedades) "latest" else "popular"

    // Reading time per source (Tus Lecturas), plus a bonus for the ones read this week (Kaori 1's source_usage)
    var uso by remember { mutableStateOf<Map<String, Double>>(emptyMap()) }
    LaunchedEffect(historial.size) {
        val deCada = runCatching { kaori.servidor.fuentesDeMangas(historial.map { it.mangaId }) }.getOrDefault(emptyMap())
        val semana = epochMs() / 1000.0 - 7 * 86400
        val suma = HashMap<String, Double>()
        val recientes = HashSet<String>()
        for (e in historial) {
            val f = deCada[e.mangaId] ?: continue
            suma[f] = (suma[f] ?: 0.0) + e.segundos
            if (e.leidoEn > semana) recientes += f
        }
        recientes.forEach { suma[it] = suma.getValue(it) + BONO_RECIENTE }
        uso = suma
    }
    // One source per extension: the ones you read most first, then the Spanish ones, then by name
    val modoAdulto = kaori.ajustes.valores.collectAsState().value.contenidoAdulto
    val versionFiltro by kaori.filtro.version.collectAsState()
    val ordenadas = remember(fuentes, uso, modoAdulto, versionFiltro) {
        fuentes.filterNot { kaori.fuenteOculta(it) }.distinctBy { it.extension?.pkgName?.takeIf(String::isNotEmpty) ?: it.id }
            .sortedWith(compareBy({ -(uso[it.id] ?: 0.0) }, { !it.idioma.startsWith("es") }, { it.nombre.lowercase() }))
    }
    // A few sources at a time: asking every site at once right after opening makes the slow ones time out
    LaunchedEffect(ordenadas, modo) {
        val turno = Semaphore(3)
        for (f in ordenadas) {
            if ("$prefijo|${f.id}" in estado.filas) continue
            launch {
                turno.withPermit {
                    runCatching { kaori.servidor.paginaFuente(f.id, modo, 1).mangas }.getOrNull()?.let { estado.filas["$prefijo|${f.id}"] = it }
                }
            }
        }
    }

    // The carousel: what to go on with, to pick up again and to discover (Pasarela), without what the filters hide
    // (+18 set to «Ocultar», BL/GL, series hidden by hand)
    // Candidates to discover: the rows of your 3 most read sources, taking from each in turn; fixed once the three
    // arrived (or 15 s after the first one), so the carousel doesn't change while they load
    LaunchedEffect(ordenadas) {
        if (estado.nuevas != null || ordenadas.isEmpty()) return@LaunchedEffect
        val mias = ordenadas.take(3)
        fun fila(f: Fuente) = estado.filas["popular|${f.id}"]?.let { it to "Popular en" } ?: estado.filas["latest|${f.id}"]?.let { it to "Novedad en" }
        var desde = 0L
        while (true) {
            val llegadas = mias.mapNotNull { f -> fila(f)?.let { (l, motivo) -> l.map { m -> m to "$motivo ${f.titulo(fuentes)}" } } }
            if (llegadas.isNotEmpty() && desde == 0L) desde = epochMs()
            if (llegadas.size == mias.size || (desde > 0 && epochMs() - desde > 15_000)) {
                estado.nuevas = (0 until (llegadas.maxOfOrNull { it.size } ?: 0)).flatMap { i -> llegadas.mapNotNull { it.getOrNull(i) } }
                break
            }
            delay(500)
        }
    }
    val elegidas = remember(biblioteca, historial, estado.nuevas, cambios, ajustes.modoRomance, ajustes.contenidoAdulto, versionFiltro) {
        Pasarela.elegir(
            biblioteca.orEmpty().filterNot { kaori.filtro.bloqueada(it) }, historial,
            estado.nuevas.orEmpty().filterNot { kaori.filtro.bloqueada(it.first) },
            estado.anteriores, epochMs() / 1000.0, estado.semilla,
        )
    }
    LaunchedEffect(elegidas.map { it.manga.id }) {
        if (elegidas.isNotEmpty()) kaori.ajustes.cambiar { it.copy(pasarelaAnterior = elegidas.map { e -> e.manga.id }) }
    }
    DisposableEffect(elegidas) {
        pasarelaDePrueba = { elegidas.joinToString(" · ") { "${it.manga.titulo} [${it.motivo}]" } }
        onDispose { pasarelaDePrueba = null }
    }

    Column(Modifier.fillMaxSize()) {
        Cabecera(titulo) {
            Selector(listOf("Recomendados", "Novedades"), if (estado.novedades) 1 else 0, { estado.novedades = it == 1 })
            ConAyuda("Buscar") { IconButton(onClick = { navegacion.ir(Seccion.BUSCAR) }) { Icon(Icons.Default.Search, "Buscar") } }
        }
        if (fuentes.isEmpty() && biblioteca == null) {
            Cargando("Preparando tu inicio…")
            return@Column
        }
        val lista = rememberLazyListState()
        LazyColumn(Modifier.fillMaxSize().arrastrable(lista), lista) {
            if (elegidas.isNotEmpty()) item("carrusel") { Carrusel(elegidas, estado) }
            items(ordenadas, key = { it.id }) { f ->
                val bruta = estado.filas["$prefijo|${f.id}"]
                // The first 12 the content filter lets through (a row that loses its BL series fills up with the next)
                val mangas = remember(bruta, cambios, ajustes.modoRomance, ajustes.contenidoAdulto) {
                    bruta.orEmpty().filter { !kaori.filtro.bloqueada(it) }.take(TAMANO_FILA)
                }
                // An empty row (nothing left after the filters, or the site didn't answer) isn't shown
                if (mangas.isNotEmpty()) {
                    FilaHorizontal(f.titulo(fuentes), mangas, clave = { it.id }, detalle = if (estado.novedades) "Novedades" else "Populares",
                        alPulsarTitulo = { navegacion.abrir(Pantalla.DeFuente(f)) }) { m -> TarjetaConMenu(m) }
                }
            }
        }
    }
}

/** Kaori 1's featured carousel: it moves by itself every 6 s, never under the pointer; arrows, dots, or drag it. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Carrusel(series: List<ElegidaPasarela>, estado: EstadoInicio) {
    var encima by remember { mutableStateOf(false) }
    val total = series.size
    val actual = if (estado.carrusel < total) estado.carrusel else 0  // the library may have shrunk
    // Read at each call: the automatic loop keeps calling the same function
    fun paso(d: Int) { estado.carrusel = ((if (estado.carrusel < total) estado.carrusel else 0) + d + total) % total }
    LaunchedEffect(total, encima) {
        while (!encima && total > 1) {
            delay(INTERVALO_CARRUSEL_MS)
            paso(1)
        }
    }
    Box(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 10.dp).height(300.dp)
            .clip(RoundedCornerShape(16.dp)).background(colorPanel)
            .onPointerEvent(PointerEventType.Enter) { encima = true }
            .onPointerEvent(PointerEventType.Exit) { encima = false }
            .pointerInput(total) {
                var recorrido = 0f
                detectHorizontalDragGestures(onDragStart = { recorrido = 0f }, onDragEnd = {
                    if (recorrido < -80) paso(1) else if (recorrido > 80) paso(-1)
                }) { cambio, d -> cambio.consume(); recorrido += d }
            },
    ) {
        Crossfade(series[actual], label = "carrusel") { e -> FichaCarrusel(e.manga, e.motivo) }
        // Dots and arrows, as in Kaori 1
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            series.indices.forEach { i ->
                Box(Modifier.size(if (i == actual) 8.dp else 6.dp).clip(CircleShape)
                    .background(if (i == actual) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.45f))
                    .clickable { estado.carrusel = i })
            }
        }
        Row(Modifier.align(Alignment.BottomEnd).padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val colores = IconButtonDefaults.filledIconButtonColors(containerColor = Color.Black.copy(alpha = 0.55f), contentColor = Color.White)
            ConAyuda("Anterior") { FilledIconButton(onClick = { paso(-1) }, colors = colores) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Anterior") } }
            ConAyuda("Siguiente") { FilledIconButton(onClick = { paso(1) }, colors = colores) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Siguiente") } }
        }
    }
}

/**
 * One series of the carousel (Kaori 1's MangaOverview): cover with its unread chapters, genres, synopsis (AniList's in
 * Spanish when the source has none), AniList's score and years, and where you left it with a button to go on.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FichaCarrusel(m: Manga, motivo: String) {
    val kaori = LocalKaori.current
    val navegacion = LocalNavegacion.current
    val historial by kaori.historial.lista.collectAsState()
    val entrada = historial.firstOrNull { it.mangaId == m.id }
    var sinopsis by remember(m.id) { mutableStateOf(resumen(m.descripcion.orEmpty())) }
    var generos by remember(m.id) { mutableStateOf(m.generos.take(6)) }
    var datos by remember(m.id) { mutableStateOf("") }
    var banner by remember(m.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(m.id) {
        runCatching {
            val id = kaori.identidad.identificar(m.id, m.titulo, m.descripcion.orEmpty())?.anilistId ?: return@runCatching
            val media = kaori.anilist.detalles(id)
            banner = (media["bannerImage"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
            println("[carrusel] ${m.titulo}: ${if (banner != null) "ilustración de AniList" else "portada difuminada"}")
            datos = listOfNotNull(
                (media["averageScore"] as? JsonPrimitive)?.intOrNull?.let { "★ $it en AniList" },
                (media["startDate"] as? JsonObject)?.get("year")?.let { (it as? JsonPrimitive)?.intOrNull }?.let { inicio ->
                    val fin = ((media["endDate"] as? JsonObject)?.get("year") as? JsonPrimitive)?.intOrNull
                    if (fin == null) "Desde $inicio" else "$inicio–$fin"
                },
            ).joinToString("  ·  ")
            if (generos.isEmpty()) {
                generos = (media["genres"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.take(6).map(::generoEs)
            }
            if (Sinopsis.faltaDescripcion(m.descripcion)) {
                val (texto, _) = kaori.sinopsis.enEspanol(id, (media["description"] as? JsonPrimitive)?.contentOrNull)
                if (texto.isNotBlank()) sinopsis = resumen(texto)
            }
        }
    }
    val difuminar = difuminada(m)
    Box(Modifier.fillMaxSize()) {
        FondoCarrusel(m.portada, banner, difuminar)
        Row(Modifier.fillMaxSize().clickable { navegacion.abrir(Pantalla.Serie(m.id, m.titulo)) }.padding(18.dp), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
            Box {
                Portada(m.portada, m.titulo, Modifier.width(if (LocalEstrecha.current) 112.dp else 180.dp).height(if (LocalEstrecha.current) 164.dp else 264.dp).shadow(12.dp, RoundedCornerShape(10.dp)), difuminar, anchoMaximo = 480)
                if (m.sinLeer > 0) Insignia(if (m.sinLeer < 100) "${m.sinLeer}" else "99+", Modifier.align(Alignment.TopEnd))
            }
            Column(Modifier.weight(1f).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // Why it's here: chapters to read, one to pick up again, popular in a source you read
                Text(motivo.uppercase(), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f))
                Text(m.titulo, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (generos.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), maxLines = 1) { generos.forEach { Etiqueta(it) } }
                Text(sinopsis, style = MaterialTheme.typography.bodySmall, maxLines = 4, overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f))
                Spacer(Modifier.weight(1f))
                if (datos.isNotEmpty()) Text(datos, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (entrada != null) {
                        val corto = entrada.capituloNombre.replace("Capítulo", "Cap.").replace("Capitulo", "Cap.")
                        Button(onClick = {
                            kaori.historial.marcarVisto(m.id)
                            navegacion.leer(Lectura(m.id, entrada.capituloId, (entrada.pagina - 1).coerceAtLeast(0)))
                        }) {
                            Icon(Icons.Default.PlayArrow, null)
                            Text("  Continuar · $corto")
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Te quedaste en ${entrada.capituloNombre} · página ${entrada.pagina}" + if (entrada.paginas > 0) " de ${entrada.paginas}" else "",
                                style = MaterialTheme.typography.labelMedium)
                            LinearProgressIndicator(progress = { if (entrada.paginas > 0) (entrada.pagina.toFloat() / entrada.paginas).coerceAtMost(1f) else 0f },
                                modifier = Modifier.widthIn(max = 320.dp))
                        }
                    } else OutlinedButton(onClick = { navegacion.abrir(Pantalla.Serie(m.id, m.titulo)) }) { Text("Ver la serie") }
                }
            }
        }
    }
}

/**
 * The carousel's backdrop: AniList's wide illustration of the series (bannerImage, ~1900×400) when it has one, over
 * its own cover enlarged and blurred (always there: series without an illustration, or while it loads or if it fails).
 * A gradient from the panel's colour on the left keeps the text readable; +18 series set to blur stay blurred.
 */
@Composable
private fun FondoCarrusel(portada: String?, banner: String?, difuminar: Boolean) {
    val contexto = LocalPlatformContext.current
    // Same request (and size) as the cover's: Coil gives the copy already in memory
    val peticionPortada = remember(portada) { ImageRequest.Builder(contexto).data(portada).size(Size(480, 720)).build() }
    var cargado by remember(banner) { mutableStateOf(false) }
    val alfaBanner by animateFloatAsState(if (cargado) 1f else 0f, tween(450))
    Box(Modifier.fillMaxSize()) {
        AsyncImage(peticionPortada, null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = 1.25f; scaleY = 1.25f; alpha = 0.85f }.blur(48.dp))
        if (banner != null) {
            AsyncImage(banner, null, contentScale = ContentScale.Crop, onSuccess = { cargado = true },
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = alfaBanner }.then(if (difuminar) Modifier.blur(28.dp) else Modifier))
        }
        val base = MaterialTheme.colorScheme.surface
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(
            0f to base.copy(alpha = 0.88f), 0.36f to base.copy(alpha = 0.66f), 0.68f to base.copy(alpha = 0.28f), 1f to base.copy(alpha = 0.06f))))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.6f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.35f))))
    }
}

/** The synopsis for the carousel: without the sites' labels and lists ("Sinopsis:", "• Género: …"), at most 600 characters. */
private fun resumen(texto: String): String {
    val parrafos = texto.split(Regex("""\n\s*\n+""")).map { it.trim() }.filter { it.isNotEmpty() }
        .filterNot { p -> p.startsWith("(") && p.endsWith(")") }
        .filterNot { p -> p.lines().count { Regex("""^\s*(?:[•\-*]|\d+[.)])\s+""").containsMatchIn(it) } * 2 >= p.lines().size }
    val limpio = parrafos.maxByOrNull { it.length }.orEmpty()
        .replace(Regex("""^(?:#{1,6}\s*)?(?:\*{1,2}|_{1,2})?(?:sinopsis|synopsis|summary|description|descripción|resumen)(?:\*{1,2}|_{1,2})?\s*:\s*""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""(\*{1,3}|_{1,3})(.+?)\1"""), "$2").trim()
    return if (limpio.length <= LARGO_SINOPSIS) limpio else limpio.take(LARGO_SINOPSIS).trimEnd() + "…"
}

/** For the test scripts (Guion): the carousel's series and why each is there. */
var pasarelaDePrueba: (() -> String)? = null
