@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package kaori.ui.pantallas

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import kaori.ui.comun.LocalEstrecha
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kaori.app.Pantalla
import kaori.nucleo.lecturas.EstadoLectura
import kaori.nucleo.lecturas.Progreso
import kaori.nucleo.modelos.Manga
import kaori.ui.LocalKaori
import kaori.ui.comun.arrastrable
import kaori.ui.difuminada
import kaori.ui.LocalNavegacion
import kaori.ui.comun.Aviso
import kaori.ui.comun.Cabecera
import kaori.ui.comun.Cargando
import kaori.ui.comun.ESPACIADO_PAGINA
import kaori.ui.comun.Selector
import kaori.ui.comun.TarjetaManga
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.ViewModule
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import kaori.ui.comun.ConAyuda

private val MODOS_ADULTO_BIBLIOTECA = listOf("all" to "Todas", "no" to "Sin +18", "only" to "Solo +18")
private val TAMANOS = listOf("small" to ("Pequeñas" to 132), "medium" to ("Medianas" to 168), "large" to ("Grandes" to 212))
private val ORDENES = listOf("updated" to "Actualizada recientemente", "name" to "Nombre", "progress" to "Progreso", "added" to "Añadida recientemente")

/** Biblioteca as a tracker (Kaori 1's library page): tabs by status, several orders, right click to change status. */
@Composable
fun PantallaBiblioteca() {
    val kaori = LocalKaori.current
    val navegacion = LocalNavegacion.current
    val biblioteca by kaori.biblioteca.collectAsState()
    val historial by kaori.historial.lista.collectAsState()
    val version by kaori.tracker.version.collectAsState()
    val ajustes by kaori.ajustes.valores.collectAsState()
    var pestana by remember { mutableStateOf<EstadoLectura?>(null) }
    var progresos by remember { mutableStateOf<Map<Int, Progreso>>(emptyMap()) }
    var menuOrden by remember { mutableStateOf(false) }
    var buscar by remember { mutableStateOf("") }
    val versionFiltro by kaori.filtro.version.collectAsState()

    LaunchedEffect(Unit) { runCatching { kaori.cargarBiblioteca() } }
    // Chapters ahead of where you left each series and how far into it you are: one query
    LaunchedEffect(biblioteca, historial) {
        val lista = biblioteca ?: return@LaunchedEffect
        val datos = runCatching { kaori.servidor.datosCalendario(lista.map { it.id }) }.getOrDefault(emptyList())
        progresos = datos.associate { s ->
            val e = historial.firstOrNull { it.mangaId == s.id }
            val actual = e?.let { Progreso.numeroCapitulo(null, it.capituloNombre) }
            s.id to Progreso.de(actual, s.capitulos.map { it.numero })
        }
    }

    // +18 and the name search narrow the whole library (the tabs' counts too)
    val adultas = remember(biblioteca, versionFiltro) { biblioteca.orEmpty().filter { kaori.esAdulta(it) }.map { it.id }.toSet() }
    // +18 set to «Ocultar» (Apariencia, Ctrl+Shift+H): the library is only its general series, and nothing tells there are more
    val ocultarAdulto = ajustes.contenidoAdulto == "ocultar"
    val todas = if (ocultarAdulto) biblioteca?.filter { it.id !in adultas } else biblioteca
    val lista = todas?.filter { m ->
        (ocultarAdulto || when (ajustes.bibliotecaAdulto) { "no" -> m.id !in adultas; "only" -> m.id in adultas; else -> true }) &&
            (buscar.isBlank() || buscar.trim().lowercase().let { b -> m.titulo.lowercase().contains(b) })
    }
    DisposableEffect(lista) {
        bibliotecaDePrueba = { t -> buscar = t }
        contarBibliotecaDePrueba = { "${lista?.size ?: 0} de ${todas?.size ?: 0}, +18: ${adultas.size}, filtro ${if (ocultarAdulto) "ocultar" else ajustes.bibliotecaAdulto}, tamaño ${ajustes.tamanoBiblioteca}" }
        onDispose { bibliotecaDePrueba = null; contarBibliotecaDePrueba = null }
    }
    val tamano = TAMANOS.firstOrNull { it.first == ajustes.tamanoBiblioteca } ?: TAMANOS[1]
    Column(Modifier.fillMaxSize()) {
        Cabecera("Biblioteca", when {
            todas == null -> ""
            lista!!.size == todas.size -> "${todas.size} series"
            else -> "${lista.size} de ${todas.size} series"
        }) {
            OutlinedTextField(
                buscar, { buscar = it }, singleLine = true,
                placeholder = { Text(if (LocalEstrecha.current) "Buscar…" else "Buscar en tu biblioteca", style = MaterialTheme.typography.bodyMedium, maxLines = 1) },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = if (buscar.isNotEmpty()) ({
                    ConAyuda("Borrar") { IconButton(onClick = { buscar = "" }) { Icon(Icons.Default.Close, "Borrar") } }
                }) else null,
                textStyle = MaterialTheme.typography.bodyMedium,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.width(if (LocalEstrecha.current) 190.dp else 280.dp)
                    .onKeyEvent { if (it.type == KeyEventType.KeyUp && it.key == Key.Escape) { buscar = ""; true } else false },
            )
            ConAyuda("Tamaño de las tarjetas: ${tamano.second.first}") {
                IconButton(onClick = {
                    val siguiente = TAMANOS[(TAMANOS.indexOf(tamano) + 1) % TAMANOS.size].first
                    kaori.ajustes.cambiar { it.copy(tamanoBiblioteca = siguiente) }
                }) { Icon(if (tamano.first == "large") Icons.Outlined.ViewModule else Icons.Outlined.GridView, "Tamaño de las tarjetas") }
            }
            Box {
                TextButton(onClick = { menuOrden = true }) { Text(ORDENES.first { it.first == ajustes.ordenBiblioteca }.second) }
                DropdownMenu(menuOrden, { menuOrden = false }) {
                    ORDENES.forEach { (clave, nombre) ->
                        DropdownMenuItem({ Text(nombre) }, onClick = { menuOrden = false; kaori.ajustes.cambiar { it.copy(ordenBiblioteca = clave) } })
                    }
                }
            }
        }
        if (lista == null) {
            Cargando("Cargando tu biblioteca…")
            return@Column
        }
        val enLecturas = historial.map { it.mangaId }.toSet()
        fun estado(m: Manga) = version.let {
            kaori.tracker.estadoDe(m.id, m.estado, m.id in enLecturas, progresos[m.id] ?: Progreso.NINGUNO)
        }
        val conteo = lista.groupingBy { estado(it) }.eachCount()
        val opciones = listOf<EstadoLectura?>(null) + EstadoLectura.entries
        // A phone: the +18 filter goes under the tabs
        FlowRow(Modifier.fillMaxWidth().padding(horizontal = if (LocalEstrecha.current) 12.dp else 20.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Selector(
                opciones.map { if (it == null) "Todas · ${lista.size}" else "${it.nombre} · ${conteo[it] ?: 0}" },
                opciones.indexOf(pestana), { pestana = opciones[it] },
            )
            if (!LocalEstrecha.current) Spacer(Modifier.weight(1f))
            if (!ocultarAdulto) Selector(
                MODOS_ADULTO_BIBLIOTECA.map { (clave, nombre) ->
                    when (clave) { "no" -> "$nombre · ${todas!!.size - adultas.size}"; "only" -> "$nombre · ${adultas.size}"; else -> nombre }
                },
                MODOS_ADULTO_BIBLIOTECA.indexOfFirst { it.first == ajustes.bibliotecaAdulto }.coerceAtLeast(0),
                { i -> kaori.ajustes.cambiar { it.copy(bibliotecaAdulto = MODOS_ADULTO_BIBLIOTECA[i].first) } },
            )
        }
        val visibles = lista.filter { pestana == null || estado(it) == pestana }.let { l ->
            when (ajustes.ordenBiblioteca) {
                "name" -> l.sortedBy { it.titulo.lowercase() }
                "progress" -> l.sortedByDescending { progresos[it.id]?.fraccionLeida ?: 0.0 }
                "added" -> l.sortedByDescending { it.enBibliotecaDesde?.toDoubleOrNull() ?: 0.0 }
                else -> l.sortedByDescending { it.ultimaNovedad }
            }
        }
        if (visibles.isEmpty()) {
            when {
                todas!!.isEmpty() -> Aviso("Tu biblioteca está vacía", "Añade series con el corazón de su ficha.")
                buscar.isNotBlank() -> Aviso("Nada se llama «${buscar.trim()}»", "Prueba con otra parte del nombre.",
                    accion = "Borrar la búsqueda", alPulsar = { buscar = "" })
                ajustes.bibliotecaAdulto == "only" -> Aviso("No hay series +18 aquí", "Cambia el filtro a «Todas» para ver el resto.")
                else -> Aviso(if (pestana == null) "No hay series con este filtro" else "Nada en «${pestana!!.nombre}»",
                    "Añade series con el corazón de su ficha.")
            }
            return@Column
        }
        val rejilla = rememberLazyGridState()
        LazyVerticalGrid(GridCells.Adaptive(tamano.second.second.dp), state = rejilla, contentPadding = ESPACIADO_PAGINA, modifier = Modifier.fillMaxSize().arrastrable(rejilla)) {
            items(visibles, key = { it.id }) { m ->
                var menu by remember { mutableStateOf(false) }
                val p = progresos[m.id]
                Box {
                    TarjetaManga(
                        m.titulo, m.portada,
                        subtitulo = listOfNotNull(
                            estado(m).nombre.takeIf { kaori.tracker.elegido(m.id) || pestana == null },
                            p?.takeIf { it.capitulosPorDelante > 0 }?.let { "${it.capitulosPorDelante} por leer" },
                        ).joinToString(" · "),
                        insignia = p?.capitulosPorDelante?.takeIf { it > 0 }?.toString(),
                        progreso = p?.fraccionLeida?.toFloat()?.takeIf { it > 0f },
                        difuminar = difuminada(m),
                        alPulsar = { navegacion.abrir(Pantalla.Serie(m.id, m.titulo)) },
                        alClicDerecho = { menu = true },
                    )
                    DropdownMenu(menu, { menu = false }) {
                        EstadoLectura.entries.forEach { e ->
                            DropdownMenuItem({ Text(e.nombre) }, onClick = { menu = false; kaori.tracker.ponerEstado(m.id, e) })
                        }
                        if (kaori.tracker.elegido(m.id)) {
                            DropdownMenuItem({ Text("Automático") }, onClick = { menu = false; kaori.tracker.ponerEstado(m.id, null) })
                        }
                        MarcasAdulto(m) { menu = false }
                    }
                }
            }
        }
    }
}

/** Test hooks (Guion): search the library and report what it shows. */
var bibliotecaDePrueba: ((String) -> Unit)? = null
var contarBibliotecaDePrueba: (() -> String)? = null
