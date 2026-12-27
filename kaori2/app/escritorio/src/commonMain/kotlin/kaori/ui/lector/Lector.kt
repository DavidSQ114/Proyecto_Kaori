package kaori.ui.lector

import kaori.ui.LocalAvisos
import kaori.ui.comun.esTactil
import kaori.ui.comun.abrirNavegadorInterno
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.gestures.detectTransformGestures
import kaori.ui.comun.SinBarrasDelSistema
import kaori.ui.comun.LocalEstrecha
import kaori.ui.comun.LocalTactil
import kaori.ui.comun.ConAyuda
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.runtime.rememberUpdatedState
import kaori.ui.comun.BotonPuntero
import kaori.ui.comun.boton
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.unit.IntOffset
import kaori.app.Pantalla
import kotlin.math.abs
import kotlin.math.sign
import androidx.compose.foundation.Image
import kotlin.math.roundToInt
import kotlin.math.pow
import kotlinx.coroutines.Job
import kaori.app.ANCHO_WEBTOON_MIN
import kaori.app.ANCHO_WEBTOON_MAX
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.ViewDay
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import kaori.ui.comun.onPointerEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kaori.app.Lectura
import kaori.nucleo.modelos.Capitulo
import kaori.nucleo.modelos.Manga
import kaori.nucleo.servidor.Cargas
import kaori.ui.LocalKaori
import kaori.ui.comun.arrastrable
import kaori.ui.LocalNavegacion
import kaori.ui.LocalVentana
import kaori.ui.comun.Aviso
import kaori.ui.comun.Cargando
import kotlinx.coroutines.delay
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.runtime.produceState
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** One chapter in the reader: its pages' addresses once asked to the server. */
private class Bloque(val capitulo: Capitulo) {
    var urls by mutableStateOf<List<String>?>(null)
    var error by mutableStateOf<String?>(null)
}

/**
 * What the webtoon list shows: a chapter's page, or the banner between two chapters. Each carries its own chapter:
 * the list can be measured with the elements of a moment ago while the chapters already changed (skipping chapters
 * replaces them), and looking it up by position then went out of range ("index: 1, size: 1").
 */
private sealed interface Elemento {
    data class Pagina(val bloque: Int, val indice: Int, val url: String, val capitulo: Capitulo) : Elemento
    data class Transicion(val bloque: Int, val anterior: Capitulo, val siguiente: Capitulo) : Elemento
    data class Estado(val bloque: Int, val de: Bloque) : Elemento
}

const val VELOCIDAD_MIN = 20
const val VELOCIDAD_MAX = 400

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun Lector(lectura: Lectura) {
    val kaori = LocalKaori.current
    val navegacion = LocalNavegacion.current
    val ventana = LocalVentana.current
    val ajustes by kaori.ajustes.valores.collectAsState()
    val alcance = rememberCoroutineScope()
    val cargador = remember { CargadorPaginas() }
    val versionProgreso by kaori.progreso.version.collectAsState()
    DisposableEffect(cargador) { onDispose { cargador.cerrar() } }
    var manga by remember { mutableStateOf<Manga?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val bloques = remember { mutableStateListOf<Bloque>() }
    val enfoque = remember { FocusRequester() }
    var barra by remember { mutableStateOf(true) }
    var arriba by remember { mutableStateOf(false) }  // the pointer at the top: the bar shows
    var ultimoMovimiento by remember { mutableLongStateOf(0L) }
    var auto by remember { mutableStateOf(false) }
    var actual by remember { mutableStateOf(0 to 0) }  // (block, page) being read
    val lista = rememberLazyListState()
    var paginaSuelta by remember { mutableIntStateOf(lectura.pagina) }  // page mode
    // The strip is where it opens (the saved page): before that, being at the top isn't scrolling up
    var posicionado by remember { mutableStateOf(false) }
    val webtoon = ajustes.modoLector == "webtoon"
    // Double page (Kaori 1): two pages side by side, turning two at a time, in pairs 1-2, 3-4…
    val doble = ajustes.modoLector == "doble"
    val pasoPaginas = if (doble) 2 else 1
    // Capture mode (C): where each strip is drawn, and the area the selection covers
    val zonas = remember { ZonasCaptura() }
    var capturando by remember { mutableStateOf(false) }
    var areaLector by remember { mutableStateOf(Rect.Zero) }
    // Zoom: the strip's width (a setting, Ctrl + wheel), the whole width with a double click; page mode's own zoom
    var anchoCompleto by remember { mutableStateOf(false) }
    val zoomPagina = remember { ZoomPagina() }
    LaunchedEffect(paginaSuelta) { zoomPagina.reiniciar() }
    // The wheel: Kaori 1's steps (150 px × speed), smooth, the notches that come during a scroll added to it
    val rueda = remember { object { var pendiente = 0f; var trabajo: Job? = null } }
    // Middle click: browser-style automatic scroll while the pointer is away from where it was clicked
    var autoAncla by remember { mutableStateOf<Offset?>(null) }
    var puntero by remember { mutableStateOf(Offset.Zero) }
    // The chapter panel on the left edge, and the reader's settings
    var panel by remember { mutableStateOf(false) }
    // A phone: fingers instead of a mouse (a tap shows the bar), the whole screen without the system's bars
    val tactil = LocalTactil.current
    val estrecha = LocalEstrecha.current
    SinBarrasDelSistema()
    fun tocar() { if (panel) panel = false else barra = !barra }
    val avisosLector = LocalAvisos.current
    // The site wants the user's own click or check (the extension says «ábrela en WebView»): its chapter page in
    // Kaori's browser, with the extensions' cookies; back here, «Reintentar». Only where there's one (the phone)
    val alNavegador: ((Capitulo) -> Unit)? = if (!esTactil) null else { c ->
        alcance.launch {
            val url = manga?.let { serie -> runCatching { kaori.servidor.paginaWeb(serie.id, c.id) }.getOrNull() }
            if (url == null || !abrirNavegadorInterno(url)) avisosLector.showSnackbar("Esta fuente no tiene una página para abrir")
        }
    }
    var lejosDelPanel by remember { mutableStateOf(false) }
    var ajustesAbiertos by remember { mutableStateOf(false) }
    // «Leer en otra fuente»: the chapter its site won't give, looked for elsewhere
    var otraFuente by remember { mutableStateOf<Capitulo?>(null) }
    // The shortcuts' help (? or F1)
    var atajos by remember { mutableStateOf(false) }
    // The brake (CargadorPaginas): while a site is left alone after its bot check, the seconds left; when it ends,
    // the pages that failed try again by themselves
    val pausa by produceState<Long?>(null, cargador) {
        var antes: Long? = null
        while (true) {
            val ahora = cargador.segundosDePausa()
            if (antes != null && ahora == null) cargador.reanudar()
            antes = ahora
            value = ahora
            delay(1000)
        }
    }
    val densidad = LocalDensity.current
    val rtl = ajustes.direccionLector == "rtl"

    fun cambiarAncho(factor: Float) {
        anchoCompleto = false
        kaori.ajustes.cambiar { it.copy(anchoWebtoon = (it.anchoWebtoon * factor).coerceIn(ANCHO_WEBTOON_MIN, ANCHO_WEBTOON_MAX)) }
    }

    fun zoom(factor: Float) = if (webtoon) cambiarAncho(factor) else zoomPagina.zoom(factor)

    fun desplazar(px: Float) {
        rueda.pendiente += px
        if (rueda.trabajo?.isActive == true) return
        rueda.trabajo = alcance.launch {
            while (rueda.pendiente != 0f) {
                val paso = rueda.pendiente
                rueda.pendiente = 0f
                lista.animateScrollBy(paso, tween(DURACION_RUEDA_MS, easing = LinearOutSlowInEasing))
            }
        }
    }

    fun cerrar() {
        ventana?.ponerPantallaCompleta(false)
        kaori.historial.guardar()
        navegacion.cerrarLector()
    }

    suspend fun cargarBloque(b: Bloque) {
        b.error = null
        try {
            val urls = kaori.servidor.paginasCapitulo(b.capitulo.id).urls
            // No pages is a failure too: shown as one, and the strip doesn't go on adding the next chapters (empty as well)
            if (urls.isEmpty()) b.error = Cargas.capituloSinPaginas(b.capitulo.nombre) else b.urls = urls
        } catch (e: Exception) {
            b.error = Cargas.explicarCapitulo(b.capitulo.nombre, e.message ?: e.toString(), b.capitulo.descargado)
        }
    }

    // The series and the chapter to open
    LaunchedEffect(lectura) {
        when (val r = Cargas.serie(kaori.servidor, lectura.mangaId)) {
            is Cargas.Resultado.Lista -> {
                manga = r.manga
                val c = r.manga.capitulos.firstOrNull { it.id == lectura.capituloId }
                if (c == null) error = "Ese capítulo ya no existe en la fuente" else {
                    bloques.clear()
                    bloques += Bloque(c)
                    cargarBloque(bloques[0])
                    paginaSuelta = lectura.pagina.coerceIn(0, maxOf(0, (bloques[0].urls?.size ?: 1) - 1))
                    if (lectura.pagina > 0 && bloques[0].urls != null) {
                        // Only once the strip has its pages (+1: the footer is an item too, and with "loading" it already made
                        // two): scrolling before would stop at the first one
                        snapshotFlow { lista.layoutInfo.totalItemsCount }.first { it > lectura.pagina + 1 }
                        lista.scrollToItem(lectura.pagina)
                    }
                }
            }
            is Cargas.Resultado.Fallo -> error = r.explicacion
        }
        posicionado = true
        enfoque.requestFocus()
    }

    val m = manga
    val ordenados = remember(m) { m?.capitulos?.sortedWith(compareBy({ it.numero }, { it.orden })).orEmpty() }
    fun vecino(c: Capitulo, paso: Int): Capitulo? = ordenados.indexOfFirst { it.id == c.id }.takeIf { it >= 0 }?.let { ordenados.getOrNull(it + paso) }

    val elementos: List<Elemento> = run {
        val salida = ArrayList<Elemento>()
        bloques.forEachIndexed { i, b ->
            if (i > 0) salida += Elemento.Transicion(i, bloques[i - 1].capitulo, b.capitulo)
            val urls = b.urls
            if (urls == null) salida += Elemento.Estado(i, b) else urls.forEachIndexed { p, u -> salida += Elemento.Pagina(i, p, u, b.capitulo) }
        }
        salida
    }
    // Read by the effects below as it is now (they start before the pages arrive)
    val elementosVivos by rememberUpdatedState(elementos)

    // Progress: Tus Lecturas (and the server, if chosen) know the page being read
    LaunchedEffect(m, webtoon) {
        if (m == null) return@LaunchedEffect
        if (webtoon) {
            // Until the strip is back on the page being read after a chapter joins above: meanwhile it shows its top, which
            // would add yet another chapter and stay there
            var reponiendo = false
            snapshotFlow { Triple(lista.firstVisibleItemIndex, elementosVivos, posicionado && lista.firstVisibleItemIndex == 0 && elementosVivos.firstOrNull() is Elemento.Pagina) }.distinctUntilChanged()
                .collect { (i, elementos, enLoAlto) ->
                (elementos.getOrNull(i) as? Elemento.Pagina)?.let { actual = it.bloque to it.indice }
                // Near the end: the next chapter joins the strip
                val ultimoVisible = lista.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                if (ultimoVisible >= elementos.size - 3) {
                    val ultimo = bloques.lastOrNull()
                    if (ultimo?.urls != null) vecino(ultimo.capitulo, 1)?.let { sig -> Bloque(sig).also { bloques += it; alcance.launch { cargarBloque(it) } } }
                }
                // At the very top: the previous chapter joins the strip above, so scrolling up keeps going. The pages keep
                // their keys: the list stays on the page being read while the new ones appear above it
                if (enLoAlto && !reponiendo) {
                    val primero = bloques.firstOrNull()
                    if (primero?.urls != null) vecino(primero.capitulo, -1)?.let { ant ->
                        // The page being read, to stay on it: a list at its very top keeps showing its first item,
                        // which would now be the start of the previous chapter (choosing a chapter in the panel
                        // landed on the one before; scrolling up jumped to its beginning)
                        val ancla = elementos.getOrNull(lista.firstVisibleItemIndex)?.let(::claveDe)
                        val desplazamiento = lista.firstVisibleItemScrollOffset
                        val nuevo = Bloque(ant)
                        reponiendo = ancla != null
                        bloques.add(0, nuevo)
                        alcance.launch {
                            if (ancla != null) {
                                val i = withTimeoutOrNull(2000) { snapshotFlow { elementosVivos.indexOfFirst { claveDe(it) == ancla } }.first { it > 0 } } ?: -1
                                if (i > 0 && (lista.firstVisibleItemIndex != i || lista.firstVisibleItemScrollOffset != desplazamiento)) lista.scrollToItem(i, desplazamiento)
                                reponiendo = false
                            }
                            cargarBloque(nuevo)
                        }
                    }
                }
            }
        } else {
            snapshotFlow { paginaSuelta }.collect { actual = 0 to it }
        }
    }
    // Also when the chapter's pages arrive: opening it already counts as reading it
    LaunchedEffect(m, actual, bloques.getOrNull(actual.first)?.urls) {
        val (bi, p) = actual
        val b = bloques.getOrNull(bi) ?: return@LaunchedEffect
        val total = b.urls?.size ?: return@LaunchedEffect
        if (m == null) return@LaunchedEffect
        delay(600)
        kaori.historial.registrar(m.id, m.titulo, m.portada, b.capitulo.id, b.capitulo.nombre, p + 1, total, m.capitulos.size)
        kaori.progreso.registrar(m.id, b.capitulo.id, b.capitulo.numero, b.capitulo.nombre, p + 1, total)
        if (p == total - 1 && ajustes.sincronizarProgreso) runCatching { kaori.servidor.cambiarCapitulo(b.capitulo.id, leido = true, ultimaPagina = p) }
        else if (ajustes.sincronizarProgreso) runCatching { kaori.servidor.cambiarCapitulo(b.capitulo.id, ultimaPagina = p) }
    }
    // The chapter being read, all of it, fetched ahead as the site sends it (light: ~300 KB a page): from the page
    // being read onwards, then the ones before; the chapters next to it in the strip, their first pages (the one before, its last). Scrolling
    // then never waits for the site. Only a few pages are decoded ahead (TiraWebtoon), which is what takes memory
    val capituloActual = bloques.getOrNull(actual.first)
    LaunchedEffect(capituloActual?.capitulo?.id, capituloActual?.urls, bloques.count { it.urls != null }) {
        val b = capituloActual ?: return@LaunchedEffect
        val urls = b.urls ?: return@LaunchedEffect
        val desde = actual.second.coerceIn(0, maxOf(urls.size - 1, 0))
        coroutineScope {
            (urls.drop(desde) + urls.take(desde).reversed()).forEach { u -> launch { cargador.precargar(u) } }
            // (the chapter before, its last pages: it's reached scrolling up)
            val propio = bloques.indexOf(b)
            bloques.forEachIndexed { k, otro ->
                if (otro === b) return@forEachIndexed
                val urlsOtro = otro.urls ?: return@forEachIndexed
                (if (k < propio) urlsOtro.takeLast(PRECARGA_VECINOS).asReversed() else urlsOtro.take(PRECARGA_VECINOS)).forEach { u -> launch { cargador.precargar(u) } }
            }
        }
    }
    // What isn't the chapter being read or the ones right before and after it is let go
    LaunchedEffect(actual.first, bloques.size, bloques.map { it.urls != null }) {
        val cerca = (actual.first - 1..actual.first + 1).mapNotNull { bloques.getOrNull(it)?.urls }.flatten().toSet()
        if (cerca.isNotEmpty()) cargador.soltarExcepto(cerca)
    }
    // Reading time: counts while there's movement in the last minute
    LaunchedEffect(m) {
        if (m == null) return@LaunchedEffect
        while (true) {
            delay(30_000)
            if (System_actual() - ultimoMovimiento < 60_000 || auto) kaori.historial.sumarTiempo(m.id, 30.0)
        }
    }
    // The bar (Kaori 1's): while the pointer is at the top of the window, and a moment after it leaves (also a moment
    // after opening). Not on any movement: while scrolling, the page moving under a still pointer counts as the
    // pointer moving, so it never went away while reading
    LaunchedEffect(arriba) {
        if (arriba) { barra = true; return@LaunchedEffect }
        delay(ESPERA_BARRA_MS)
        barra = false
    }
    // Automatic reading (A): a steady scroll, faster or slower with the arrows
    LaunchedEffect(auto, ajustes.velocidadLectura) {
        if (!auto || !webtoon) return@LaunchedEffect
        var antes = 0L
        while (auto) {
            withFrameNanos { t ->
                if (antes != 0L) lista.dispatchRawDelta(ajustes.velocidadLectura * (t - antes) / 1e9f)
                antes = t
            }
            if (!lista.canScrollForward && bloques.lastOrNull()?.let { vecino(it.capitulo, 1) } == null) auto = false
        }
    }

    // Middle-click scroll: faster the further the pointer goes from where it was clicked (Kaori 1's numbers)
    LaunchedEffect(autoAncla) {
        val ancla = autoAncla ?: return@LaunchedEffect
        val zona = with(densidad) { ZONA_AUTODESPLAZAMIENTO.toPx() }
        var antes = 0L
        while (true) {
            withFrameNanos { t ->
                if (antes != 0L) {
                    val d = puntero.y - ancla.y
                    if (abs(d) > zona) lista.dispatchRawDelta(sign(d) * (abs(d) - zona) * VELOCIDAD_AUTODESPLAZAMIENTO *
                        ajustes.velocidadRueda.toFloat() * minOf(t - antes, 50_000_000L) / 1e9f)
                }
                antes = t
            }
        }
    }
    // The chapter panel closes a moment after the pointer wanders off it
    LaunchedEffect(lejosDelPanel) {
        if (!lejosDelPanel) return@LaunchedEffect
        delay(ESPERA_CIERRE_PANEL_MS)
        panel = false
        lejosDelPanel = false
    }

    /** Opens [c] alone (from the panel, or previous / next), where it was left if it's the one in Tus Lecturas. */
    fun abrirCapitulo(c: Capitulo, pagina: Int? = null) {
        // Where it was left: Tus Lecturas, else the chapter's own progress if it wasn't finished
        val inicio = pagina ?: m?.let { kaori.historial.de(it.id) }?.takeIf { it.capituloId == c.id }?.let { (it.pagina - 1).coerceAtLeast(0) }
            ?: m?.let { kaori.progreso.de(it.id)[c.id] }?.takeIf { !it.leido }?.let { (it.pagina - 1).coerceAtLeast(0) } ?: 0
        bloques.clear()
        posicionado = false
        bloques += Bloque(c)
        actual = 0 to inicio
        paginaSuelta = inicio
        alcance.launch {
            cargarBloque(bloques[0])
            val total = bloques.firstOrNull()?.urls?.size ?: 0
            paginaSuelta = inicio.coerceIn(0, maxOf(total - 1, 0))
            if (paginaSuelta > 0) snapshotFlow { lista.layoutInfo.totalItemsCount }.first { it > paginaSuelta + 1 }  // as when opening
            lista.scrollToItem(paginaSuelta)
            posicionado = true
        }
    }

    fun cambiarCapitulo(paso: Int) {
        val (bi, _) = actual
        val b = bloques.getOrNull(bi) ?: return
        val otro = vecino(b.capitulo, paso) ?: return
        abrirCapitulo(otro, 0)
    }

    /** The panel's slider: that page of the chapter being read. */
    fun irAPagina(p: Int) {
        if (!webtoon) { paginaSuelta = p; return }
        val i = elementos.indexOfFirst { it is Elemento.Pagina && it.bloque == actual.first && it.indice == p }
        if (i >= 0) alcance.launch { lista.scrollToItem(i) }
    }

    /** The series' name in the bar: back to its page (the one under the reader if it was opened from there). */
    fun abrirSerie() {
        val serie = m ?: return
        val yaEsta = (navegacion.actual as? Pantalla.Serie)?.mangaId == serie.id
        cerrar()
        if (!yaEsta) navegacion.abrir(Pantalla.Serie(serie.id, serie.titulo))
    }

    /** Cuts the selection out of the original pages and keeps it in the Galería. */
    fun capturar(seleccion: Rect) {
        capturando = false
        enfoque.requestFocus()
        val serie = m ?: return
        val plan = planCaptura(zonas, seleccion) ?: run { kaori.avisar("Ahí no hay ninguna página: arrastra sobre una viñeta"); return }
        alcance.launch {
            try {
                val originales = plan.piezas.map { it.first.url }.distinct().associateWith { cargador.original(it) }
                val partes = plan.piezas.map { (z, r) -> ParteCaptura(originales.getValue(z.url), r.first, r.second) }
                val jpeg = componerCaptura(partes, plan.ancho, plan.alto, FONDO_LECTOR.toInt())
                val c = plan.principal.capitulo
                kaori.capturas.agregar(jpeg, plan.ancho, plan.alto, serie.id, serie.titulo, serie.portada, c.id, c.nombre, c.numero, plan.principal.pagina)
                kaori.avisar("Guardada en la Galería")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                kaori.avisar("No se pudo guardar la captura: ${e.message}")
            }
        }
    }

    DisposableEffect(m) {  // again once the series is known: capturar needs it
        capturaDePrueba = ::capturar
        zoomDePrueba = ::zoom
        capituloDePrueba = ::cambiarCapitulo
        desplazarDePrueba = { px -> alcance.launch { lista.animateScrollBy(px) } }
        otraFuenteDePrueba = { bloques.getOrNull(actual.first)?.let { otraFuente = it.capitulo } }
        atajosDePrueba = { atajos = !atajos }
        pausaDePrueba = { s -> alcance.launch { cargador.pausarDePrueba(s) } }
        posicionDePrueba = {
            val (bi, p) = actual
            "${bloques.getOrNull(bi)?.capitulo?.nombre} pág. ${p + 1} · elemento ${lista.firstVisibleItemIndex}+${lista.firstVisibleItemScrollOffset}px de ${elementosVivos.size} · capítulos: ${bloques.joinToString { it.capitulo.nombre }}"
        }
        onDispose { capturaDePrueba = null; zoomDePrueba = null; capituloDePrueba = null; desplazarDePrueba = null; posicionDePrueba = null; otraFuenteDePrueba = null; atajosDePrueba = null; pausaDePrueba = null }
    }

    fun paginaSiguiente(paso: Int) {
        val b = bloques.firstOrNull() ?: return
        val total = b.urls?.size ?: return
        val nueva = paginaSuelta - paginaSuelta % pasoPaginas + paso * pasoPaginas
        when {
            nueva in 0 until total -> paginaSuelta = nueva
            nueva >= total -> cambiarCapitulo(1)
            else -> vecino(b.capitulo, -1)?.let { anterior ->
                bloques.clear(); bloques += Bloque(anterior)
                alcance.launch {
                    cargarBloque(bloques[0])
                    val ultima = maxOf(0, (bloques[0].urls?.size ?: 1) - 1)
                    paginaSuelta = ultima - ultima % pasoPaginas
                }
            }
        }
    }

    Box(
        Modifier.fillMaxSize().background(Color(FONDO_LECTOR))
            .focusRequester(enfoque).focusable()
            .pointerHoverIcon(if (autoAncla != null) PointerIcon.Crosshair else PointerIcon.Default)
            .onPointerEvent(PointerEventType.Move) { e ->
                ultimoMovimiento = System_actual()
                val p = e.changes.firstOrNull()?.position ?: return@onPointerEvent
                puntero = p
                arriba = p.y <= with(densidad) { ZONA_BARRA.toPx() }
                // The left edge opens the chapter panel; wandering well past it closes it
                with(densidad) {
                    if (p.x <= BORDE_PANEL.toPx() && !capturando) { panel = true; lejosDelPanel = false }
                    else if (panel) lejosDelPanel = p.x > (ANCHO_PANEL + MARGEN_PANEL).toPx()
                }
            }
            // Middle click starts the automatic scroll (strip); any click while it runs stops it
            .onPointerEvent(PointerEventType.Press, PointerEventPass.Initial) { e ->
                when {
                    autoAncla != null -> { autoAncla = null; e.changes.forEach { it.consume() } }
                    webtoon && e.boton == BotonPuntero.Central -> {
                        auto = false
                        autoAncla = e.changes.first().position
                        puntero = autoAncla!!
                        e.changes.forEach { it.consume() }
                    }
                }
            }
            // Before the strip sees it: Ctrl + wheel zooms (towards the pointer in page mode); the wheel alone
            // scrolls at the chosen speed (webtoon) or moves a zoomed page
            .onPointerEvent(PointerEventType.Exit) { arriba = false }
            .onPointerEvent(PointerEventType.Scroll, PointerEventPass.Initial) { e ->
                // Reading (for the time read), and the bar out of the way
                ultimoMovimiento = System_actual()
                if (!arriba) barra = false
                val cambio = e.changes.firstOrNull() ?: return@onPointerEvent
                val pasos = cambio.scrollDelta.y
                if (pasos == 0f) return@onPointerEvent
                when {
                    e.keyboardModifiers.isCtrlPressed ->
                        if (webtoon) cambiarAncho(PASO_ZOOM.pow(-pasos)) else zoomPagina.zoom(PASO_ZOOM.pow(-pasos), cambio.position)
                    webtoon -> desplazar(pasos * PASO_RUEDA_PX * ajustes.velocidadRueda.toFloat())
                    zoomPagina.escala > 1f -> zoomPagina.mover(Offset(0f, -pasos * PASO_RUEDA_PX * ajustes.velocidadRueda.toFloat()))
                    else -> return@onPointerEvent
                }
                e.changes.forEach { it.consume() }
            }
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                ultimoMovimiento = System_actual()
                // The help open: any key closes it
                if (atajos) { atajos = false; return@onPreviewKeyEvent true }
                if (e.key == Key.F1 || e.utf16CodePoint == '?'.code) { atajos = true; return@onPreviewKeyEvent true }
                if (capturando) return@onPreviewKeyEvent when (e.key) {
                    Key.Escape -> { capturando = false; true }
                    Key.Enter, Key.NumPadEnter -> { capturar(areaLector); true }
                    else -> false
                }
                if (e.isCtrlPressed) return@onPreviewKeyEvent when (e.key) {
                    Key.Equals, Key.Plus, Key.NumPadAdd -> { zoom(PASO_ZOOM); true }
                    Key.Minus, Key.NumPadSubtract -> { zoom(1 / PASO_ZOOM); true }
                    Key.Zero, Key.NumPad0 -> {
                        if (webtoon) { anchoCompleto = false; kaori.ajustes.cambiar { it.copy(anchoWebtoon = 1.0) } } else zoomPagina.reiniciar()
                        true
                    }
                    else -> false
                }
                when (e.key) {
                    Key.C -> { auto = false; capturando = true; true }
                    // Esc: first the automatic scroll, then full screen, then out of the reader (F11 is the window's)
                    Key.Escape -> {
                        when {
                            autoAncla != null -> autoAncla = null
                            ventana?.pantallaCompleta == true -> ventana.ponerPantallaCompleta(false)
                            else -> cerrar()
                        }
                        true
                    }
                    // F: the strip to the whole width and back (Kaori 1's fit width)
                    Key.F -> { if (webtoon) anchoCompleto = !anchoCompleto; true }
                    Key.A -> { autoAncla = null; auto = !auto; true }
                    Key.DirectionUp -> {
                        if (auto) kaori.ajustes.cambiar { it.copy(velocidadLectura = (it.velocidadLectura + 20).coerceAtMost(VELOCIDAD_MAX)) }
                        else if (webtoon) alcance.launch { lista.animateScrollBy(-180f) } else paginaSiguiente(-1)
                        true
                    }
                    Key.DirectionDown -> {
                        if (auto) kaori.ajustes.cambiar { it.copy(velocidadLectura = (it.velocidadLectura - 20).coerceAtLeast(VELOCIDAD_MIN)) }
                        else if (webtoon) alcance.launch { lista.animateScrollBy(180f) } else paginaSiguiente(1)
                        true
                    }
                    Key.Spacebar, Key.PageDown -> {
                        val paso = if (e.isShiftPressed) -1 else 1
                        if (webtoon) alcance.launch { lista.animateScrollBy(paso * lista.layoutInfo.viewportSize.height * 0.85f) } else paginaSiguiente(paso)
                        true
                    }
                    Key.PageUp -> { if (webtoon) alcance.launch { lista.animateScrollBy(-lista.layoutInfo.viewportSize.height * 0.85f) } else paginaSiguiente(-1); true }
                    // Page mode right to left (manga): the arrows follow the pages
                    Key.DirectionRight -> { if (!webtoon) paginaSiguiente(if (rtl) -1 else 1) else cambiarCapitulo(1); true }
                    Key.DirectionLeft -> { if (!webtoon) paginaSiguiente(if (rtl) 1 else -1) else cambiarCapitulo(-1); true }
                    Key.Period -> { cambiarCapitulo(1); true }
                    Key.Comma -> { cambiarCapitulo(-1); true }
                    else -> false
                }
            },
    ) {
        when {
            error != null -> Aviso("No se pudo abrir el capítulo", error, "Volver", { cerrar() })
            m == null || bloques.isEmpty() -> Cargando("Abriendo el capítulo…")
            webtoon -> TiraWebtoon(elementos, bloques, lista, cargador, ordenados, zonas,
                fraccion = if (anchoCompleto || estrecha) 1.0 else (ANCHO_BASE * ajustes.anchoWebtoon).coerceIn(0.15, 1.0),
                alDobleClic = { anchoCompleto = !anchoCompleto }, alToque = { if (tactil) tocar() },
                alReintentar = { b -> alcance.launch { cargarBloque(b) } }, alOtraFuente = { otraFuente = it }, alNavegador = alNavegador)
            else -> PaginaSuelta(bloques.first(), paginaSuelta, cargador, zonas, zoomPagina, doble = doble, rtl = rtl,
                alPulsar = { izquierda -> paginaSiguiente(if (izquierda != rtl) -1 else 1) },
                alCentro = if (tactil) ({ tocar() }) else null,
                alReintentar = { alcance.launch { cargarBloque(bloques.first()) } }, alOtraFuente = { otraFuente = it }, alNavegador = alNavegador)
        }
        otraFuente?.let { c -> m?.let { serie -> DialogoOtraFuente(serie, c) { otraFuente = null; enfoque.requestFocus() } } }

        // Where the middle click was: the automatic scroll goes up or down from here
        autoAncla?.let { a ->
            Box(
                Modifier.offset { IntOffset(a.x.roundToInt() - 18.dp.roundToPx(), a.y.roundToInt() - 18.dp.roundToPx()) }.size(36.dp)
                    .background(Color.Black.copy(alpha = 0.6f), CircleShape).border(1.dp, Color.White.copy(alpha = 0.7f), CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Default.UnfoldMore, null, tint = Color.White) }
        }

        AnimatedVisibility(barra, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopCenter)) {
            val b = bloques.getOrNull(actual.first)
            BarraLector(
                titulo = m?.titulo.orEmpty(),
                capitulo = b?.capitulo?.nombre.orEmpty(),
                pagina = if (b?.urls != null) "${actual.second + 1} / ${b.urls!!.size}" else "",
                webtoon = webtoon, modo = ajustes.modoLector, auto = auto, pantallaCompleta = ventana?.pantallaCompleta == true,
                alVolver = { cerrar() },
                alAnterior = { cambiarCapitulo(-1) }, alSiguiente = { cambiarCapitulo(1) },
                alModo = { kaori.ajustes.cambiar { it.copy(modoLector = SIGUIENTE_MODO[it.modoLector] ?: "webtoon") } },
                alAuto = { auto = !auto },
                alPantallaCompleta = { ventana?.let { it.ponerPantallaCompleta(!it.pantallaCompleta) } },
                alCapturar = { auto = false; capturando = true },
                alTitulo = ::abrirSerie,
                alAjustes = { ajustesAbiertos = true },
                alAtajos = { atajos = true },
                velocidad = ajustes.velocidadLectura,
                tactil = tactil, estrecha = estrecha, alCapitulos = { panel = !panel },
            )
        }
        AnimatedVisibility(panel && m != null, enter = slideInHorizontally { -it } + fadeIn(), exit = slideOutHorizontally { -it } + fadeOut(),
            modifier = Modifier.align(Alignment.CenterStart)) {
            val b = bloques.getOrNull(actual.first)
            PanelCapitulos(
                m?.titulo.orEmpty(), ordenados, b?.capitulo, actual.second, b?.urls?.size ?: 0,
                hayAnterior = b?.let { vecino(it.capitulo, -1) } != null, haySiguiente = b?.let { vecino(it.capitulo, 1) } != null,
                alAnterior = { cambiarCapitulo(-1) }, alSiguiente = { cambiarCapitulo(1) },
                alPagina = ::irAPagina, alCapitulo = { abrirCapitulo(it) },
                progreso = remember(versionProgreso, m?.id) { m?.let { kaori.progreso.de(it.id) }.orEmpty() },
            )
        }
        if (capturando) SeleccionCaptura(alTerminar = ::capturar, alCancelar = { capturando = false }, area = { areaLector = it })
        if (ajustesAbiertos) AjustesLector(alCerrar = { ajustesAbiertos = false; enfoque.requestFocus() })
        // The brake at work: said once, at the top, with the time left (instead of only each page's error)
        AnimatedVisibility(pausa != null, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopCenter).padding(top = 72.dp)) {
            AvisoPausa(pausa ?: 0, alOtraFuente = { bloques.getOrNull(actual.first)?.let { otraFuente = it.capitulo } })
        }
        if (atajos) AyudaAtajos { atajos = false; enfoque.requestFocus() }
    }
}

/** Middle-click scroll (Kaori 1): no movement this close to where it was clicked; past it, px/s per px away. */
private val ZONA_AUTODESPLAZAMIENTO = 12.dp
private const val VELOCIDAD_AUTODESPLAZAMIENTO = 4f

/** The reader's background (also around what a capture doesn't cover). */
const val FONDO_LECTOR = 0xFF0B0A0E

@Composable
private fun BarraLector(
    titulo: String, capitulo: String, pagina: String, webtoon: Boolean, modo: String, auto: Boolean, pantallaCompleta: Boolean,
    alVolver: () -> Unit, alAnterior: () -> Unit, alSiguiente: () -> Unit, alModo: () -> Unit, alAuto: () -> Unit,
    alPantallaCompleta: () -> Unit, alCapturar: () -> Unit, alTitulo: () -> Unit, alAjustes: () -> Unit, velocidad: Int,
    alAtajos: () -> Unit, tactil: Boolean = false, estrecha: Boolean = false, alCapitulos: () -> Unit = {},
) {
    val cabecera = @Composable { m: Modifier ->
        Row(m, verticalAlignment = Alignment.CenterVertically) {
            ConAyuda("Volver (Esc)") { IconButton(onClick = alVolver) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver (Esc)") } }
            Column(Modifier.weight(1f).padding(start = 6.dp)) {
                // The series' name goes to its page, as in Kaori 1
                Text(titulo, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clip(RoundedCornerShape(4.dp)).clickable(onClick = alTitulo).pointerHoverIcon(PointerIcon.Hand))
                Text(listOf(capitulo, pagina).filter { it.isNotEmpty() }.joinToString(" · "), style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (auto) Text(if (estrecha) "$velocidad px/s" else "Lectura automática · $velocidad px/s (↑ ↓)",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
    }
    val fondo = Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.72f)).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
        .padding(horizontal = 10.dp, vertical = 6.dp)
    // A phone upright: the name on one line, the buttons spread along a second one
    if (estrecha) Column(fondo) {
        cabecera(Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            BotonesLector(webtoon, modo, auto, pantallaCompleta, alAnterior, alSiguiente, alModo, alAuto, alPantallaCompleta, alCapturar, alAjustes, alAtajos, tactil, alCapitulos)
        }
    } else Row(fondo, verticalAlignment = Alignment.CenterVertically) {
        cabecera(Modifier.weight(1f))
        BotonesLector(webtoon, modo, auto, pantallaCompleta, alAnterior, alSiguiente, alModo, alAuto, alPantallaCompleta, alCapturar, alAjustes, alAtajos, tactil, alCapitulos)
    }
}

@Composable
private fun BotonesLector(
    webtoon: Boolean, modo: String, auto: Boolean, pantallaCompleta: Boolean, alAnterior: () -> Unit, alSiguiente: () -> Unit,
    alModo: () -> Unit, alAuto: () -> Unit, alPantallaCompleta: () -> Unit, alCapturar: () -> Unit, alAjustes: () -> Unit,
    alAtajos: () -> Unit, tactil: Boolean, alCapitulos: () -> Unit,
) {
        // Touch has no left edge to rest the pointer on: the chapter list has its button
        if (tactil) IconButton(onClick = alCapitulos) { Icon(Icons.AutoMirrored.Filled.List, "Capítulos") }
        ConAyuda("Capítulo anterior") { IconButton(onClick = alAnterior) { Icon(Icons.Default.SkipPrevious, "Capítulo anterior") } }
        ConAyuda("Capítulo siguiente") { IconButton(onClick = alSiguiente) { Icon(Icons.Default.SkipNext, "Capítulo siguiente") } }
        if (webtoon) ConAyuda("Lectura automática (A)") { IconButton(onClick = alAuto) { Icon(if (auto) Icons.Default.Pause else Icons.Default.PlayArrow, "Lectura automática (A)") } }
        ConAyuda("Guardar una viñeta en la Galería (C)") { IconButton(onClick = alCapturar) { Icon(Icons.Outlined.PhotoCamera, "Guardar una viñeta en la Galería (C)") } }
        // The mode it changes to: strip → one page → two pages → strip
        val siguiente = SIGUIENTE_MODO[modo] ?: "webtoon"
        ConAyuda("Cambiar a: ${NOMBRE_MODO[siguiente]}") { IconButton(onClick = alModo) {
            Icon(when (siguiente) { "pagina" -> Icons.Outlined.Description; "doble" -> Icons.AutoMirrored.Outlined.MenuBook; else -> Icons.Outlined.ViewDay },
                "Cambiar a: ${NOMBRE_MODO[siguiente]}")
        } }
        if (!tactil) ConAyuda("Atajos de teclado (?)") { IconButton(onClick = alAtajos) { Icon(Icons.Outlined.Keyboard, "Atajos de teclado (?)") } }
        ConAyuda("Ajustes del lector") { IconButton(onClick = alAjustes) { Icon(Icons.Default.Settings, "Ajustes del lector") } }
        if (!tactil) ConAyuda("Pantalla completa (F11)") { IconButton(onClick = alPantallaCompleta) { Icon(if (pantallaCompleta) Icons.Default.FullscreenExit else Icons.Default.Fullscreen, "Pantalla completa (F11)") } }
}

@Composable
private fun TiraWebtoon(
    elementos: List<Elemento>, bloques: List<Bloque>, lista: LazyListState, cargador: CargadorPaginas,
    ordenados: List<Capitulo>, zonas: ZonasCaptura, fraccion: Double, alDobleClic: () -> Unit, alToque: () -> Unit = {}, alReintentar: (Bloque) -> Unit,
    alOtraFuente: (Capitulo) -> Unit, alNavegador: ((Capitulo) -> Unit)? = null,
) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        // The strip's share of the window (Kaori 1: 40% × its width setting)
        val anchoDp = maxWidth * fraccion.toFloat()
        val anchoReal = with(LocalDensity.current) { anchoDp.roundToPx() }
        // Decoded in steps of 128 px: zooming with the wheel doesn't decode every page again at each notch
        val anchoPx = (anchoReal + 127) / 128 * 128
        // The next pages decoded before they reach the screen (the list only draws what's visible): with the chapter
        // already fetched, a page is ready by the time you scroll to it
        val elementosVivos by rememberUpdatedState(elementos)
        val pidiendo = remember { mutableSetOf<String>() }
        LaunchedEffect(lista, anchoPx) {
            snapshotFlow { lista.firstVisibleItemIndex to (lista.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) to elementosVivos.size }
                .distinctUntilChanged().collect { (indices, _) ->
                val (primero, ultimo) = indices
                // And a couple above, for scrolling back up
                val abajo = elementosVivos.drop(ultimo + 1).filterIsInstance<Elemento.Pagina>().take(PAGINAS_ADELANTE)
                val arriba = elementosVivos.take(primero).asReversed().filterIsInstance<Elemento.Pagina>().take(PAGINAS_ATRAS)
                (abajo + arriba).forEach { p ->
                    if (pidiendo.add(p.url)) launch { try { runCatching { cargador.cargar(p.url, anchoPx) } } finally { pidiendo.remove(p.url) } }
                }
            }
        }
        // The top item changing height while it runs above the screen (a page whose size wasn't known yet): what's on
        // screen keeps its place, instead of the strip jumping by the difference
        LaunchedEffect(lista) {
            var antes: Pair<Any, Int>? = null
            snapshotFlow { lista.layoutInfo.visibleItemsInfo.firstOrNull()?.let { it.key to it.size } }.collect { ahora ->
                val previo = antes
                antes = ahora
                if (ahora == null || previo == null || previo.first != ahora.first || previo.second == ahora.second) return@collect
                val desplazamiento = lista.firstVisibleItemScrollOffset
                if (desplazamiento > 0) lista.requestScrollToItem(lista.firstVisibleItemIndex, (desplazamiento + ahora.second - previo.second).coerceAtLeast(0))
            }
        }
        // Wider or narrower, the same place stays on screen (the pages grow or shrink around it)
        var anchoAnterior by remember { mutableIntStateOf(anchoReal) }
        LaunchedEffect(anchoReal) {
            if (anchoAnterior == anchoReal) return@LaunchedEffect
            val proporcion = anchoReal.toFloat() / anchoAnterior
            anchoAnterior = anchoReal
            lista.scrollToItem(lista.firstVisibleItemIndex, (lista.firstVisibleItemScrollOffset * proporcion).roundToInt())
        }
        LazyColumn(state = lista, modifier = Modifier.width(anchoDp).fillMaxHeight().arrastrable(lista)
            .pointerInput(Unit) { detectTapGestures(onTap = { alToque() }, onDoubleTap = { alDobleClic() }) }) {
            items(elementos.size, key = { i -> claveDe(elementos[i]) }) { i ->
                when (val e = elementos[i]) {
                    is Elemento.Pagina -> ImagenPagina(e.url, anchoPx, cargador, zonas, e.capitulo, e.indice + 1, Modifier.fillMaxWidth(),
                        alOtraFuente = { alOtraFuente(e.capitulo) })
                    is Elemento.Transicion -> {
                        val anterior = e.anterior
                        Column(Modifier.fillMaxWidth().padding(vertical = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Terminaste ${anterior.nombre}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Sigue: ${e.siguiente.nombre}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                    }
                    is Elemento.Estado -> {
                        val b = e.de
                        // A phone: clear of the reader's bar (two rows) that sits over the top
                        if (b.error != null) Aviso("No se pudo cargar el capítulo", b.error, "Reintentar", { alReintentar(b) },
                            Modifier.fillMaxWidth().padding(top = if (LocalEstrecha.current) 110.dp else 0.dp),
                            secundaria = "Leer en otra fuente", alSecundaria = { alOtraFuente(b.capitulo) },
                            tercera = alNavegador?.let { "Abrir en el navegador" }, alTercera = { alNavegador?.invoke(b.capitulo) })
                        else Cargando("Cargando ${b.capitulo.nombre}…", Modifier.fillMaxWidth().height(400.dp))
                    }
                }
            }
            item {
                val ultimo = bloques.lastOrNull()?.capitulo
                val hayMas = ultimo != null && ordenados.lastOrNull()?.id != ultimo.id
                Text(if (hayMas) "" else "Has llegado al último capítulo disponible.", textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth().padding(48.dp))
            }
        }
    }
}

/** A page's strips one under the other; each tells capture mode which part of the original it shows. */
@Composable
private fun Tiras(p: PaginaDecodificada, url: String, zonas: ZonasCaptura, capitulo: Capitulo, pagina: Int, ancho: Modifier) {
    val escala = p.ancho.toFloat() / p.anchoOriginal  // decoded px per original px
    var y = 0
    p.tiras.forEachIndexed { k, t ->
        val origen = Rect(0f, y / escala, p.anchoOriginal.toFloat(), (y + t.height) / escala)
        Image(t, null, contentScale = ContentScale.FillWidth, modifier = ancho.aspectRatio(t.width.toFloat() / t.height)
            .zonaCaptura(zonas, "$url#$k", url, origen, capitulo, pagina))
        y += t.height
    }
}

/** One page, decoded at the width shown and drawn strip by strip. */
@Composable
private fun ImagenPagina(url: String, anchoPx: Int, cargador: CargadorPaginas, zonas: ZonasCaptura, capitulo: Capitulo, numero: Int, modifier: Modifier,
                         alOtraFuente: (() -> Unit)? = null) {
    var pagina by remember(url, anchoPx) { mutableStateOf<PaginaDecodificada?>(null) }
    var error by remember(url, anchoPx) { mutableStateOf<String?>(null) }
    var intento by remember(url) { mutableIntStateOf(0) }
    // A page that failed during the brake's pause tries again when it ends
    val reanudacion = if (error != null) cargador.reanudaciones else -1
    LaunchedEffect(url, anchoPx, intento, reanudacion) {
        error = null
        try {
            pagina = cargador.cargar(url, anchoPx)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "No se pudo cargar la página"
        }
    }
    val p = pagina
    if (p != null) {
        Column(modifier) { Tiras(p, url, zonas, capitulo, numero, Modifier.fillMaxWidth()) }
    } else {
        Box(modifier.aspectRatio(cargador.proporcion(url) ?: 0.66f), contentAlignment = Alignment.Center) {
            if (error != null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(error!!, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(16.dp))
                    Button(onClick = { intento++ }) { Text("Reintentar") }
                    if (alOtraFuente != null) TextButton(onClick = alOtraFuente) { Text("Leer en otra fuente") }
                }
            } else CircularProgressIndicator()
        }
    }
}

/** Page mode: one page (or two side by side) fitted to the window; clicking the left third goes back, the rest forward. */
@Composable
private fun PaginaSuelta(b: Bloque, indice: Int, cargador: CargadorPaginas, zonas: ZonasCaptura, zoom: ZoomPagina, doble: Boolean, rtl: Boolean, alPulsar: (Boolean) -> Unit, alCentro: (() -> Unit)? = null, alReintentar: () -> Unit, alOtraFuente: (Capitulo) -> Unit, alNavegador: ((Capitulo) -> Unit)? = null) {
    val urls = b.urls
    when {
        b.error != null -> Aviso("No se pudo cargar el capítulo", b.error, "Reintentar", alReintentar,
            Modifier.fillMaxSize().padding(top = if (LocalEstrecha.current) 110.dp else 0.dp),
            secundaria = "Leer en otra fuente", alSecundaria = { alOtraFuente(b.capitulo) },
            tercera = alNavegador?.let { "Abrir en el navegador" }, alTercera = { alNavegador?.invoke(b.capitulo) })
        urls == null -> Cargando("Cargando ${b.capitulo.nombre}…")
        else -> BoxWithConstraints(Modifier.fillMaxSize()
            .onSizeChanged { zoom.tamano = it.toSize() }
            // Zoomed: drag to move around the page (the clicks that turn pages still work)
            .then(if (LocalTactil.current) Modifier.pointerInput(Unit) {
                // Fingers: pinch to zoom (towards the fingers), drag a zoomed page
                detectTransformGestures { centro, mover, factor, _ -> zoom.zoom(factor, centro); if (zoom.escala > 1f) zoom.mover(mover) }
            } else Modifier.pointerInput(zoom.escala > 1f) { if (zoom.escala > 1f) detectDragGestures { cambio, d -> cambio.consume(); zoom.mover(d) } })) {
            val anchoFijo = with(LocalDensity.current) { minOf(maxWidth, 1600.dp).roundToPx() }
            // Zoomed in, decoded wider (in steps) so it stays sharp
            val anchoPx = if (zoom.escala <= 1f) anchoFijo else ((anchoFijo * minOf(zoom.escala, 2.5f)).toInt() + 255) / 256 * 256
            val tercio = maxWidth / 3
            val numero = (if (doble) indice - indice % 2 else indice).coerceIn(0, urls.size - 1)
            val url = urls[numero]
            if (doble) {
                // Two pages, meeting in the middle; right to left (manga) puts the first one on the right
                val pares = listOfNotNull(numero, (numero + 1).takeIf { it < urls.size })
                val enPantalla = if (rtl) pares.reversed() else pares
                LaunchedEffect(numero) { for (s in 2..3) urls.getOrNull(numero + s)?.let { runCatching { cargador.cargar(it, anchoPx / 2) } } }
                Row(Modifier.fillMaxSize().graphicsLayer {
                    scaleX = zoom.escala; scaleY = zoom.escala
                    translationX = zoom.desplazamiento.x; translationY = zoom.desplazamiento.y
                }) {
                    enPantalla.forEachIndexed { k, i ->
                        val lado = when { enPantalla.size == 1 -> Alignment.Center; k == 0 -> Alignment.CenterEnd; else -> Alignment.CenterStart }
                        MediaPagina(urls[i], anchoPx / 2, cargador, zonas, b.capitulo, i, lado, Modifier.weight(1f).fillMaxHeight())
                    }
                }
            } else {
            var pagina by remember(url) { mutableStateOf<PaginaDecodificada?>(null) }
            LaunchedEffect(url, anchoPx) { runCatching { cargador.cargar(url, anchoPx) }.getOrNull()?.let { pagina = it } }
            // The next two pages in the background, so turning the page is instant
            LaunchedEffect(url) { for (s in 1..2) urls.getOrNull(indice + s)?.let { runCatching { cargador.cargar(it, anchoFijo) } } }
            val p = pagina
            if (p == null) Cargando() else if (p.tiras.size == 1) {
                Image(p.tiras[0], null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()
                    .graphicsLayer {
                        scaleX = zoom.escala; scaleY = zoom.escala
                        translationX = zoom.desplazamiento.x; translationY = zoom.desplazamiento.y
                    }
                    .zonaCaptura(zonas, "$url#0", url, Rect(0f, 0f, p.anchoOriginal.toFloat(), p.altoOriginal.toFloat()), b.capitulo, numero + 1, ajustar = true))
            } else {
                // A very tall page in page mode: scroll inside it; zooming widens it (up to the window's width)
                val alto = rememberScrollState()
                Column(Modifier.fillMaxSize().verticalScroll(alto).arrastrable(alto), horizontalAlignment = Alignment.CenterHorizontally) {
                    Tiras(p, url, zonas, b.capitulo, numero + 1, Modifier.widthIn(max = 900.dp * zoom.escala).fillMaxWidth())
                }
            }
            }
            // Zoomed, a double click goes back to the whole page (a single click then waits for it, as in Kaori 1);
            // not zoomed, a click turns the page at once
            val toque = remember { MutableInteractionSource() }
            fun pulsar(izquierda: Boolean): Modifier =
                if (zoom.escala > 1f) Modifier.combinedClickable(toque, null, onDoubleClick = { zoom.reiniciar() }) { alPulsar(izquierda) }
                else Modifier.clickable(toque, null) { alPulsar(izquierda) }
            Row(Modifier.fillMaxSize()) {
                Spacer(Modifier.width(tercio).fillMaxHeight().then(pulsar(true)))
                // Touch: the middle shows or hides the bar, the right third turns forward
                if (alCentro != null) {
                    Spacer(Modifier.width(tercio).fillMaxHeight().clickable(toque, null, onClick = alCentro))
                    Spacer(Modifier.weight(1f).fillMaxHeight().then(pulsar(false)))
                } else Spacer(Modifier.weight(1f).fillMaxHeight().then(pulsar(false)))
            }
            // Touch: the three zones shown for a moment on opening, so the middle (the menu) isn't a secret
            if (alCentro != null) GuiaZonas(rtl)
        }
    }
}

/** Page mode on a phone: «Anterior · Menú · Siguiente» over the page for a couple of seconds, once per opening. */
@Composable
private fun GuiaZonas(rtl: Boolean) {
    var visible by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { delay(2_600); visible = false }
    AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut(tween(500))) {
        Row(Modifier.fillMaxSize()) {
            listOf(if (rtl) "Siguiente" else "Anterior", "Menú", if (rtl) "Anterior" else "Siguiente").forEachIndexed { i, texto ->
                Box(Modifier.weight(1f).fillMaxHeight()
                    .background(if (i == 1) MaterialTheme.colorScheme.primary.copy(alpha = 0.28f) else Color.Black.copy(alpha = 0.42f))
                    .border(0.5.dp, Color.White.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
                    Text(texto, color = Color.White, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

/** One of the two pages of a spread, as big as fits in its half and against the other one. */
@Composable
private fun MediaPagina(url: String, anchoPx: Int, cargador: CargadorPaginas, zonas: ZonasCaptura, capitulo: Capitulo, indice: Int, lado: Alignment, modifier: Modifier) {
    var pagina by remember(url) { mutableStateOf<PaginaDecodificada?>(null) }
    LaunchedEffect(url, anchoPx) { runCatching { cargador.cargar(url, anchoPx) }.getOrNull()?.let { pagina = it } }
    Box(modifier, contentAlignment = lado) {
        val p = pagina
        if (p == null) CircularProgressIndicator() else {
            // The box takes the page's own shape (its first strip), so capture mode knows exactly where it is
            val tira = p.tiras[0]
            Image(tira, null, contentScale = ContentScale.Fit, modifier = Modifier
                .aspectRatio(tira.width.toFloat() / tira.height, matchHeightConstraintsFirst = true)
                .zonaCaptura(zonas, "$url#0", url, Rect(0f, 0f, p.anchoOriginal.toFloat(), p.altoOriginal.toFloat() * tira.height / p.alto),
                    capitulo, indice + 1, ajustar = true))
        }
    }
}

internal expect fun System_actual(): Long


/** The reader's modes, as the bar's button goes through them, and their names. */
internal val SIGUIENTE_MODO = mapOf("webtoon" to "pagina", "pagina" to "doble", "doble" to "webtoon")
internal val NOMBRE_MODO = mapOf("webtoon" to "tira (webtoon)", "pagina" to "una página", "doble" to "doble página")

/** The open reader's previous / next chapter (-1 / 1), for the self-test script (Guion's "capitulo"). */
var capituloDePrueba: ((Int) -> Unit)? = null

/** The reader's bar shows while the pointer is this close to the top, and hides this long after it leaves. */
private val ZONA_BARRA = 72.dp
private const val ESPERA_BARRA_MS = 1200L

/** Scrolls the open strip by that many px (negative: up), for the self-test script (Guion's "desplazar"). */
var desplazarDePrueba: ((Float) -> Unit)? = null

/** Where the open reader is (chapter, page, item), for the self-test script (Guion's "posicion"). */
var posicionDePrueba: (() -> String)? = null

/** Opens «Leer en otra fuente» for the chapter being read, for the self-test script (Guion's "otraFuente"). */
var otraFuenteDePrueba: (() -> Unit)? = null

/** Opens / closes the shortcuts' help, and starts the brake's pause for n seconds (Guion's "atajos", "pausaFreno n"). */
var atajosDePrueba: (() -> Unit)? = null
var pausaDePrueba: ((Long) -> Unit)? = null

/** Pages decoded ahead of the screen in the strip, and pages fetched ahead of the chapters next to the one read. */
private const val PAGINAS_ADELANTE = 4
private const val PAGINAS_ATRAS = 2
private const val PRECARGA_VECINOS = 4

/** An element's key in the strip: the same page keeps it whatever is added before it. */
private fun claveDe(e: Elemento): String = when (e) {
    is Elemento.Pagina -> "p${e.capitulo.id}-${e.indice}"
    is Elemento.Transicion -> "t${e.siguiente.id}"
    is Elemento.Estado -> "e${e.de.capitulo.id}"
}

/** The brake's notice over the reader: why pages stopped, when they go on, and the way out. */
@Composable
private fun AvisoPausa(segundos: Long, alOtraFuente: () -> Unit) {
    Row(
        Modifier.background(Color(0xF22A2233), RoundedCornerShape(12.dp)).border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
            .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.widthIn(max = 460.dp).fillMaxWidth()) {
            Text("El sitio pidió una pausa", fontWeight = FontWeight.SemiBold)
            Text("Respondió con su verificación anti-bots. Para no empeorarlo, Kaori sigue pidiendo páginas en $segundos s, sola.",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(onClick = alOtraFuente) { Text("Leer en otra fuente") }
    }
}
