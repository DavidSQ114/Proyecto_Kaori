package kaori.ui.pantallas

import androidx.compose.animation.animateColorAsState
import kaori.ui.comun.LocalBaja
import kaori.ui.comun.LocalEstrecha
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import kaori.ui.comun.onPointerEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kaori.app.Lectura
import kaori.app.Pantalla
import kaori.app.Seccion
import kaori.nucleo.anilist.EntradaAniList
import kaori.nucleo.lecturas.desfaseLocalSegundos
import kaori.nucleo.red.epochMs
import kaori.ui.CampanaAvisos
import kaori.ui.LocalKaori
import kaori.ui.LocalNavegacion
import kaori.ui.MiniReproductor
import kaori.ui.capitulosNuevosVisibles
import kaori.ui.historialVisible
import kaori.ui.comun.ConAyuda
import kaori.ui.comun.Portada
import kaori.ui.sobreImagen

/** The cards the title screen can show (Apariencia › Diseño), with their names. */
val TARJETAS_TITULO = listOf("continuar" to "Continuar", "parati" to "Para ti", "ranking" to "Ranking", "hoy" to "Sale hoy",
    "buscar" to "Buscar", "novedades" to "Descubrir")

/** For the script: the title's keyboard focus moved by one key (izquierda / derecha / arriba / abajo / intro). */
internal var tituloDePrueba: ((String) -> String)? = null

private data class OpcionMenu(val nombre: String, val numero: Int = 0, val accion: () -> Unit)

/**
 * The new look's Inicio, a visual novel's title screen: the illustration fills the window, Kaori's name on top,
 * three big cards in the middle (by default: go on reading, Para ti, Ranking) and the rest as a menu along the bottom,
 * with the music's little player. Arrows and Enter move through it as a visual novel's menu.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PantallaTitulo() {
    val kaori = LocalKaori.current
    val navegacion = LocalNavegacion.current
    val ajustes by kaori.ajustes.valores.collectAsState()
    val nuevos = capitulosNuevosVisibles()

    val menu = listOf(
        OpcionMenu("Tus Lecturas", nuevos) { navegacion.ir(Seccion.TUS_LECTURAS) },
        OpcionMenu("Biblioteca") { navegacion.ir(Seccion.BIBLIOTECA) },
        OpcionMenu("Calendario") { navegacion.ir(Seccion.CALENDARIO) },
        OpcionMenu("Galería") { navegacion.ir(Seccion.GALERIA) },
        OpcionMenu("Buscar") { navegacion.ir(Seccion.BUSCAR) },
        OpcionMenu("Explorar") { navegacion.ir(Seccion.EXPLORAR) },
        OpcionMenu("Descubrir") { navegacion.ir(Seccion.DESCUBRIR) },
        OpcionMenu("Descargas") { navegacion.ir(Seccion.DESCARGAS) },
        OpcionMenu("Ajustes") { navegacion.abrir(Pantalla.Apariencia) },
    )
    val tarjetas = ajustes.tarjetasTitulo.filter { t -> TARJETAS_TITULO.any { it.first == t } }.take(3).ifEmpty { listOf("continuar", "parati", "ranking") }
    // Keyboard: -1 until a key is pressed (the pointer has its own highlight); 0..2 the cards, 3.. the menu
    var foco by remember { mutableStateOf(-1) }
    val acciones: List<() -> Unit> = tarjetas.map { accionTarjeta(it) } + menu.map { it.accion }
    fun mover(tecla: String): Boolean {
        val n = tarjetas.size
        val f = foco
        foco = when (tecla) {
            "derecha" -> if (f < 0) 0 else if (f < n) (f + 1) % n else n + (f - n + 1) % menu.size
            "izquierda" -> if (f < 0) 0 else if (f < n) (f - 1 + n) % n else n + (f - n - 1 + menu.size) % menu.size
            "abajo" -> if (f < 0) 0 else if (f < n) n + (f * menu.size / n) else f
            "arriba" -> if (f < 0) 0 else if (f >= n) ((f - n) * n / menu.size).coerceIn(0, n - 1) else f
            "intro" -> { if (f >= 0) acciones.getOrNull(f)?.invoke(); return f >= 0 }
            else -> return false
        }
        return true
    }
    tituloDePrueba = { t -> mover(t); "foco=$foco" }
    val enfoque = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { enfoque.requestFocus() } }

    Box(
        Modifier.fillMaxSize().focusRequester(enfoque).focusable().onKeyEvent { e ->
            if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
            when (e.key) {
                Key.DirectionRight -> mover("derecha")
                Key.DirectionLeft -> mover("izquierda")
                Key.DirectionDown -> mover("abajo")
                Key.DirectionUp -> mover("arriba")
                Key.Enter, Key.NumPadEnter -> mover("intro")
                else -> false
            }
        },
    ) {
        val estrecha = LocalEstrecha.current
        val baja = LocalBaja.current
        val nombre = if (estrecha || baja) MaterialTheme.typography.displaySmall else MaterialTheme.typography.displayMedium
        // A phone upright: the name on top, the cards one under another and the menu as tiles, all sliding
        if (estrecha) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text("Kaori", style = nombre.sobreImagen(), fontWeight = FontWeight.Light, letterSpacing = 3.sp)
                            Text(" 2", style = nombre.sobreImagen().copy(color = MaterialTheme.colorScheme.primary), fontWeight = FontWeight.Bold)
                            Text("  香り", style = MaterialTheme.typography.titleMedium.sobreImagen().copy(color = Color.White.copy(alpha = 0.8f)),
                                modifier = Modifier.padding(bottom = 6.dp))
                        }
                        Text(saludo() + "  ·  " + when (nuevos) { 0 -> "Al día"; 1 -> "1 capítulo nuevo"; else -> "$nuevos capítulos nuevos" },
                            style = MaterialTheme.typography.titleSmall.sobreImagen().copy(color = Color.White.copy(alpha = 0.88f)))
                    }
                    CampanaAvisos(navegacion)
                    IconButton(onClick = { navegacion.abrir(Pantalla.Apariencia) }) { Icon(Icons.Default.Palette, "Ajustes", tint = Color.White) }
                }
                Spacer(Modifier.height(8.dp))
                tarjetas.forEachIndexed { i, t -> TarjetaTitulo(t, foco == i, Modifier.fillMaxWidth(), acciones[i], alto = 150.dp) }
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
                    maxItemsInEachRow = 3) {
                    menu.forEach { o -> BaldosaMenu(o, Modifier.weight(1f)) }
                }
                MiniReproductor { abrirSalaMusica(navegacion) }
            }
            return@Box
        }
        val margen = if (baja) 20.dp else 56.dp
        // Kaori's name and a line of what's new
        Column(Modifier.align(Alignment.TopStart).padding(start = margen, top = if (baja) 14.dp else 40.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("Kaori", style = nombre.sobreImagen(), fontWeight = FontWeight.Light, letterSpacing = 4.sp)
                Text(" 2", style = nombre.sobreImagen().copy(color = MaterialTheme.colorScheme.primary), fontWeight = FontWeight.Bold)
                Text("  香り", style = MaterialTheme.typography.titleLarge.sobreImagen().copy(color = Color.White.copy(alpha = 0.8f)),
                    modifier = Modifier.padding(bottom = 10.dp))
            }
            Text(saludo() + "  ·  " + when (nuevos) { 0 -> "Al día con tus lecturas"; 1 -> "1 capítulo nuevo"; else -> "$nuevos capítulos nuevos" },
                style = MaterialTheme.typography.titleSmall.sobreImagen().copy(color = Color.White.copy(alpha = 0.88f)), modifier = Modifier.padding(top = 2.dp))
        }
        Row(Modifier.align(Alignment.TopEnd).padding(top = if (baja) 10.dp else 28.dp, end = if (baja) 16.dp else 32.dp), verticalAlignment = Alignment.CenterVertically) {
            CampanaAvisos(navegacion)
            ConAyuda("Ajustes") { IconButton(onClick = { navegacion.abrir(Pantalla.Apariencia) }) { Icon(Icons.Default.Palette, "Ajustes", tint = Color.White) } }
        }

        // The three cards
        Row(
            Modifier.align(Alignment.BottomCenter).padding(bottom = if (baja) 64.dp else 118.dp, start = margen, end = margen).widthIn(max = 1320.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(if (baja) 14.dp else 22.dp),
        ) {
            tarjetas.forEachIndexed { i, t ->
                TarjetaTitulo(t, foco == i, Modifier.weight(1f), acciones[i], alto = if (baja) 140.dp else 176.dp)
            }
        }

        // The menu along the bottom, and the music's player
        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = margen, end = if (baja) 16.dp else 32.dp, bottom = if (baja) 14.dp else 38.dp),
            verticalAlignment = Alignment.CenterVertically) {
            // On a phone on its side the words slide sideways instead of piling up
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(if (baja) 22.dp else 30.dp),
                verticalAlignment = Alignment.CenterVertically) {
                menu.forEachIndexed { i, o -> OpcionTitulo(o, foco == tarjetas.size + i) }
            }
            MiniReproductor { abrirSalaMusica(navegacion) }
        }
    }
}

/** «Buenos días / tardes / noches» by the PC's clock. */
private fun saludo(): String {
    val s = epochMs() / 1000
    val hora = ((s + desfaseLocalSegundos(s)) % 86400) / 3600
    return when (hora) { in 6..11 -> "Buenos días"; in 12..19 -> "Buenas tardes"; else -> "Buenas noches" }
}

@Composable
private fun accionTarjeta(tipo: String): () -> Unit {
    val kaori = LocalKaori.current
    val navegacion = LocalNavegacion.current
    val ultima = historialVisible().firstOrNull()
    return when (tipo) {
        "continuar" -> if (ultima != null) ({
            kaori.historial.marcarVisto(ultima.mangaId)
            navegacion.leer(Lectura(ultima.mangaId, ultima.capituloId, (ultima.pagina - 1).coerceAtLeast(0)))
        }) else ({ navegacion.ir(Seccion.BUSCAR) })
        "parati" -> ({ navegacion.ir(Seccion.PARA_TI) })
        "ranking" -> ({ navegacion.ir(Seccion.RANKING) })
        "hoy" -> ({ navegacion.ir(Seccion.CALENDARIO) })
        "novedades" -> ({ navegacion.ir(Seccion.DESCUBRIR) })
        else -> ({ navegacion.ir(Seccion.BUSCAR) })
    }
}

/** A menu word: underlined when the pointer (or the keyboard) is on it. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun OpcionTitulo(o: OpcionMenu, enfocada: Boolean) {
    var encima by remember { mutableStateOf(false) }
    val activa = encima || enfocada
    val raya by animateDpAsState(if (activa) 100.dp else 0.dp, tween(180))
    val color by animateColorAsState(if (activa) MaterialTheme.colorScheme.primary else Color.White, tween(180))
    Column(
        // As wide as its word: the underline fills that, not the row
        Modifier.width(IntrinsicSize.Max).clickable(remember { MutableInteractionSource() }, indication = null, onClick = o.accion)
            .onPointerEvent(PointerEventType.Enter) { encima = true }.onPointerEvent(PointerEventType.Exit) { encima = false },
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Text(o.nombre, style = MaterialTheme.typography.titleMedium.sobreImagen().copy(color = color), letterSpacing = 1.sp)
            if (o.numero > 0) Text(" ${if (o.numero < 100) o.numero else "99+"}", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.padding(start = 4.dp).clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.primary).padding(horizontal = 5.dp))
        }
        Box(Modifier.padding(top = 3.dp).height(2.dp).fillMaxWidth(raya.value / 100f).background(MaterialTheme.colorScheme.primary))
    }
}

/** A menu word as a glass tile, for a phone upright (thumb-sized). */
@Composable
private fun BaldosaMenu(o: OpcionMenu, modifier: Modifier) {
    val forma = RoundedCornerShape(14.dp)
    Box(
        modifier.height(54.dp).clip(forma).background(Color.Black.copy(alpha = 0.42f)).border(1.dp, Color.White.copy(alpha = 0.16f), forma)
            .clickable(onClick = o.accion).padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(o.nombre, style = MaterialTheme.typography.labelLarge.sobreImagen(), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (o.numero > 0) Text(" ${if (o.numero < 100) o.numero else "99+"}", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.padding(start = 4.dp).clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.primary).padding(horizontal = 5.dp))
        }
    }
}

/** One of the title's big cards: glass over the illustration, lifting a little under the pointer. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun TarjetaTitulo(tipo: String, enfocada: Boolean, modifier: Modifier, alPulsar: () -> Unit, alto: androidx.compose.ui.unit.Dp = 176.dp) {
    var encima by remember { mutableStateOf(false) }
    val activa = encima || enfocada
    val escala by animateFloatAsState(if (activa) 1.03f else 1f, tween(200))
    val subir by animateDpAsState(if (activa) (-6).dp else 0.dp, tween(200))
    val borde by animateColorAsState(if (activa) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.18f), tween(200))
    val forma = RoundedCornerShape(18.dp)
    Box(
        modifier.offset(y = subir).graphicsLayer { scaleX = escala; scaleY = escala }.height(alto).clip(forma)
            .background(Color.Black.copy(alpha = if (activa) 0.55f else 0.42f)).border(1.5.dp, borde, forma)
            .onPointerEvent(PointerEventType.Enter) { encima = true }.onPointerEvent(PointerEventType.Exit) { encima = false }
            .clickable(onClick = alPulsar).padding(18.dp),
    ) {
        when (tipo) {
            "continuar" -> TarjetaContinuar()
            "parati" -> TarjetaConPortadas("Para ti", "Recomendaciones", "Elegidas según lo que lees", portadasLecturas())
            "ranking" -> TarjetaRanking()
            "hoy" -> TarjetaConPortadas("Sale hoy", "Calendario", "Lo que sale hoy y esta semana", emptyList())
            "novedades" -> TarjetaConPortadas("Descubrir", "Novedades de tus fuentes", "Lo más popular y lo último de cada fuente", emptyList())
            else -> TarjetaConPortadas("Buscar", "Buscar una serie", "En todas tus fuentes a la vez", emptyList())
        }
        Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = if (activa) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.6f),
            modifier = Modifier.align(Alignment.BottomEnd).size(20.dp))
    }
}

@Composable
private fun Rotulo(texto: String) = Text(texto.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
    fontWeight = FontWeight.Bold, letterSpacing = 2.sp)

@Composable
private fun TarjetaContinuar() {
    val kaori = LocalKaori.current
    val e = historialVisible().firstOrNull()
    if (e == null) {
        TarjetaConPortadas("Continuar", "Empieza a leer", "Busca una serie y aquí la retomarás", emptyList())
        return
    }
    val difuminar = difuminadaId(e.mangaId, e.titulo)
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Portada(e.portada, e.titulo, Modifier.width(96.dp).height(140.dp), difuminar, anchoMaximo = 300)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Rotulo("Continuar")
            Text(e.titulo, style = MaterialTheme.typography.titleMedium.sobreImagen(), fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(e.capituloNombre + "  ·  pág. ${e.pagina}" + if (e.paginas > 0) " de ${e.paginas}" else "",
                style = MaterialTheme.typography.labelLarge.sobreImagen().copy(color = Color.White.copy(alpha = 0.85f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.weight(1f))
            LinearProgressIndicator(progress = { if (e.paginas > 0) (e.pagina.toFloat() / e.paginas).coerceIn(0f, 1f) else 0f },
                modifier = Modifier.fillMaxWidth(0.85f).height(5.dp).clip(RoundedCornerShape(3.dp)), trackColor = Color.White.copy(alpha = 0.2f))
        }
    }
}

/** The covers of what you read most lately (Para ti starts from them). */
@Composable
private fun portadasLecturas(): List<Triple<String?, String, Boolean>> {
    return historialVisible().take(4).map { Triple(it.portada, it.titulo, difuminadaId(it.mangaId, it.titulo)) }
}

@Composable
private fun TarjetaRanking() {
    val kaori = LocalKaori.current
    val a by kaori.ajustes.valores.collectAsState()
    var primeras by remember { mutableStateOf<List<EntradaAniList>>(emptyList()) }
    LaunchedEffect(a.rankingOrden, a.rankingTipo, a.rankingAdultoVisible, a.rankingRomance) {
        primeras = runCatching { kaori.anilist.ranking(a.rankingOrden, a.rankingTipo, 1, a.rankingAdultoVisible, a.rankingRomance).first }.getOrDefault(emptyList()).take(4)
    }
    val tipo = when (a.rankingTipo) { "manhwa" -> "Manhwa"; "manga" -> "Manga"; "manhua" -> "Manhua"; else -> "Todo" }
    val orden = when (a.rankingOrden) { "popularity" -> "Lo más popular"; "trending" -> "En tendencia"; else -> "Lo mejor valorado" }
    val difuminar = a.contenidoAdulto == "difuminar"
    TarjetaConPortadas("Ranking", orden, "$tipo · AniList" + (primeras.firstOrNull()?.let { " · nº 1: ${it.titulo}" } ?: ""),
        primeras.map { Triple(it.portada, it.titulo, difuminar && it.adulto) })
}

@Composable
private fun TarjetaConPortadas(rotulo: String, titulo: String, detalle: String, portadas: List<Triple<String?, String, Boolean>>) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Rotulo(rotulo)
            Text(titulo, style = MaterialTheme.typography.titleLarge.sobreImagen(), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detalle, style = MaterialTheme.typography.labelLarge.sobreImagen().copy(color = Color.White.copy(alpha = 0.82f)), maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        if (portadas.isNotEmpty()) Box(Modifier.width(150.dp).height(140.dp)) {
            // Fanned like cards in a hand
            portadas.take(3).reversed().forEachIndexed { i, (url, nombre, difuminar) ->
                val k = portadas.take(3).size - 1 - i
                Portada(url, nombre, Modifier.offset(x = (k * 26).dp, y = (k * 6).dp).graphicsLayer { rotationZ = (k - 1) * 5f }
                    .width(86.dp).height(124.dp), difuminar, anchoMaximo = 300)
            }
        }
    }
}
