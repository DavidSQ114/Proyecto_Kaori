package kaori.ui.pantallas

import kaori.ui.comun.recordarIntro
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kaori.app.Pantalla
import kaori.nucleo.filtros.ClaseFuente
import kaori.nucleo.modelos.Fuente
import kaori.nucleo.modelos.Manga
import kaori.nucleo.modelos.TipoListado
import kaori.nucleo.texto.coincidenciaFlexible
import kaori.nucleo.texto.consultasMasFlexibles
import kaori.nucleo.texto.errorAmigable
import kaori.ui.LocalKaori
import kaori.ui.comun.arrastrable
import kaori.ui.difuminada
import kaori.ui.LocalNavegacion
import kaori.ui.comun.Aviso
import kaori.ui.comun.Cabecera
import kaori.ui.comun.Cargando
import kaori.ui.comun.ConAyuda
import kaori.ui.comun.ESPACIADO_PAGINA
import kaori.ui.comun.Selector
import kaori.ui.comun.TarjetaManga
import kotlinx.coroutines.delay

@Composable
fun PantallaExplorar() {
    val kaori = LocalKaori.current
    val navegacion = LocalNavegacion.current
    val todas by kaori.fuentes.collectAsState()
    val ajustes by kaori.ajustes.valores.collectAsState()
    val versionFiltro by kaori.filtro.version.collectAsState()
    LaunchedEffect(Unit) { if (todas.isEmpty()) runCatching { kaori.cargarFuentes() } }
    // +18 hidden: the adult-only sources aren't offered (they come back by turning +18 on in Apariencia)
    val fuentes = remember(todas, ajustes.contenidoAdulto, ajustes.clasesFuente, versionFiltro) { todas.filterNot { kaori.fuenteOculta(it) } }
    val ocultas = todas.size - fuentes.size
    Column(Modifier.fillMaxSize()) {
        Cabecera("Explorar", "${fuentes.size} fuentes" + if (ocultas > 0) " · $ocultas solo +18 ocultas" else "") {
            OutlinedButton(onClick = { navegacion.abrir(Pantalla.Extensiones) }) { Text("Extensiones") }
            Spacer(Modifier.size(8.dp))
            OutlinedButton(onClick = { navegacion.abrir(Pantalla.SaludFuentes) }) { Text("Ranking de fuentes") }
        }
        if (todas.isEmpty()) {
            Cargando("Cargando tus fuentes…")
            return@Column
        }
        val lista = rememberLazyListState()
        LazyColumn(Modifier.fillMaxSize().arrastrable(lista), lista, contentPadding = ESPACIADO_PAGINA) {
            items(fuentes, key = { it.id }) { f ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { navegacion.abrir(Pantalla.DeFuente(f)) }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AsyncImage(f.icono, null, modifier = Modifier.size(38.dp).clip(RoundedCornerShape(8.dp)))
                    Text(f.titulo(fuentes), modifier = Modifier.padding(start = 14.dp))
                    Spacer(Modifier.weight(1f))
                    ClaseDeFuente(f)
                    Spacer(Modifier.size(12.dp))
                    Text(f.idioma.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/**
 * General / Mixta / Solo +18, as Kaori treats the source; a click changes it. Replaces the extension's own "+18" mark,
 * which nearly every Spanish site has because some of its series are adult.
 */
@Composable
private fun ClaseDeFuente(f: Fuente) {
    val kaori = LocalKaori.current
    val version by kaori.filtro.version.collectAsState()
    val clase = remember(f, version) { kaori.claseFuente(f) }
    var menu by remember { mutableStateOf(false) }
    val color = when (clase) {
        ClaseFuente.GENERAL -> MaterialTheme.colorScheme.tertiary
        ClaseFuente.MIXTA -> MaterialTheme.colorScheme.onSurfaceVariant
        ClaseFuente.ADULTA -> MaterialTheme.colorScheme.error
    }
    Box {
        ConAyuda("Cómo trata Kaori esta fuente cuando ocultas el +18") {
            Text(
                clase.texto + "  ▾", style = MaterialTheme.typography.labelMedium, color = color,
                modifier = Modifier.clip(RoundedCornerShape(50)).border(1.dp, color.copy(alpha = 0.6f), RoundedCornerShape(50))
                    .clickable { menu = true }.padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        androidx.compose.material3.DropdownMenu(menu, { menu = false }) {
            for ((opcion, explicacion) in listOf(
                ClaseFuente.GENERAL to "Ninguna serie es +18",
                ClaseFuente.MIXTA to "Kaori mira cada serie (géneros)",
                ClaseFuente.ADULTA to "Todo es +18: se oculta entera",
            )) {
                androidx.compose.material3.DropdownMenuItem(
                    text = {
                        Column {
                            Text(opcion.texto + if (opcion == clase) "  ✓" else "")
                            Text(explicacion, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    },
                    onClick = {
                        menu = false
                        if (opcion != clase) {
                            kaori.cambiarClaseFuente(f, opcion)
                            kaori.avisar("${f.nombre}: ${opcion.texto.lowercase()}")
                        }
                    },
                )
            }
        }
    }
}

private val PESTANAS = listOf("Populares", "Recientes", "Buscar")
private val REINTENTOS_PAGINA = listOf(3_000L, 8_000L)

/** A source's lists with infinite scroll (Kaori 1's source page): a page that fails is retried after a pause
 *  (a busy site — Nexus — times out now and then), never taken as the end of the catalogue. */
@Composable
fun PantallaFuente(fuente: Fuente) {
    val kaori = LocalKaori.current
    val navegacion = LocalNavegacion.current
    val fuentes by kaori.fuentes.collectAsState()
    var pestana by remember(fuente) { mutableIntStateOf(0) }
    var texto by remember(fuente) { mutableStateOf("") }
    var busqueda by remember(fuente) { mutableStateOf<String?>(null) }
    DisposableEffect(fuente) {
        buscarEnFuenteDePrueba = { t -> pestana = 2; texto = t; busqueda = t }
        onDispose { buscarEnFuenteDePrueba = null }
    }
    val intro = recordarIntro { busqueda = texto.trim().ifEmpty { null } }
    Column(Modifier.fillMaxSize()) {
        Cabecera(fuente.titulo(fuentes), alVolver = { navegacion.volver() }) {
            Selector(PESTANAS, pestana, { pestana = it })
        }
        if (pestana == 2) {
            OutlinedTextField(
                texto, { texto = it }, singleLine = true, placeholder = { Text("Buscar en ${fuente.nombre}") },
                trailingIcon = { TextButton(onClick = intro::pulsar, enabled = texto.isNotBlank(), modifier = Modifier.padding(end = 6.dp)) { Text("Buscar") } },
                keyboardOptions = intro.teclado, keyboardActions = intro.acciones,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp).then(intro.modificador),
            )
        }
        val tipo = when (pestana) { 0 -> TipoListado.POPULAR; 1 -> TipoListado.LATEST; else -> TipoListado.SEARCH }
        if (tipo == TipoListado.SEARCH && busqueda == null) {
            Aviso("Busca en esta fuente", "Escribe un nombre y pulsa Intro o «Buscar». Si no encuentra nada, Kaori prueba sin acentos.")
        } else {
            ListaFuente(fuente, tipo, if (tipo == TipoListado.SEARCH) busqueda else null)
        }
    }
}

@Composable
private fun ListaFuente(fuente: Fuente, tipo: TipoListado, texto: String?) {
    val kaori = LocalKaori.current
    val navegacion = LocalNavegacion.current
    val ajustes by kaori.ajustes.valores.collectAsState()
    val mangas = remember(fuente, tipo, texto) { mutableStateListOf<Manga>() }
    var pagina by remember(fuente, tipo, texto) { mutableIntStateOf(0) }
    var hayMas by remember(fuente, tipo, texto) { mutableStateOf(true) }
    var cargando by remember(fuente, tipo, texto) { mutableStateOf(false) }
    var fallo by remember(fuente, tipo, texto) { mutableStateOf<String?>(null) }
    var consulta by remember(fuente, tipo, texto) { mutableStateOf(texto) }
    var filtroFlexible by remember(fuente, tipo, texto) { mutableStateOf<String?>(null) }
    var cambios by remember { mutableIntStateOf(0) }
    // Its own per list: sharing it, a search kept Populares' last visible card (23 of 24) and, its own 24 fitting
    // the same way, never moved it — page 2 never came
    val estado = remember(fuente, tipo, texto) { LazyGridState() }
    LaunchedEffect(Unit) { kaori.filtro.cambios.collect { cambios++ } }

    suspend fun siguiente() {
        if (cargando || !hayMas) return
        cargando = true
        fallo = null
        try {
            val numero = pagina + 1
            var resultado: kaori.nucleo.modelos.PaginaFuente? = null
            var ultimoError: Exception? = null
            for (espera in listOf(0L) + if (numero == 1) emptyList() else REINTENTOS_PAGINA) {
                if (espera > 0) delay(espera)
                try {
                    resultado = kaori.servidor.paginaFuente(fuente.id, tipo, numero, consulta)
                    break
                } catch (e: Exception) {
                    ultimoError = e
                }
            }
            var r = resultado ?: throw ultimoError!!
            // Nothing for the exact text: without accents, then a word stem ("operacion" finds "Operación")
            if (numero == 1 && r.mangas.isEmpty() && texto != null && filtroFlexible == null) {
                for ((alternativa, filtrar) in consultasMasFlexibles(texto)) {
                    val otra = runCatching { kaori.servidor.paginaFuente(fuente.id, tipo, 1, alternativa) }.getOrNull() ?: continue
                    val validos = if (filtrar) otra.mangas.filter { coincidenciaFlexible(texto, it.titulo) } else otra.mangas
                    if (validos.isNotEmpty()) {
                        consulta = alternativa
                        filtroFlexible = if (filtrar) texto else null
                        r = otra.copy(mangas = validos)
                        break
                    }
                }
            }
            val nuevos = r.mangas.filter { m -> mangas.none { it.id == m.id } }
                .filter { m -> filtroFlexible?.let { coincidenciaFlexible(it, m.titulo) } ?: true }
            mangas.addAll(nuevos)
            pagina = numero
            // A page with nothing new means the source is looping over the same results
            hayMas = r.hayMas && nuevos.isNotEmpty()
        } catch (e: Exception) {
            fallo = errorAmigable(e.message)
        } finally {
            cargando = false
        }
    }

    LaunchedEffect(fuente, tipo, texto) { siguiente() }
    LaunchedEffect(estado, fuente, tipo, texto) {
        // Also after each page arrives (its size is part of the key): a page that fits the screen asks for the next
        // one by itself, instead of waiting for a scroll that can't happen
        snapshotFlow { (estado.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) to mangas.size }.collect { (ultimo, total) ->
            if (ultimo >= total - 12 && fallo == null) siguiente()
        }
    }
    val visibles = remember(mangas.size, cambios, ajustes.modoRomance, ajustes.contenidoAdulto) { mangas.filter { !kaori.filtro.bloqueada(it) } }
    DisposableEffect(mangas.size, visibles.size, pagina, hayMas, cargando, fallo) {
        contarFuenteDePrueba = { "${visibles.size} visibles de ${mangas.size} · página $pagina · hayMas $hayMas · cargando $cargando · fallo $fallo" }
        onDispose { contarFuenteDePrueba = null }
    }
    Column(Modifier.fillMaxSize()) {
        Text(
            buildString {
                append("${visibles.size} series")
                if (mangas.size != visibles.size) append(" (${mangas.size - visibles.size} ocultas por tus filtros)")
                when {
                    cargando -> append(" · cargando…")
                    fallo != null && mangas.isNotEmpty() -> append(" · el sitio no respondió, desliza para reintentar")
                    !hayMas && mangas.isNotEmpty() -> append(" · no hay más")
                }
            },
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 22.dp),
        )
        when {
            mangas.isEmpty() && fallo != null -> Aviso("El sitio no respondió", fallo, "Reintentar", { fallo = null; hayMas = true })
            mangas.isEmpty() && cargando -> Cargando()
            mangas.isEmpty() -> Aviso("No se encontró nada")
            else -> LazyVerticalGrid(GridCells.Adaptive(168.dp), state = estado, contentPadding = ESPACIADO_PAGINA, modifier = Modifier.fillMaxSize().arrastrable(estado)) {
                items(visibles, key = { it.id }) { m -> TarjetaConMenu(m) }
            }
        }
    }
}


/** A series card with Kaori 1's right-click menu ("No mostrar esta serie"). */
@Composable
fun TarjetaConMenu(m: Manga, subtitulo: String? = null) {
    val kaori = LocalKaori.current
    val navegacion = LocalNavegacion.current
    var menu by remember { mutableStateOf(false) }
    Box {
        TarjetaManga(
            m.titulo, m.portada, subtitulo = subtitulo,
            difuminar = difuminada(m),
            alPulsar = { navegacion.abrir(Pantalla.Serie(m.id, m.titulo)) },
            alClicDerecho = { menu = true },
        )
        androidx.compose.material3.DropdownMenu(menu, { menu = false }) {
            androidx.compose.material3.DropdownMenuItem({ Text("Abrir") }, onClick = { menu = false; navegacion.abrir(Pantalla.Serie(m.id, m.titulo)) })
            androidx.compose.material3.DropdownMenuItem({ Text("No mostrar esta serie") }, onClick = {
                menu = false
                kaori.filtro.ocultar(m)
                kaori.avisar("«${m.titulo}» ya no se mostrará (Apariencia › Series ocultas)")
            })
            MarcasAdulto(m) { menu = false }
        }
    }
}

/**
 * «Marcar como contenido general» / «Marcar como +18» / «Quitar mi marca»: the user's word on a series, by title (the
 * same series in every source), over genres and source. For any series menu.
 */
@Composable
fun MarcasAdulto(m: Manga, cerrar: () -> Unit) {
    val kaori = LocalKaori.current
    val version by kaori.filtro.version.collectAsState()
    val adulta = remember(m, version) { kaori.esAdulta(m) }
    val marca = remember(m.titulo, version) { kaori.marcaSerie(m.titulo) }
    fun marcar(adulto: Boolean?, aviso: String) {
        cerrar()
        kaori.marcarSerie(m.titulo, adulto)
        kaori.avisar("«${m.titulo}»: $aviso")
    }
    if (adulta) androidx.compose.material3.DropdownMenuItem({ Text("Marcar como contenido general") }, onClick = { marcar(false, "contenido general") })
    else androidx.compose.material3.DropdownMenuItem({ Text("Marcar como +18") }, onClick = { marcar(true, "+18") })
    if (marca != null) androidx.compose.material3.DropdownMenuItem({ Text("Quitar mi marca (decide Kaori)") },
        onClick = { marcar(null, "Kaori vuelve a decidir si es +18") })
}

/** For the test scripts (Guion): search in the open source, and how its list stands. */
var buscarEnFuenteDePrueba: ((String) -> Unit)? = null
var contarFuenteDePrueba: (() -> String)? = null
