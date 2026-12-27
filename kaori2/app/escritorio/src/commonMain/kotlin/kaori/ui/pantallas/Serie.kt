package kaori.ui.pantallas

import kaori.nucleo.lecturas.ProgresoCapitulo
import androidx.compose.foundation.combinedClickable
import kaori.ui.comun.LocalEstrecha
import kaori.ui.comun.ConAyuda
import androidx.compose.material3.LinearProgressIndicator
import kaori.ui.comun.onPointerEvent
import androidx.compose.ui.input.pointer.PointerEventType
import kaori.ui.comun.BotonPuntero
import kaori.ui.comun.boton
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.material.icons.filled.Restore
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kaori.app.Lectura
import kaori.app.Pantalla
import kaori.nucleo.modelos.Capitulo
import kaori.nucleo.modelos.Manga
import kaori.nucleo.servidor.Cargas
import kaori.nucleo.anilist.Creador
import kaori.nucleo.identidad.Identificacion
import kaori.nucleo.identidad.Sinopsis
import kaori.ui.LocalAvisos
import kaori.ui.LocalKaori
import kaori.ui.comun.arrastrable
import kaori.ui.difuminada
import kaori.ui.LocalNavegacion
import kaori.ui.comun.Aviso
import kaori.ui.comun.Cabecera
import kaori.ui.comun.Cargando
import kaori.ui.comun.ESPACIADO_PAGINA
import kaori.ui.comun.Etiqueta
import kaori.ui.comun.Portada
import kaori.ui.comun.colorPanel
import kaori.ui.comun.panel
import kaori.ui.comun.Selector
import kaori.ui.comun.abrirEnlace
import kotlinx.coroutines.launch

@Composable
fun PantallaSerie(mangaId: Int) {
    val kaori = LocalKaori.current
    val navegacion = LocalNavegacion.current
    val avisos = LocalAvisos.current
    val alcance = rememberCoroutineScope()
    var manga by remember(mangaId) { mutableStateOf<Manga?>(null) }
    var error by remember(mangaId) { mutableStateOf<String?>(null) }
    var estado by remember(mangaId) { mutableStateOf<String?>(null) }
    var recarga by remember(mangaId) { mutableIntStateOf(0) }

    LaunchedEffect(mangaId, recarga) {
        error = null
        when (val r = Cargas.serie(kaori.servidor, mangaId, forzarSitio = recarga > 0) { estado = it }) {
            is Cargas.Resultado.Lista -> {
                manga = r.manga
                r.aviso?.let { avisos.showSnackbar(it) }
                // The saved copy shows at once; then the site is asked for what came out since (a chapter of
                // yesterday wasn't there until the series was read again)
                if (r.deMemoria) {
                    estado = "Buscando capítulos nuevos en el sitio…"
                    val fresca = runCatching { kaori.servidor.manga(mangaId) }
                        .onFailure { println("[capítulos] $mangaId al refrescar: ${it.message?.take(300)}") }.getOrNull()
                    estado = null
                    if (fresca == null) {
                        alcance.launch { avisos.showSnackbar("No se pudo consultar el sitio: se muestran los capítulos guardados") }
                    } else {
                        val nuevos = fresca.capitulos.count { c -> r.manga.capitulos.none { it.id == c.id } }
                        manga = fresca
                        if (nuevos > 0) alcance.launch { avisos.showSnackbar(if (nuevos == 1) "1 capítulo nuevo" else "$nuevos capítulos nuevos") }
                    }
                }
            }
            is Cargas.Resultado.Fallo -> {
                error = r.explicacion
                // At least the series itself, from the server's database
                if (manga == null) manga = runCatching { kaori.servidor.mangaBD(mangaId) }.getOrNull()
            }
        }
        estado = null
    }

    val m = manga
    Column(Modifier.fillMaxSize()) {
        Cabecera(m?.titulo ?: "", alVolver = { navegacion.volver() })
        if (m == null) {
            if (error != null) Aviso("No se pudo abrir la serie", error, "Reintentar", { recarga++ })
            else Cargando(estado ?: "Cargando la serie…")
            return@Column
        }
        FichaYCapitulos(m, error, estado, alReintentar = { recarga++ }, alCambiar = { manga = it })
    }
}

private enum class Filtro(val nombre: String) { TODOS("Todos"), SIN_LEER("Sin leer"), DESCARGADOS("Descargados") }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FichaYCapitulos(m: Manga, error: String?, estado: String?, alReintentar: () -> Unit, alCambiar: (Manga) -> Unit) {
    val kaori = LocalKaori.current
    val navegacion = LocalNavegacion.current
    val avisos = LocalAvisos.current
    val alcance = rememberCoroutineScope()
    val historial by kaori.historial.lista.collectAsState()
    val entrada = historial.firstOrNull { it.mangaId == m.id }
    var filtro by remember { mutableStateOf(Filtro.TODOS) }
    var descendente by remember { mutableStateOf(true) }
    var sinopsis by remember(m.id) { mutableStateOf(m.descripcion.orEmpty()) }
    var generos by remember(m.id) { mutableStateOf(m.generos) }
    var expandida by remember { mutableStateOf(false) }
    val ajustes by kaori.ajustes.valores.collectAsState()
    // Which series this really is (AniList / MangaUpdates) and who made it; or a way to link it by hand
    var identidad by remember(m.id) { mutableStateOf<Identificacion?>(null) }
    var identificando by remember(m.id) { mutableStateOf(true) }
    var creadores by remember(m.id) { mutableStateOf<List<Creador>>(emptyList()) }
    var vinculando by remember { mutableStateOf(false) }
    var reidentificar by remember { mutableIntStateOf(0) }
    LaunchedEffect(m.id, reidentificar) {
        identidad = runCatching { kaori.identidad.identificar(m.id, m.titulo, m.descripcion.orEmpty()) }.getOrNull()
        identificando = false
        identidad?.anilistId?.takeIf { it != 0 }?.let { creadores = runCatching { kaori.anilist.creadoresDe(it) }.getOrDefault(emptyList()) }
    }

    // Opening the series is seeing its notices (the bell)
    LaunchedEffect(m.id) { kaori.buzon.marcarVistosDe(m.id) }

    // A source that leaves the synopsis empty: AniList's, translated (Kaori 1's fill_from_anilist)
    LaunchedEffect(m.id) {
        if (!Sinopsis.faltaDescripcion(m.descripcion)) return@LaunchedEffect
        runCatching {
            val id = kaori.identidad.identificar(m.id, m.titulo, m.descripcion.orEmpty())?.anilistId ?: return@runCatching
            val detalles = kaori.anilist.detalles(id)
            val texto = (detalles["description"] as? kotlinx.serialization.json.JsonPrimitive)?.content
            val (es, _) = kaori.sinopsis.enEspanol(id, texto)
            if (es.isNotBlank()) sinopsis = es
            if (generos.isEmpty()) {
                generos = (detalles["genres"] as? kotlinx.serialization.json.JsonArray).orEmpty()
                    .mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }.map { Sinopsis.GENEROS_ES[it] ?: it }
            }
        }
    }

    // Each chapter's progress (Kaori 2's own) on top of the server's read marks
    val versionProgreso by kaori.progreso.version.collectAsState()
    val progreso = remember(versionProgreso, m.id) { kaori.progreso.de(m.id) }
    fun leido(c: Capitulo) = c.leido || progreso[c.id]?.leido == true
    // Where the series went furthest: when you went back to re-read an earlier chapter, the way back there
    val masLejos = remember(versionProgreso, m.id, m.capitulos) {
        kaori.progreso.masLejos(m.id)?.let { (id, p) ->
            val asc = m.capitulos.sortedWith(compareBy({ it.numero }, { it.orden }))
            val c = asc.firstOrNull { it.id == id } ?: return@let null
            // Finished: the next one; else that one where it was left
            if (p.leido) asc.getOrNull(asc.indexOf(c) + 1)?.let { it to 0 } else c to (p.pagina - 1).coerceAtLeast(0)
        }
    }
    val ordenados = remember(m.capitulos, descendente) {
        val asc = m.capitulos.sortedWith(compareBy({ it.numero }, { it.orden }))
        if (descendente) asc.reversed() else asc
    }
    val visibles = when (filtro) {
        Filtro.TODOS -> ordenados
        Filtro.SIN_LEER -> ordenados.filter { !leido(it) }
        Filtro.DESCARGADOS -> ordenados.filter { it.descargado }
    }
    val difuminar = difuminada(m)

    // Where to go on: Tus Lecturas, else the server's first unread, else the first chapter
    val continuar: Pair<Capitulo, Int>? = entrada?.let { e -> m.capitulos.firstOrNull { it.id == e.capituloId }?.let { it to (e.pagina - 1).coerceAtLeast(0) } }
        ?: m.primerSinLeer?.let { p -> m.capitulos.firstOrNull { it.id == p.id } }?.let { it to 0 }
        ?: m.capitulos.minWithOrNull(compareBy({ it.numero }, { it.orden }))?.let { it to 0 }
    // The preview shows the first chapter's art
    val primero = remember(m.capitulos) { m.capitulos.minWithOrNull(compareBy({ it.numero }, { it.orden })) }

    /** Queues [cuantos] chapters from the one to go on with (null: the whole series), skipping the downloaded ones. */
    fun descargar(cuantos: Int?) {
        val asc = m.capitulos.sortedWith(compareBy({ it.numero }, { it.orden }))
        val desde = continuar?.first?.let { c -> asc.indexOfFirst { it.id == c.id } }?.coerceAtLeast(0) ?: 0
        val tramo = if (cuantos == null) asc else asc.drop(desde).take(cuantos)
        val faltan = tramo.filter { !it.descargado }
        alcance.launch {
            if (faltan.isEmpty()) { avisos.showSnackbar("Esos capítulos ya están descargados"); return@launch }
            runCatching { kaori.servidor.encolarVarios(faltan.map { it.id }); kaori.servidor.iniciarDescargas() }
                .onSuccess {
                    val ya = tramo.size - faltan.size
                    avisos.showSnackbar("${faltan.size} capítulos en la cola de descargas" + if (ya > 0) " ($ya ya estaban descargados)" else "")
                }
                .onFailure { avisos.showSnackbar("No se pudieron poner en la cola: ${it.message}") }
        }
    }

    fun leer(c: Capitulo, pagina: Int = 0) {
        kaori.historial.marcarVisto(m.id)
        navegacion.leer(Lectura(m.id, c.id, pagina))
    }

    if (vinculando) VincularSerie(m, alCerrar = { vinculando = false }) { vinculando = false; reidentificar++ }

    val lista = rememberLazyListState()
    LazyColumn(Modifier.fillMaxSize().arrastrable(lista), lista, contentPadding = ESPACIADO_PAGINA) {
        item {
            // On the dark glass, like Inicio's carousel: readable over any background image
            // A phone upright: the cover on top, the texts and buttons under it
            val estrecha = LocalEstrecha.current
            val marco = Modifier.fillMaxWidth().padding(vertical = 8.dp).panel().padding(if (estrecha) 16.dp else 20.dp)
            val portada = @Composable {
                Portada(m.portada, m.titulo, if (estrecha) Modifier.width(170.dp).height(242.dp) else Modifier.width(200.dp).height(284.dp), difuminar, anchoMaximo = 1000)
            }
            val textos = @Composable { modificador: Modifier ->
                Column(modificador, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(m.titulo, style = if (estrecha) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        kaori.nombreFuente(m.fuenteId).takeIf { it.isNotEmpty() }?.let { Etiqueta(it) }
                        Cargas.ESTADOS[m.estado]?.let { Etiqueta(it) }
                        listOfNotNull(m.autor, m.artista).filter { it.isNotBlank() }.distinct().takeIf { it.isNotEmpty() }
                            ?.let { Etiqueta(it.joinToString(" · ")) }
                    }
                    if (sinopsis.isNotBlank()) {
                        Text(sinopsis, style = MaterialTheme.typography.bodyMedium, maxLines = if (expandida) Int.MAX_VALUE else 6,
                            overflow = TextOverflow.Ellipsis, modifier = Modifier.clickable { expandida = !expandida })
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        generos.filter { it.isNotBlank() }.forEach { Etiqueta(it) }
                    }
                    val i = identidad
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        i?.anilistId?.takeIf { it != 0 }?.let { id -> Etiqueta("AniList ↗") { abrirEnlace("https://anilist.co/manga/$id") } }
                        i?.muUrl?.takeIf { it.isNotEmpty() }?.let { url -> Etiqueta("MangaUpdates ↗") { abrirEnlace(url) } }
                        creadores.forEach { c ->
                            Etiqueta("${c.nombre ?: "?"} · ${c.rol}") { navegacion.abrir(Pantalla.Autor(c.id, c.nombre ?: "", ajustes.paraTiAdultoVisible, ajustes.modoRomance)) }
                        }
                        if (!identificando && i?.anilistId == null) Etiqueta("Vincular serie…") { vinculando = true }
                    }
                    if (i?.title != null) Text("Identificada como «${i.title}»", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    // What you can do, in one row under the texts (not stacked under the cover)
                    FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (continuar != null) {
                            Button(onClick = { leer(continuar.first, continuar.second) }) {
                                Icon(Icons.Default.PlayArrow, null)
                                Text(if (entrada != null) "  Continuar · ${continuar.first.nombre}" else "  Empezar",
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        // You went back to an earlier chapter: the way back to where you were
                        masLejos?.takeIf { (c, _) -> continuar != null && c.id != continuar.first.id && c.numero > continuar.first.numero }?.let { (c, p) ->
                            FilledTonalButton(onClick = { leer(c, p) }) {
                                Icon(Icons.Default.Restore, null)
                                Text("  Volver a donde ibas · ${c.nombre}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        FilledTonalButton(onClick = {
                            alcance.launch {
                                runCatching { kaori.servidor.ponerEnBiblioteca(m.id, !m.enBiblioteca) }
                                    .onSuccess { alCambiar(m.copy(enBiblioteca = it.enBiblioteca)); kaori.cargarBiblioteca() }
                                    .onFailure { avisos.showSnackbar("No se pudo cambiar la biblioteca: ${it.message}") }
                            }
                        }) {
                            Icon(if (m.enBiblioteca) Icons.Default.Favorite else Icons.Default.FavoriteBorder, null)
                            Text(if (m.enBiblioteca) "  En tu biblioteca" else "  A la biblioteca")
                        }
                        // Downloads in one go: the next chapters from where you are, or the whole series
                        Box {
                            var menuDescargas by remember { mutableStateOf(false) }
                            FilledTonalButton(onClick = { menuDescargas = true }) {
                                Icon(Icons.Outlined.Download, null)
                                Text("  Descargar…")
                            }
                            DropdownMenu(menuDescargas, onDismissRequest = { menuDescargas = false }) {
                                val desde = continuar?.first?.nombre
                                listOf(5, 10).forEach { n ->
                                    DropdownMenuItem({ Text("Los siguientes $n" + (desde?.let { " (desde $it)" } ?: "")) },
                                        onClick = { menuDescargas = false; descargar(n) })
                                }
                                DropdownMenuItem({ Text("Toda la serie (${m.capitulos.size} capítulos)") }, onClick = { menuDescargas = false; descargar(null) })
                            }
                        }
                        OutlinedButton(onClick = {
                            alcance.launch {
                                val nombres = runCatching { kaori.nombres.paraTexto(m.titulo) }.getOrDefault(listOf(m.titulo))
                                navegacion.abrir(Pantalla.Busqueda(nombres, comparar = true))
                            }
                        }) {
                            Icon(Icons.Outlined.TravelExplore, null)
                            Text("  Buscar en otras fuentes")
                        }
                        // General or +18, and the user's word on it
                        Box {
                            var menuContenido by remember { mutableStateOf(false) }
                            val versionFiltro by kaori.filtro.version.collectAsState()
                            val adulta = remember(m, versionFiltro) { kaori.esAdulta(m) }
                            val marcada = remember(m.titulo, versionFiltro) { kaori.marcaSerie(m.titulo) != null }
                            OutlinedButton(onClick = { menuContenido = true }) {
                                Text((if (adulta) "+18" else "Contenido general") + (if (marcada) " (tu marca)" else "") + "  ▾")
                            }
                            DropdownMenu(menuContenido, onDismissRequest = { menuContenido = false }) {
                                MarcasAdulto(m) { menuContenido = false }
                            }
                        }
                    }
                }
            }
            if (estrecha) Column(marco, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                portada(); textos(Modifier.fillMaxWidth())
            } else Row(marco, horizontalArrangement = Arrangement.spacedBy(28.dp)) { portada(); textos(Modifier.weight(1f)) }
        }
        primero?.let { c ->
            item("vista-previa") {
                VistaPrevia(c, abiertaAlInicio = entrada == null, difuminar = difuminar, alAbrir = { p -> leer(c, p) },
                    modifier = Modifier.padding(top = 10.dp))
            }
        }
        // The chapters on one glass sheet: its top (title and filters), the rows, its bottom edge
        item {
            Row(Modifier.fillMaxWidth().padding(top = 18.dp).background(colorPanel, RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .padding(start = 18.dp, end = 10.dp, top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Capítulos", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("  ${m.capitulos.size}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.weight(1f))
                Selector(Filtro.entries.map { it.nombre }, filtro.ordinal, { filtro = Filtro.entries[it] })
                ConAyuda(if (descendente) "Más recientes primero" else "Desde el primero") { IconButton(onClick = { descendente = !descendente }) { Icon(Icons.AutoMirrored.Filled.Sort, if (descendente) "Más recientes primero" else "Desde el primero") } }
            }
            val fondo = Modifier.fillMaxWidth().background(colorPanel)
            if (error != null) Box(fondo) { Aviso("No se pudieron cargar los capítulos", error, "Reintentar", alReintentar, Modifier.fillMaxWidth()) }
            else if (estado != null) Text(estado, color = MaterialTheme.colorScheme.primary, modifier = fondo.padding(16.dp))
            else if (visibles.isEmpty()) {
                Text(if (m.capitulos.isEmpty()) "Este sitio todavía no tiene capítulos de esta serie." else "Ningún capítulo con este filtro.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = fondo.padding(16.dp))
            }
        }
        items(visibles, key = { it.id }) { c ->
            FilaCapitulo(c, actual = entrada?.capituloId == c.id, leido = leido(c), progreso = progreso[c.id],
                alLeer = { leer(c, if (entrada?.capituloId == c.id) entrada.pagina - 1 else progreso[c.id]?.takeIf { !it.leido }?.let { it.pagina - 1 } ?: 0) },
                alMarcar = { si -> kaori.progreso.marcar(m.id, listOf(Triple(c.id, c.numero, c.nombre)), si) },
                alMarcarAnteriores = {
                    kaori.progreso.marcar(m.id, m.capitulos.filter { it.numero <= c.numero }.map { Triple(it.id, it.numero, it.nombre) }, true)
                },
                alDescargar = {
                    alcance.launch {
                        runCatching { kaori.servidor.encolar(c.id); kaori.servidor.iniciarDescargas() }
                            .onSuccess { avisos.showSnackbar("«${c.nombre}» en la cola de descargas") }
                            .onFailure { avisos.showSnackbar("No se pudo descargar: ${it.message}") }
                    }
                })
        }
        item { Box(Modifier.fillMaxWidth().height(14.dp).background(colorPanel, RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp))) }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun FilaCapitulo(
    c: Capitulo, actual: Boolean, leido: Boolean, progreso: ProgresoCapitulo?,
    alLeer: () -> Unit, alDescargar: () -> Unit, alMarcar: (Boolean) -> Unit, alMarcarAnteriores: () -> Unit,
) {
    val tenue = leido && !actual
    var menu by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth().background(colorPanel).padding(horizontal = 8.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(if (actual) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent)
                // Right click: mark it (or it and every one before) as read or not
                .onPointerEvent(PointerEventType.Press) { if (it.boton == BotonPuntero.Secundario) menu = true }
                // Touch: holding the row opens the same menu
                .combinedClickable(onLongClick = { menu = true }, onClick = alLeer).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(c.nombre, fontWeight = if (actual) FontWeight.Bold else FontWeight.Normal,
                    color = if (tenue) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                // Where it was left: Kaori 2's own progress, else the server's
                val pagina = when {
                    leido -> null
                    progreso != null && progreso.paginas > 0 -> "página ${progreso.pagina} de ${progreso.paginas}"
                    c.ultimaPaginaLeida > 0 -> "página ${c.ultimaPaginaLeida}"
                    else -> null
                }
                val detalle = listOfNotNull(fechaCorta(c.fechaSubida), if (actual) "estás aquí" else null, if (leido) "leído" else null, pagina)
                    .joinToString(" · ")
                if (detalle.isNotEmpty()) Text(detalle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (pagina != null && progreso != null && progreso.paginas > 0) {
                    LinearProgressIndicator(progress = { (progreso.pagina.toFloat() / progreso.paginas).coerceIn(0f, 1f) },
                        modifier = Modifier.padding(top = 4.dp).width(160.dp))
                }
            }
            if (leido) Icon(Icons.Default.CheckCircle, "Leído", tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f), modifier = Modifier.size(18.dp))
            if (c.descargado) Icon(Icons.Default.DownloadDone, "Descargado", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 8.dp))
            else ConAyuda("Descargar") { IconButton(onClick = alDescargar) { Icon(Icons.Outlined.Download, "Descargar", tint = MaterialTheme.colorScheme.onSurfaceVariant) } }
        }
        DropdownMenu(menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem({ Text(if (leido) "Marcar como no leído" else "Marcar como leído") }, onClick = { menu = false; alMarcar(!leido) })
            DropdownMenuItem({ Text("Marcar este y los anteriores como leídos") }, onClick = { menu = false; alMarcarAnteriores() })
        }
    }
}

/** Short month names, as Kaori 1 writes dates ("21 oct"). */
val MESES = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")

/** "12 oct 2026" from the site's date (milliseconds as text); null when the site gives none. */
fun fechaCorta(ms: String): String? {
    val valor = ms.toLongOrNull()?.takeIf { it > 0 } ?: return null
    val dia = kaori.nucleo.lecturas.Calendario.diaDelSitio(valor)
    val (a, mes, d) = civil(dia)
    return "$d ${MESES[mes - 1]} $a"
}

/** Days since 1970 -> (year, month, day) (Howard Hinnant's civil_from_days). */
fun civil(dias: Int): Triple<Int, Int, Int> {
    val z = dias + 719468
    val era = (if (z >= 0) z else z - 146096) / 146097
    val doe = z - era * 146097
    val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
    val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
    val mp = (5 * doy + 2) / 153
    val d = doy - (153 * mp + 2) / 5 + 1
    val m = if (mp < 10) mp + 3 else mp - 9
    return Triple(yoe + era * 400 + if (m <= 2) 1 else 0, m, d)
}

