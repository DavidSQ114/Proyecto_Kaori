package kaori.ui

import kaori.nucleo.lecturas.EntradaHistorial
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.background
import kaori.ui.comun.ConAyuda
import kaori.ui.comun.LocalEstrecha
import kaori.ui.comun.LocalBaja
import kaori.ui.comun.LocalTactil
import kaori.ui.comun.esTactil
import kaori.ui.comun.tecladoVisible
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.zIndex
import kaori.app.PANTALLAS_AMBIENTE
import kaori.app.ambiente
import kaori.app.clasico
import kaori.app.pedidoDe
import kaori.ui.pantallas.PantallaTitulo
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.size.Size
import okio.Path.Companion.toPath
import kaori.app.EstadoServidor
import kaori.app.Kaori
import kaori.app.Navegacion
import kaori.app.Pantalla
import kaori.app.EstadoActualizacion
import kaori.app.Seccion
import kaori.nucleo.modelos.Manga
import kaori.ui.lector.Lector
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import kaori.ui.pantallas.PantallaApariencia
import kaori.ui.pantallas.PantallaAutor
import kaori.ui.pantallas.PantallaBiblioteca
import kaori.ui.pantallas.PantallaBusqueda
import kaori.ui.pantallas.PantallaCapturasDeSerie
import kaori.ui.pantallas.PantallaComparar
import kaori.ui.pantallas.PantallaSaludFuentes
import kaori.ui.pantallas.PantallaExtensiones
import kaori.ui.pantallas.PantallaGaleria
import kaori.ui.pantallas.PantallaCalendario
import kaori.ui.pantallas.PantallaDescargas
import kaori.ui.pantallas.PantallaExplorar
import kaori.ui.pantallas.PantallaFichaAniList
import kaori.ui.pantallas.PantallaFuente
import kaori.ui.pantallas.PantallaInicio
import kaori.ui.pantallas.PantallaParaTi
import kaori.ui.pantallas.PantallaRanking
import kaori.ui.pantallas.PantallaSerie
import kaori.ui.pantallas.PantallaTusLecturas

val LocalKaori = staticCompositionLocalOf<Kaori> { error("Kaori no está listo") }
val LocalNavegacion = staticCompositionLocalOf<Navegacion> { error("Sin navegación") }
val LocalAvisos = staticCompositionLocalOf<SnackbarHostState> { error("Sin avisos") }

/** What only the window can do (full screen), given by the platform. */
interface ControlVentana {
    val pantallaCompleta: Boolean
    fun ponerPantallaCompleta(si: Boolean)
}
val LocalVentana = staticCompositionLocalOf<ControlVentana?> { null }

/** Whether this series' cover is blurred (Apariencia › Contenido +18 › Difuminar); it redraws when its genres arrive. */
@Composable
fun difuminada(m: Manga): Boolean {
    val kaori = LocalKaori.current
    val ajustes by kaori.ajustes.valores.collectAsState()
    if (ajustes.contenidoAdulto != "difuminar") return false
    val version by kaori.filtro.version.collectAsState()
    return remember(m, version) { kaori.esAdulta(m) }
}

/**
 * Which series of the user's own lists are left out (+18 set to «Ocultar»: Kaori.ocultaEnListas), by id and title.
 * It recomputes when the setting, the marks, the series' info or their genres change.
 */
@Composable
fun rememberOcultaEnListas(): (Int, String) -> Boolean {
    val kaori = LocalKaori.current
    val ajustes by kaori.ajustes.valores.collectAsState()
    val info by kaori.infoMangas.collectAsState()
    val fallo by kaori.infoFallo.collectAsState()
    val version by kaori.filtro.version.collectAsState()
    val ocultar = ajustes.contenidoAdulto == "ocultar"
    return remember(ocultar, info, fallo, version, ajustes.marcasAdulto, ajustes.clasesFuente) {
        val vistos = HashMap<Int, Boolean>()
        val oculta: (Int, String) -> Boolean = { id, titulo -> ocultar && vistos.getOrPut(id) { kaori.ocultaEnListas(id, titulo) } }
        oculta
    }
}

/** Tus Lecturas as it is on view: without the +18 series when they are hidden (newest first, as the history). */
@Composable
fun historialVisible(): List<EntradaHistorial> {
    val kaori = LocalKaori.current
    val historial by kaori.historial.lista.collectAsState()
    val oculta = rememberOcultaEnListas()
    return remember(historial, oculta) { historial.filterNot { oculta(it.mangaId, it.titulo) } }
}

/** New chapters of the series in Tus Lecturas that are on view (the counts by Tus Lecturas). */
@Composable
fun capitulosNuevosVisibles(): Int = historialVisible().sumOf { it.capitulosNuevos }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Raiz(kaori: Kaori,ventana: ControlVentana?, navegacion: Navegacion = remember { Navegacion(Seccion.de(kaori.ajustes.actuales.seccion)) }) {
    val ajustes by kaori.ajustes.valores.collectAsState()
    val avisos = remember { SnackbarHostState() }
    LaunchedEffect(navegacion.seccion) { kaori.ajustes.cambiar { it.copy(seccion = navegacion.seccion.clave) } }
    LaunchedEffect(Unit) { kaori.avisos.collect { avisos.showSnackbar(it, withDismissAction = true) } }
    val clasico = ajustes.clasico
    val enTitulo = !clasico && navegacion.seccion == Seccion.INICIO && navegacion.actual == null
    // Which mood this screen takes (Apariencia › Ambiente)
    val claveAmbiente = when {
        navegacion.lectura != null -> "lector"
        enTitulo -> "titulo"
        navegacion.seccion == Seccion.GALERIA -> "galeria"
        navegacion.seccion == Seccion.CALENDARIO -> "calendario"
        else -> "resto"
    }
    val ambiente = ajustes.ambiente(claveAmbiente)
    // The music follows the settings and the screen
    LaunchedEffect(ajustes.musica, ajustes.volumenMusica, ajustes.musicaAleatoria) {
        kaori.musica?.configurar(ajustes.musica, ajustes.volumenMusica, ajustes.musicaAleatoria)
    }
    LaunchedEffect(ambiente.musica, ambiente.pista) { kaori.musica?.pedir(pedidoDe(ambiente)) }
    // AniList's illustration of what you read lately, for the screens set to «la de la serie»
    val historial by kaori.historial.lista.collectAsState()
    var ilustracion by remember { mutableStateOf<IlustracionSerie?>(null) }
    val quiereSerie = ajustes.ambientes.values.any { it.fondo == "serie" } || PANTALLAS_AMBIENTE.any { ajustes.ambiente(it.first).fondo == "serie" }
    // Once the server answers: before that the series' genres (+18 or not) can't be known
    val listo = kaori.estadoServidor.collectAsState().value == EstadoServidor.Listo
    LaunchedEffect(historial.firstOrNull()?.mangaId, ajustes.contenidoAdulto, quiereSerie, listo) {
        if (quiereSerie && listo) ilustracion = runCatching { ilustracionReciente(kaori) }.getOrNull()
            .also { println("[titulo] ilustración: ${it?.let { i -> "${i.titulo} (${if (i.ancha) "AniList" else "portada"})" } ?: "ninguna"}") }
    }
    var intro by remember { mutableStateOf(ajustes.introLogo) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
    val ventanaEstrecha = maxWidth < 600.dp
    CompositionLocalProvider(LocalKaori provides kaori, LocalNavegacion provides navegacion, LocalAvisos provides avisos, LocalVentana provides ventana,
        LocalEstrecha provides ventanaEstrecha, LocalBaja provides (maxHeight < 520.dp), LocalTactil provides esTactil) {
        TemaKaori(ajustes.acento, ajustes.colorPaneles, (ambiente.opacidad ?: ajustes.opacidadPaneles).toFloat()) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                // The screen's background (the user's image by default), darkened so text stays readable
                val serie = ilustracion
                val (imagen, estrecha) = when (ambiente.fondo) {
                    "ninguno" -> null to false
                    "propio" -> (ambiente.fondoPropio ?: ajustes.fondo) to false
                    "serie" -> if (serie != null && (serie.ancha || ajustes.fondo == null)) serie.url to !serie.ancha else ajustes.fondo to false
                    else -> ajustes.fondo to false
                }
                // The series' illustration is blurred only when it's +18 and set to blur; «Desenfocar» is for the user's own image
                val deSerie = serie != null && imagen == serie.url
                FondoAmbiente(imagen, if (deSerie) serie!!.difuminar else ajustes.desenfocarFondo,
                    ajustes.oscurecerFondo.toFloat(), vivo = enTitulo, estrecha = estrecha, tira = deSerie && serie!!.ancha)
                val servidor by kaori.estadoServidor.collectAsState()
                // A phone draws under its status and navigation bars: the screens keep clear of them (the PC has none)
                Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                if (servidor != EstadoServidor.Listo) PantallaArranque(servidor) { kaori.reintentarServidor() }
                else if (clasico) {
                    Row(Modifier.fillMaxSize()) {
                        BarraLateral(navegacion)
                        Box(Modifier.weight(1f).fillMaxHeight()) { Contenido(navegacion, animar = false) }
                    }
                } else {
                    Crossfade(enTitulo, animationSpec = tween(350), label = "titulo") { titulo ->
                        if (titulo) PantallaTitulo()
                        else if (ventanaEstrecha) Column(Modifier.fillMaxSize()) {
                            // A phone upright: the sections along the bottom, where the thumb is
                            Box(Modifier.weight(1f).fillMaxWidth()) { Contenido(navegacion, animar = true) }
                            // Out of the way while the keyboard is up
                            if (!tecladoVisible()) BarraInferior(navegacion)
                        }
                        else Box(Modifier.fillMaxSize()) {
                            Box(Modifier.fillMaxSize().padding(start = ANCHO_BARRA_ICONOS)) { Contenido(navegacion, animar = true) }
                            BarraIconos(navegacion, Modifier.zIndex(1f))
                        }
                    }
                }
                }
                if (ambiente.petalos && navegacion.lectura == null) Petalos()
                if (servidor == EstadoServidor.Listo) navegacion.lectura?.let { androidx.compose.runtime.key(it) { Lector(it) } }
                SnackbarHost(avisos, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(24.dp))
                if (intro) IntroLogo { intro = false }
            }
        }
    }
    }
}

/** The key of the screen being composed (see [recordar]). */
val LocalClavePantalla = staticCompositionLocalOf { "" }

/**
 * What a screen keeps while you visit other sections (Kaori 1 keeps every section alive): created the first
 * time, given back when you return, forgotten when you leave the screen with Volver. For loaded lists; scroll
 * positions are kept on their own.
 */
@Composable
fun <T : Any> recordar(nombre: String, crear: () -> T): T {
    val navegacion = LocalNavegacion.current
    val clave = LocalClavePantalla.current + "#" + nombre
    return remember(clave) { navegacion.guardado(clave, crear) }
}

/** A screen as navigation had it when it was shown (the leaving one keeps its own while it fades out). */
private data class Vista(val clave: String, val seccion: Seccion, val pantalla: Pantalla?)

@Composable
private fun Contenido(navegacion: Navegacion, animar: Boolean) {
    val guardados = rememberSaveableStateHolder()
    remember(navegacion) { navegacion.alOlvidar = { guardados.removeState(it) } }
    val vista = Vista(navegacion.claveActual, navegacion.seccion, navegacion.actual)
    if (!animar) { MostrarPantalla(vista, guardados); return }
    // The new look: each screen fades in rising a little, the old one fades out
    AnimatedContent(vista, contentKey = { it.clave }, label = "pantallas", transitionSpec = {
        (fadeIn(tween(260, delayMillis = 60)) + slideInVertically(tween(300)) { it / 40 }) togetherWith fadeOut(tween(160))
    }) { v -> MostrarPantalla(v, guardados) }
}

@Composable
private fun MostrarPantalla(v: Vista, guardados: androidx.compose.runtime.saveable.SaveableStateHolder) {
    guardados.SaveableStateProvider(v.clave) {
        CompositionLocalProvider(LocalClavePantalla provides v.clave) {
            when (val p = v.pantalla) {
                null -> when (v.seccion) {
                    Seccion.INICIO -> PantallaInicio()
                    Seccion.DESCUBRIR -> PantallaInicio("Descubrir")
                    Seccion.TUS_LECTURAS -> PantallaTusLecturas()
                    Seccion.CALENDARIO -> PantallaCalendario()
                    Seccion.PARA_TI -> PantallaParaTi()
                    Seccion.GALERIA -> PantallaGaleria()
                    Seccion.RANKING -> PantallaRanking()
                    Seccion.BIBLIOTECA -> PantallaBiblioteca()
                    Seccion.EXPLORAR -> PantallaExplorar()
                    Seccion.BUSCAR -> PantallaBusqueda(null)
                    Seccion.DESCARGAS -> PantallaDescargas()
                }
                is Pantalla.Serie -> PantallaSerie(p.mangaId)
                is Pantalla.DeFuente -> PantallaFuente(p.fuente)
                is Pantalla.Busqueda -> PantallaBusqueda(p)
                is Pantalla.Apariencia -> PantallaApariencia()
                is Pantalla.FichaAniList -> PantallaFichaAniList(p.entrada)
                is Pantalla.Autor -> PantallaAutor(p)
                is Pantalla.CapturasDeSerie -> PantallaCapturasDeSerie(p)
                is Pantalla.Comparar -> PantallaComparar(p)
                is Pantalla.SaludFuentes -> PantallaSaludFuentes()
                is Pantalla.Extensiones -> PantallaExtensiones()
            }
        }
    }
}

/** While the server starts (Kaori 1's splash: «Iniciando el servidor…»), or why it couldn't. */
@Composable
private fun PantallaArranque(estado: EstadoServidor, alReintentar: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Kaori", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
            Text(" 2", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(28.dp))
        when (estado) {
            is EstadoServidor.Arrancando -> {
                CircularProgressIndicator()
                Text(estado.texto, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 16.dp))
                Text("La primera vez tarda un poco más", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            }
            is EstadoServidor.Fallo -> {
                Text("No se pudo iniciar Kaori", style = MaterialTheme.typography.titleLarge)
                Text(estado.texto, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 8.dp).widthIn(max = 620.dp))
                Button(onClick = alReintentar, modifier = Modifier.padding(top = 18.dp)) { Text("Reintentar") }
            }
            EstadoServidor.Listo -> {}
        }
    }
}

@Composable
private fun BarraLateral(navegacion: Navegacion) {
    val kaori = LocalKaori.current
    val nuevos = capitulosNuevosVisibles()
    Column(
        Modifier.width(236.dp).fillMaxHeight().background(MaterialTheme.colorScheme.surface.copy(alpha = 0.82f)).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, top = 8.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Kaori", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(" 2", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            CampanaAvisos(navegacion)
            // A dot on the palette when an update is downloaded (Apariencia › Actualizaciones)
            val actualizacion = kaori.actualizaciones?.estado?.collectAsState()?.value
            ConAyuda("Apariencia") { IconButton(onClick = { navegacion.abrir(Pantalla.Apariencia) }) {
                BadgedBox(badge = { if (actualizacion is EstadoActualizacion.Lista) Badge() }) { Icon(Icons.Default.Palette, "Apariencia") }
            } }
        }
        for (s in Seccion.entries) {
            if (s == Seccion.DESCUBRIR) continue  // the classic Inicio is the same screen
            val elegida = s == navegacion.seccion
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                    .background(if (elegida) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else Color.Transparent)
                    .clickable { navegacion.ir(s) }.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(s.icono, null, tint = if (elegida) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                Text(s.nombre, modifier = Modifier.padding(start = 12.dp).weight(1f),
                    color = if (elegida) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                if (s == Seccion.TUS_LECTURAS && nuevos > 0) {
                    Text("$nuevos", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.primary).padding(horizontal = 6.dp, vertical = 1.dp))
                }
            }
        }
    }
}
