package kaori.ui.pantallas

import kaori.ui.comun.recordarIntro
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.automirrored.outlined.CompareArrows
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import kaori.app.Pantalla
import kaori.nucleo.busqueda.BuscadorGlobal
import kaori.nucleo.busqueda.EventoBusqueda
import kaori.nucleo.modelos.Fuente
import kaori.nucleo.modelos.Manga
import kaori.ui.LocalKaori
import kaori.ui.comun.arrastrable
import kaori.ui.LocalNavegacion
import kaori.ui.recordar
import kaori.ui.comun.Aviso
import kaori.ui.comun.Cabecera
import kaori.ui.comun.Cargando
import kaori.ui.comun.FilaHorizontal

/** Buscar (Kaori 1's search page): every source at once, the series under all its names, results as they come. */
/** What a search found and how far it got. */
class EstadoBusqueda(peticion: Pantalla.Busqueda?) {
    var texto by mutableStateOf(peticion?.nombres?.firstOrNull().orEmpty())
    var nombres by mutableStateOf(peticion?.nombres)
    var ronda by mutableIntStateOf(if (peticion != null) 1 else 0)
    /** The last round searched to the end. */
    var hecha by mutableIntStateOf(0)
    val resultados = mutableStateMapOf<String, List<Manga>>()
    val orden = mutableStateListOf<String>()
    val pendientes = mutableStateMapOf<String, Fuente>()
    var terminadas by mutableIntStateOf(0)
    var total by mutableIntStateOf(0)
    var reconociendo by mutableStateOf(false)
    var segunda by mutableStateOf<String?>(null)
}

@Composable
fun PantallaBusqueda(peticion: Pantalla.Busqueda?) {
    val kaori = LocalKaori.current
    val navegacion = LocalNavegacion.current
    val fuentes by kaori.fuentes.collectAsState()
    val buscador = remember { BuscadorGlobal(kaori.servidor) }
    // Kept while you open a series or the comparison from here (or visit other sections): back here, no new search
    val estado = recordar("busqueda") { EstadoBusqueda(peticion) }
    var texto by estado::texto
    var nombres by estado::nombres
    var ronda by estado::ronda
    val resultados = estado.resultados
    val orden = estado.orden
    val pendientes = estado.pendientes
    var terminadas by estado::terminadas
    var total by estado::total
    var reconociendo by estado::reconociendo
    var segunda by estado::segunda

    /** Every source that found it, side by side (chapters, freshness, image quality). */
    fun comparar() {
        val todas = kaori.fuentes.value
        val lista = orden.mapNotNull { id -> todas.firstOrNull { it.id == id }?.let { f -> f to resultados[id].orEmpty() } }.filter { it.second.isNotEmpty() }
        if (lista.isNotEmpty()) navegacion.abrir(Pantalla.Comparar(nombres?.firstOrNull() ?: texto.trim(), nombres.orEmpty(), lista))
    }

    LaunchedEffect(ronda) {
        if (ronda == 0 || estado.hecha == ronda) return@LaunchedEffect
        resultados.clear(); orden.clear(); pendientes.clear(); terminadas = 0; segunda = null
        if (fuentes.isEmpty()) runCatching { kaori.cargarFuentes() }
        // Typed text: MangaUpdates may recognise it as a known series with other names ("Ctrl+Alt+Resign" -> "Cambio de trabajo")
        val lista = nombres ?: run {
            reconociendo = true
            runCatching { kaori.nombres.paraTexto(texto.trim()) }.getOrDefault(listOf(texto.trim())).also { reconociendo = false; nombres = it }
        }
        val todas = kaori.fuentes.value.filterNot { kaori.fuenteOculta(it) }  // +18 hidden: not the adult-only sources
        total = todas.size
        buscador.buscar(lista, todas) { e ->
            when (e) {
                is EventoBusqueda.Buscando -> pendientes[e.fuente.id] = e.fuente
                is EventoBusqueda.Encontrado -> if (e.mangas.isNotEmpty()) {
                    resultados[e.fuente.id] = e.mangas
                    if (e.fuente.id !in orden) orden += e.fuente.id
                }
                is EventoBusqueda.Terminado -> { pendientes.remove(e.fuente.id); terminadas++ }
                is EventoBusqueda.SegundaRonda -> { total += e.fuentes; segunda = e.nombres.joinToString(" · ") { "«$it»" } }
            }
        }
        estado.hecha = ronda
        // From a series' «Buscar en otras fuentes»: the comparison as soon as every source answered (Kaori 1)
        if (peticion?.comparar == true && ronda == 1) comparar()
    }

    val listaResultados = rememberLazyListState()
    val intro = recordarIntro { if (texto.isNotBlank()) { nombres = null; ronda++ } }
    Column(Modifier.fillMaxSize()) {
        Cabecera("Buscar", alVolver = if (peticion != null) ({ navegacion.volver() }) else null) {
            OutlinedButton(onClick = ::comparar, enabled = orden.isNotEmpty()) {
                Icon(Icons.AutoMirrored.Outlined.CompareArrows, null)
                Text("  Comparar fuentes")
            }
        }
        OutlinedTextField(
            texto, { texto = it }, singleLine = true, leadingIcon = { Icon(Icons.Default.Search, null) },
            placeholder = { Text("Busca una serie en todas tus fuentes, aunque cada sitio la llame distinto") },
            // A button too: not everyone thinks of Enter (and a phone's keyboard may have none)
            trailingIcon = { TextButton(onClick = intro::pulsar, enabled = texto.isNotBlank(), modifier = Modifier.padding(end = 6.dp)) { Text("Buscar") } },
            keyboardOptions = intro.teclado, keyboardActions = intro.acciones,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).then(intro.modificador),
        )
        if (total > 0 && (pendientes.isNotEmpty() || terminadas < total)) {
            LinearProgressIndicator(progress = { (terminadas.toFloat() / total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp))
        }
        val lista = nombres
        if (lista != null && lista.size > 1) {
            Text("Buscando con sus nombres: " + lista.joinToString(" · ") { "«$it»" }, style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 22.dp, vertical = 2.dp))
        }
        segunda?.let { Text("Segunda vuelta con: $it", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 22.dp)) }
        if (pendientes.isNotEmpty() && orden.isNotEmpty()) {
            val n = pendientes.values.map { it.titulo(fuentes) }
            Text("Todavía buscando en ${n.take(3).joinToString(", ")}${if (n.size > 3) " y ${n.size - 3} más" else ""}…",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 22.dp, vertical = 4.dp))
        }
        when {
            ronda == 0 -> Aviso("Busca en todas tus fuentes", "Escribe el nombre de una serie, aunque cada sitio la llame distinto")
            reconociendo -> Cargando("Reconociendo la serie…")
            // Nothing to search in: say so instead of «Buscando…» forever
            estado.hecha == ronda && total == 0 -> Aviso("Todavía no hay fuentes donde buscar",
                "Si acabas de abrir Kaori, espera a que termine de preparar su servidor y vuelve a buscar. Si no, instala " +
                    "extensiones en Extensiones (las fuentes +18 solo cuentan con el contenido +18 activado en Apariencia).")
            orden.isEmpty() && pendientes.isEmpty() && terminadas >= total && total > 0 -> Aviso("No se encontró nada", "Puedes añadir más fuentes desde Explorar")
            orden.isEmpty() -> Cargando("Buscando en todas tus fuentes…")
            else -> LazyColumn(Modifier.fillMaxSize().arrastrable(listaResultados), listaResultados) {
                items(orden, key = { it }) { id ->
                    val f = fuentes.firstOrNull { it.id == id }
                    val mangas = resultados[id].orEmpty().filter { !kaori.filtro.bloqueada(it) }
                    if (f != null && mangas.isNotEmpty()) {
                        FilaHorizontal(f.titulo(fuentes), mangas, clave = { it.id }, alPulsarTitulo = { navegacion.abrir(Pantalla.DeFuente(f)) }) { m -> TarjetaConMenu(m) }
                    }
                }
            }
        }
    }
}

