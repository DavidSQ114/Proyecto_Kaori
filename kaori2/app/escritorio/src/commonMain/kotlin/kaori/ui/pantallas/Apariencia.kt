package kaori.ui.pantallas

import kaori.nucleo.filtros.ClaseFuente
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.TextButton
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kaori.nucleo.filtros.ModoRomance
import kaori.app.ANCHO_WEBTOON_MAX
import kaori.app.EstadoActualizacion
import kaori.app.Ambiente
import kaori.app.PANTALLAS_AMBIENTE
import kaori.app.ambiente
import kaori.app.clasico
import kaori.app.VERSION_KAORI2
import kotlinx.coroutines.flow.MutableStateFlow
import kaori.app.ANCHO_WEBTOON_MIN
import kaori.ui.LocalKaori
import kaori.ui.comun.abrirEnlace
import kaori.ui.comun.arrastrable
import kotlin.math.roundToInt
import kaori.ui.LocalNavegacion
import okio.Path
import okio.Path.Companion.toPath
import kaori.ui.comun.Cabecera
import kaori.ui.comun.Selector
import kaori.ui.comun.Desplegable
import kaori.ui.comun.BotonColorPropio
import kaori.ui.comun.SelectorColor
import kaori.ui.comun.hexDe
import kaori.ui.comun.panel
import kaori.ui.BASE_KAORI
import kaori.ui.lector.MODOS_LECTOR

private val ACENTOS = listOf(0xFFB79CFFL, 0xFF8FD0FFL, 0xFFFF9EC7L, 0xFF8FE3B0L, 0xFFFFC678L, 0xFFFF8A80L)
/** Bases for the panels: Kaori's black, night blue, plum, forest, graphite, wine. */
private val BASES = listOf(BASE_KAORI, 0xFF141B2DL, 0xFF221733L, 0xFF13211BL, 0xFF202024L, 0xFF2A1219L)

/** Elegir una imagen del disco (fondo de Kaori); null si se cancela. */
expect fun elegirImagen(): String?

/** Apariencia (Kaori 1's): +18, BL/GL, colours, background image, hidden series; and the reader's options. */
@Composable
fun PantallaApariencia() {
    val kaori = LocalKaori.current
    val navegacion = LocalNavegacion.current
    val a by kaori.ajustes.valores.collectAsState()
    var ocultas by remember { mutableIntStateOf(kaori.filtro.cantidadOcultas) }
    var eligiendoColor by remember { mutableStateOf(false) }
    if (eligiendoColor) SelectorColor(a.acento, alElegir = { c -> kaori.ajustes.cambiar { it.copy(acento = c) }; eligiendoColor = false }, alCerrar = { eligiendoColor = false })
    var eligiendoBase by remember { mutableStateOf(false) }
    if (eligiendoBase) SelectorColor(a.colorPaneles, alElegir = { c -> kaori.ajustes.cambiar { it.copy(colorPaneles = c) }; eligiendoBase = false },
        alCerrar = { eligiendoBase = false }, titulo = "Color de los paneles")
    Column(Modifier.fillMaxSize()) {
        Cabecera("Apariencia", alVolver = { navegacion.volver() })
        val desplazamiento = rememberScrollState()
        Column(Modifier.fillMaxSize().verticalScroll(desplazamiento).arrastrable(desplazamiento).padding(horizontal = 28.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Grupo("Diseño") { SeccionDiseno() }
            Grupo("Ambiente por pantalla") { SeccionAmbiente() }
            Grupo("Música") { SeccionMusica() }
            Grupo("Color de acento") {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    // A colour brought from Kaori 1 (or any other) shows as one more choice
                    (ACENTOS + listOfNotNull(a.acento.takeIf { it !in ACENTOS })).forEach { c ->
                        Box(Modifier.size(34.dp).clip(CircleShape).background(Color(c))
                            .border(if (a.acento == c) 3.dp else 0.dp, Color.White, CircleShape)
                            .clickable { kaori.ajustes.cambiar { it.copy(acento = c) } })
                    }
                    BotonColorPropio { eligiendoColor = true }
                    Text(hexDe(a.acento), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Grupo("Color de los paneles") {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    (BASES + listOfNotNull(a.colorPaneles.takeIf { it !in BASES })).forEach { c ->
                        Box(Modifier.size(34.dp).clip(CircleShape).background(Color(c))
                            .border(if (a.colorPaneles == c) 3.dp else 1.dp, if (a.colorPaneles == c) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.3f), CircleShape)
                            .clickable { kaori.ajustes.cambiar { it.copy(colorPaneles = c) } })
                    }
                    BotonColorPropio { eligiendoBase = true }
                    Text(hexDe(a.colorPaneles), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("Opacidad de los paneles: ${(a.opacidadPaneles * 100).roundToInt()} %", style = MaterialTheme.typography.labelMedium)
                Slider(a.opacidadPaneles.toFloat(), { v -> kaori.ajustes.cambiar { it.copy(opacidadPaneles = v.toDouble()) } }, valueRange = 0.2f..1f, modifier = Modifier.width(360.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("El fondo de la barra lateral, los paneles detrás del texto y las etiquetas. Si eliges un color claro, el texto pasa a oscuro.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = { kaori.ajustes.cambiar { it.copy(colorPaneles = BASE_KAORI, opacidadPaneles = 0.62) } }) { Text("Como venía") }
                }
            }
            Grupo("Imagen de fondo") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = { elegirImagen()?.let { ruta -> kaori.ajustes.cambiar { it.copy(fondo = ruta) } } }) { Text("Elegir imagen…") }
                    if (a.fondo != null) OutlinedButton(onClick = { kaori.ajustes.cambiar { it.copy(fondo = null) } }) { Text("Quitar") }
                    Text(a.fondo ?: "Sin imagen", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                }
                if (a.fondo != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(a.desenfocarFondo, { v -> kaori.ajustes.cambiar { it.copy(desenfocarFondo = v) } })
                        Column(Modifier.padding(start = 12.dp)) {
                            Text("Desenfocar")
                            Text("Suaviza la imagen para que no distraiga", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Text("Oscurecer el fondo: ${(a.oscurecerFondo * 100).toInt()} %", style = MaterialTheme.typography.labelMedium)
                    Slider(a.oscurecerFondo.toFloat(), { v -> kaori.ajustes.cambiar { it.copy(oscurecerFondo = v.toDouble()) } }, valueRange = 0f..0.9f, modifier = Modifier.width(360.dp))
                }
            }
            Grupo("Contenido +18") {
                val opciones = listOf("mostrar" to "Mostrar", "difuminar" to "Difuminar", "ocultar" to "Ocultar")
                Selector(opciones.map { it.second }, opciones.indexOfFirst { it.first == a.contenidoAdulto }, { i ->
                    kaori.ajustes.cambiar { it.copy(contenidoAdulto = opciones[i].first) }; kaori.filtro.avisarCambio()
                })
                Text("«Difuminar» tapa las portadas +18 hasta que pasas el ratón por encima. «Ocultar» quita las fuentes «Solo +18» " +
                    "y, de las mixtas, deja solo sus series generales; también en tus listas: Tus Lecturas (y «Continuar»), Calendario, " +
                    "Biblioteca, los contadores y los avisos. No se borra nada: vuelve todo con «Mostrar».",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                Text("Atajo: Ctrl+Shift+H oculta el contenido +18 al momento, desde cualquier pantalla, y lo vuelve a dejar como estaba.",
                    style = MaterialTheme.typography.labelMedium)
                // How each source counts (changed in Explorar) and the series marked by hand
                val fuentes by kaori.fuentes.collectAsState()
                val porClase = fuentes.distinctBy { it.nombre }.groupBy { kaori.claseFuente(it) }
                for (clase in ClaseFuente.entries) {
                    val nombres = porClase[clase].orEmpty().joinToString(" · ") { it.nombre }
                    if (nombres.isNotEmpty()) Text("${clase.texto}: $nombres", style = MaterialTheme.typography.labelMedium)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("El tipo de cada fuente se cambia en Explorar (junto a su nombre).", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (a.clasesFuente.isNotEmpty()) OutlinedButton(onClick = {
                        kaori.ajustes.cambiar { it.copy(clasesFuente = emptyMap()) }; kaori.filtro.avisarCambio()
                    }) { Text("Como venía (${a.clasesFuente.size} cambiadas)") }
                }
                // Hidden: not even the names of the series marked +18
                val marcas = a.marcasAdulto.values.filter { !(it.adulto && a.contenidoAdulto == "ocultar") }.sortedBy { it.titulo.lowercase() }
                Text(if (marcas.isEmpty()) "No has marcado ninguna serie (clic derecho en una portada › Marcar como contenido general / +18)"
                    else "Series marcadas a mano: ${marcas.size}", style = MaterialTheme.typography.labelMedium)
                for (marca in marcas) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(marca.titulo, modifier = Modifier.width(360.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (marca.adulto) "+18" else "General", style = MaterialTheme.typography.labelMedium,
                            color = if (marca.adulto) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary, modifier = Modifier.width(70.dp))
                        TextButton(onClick = { kaori.marcarSerie(marca.titulo, null) }) { Text("Quitar") }
                    }
                }
            }
            Grupo("Qué mostrar") {
                val opciones = ModoRomance.entries
                Selector(opciones.map { it.texto }, opciones.indexOfFirst { it.clave == a.modoRomance }, { i ->
                    kaori.ajustes.cambiar { it.copy(modoRomance = opciones[i].clave) }; kaori.filtro.avisarCambio()
                })
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(if (ocultas == 0) "No has ocultado ninguna serie" else "$ocultas series ocultas a mano (clic derecho › No mostrar esta serie)")
                    if (ocultas > 0) OutlinedButton(onClick = { kaori.filtro.mostrarTodas(); ocultas = 0 }) { Text("Mostrar todas otra vez") }
                }
            }
            Grupo("Lector") {
                Selector(listOf("Tira (webtoon)", "Una página", "Doble página"), MODOS_LECTOR.indexOf(a.modoLector).coerceAtLeast(0), { i ->
                    kaori.ajustes.cambiar { it.copy(modoLector = MODOS_LECTOR[i]) }
                })
                Text("Lectura automática: ${a.velocidadLectura} px/s (tecla A; ↑ ↓ mientras lee)", style = MaterialTheme.typography.labelMedium)
                Slider(a.velocidadLectura.toFloat(), { v -> kaori.ajustes.cambiar { it.copy(velocidadLectura = v.toInt()) } }, valueRange = 20f..400f, modifier = Modifier.width(360.dp))
                Text("Ancho de la tira: ${(a.anchoWebtoon * 100).roundToInt()} % (Ctrl + rueda o Ctrl +/− mientras lees; doble clic: todo el ancho)",
                    style = MaterialTheme.typography.labelMedium)
                Slider(a.anchoWebtoon.toFloat(), { v -> kaori.ajustes.cambiar { it.copy(anchoWebtoon = v.toDouble()) } },
                    valueRange = ANCHO_WEBTOON_MIN.toFloat()..ANCHO_WEBTOON_MAX.toFloat(), modifier = Modifier.width(360.dp))
                Text("Velocidad de la rueda: ${(a.velocidadRueda * 100).roundToInt()} %", style = MaterialTheme.typography.labelMedium)
                Slider(a.velocidadRueda.toFloat(), { v -> kaori.ajustes.cambiar { it.copy(velocidadRueda = v.toDouble()) } },
                    valueRange = 0.25f..5f, modifier = Modifier.width(360.dp))
            }
            Grupo("Tus datos de Kaori 1") { DatosKaori1() }
            Grupo("Copias de tus datos") {
                val carpeta = kaori.carpetaDatos / "copias"
                Text("Cada día Kaori guarda una copia de Tus Lecturas, el progreso, el tracker, los avisos, las series ocultas, " +
                    "los ajustes y la Galería (se quedan las 7 últimas). Si algo se estropea, cada copia es un .zip con los archivos " +
                    "de la carpeta «usuario»: con Kaori cerrado, sácalos de ahí y ponlos en su sitio.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                OutlinedButton(onClick = { abrirEnlace("file:///" + carpeta.toString().replace('\\', '/').replace(" ", "%20")) }) { Text("Abrir la carpeta de copias") }
            }
            Grupo("Espacio en disco") { SeccionCache() }
            Grupo("Actualizaciones") { SeccionActualizaciones() }
            Grupo("Servidor") { Servidor() }
            Grupo("Progreso en el servidor") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(a.sincronizarProgreso, { v -> kaori.ajustes.cambiar { it.copy(sincronizarProgreso = v) } })
                    Text("  Marcar capítulos leídos y la última página en el servidor", modifier = Modifier.padding(start = 6.dp))
                }
                Text("Apagado mientras Kaori 2 está en pruebas: así no cambia las marcas de leído que ve el Kaori actual.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
            }
            Spacer(Modifier.padding(12.dp))
        }
    }
}

/**
 * Where Kaori 1's data came from (Tus Lecturas, tracker, hidden series, captures, caches, settings), and a way to
 * bring it again (merged with what's in Kaori 2) or to point at Kaori 1's folder when it wasn't found.
 */
@Composable
private fun DatosKaori1() {
    val kaori = LocalKaori.current
    var marca by remember { mutableStateOf(kaori.importacion()) }
    val cercana = remember { kaori.buscarKaori1() }
    fun traer(carpeta: Path) {
        val primera = marca == null
        val r = kaori.importarKaori1(carpeta, conAjustes = primera)
        if (r == null) {
            kaori.avisar("Esa carpeta no tiene datos de Kaori 1: elige la carpeta donde está Kaori.exe")
            return
        }
        marca = kaori.importacion()
        kaori.avisar(if (r.resumen.isEmpty()) "Nada nuevo en Kaori 1" else "Traje de Kaori 1: ${r.resumen.joinToString(", ")}")
    }
    val m = marca
    if (m != null) {
        Text("Traídos el ${fechaHora(m.cuando)} desde ${m.desde}" + if (m.resumen.isNotEmpty()) ": ${m.resumen.joinToString(", ")}." else ".",
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
    } else {
        Text(if (cercana != null) "Kaori 1 está en ${cercana}; todavía no se trajo nada." else "No encontré la carpeta de Kaori 1 junto a Kaori 2.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val origen = m?.desde?.toPath() ?: cercana
        if (origen != null) OutlinedButton(onClick = { traer(origen) }) { Text(if (m != null) "Traer otra vez" else "Traer mis datos") }
        OutlinedButton(onClick = { elegirCarpeta("Carpeta de Kaori 1 (donde está Kaori.exe)")?.let { traer(it.toPath()) } }) { Text("Elegir otra carpeta…") }
    }
    Text("Se suman a lo de Kaori 2 sin borrar nada: de cada serie queda la lectura más reciente, y la carpeta de Kaori 1 no se toca.",
        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
}

/** Who runs the server, and Kaori 1's «Reiniciar el servidor» (unsticks a source whose hidden browser hung). */
@Composable
private fun Servidor() {
    val kaori = LocalKaori.current
    if (kaori.servidorEsPropio) {
        Text(if (kaori.servidorInterno) "El servidor va dentro de Kaori 2 (sin un Java aparte): arranca antes, usa menos memoria y se cierra con Kaori 2."
            else "Kaori 2 abrió el servidor y lo cierra al salir.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
        OutlinedButton(onClick = {
            // In the app's scope: the window shows the start screen meanwhile, and this screen goes away
            kaori.alcance.launch {
                val listo = kaori.reiniciarServidor()
                kaori.avisar(if (listo) "Servidor reiniciado" else "No se pudo reiniciar el servidor: cierra y vuelve a abrir Kaori 2")
            }
        }) { Text(if (kaori.servidorInterno) "Reiniciar Kaori 2 y su servidor" else "Reiniciar el servidor (unos 20 s)") }
        Text("Úsalo si una fuente que busca con su navegador oculto (como Ikigai) se quedó trabada.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
    } else {
        Text("Usando el servidor de Kaori 1 (está abierto): se reinicia desde Kaori 1.", color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium)
    }
}

/** Choose a folder (null if cancelled). */
expect fun elegirCarpeta(titulo: String): String?

@Composable
private fun Grupo(titulo: String, contenido: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().panel().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(titulo, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        contenido()
    }
}

private val SIN_ACTUALIZACIONES = MutableStateFlow<EstadoActualizacion>(EstadoActualizacion.NoDisponible)

/** Kaori 2's version and its updates: look for one, how the download goes, and install it now or on closing. */
@Composable
private fun SeccionActualizaciones() {
    val kaori = LocalKaori.current
    val a = kaori.actualizaciones
    val estado by (a?.estado ?: SIN_ACTUALIZACIONES).collectAsState()
    Text("Versión $VERSION_KAORI2", fontWeight = FontWeight.SemiBold)
    val texto = when (val e = estado) {
        EstadoActualizacion.Nada -> "Kaori 2 busca actualizaciones sola un rato después de abrirse y una vez al día."
        EstadoActualizacion.Buscando -> "Buscando…"
        is EstadoActualizacion.AlDia -> "Está al día (revisado ${fechaHora(e.cuando / 1000.0)})."
        is EstadoActualizacion.Descargando -> "Descargando la versión ${e.version}… ${(e.fraccion * 100).roundToInt()} %"
        is EstadoActualizacion.Lista -> "La versión ${e.version} está descargada: se instala al cerrar Kaori 2." +
            if (e.notas.isNotBlank()) "\nNovedades: ${e.notas}" else ""
        is EstadoActualizacion.Fallo -> e.texto
        EstadoActualizacion.NoDisponible -> "Esta copia (abierta desde el proyecto) no se actualiza sola."
    }
    Text(texto, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
    (estado as? EstadoActualizacion.Descargando)?.let { LinearProgressIndicator(progress = { it.fraccion }, modifier = Modifier.width(360.dp)) }
    if (a != null && estado != EstadoActualizacion.NoDisponible) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (estado is EstadoActualizacion.Lista) {
            Button(onClick = { a.reiniciarYActualizar() }) { Text("Reiniciar y actualizar") }
        } else {
            OutlinedButton(onClick = { kaori.alcance.launch { a.buscar(manual = true) } },
                enabled = estado !is EstadoActualizacion.Buscando && estado !is EstadoActualizacion.Descargando) { Text("Buscar actualizaciones") }
        }
    }
}

/** The server's page cache (not the downloads): how much it takes, and emptying it. */
@Composable
private fun SeccionCache() {
    val kaori = LocalKaori.current
    val cache = kaori.cachePaginas ?: run {
        Text("Este Kaori 2 usa el servidor de Kaori 1: su caché la maneja Kaori 1.", color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium)
        return
    }
    var tamano by remember { mutableStateOf<Long?>(null) }
    var vaciando by remember { mutableStateOf(false) }
    LaunchedEffect(vaciando) { if (!vaciando) tamano = runCatching { cache.tamano() }.getOrNull() }
    Text("Caché de páginas: " + (tamano?.let { "%.1f MB".format(it / 1_048_576.0) } ?: "midiendo…"), fontWeight = FontWeight.SemiBold)
    Text("Copia de las páginas que ya viste, para abrirlas más rápido si vuelves. Se limpia sola: lo de más de una semana " +
        "y lo que pase de 1 GB. Tus descargas (Descargas) no están aquí y nunca se tocan.",
        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
    OutlinedButton(onClick = {
        vaciando = true
        kaori.alcance.launch { runCatching { cache.vaciar() }; vaciando = false; kaori.avisar("Caché de páginas vaciada") }
    }, enabled = !vaciando && (tamano ?: 0L) > 0L) { Text(if (vaciando) "Vaciando…" else "Vaciar la caché") }
}

/** The look: a visual novel's title screen or the classic side bar; the intro; the title's three cards. */
@Composable
private fun SeccionDiseno() {
    val kaori = LocalKaori.current
    val a by kaori.ajustes.valores.collectAsState()
    Selector(listOf("Novela visual", "Clásico"), if (a.clasico) 1 else 0, { i -> kaori.ajustes.cambiar { it.copy(diseno = if (i == 1) "clasico" else "vn") } })
    Text(if (a.clasico) "La barra lateral con los nombres e Inicio con el carrusel y las filas de cada fuente."
        else "Inicio es una pantalla de título con la ilustración entera; las demás pantallas llevan una barra de iconos que se abre al pasar el ratón. " +
            "El Inicio de antes está en Descubrir.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Switch(a.introLogo, { v -> kaori.ajustes.cambiar { it.copy(introLogo = v) } })
        Text("  Intro con el logo al abrir Kaori (un clic la salta)", modifier = Modifier.padding(start = 6.dp))
    }
    if (!a.clasico) {
        Text("Tarjetas de la pantalla de título", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            val elegidas = (a.tarjetasTitulo + listOf("continuar", "parati", "ranking")).take(3)
            for (n in 0 until 3) {
                Text("${n + 1}.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Desplegable(TARJETAS_TITULO, elegidas[n], { t ->
                    kaori.ajustes.cambiar { x -> x.copy(tarjetasTitulo = elegidas.toMutableList().also { it[n] = t }) }
                })
            }
        }
    }
}

/** Opacity choices for one screen (null: Apariencia's own). */
private val OPACIDADES = listOf("" to "Opacidad general", "0.35" to "Paneles 35 %", "0.5" to "Paneles 50 %", "0.62" to "Paneles 62 %",
    "0.8" to "Paneles 80 %", "0.95" to "Paneles 95 %")

/** Each screen's mood: its background, its music, petals and how opaque its panels are. */
@Composable
private fun SeccionAmbiente() {
    val kaori = LocalKaori.current
    val a by kaori.ajustes.valores.collectAsState()
    val pistas = remember { kaori.musica?.pistas().orEmpty() }
    Text("Cada pantalla puede tener su fondo, su música y sus pétalos. «Ilustración de la serie» usa la ilustración ancha de AniList " +
        "de lo último que leíste (o su portada difuminada).", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
    for ((clave, nombre) in PANTALLAS_AMBIENTE) {
        val amb = a.ambiente(clave)
        fun cambiar(nuevo: Ambiente) = kaori.ajustes.cambiar { it.copy(ambientes = it.ambientes + (clave to nuevo)) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(nombre, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(170.dp))
            if (clave != "lector") {
                Desplegable(listOf("general" to "Fondo general", "serie" to "Ilustración de la serie", "propio" to "Imagen propia…", "ninguno" to "Sin imagen"),
                    amb.fondo, { f ->
                        if (f == "propio") elegirImagen()?.let { ruta -> cambiar(amb.copy(fondo = "propio", fondoPropio = ruta)) }
                        else cambiar(amb.copy(fondo = f))
                    })
            }
            Desplegable(listOf("general" to "Música: la lista", "baja" to "Música al 30 %", "silencio" to "Sin música") +
                pistas.map { "pista:$it" to "Solo «${it.substringBeforeLast('.')}»" },
                if (amb.musica == "pista") "pista:${amb.pista}" else amb.musica, { m ->
                    cambiar(if (m.startsWith("pista:")) amb.copy(musica = "pista", pista = m.removePrefix("pista:")) else amb.copy(musica = m, pista = null))
                })
            if (clave != "lector") {
                Switch(amb.petalos, { v -> cambiar(amb.copy(petalos = v)) })
                Text("Pétalos", style = MaterialTheme.typography.labelLarge)
                Desplegable(OPACIDADES, amb.opacidad?.toString() ?: "", { o -> cambiar(amb.copy(opacidad = o.toDoubleOrNull())) })
            }
            if (amb.fondo == "propio" && amb.fondoPropio != null && clave != "lector") Text(amb.fondoPropio.substringAfterLast('\\').substringAfterLast('/'),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
    OutlinedButton(onClick = { kaori.ajustes.cambiar { it.copy(ambientes = emptyMap()) } }) { Text("Como venía") }
}

/** The background music, briefly (the room with the tracks is Galería › Música). */
@Composable
private fun SeccionMusica() {
    val kaori = LocalKaori.current
    val navegacion = LocalNavegacion.current
    val a by kaori.ajustes.valores.collectAsState()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Switch(a.musica, { v -> kaori.ajustes.cambiar { it.copy(musica = v) } })
        Text("  Música de fondo", modifier = Modifier.padding(start = 6.dp).weight(1f))
        OutlinedButton(onClick = { abrirSalaMusica(navegacion) }) { Text("Abrir la sala de música") }
    }
    Text("Volumen: ${(a.volumenMusica * 100).roundToInt()} %", style = MaterialTheme.typography.labelMedium)
    Slider(a.volumenMusica.toFloat(), { v -> kaori.ajustes.cambiar { it.copy(volumenMusica = v.toDouble()) } }, modifier = Modifier.width(360.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Switch(a.musicaAleatoria, { v -> kaori.ajustes.cambiar { it.copy(musicaAleatoria = v) } })
        Text("  Orden aleatorio", modifier = Modifier.padding(start = 6.dp))
    }
    Text("Pon tus canciones (MP3, M4A, OGG, FLAC, WAV) en la sala de música. La tecla M pausa o sigue; al minimizar Kaori se calla.",
        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
}

