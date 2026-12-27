@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package kaori.ui.pantallas

import androidx.compose.foundation.layout.FlowRow
import kaori.ui.comun.LocalTactil
import kaori.ui.comun.LocalEstrecha
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kaori.app.Kaori
import kaori.app.Navegacion
import kaori.app.Pantalla
import kaori.nucleo.anilist.EntradaAniList
import kaori.nucleo.anilist.ParaTi
import kaori.nucleo.identidad.Sinopsis
import kaori.ui.LocalKaori
import kaori.ui.comun.arrastrable
import kaori.ui.LocalNavegacion
import kaori.ui.comun.Aviso
import kaori.ui.comun.Cabecera
import kaori.ui.comun.Cargando
import kaori.ui.comun.Desplegable
import kaori.ui.comun.ESPACIADO_PAGINA
import kaori.ui.comun.Insignia
import kaori.ui.comun.Portada
import kaori.ui.comun.Selector
import kaori.ui.recordar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** AniList's genres in Spanish ("Slice of Life" -> "Recuentos de la vida"). */
fun generoEs(g: String) = Sinopsis.GENEROS_ES[g] ?: g

/** A series card from AniList (Ranking, Para ti, an author's works): cover with its badges, title, kind and score, a note. */
@Composable
fun TarjetaAniList(e: EntradaAniList, modifier: Modifier = Modifier, puesto: Int? = null, nota: String? = null, generos: Boolean = false) {
    val kaori = LocalKaori.current
    val navegacion = LocalNavegacion.current
    val ajustes by kaori.ajustes.valores.collectAsState()
    Column(modifier.clip(RoundedCornerShape(12.dp)).clickable { navegacion.abrir(Pantalla.FichaAniList(e)) }.padding(6.dp)) {
        Box {
            Portada(e.portada?.takeIf { it.isNotEmpty() }, e.titulo, Modifier.fillMaxWidth().aspectRatio(0.7f),
                difuminar = e.adulto && ajustes.contenidoAdulto == "difuminar", anchoMaximo = 480)
            puesto?.let { Insignia("#$it", Modifier.align(Alignment.TopStart)) }
            if (e.adulto) Insignia("+18", Modifier.align(Alignment.TopEnd), MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.onError)
            Row(Modifier.align(Alignment.BottomEnd)) {
                if (e.bl) Insignia("BL")
                if (e.gl) Insignia("GL")
            }
        }
        Text(e.titulo, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
        Text(listOfNotNull(e.tipo, e.nota?.takeIf { it > 0 }?.let { "★ $it" }).joinToString("  ·  "),
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (generos && !e.generos.isNullOrEmpty()) {
            Text(e.generos.orEmpty().take(3).joinToString(", ", transform = ::generoEs), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!nota.isNullOrEmpty()) {
            Text(nota, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary)
        }
    }
}

/**
 * A grid of AniList cards with optional headers across the whole width. Reaching the end calls [alFinal]
 * (the next page of the ranking, more recommendations…).
 */
@Composable
fun RejillaAniList(
    entradas: List<EntradaAniList>,
    estado: LazyGridState = rememberLazyGridState(),
    numerada: Boolean = false,
    generos: Boolean = false,
    nota: (EntradaAniList) -> String? = { null },
    cargandoMas: Boolean = false,
    alFinal: (() -> Unit)? = null,
    cabecera: LazyGridScope.() -> Unit = {},
) {
    val final by rememberUpdatedState(alFinal)
    LaunchedEffect(estado) {
        snapshotFlow { estado.layoutInfo.let { (it.visibleItemsInfo.lastOrNull()?.index ?: 0) >= it.totalItemsCount - 6 } }
            .distinctUntilChanged().collect { if (it) final?.invoke() }
    }
    LazyVerticalGrid(GridCells.Adaptive(168.dp), Modifier.fillMaxSize().arrastrable(estado), estado, ESPACIADO_PAGINA) {
        cabecera()
        itemsIndexed(entradas, key = { _, e -> e.id }) { i, e ->
            TarjetaAniList(e, puesto = if (numerada) i + 1 else e.puesto.takeIf { it > 0 }, nota = nota(e), generos = generos)
        }
        if (cargandoMas) item(span = { GridItemSpan(maxLineSpan) }) { Cargando("Cargando más…", Modifier.fillMaxWidth().height(90.dp)) }
    }
}

/** A title with a quieter subtitle beside it ("Más para ti  Lo que más recomiendan…"). */
@Composable
fun TituloSeccion(titulo: String, subtitulo: String? = null, modifier: Modifier = Modifier) {
    Row(modifier.padding(top = 10.dp, bottom = 4.dp, start = 6.dp), verticalAlignment = Alignment.Bottom) {
        Text(titulo, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        if (subtitulo != null) {
            Text(subtitulo, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 10.dp, bottom = 3.dp))
        }
    }
}

/** "Buscar en mis fuentes": every name the series goes by (Spanish ones too), then the Buscar section. */
suspend fun buscarEnMisFuentes(kaori: Kaori, navegacion: Navegacion, e: EntradaAniList) {
    val nombres = runCatching { kaori.nombres.paraEntrada(e) }.getOrNull()?.takeIf { it.isNotEmpty() }
        ?: e.titulosBusqueda.ifEmpty { listOf(e.titulo) }
    kaori.avisar("Buscando «${e.titulo}» en tus fuentes…")
    navegacion.buscar(nombres)
}

// --- Ranking ---

private val ORDENES = listOf("score" to "Mejor valorados", "popularity" to "Más populares", "trending" to "Tendencia")
private val TIPOS = listOf("all" to "Todos", "manga" to "Manga", "manhwa" to "Manhwa", "manhua" to "Manhua")
private val ADULTO_RANKING = listOf("no" to "Sin +18", "only" to "Solo +18", "all" to "Todo")
private val ROMANCE_RANKING = listOf("all" to "BL y GL: todo", "bl" to "Solo BL", "gl" to "Solo GL", "none" to "Sin BL/GL")

/** A list loaded page by page, kept while you visit other sections. */
class ListaPaginada {
    val entradas = mutableStateListOf<EntradaAniList>()
    var pagina by mutableIntStateOf(0)
    var hayMas by mutableStateOf(false)
    var cargando by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    /** What it was loaded for (filters): another value starts it again. */
    var para by mutableStateOf<String?>(null)
}

/** Ranking (Kaori 1's): AniList's best rated, most popular or trending, by kind, +18 and BL/GL. */
@Composable
fun PantallaRanking() {
    val kaori = LocalKaori.current
    val a by kaori.ajustes.valores.collectAsState()
    val lista = recordar("ranking") { ListaPaginada() }
    val alcance = rememberCoroutineScope()
    var intento by remember { mutableIntStateOf(0) }
    val filtros = listOf(a.rankingOrden, a.rankingTipo, a.rankingAdultoVisible, a.rankingRomance)
    suspend fun pagina(n: Int) = kaori.anilist.ranking(filtros[0], filtros[1], n, filtros[2], filtros[3])

    LaunchedEffect(filtros, intento) {
        if (lista.para == filtros.toString() && (lista.entradas.isNotEmpty() || lista.error != null) && intento == 0) return@LaunchedEffect
        lista.para = filtros.toString()
        lista.entradas.clear(); lista.error = null; lista.hayMas = false; lista.cargando = true
        try {
            val (entradas, mas) = pagina(1)
            lista.entradas += entradas; lista.pagina = 1; lista.hayMas = mas
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            lista.error = e.message ?: "AniList no respondió"
        } finally {
            lista.cargando = false
        }
    }
    fun mas() {
        if (lista.cargando || !lista.hayMas) return
        val para = lista.para
        lista.cargando = true
        alcance.launch {
            try {
                val (entradas, mas) = pagina(lista.pagina + 1)
                if (lista.para == para) {
                    lista.entradas += entradas.filter { e -> lista.entradas.none { it.id == e.id } }
                    lista.pagina++; lista.hayMas = mas
                }
            } catch (_: Exception) {
            } finally {
                lista.cargando = false
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Cabecera("Ranking") {
            Selector(ORDENES.map { it.second }, ORDENES.indexOfFirst { it.first == a.rankingOrden }, { i ->
                kaori.ajustes.cambiar { it.copy(rankingOrden = ORDENES[i].first) }
            })
        }
        // A phone: the filters wrap and the note goes on its own line under them
        val estrecha = LocalEstrecha.current
        FlowRow(Modifier.fillMaxWidth().padding(horizontal = if (estrecha) 14.dp else 22.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Desplegable(TIPOS, a.rankingTipo, { v -> kaori.ajustes.cambiar { it.copy(rankingTipo = v) } })
            if (a.contenidoAdulto != "ocultar") Desplegable(ADULTO_RANKING, a.rankingAdulto, { v -> kaori.ajustes.cambiar { it.copy(rankingAdulto = v) } })
            Desplegable(ROMANCE_RANKING, a.rankingRomance, { v -> kaori.ajustes.cambiar { it.copy(rankingRomance = v) } })
            if (!estrecha) Spacer(Modifier.weight(1f))
            Text("Datos de AniList · ${if (LocalTactil.current) "toca" else "haz clic en"} uno para ver de qué trata y buscarlo en tus fuentes",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = if (estrecha) Modifier.fillMaxWidth() else Modifier)
        }
        Spacer(Modifier.height(8.dp))
        when {
            lista.error != null && lista.entradas.isEmpty() -> Aviso("No se pudo cargar el ranking", lista.error, "Reintentar", { intento++ })
            lista.entradas.isEmpty() -> Cargando()
            else -> RejillaAniList(lista.entradas, generos = true, cargandoMas = lista.cargando, alFinal = ::mas)
        }
    }
}


/** An author's or artist's page (Kaori 1's CreatorPage): everything they made, most popular first. */
@Composable
fun PantallaAutor(p: Pantalla.Autor) {
    val kaori = LocalKaori.current
    val navegacion = LocalNavegacion.current
    var obras by remember(p) { mutableStateOf<List<EntradaAniList>?>(null) }
    var nombre by remember(p) { mutableStateOf(p.nombre) }
    var error by remember(p) { mutableStateOf(false) }
    var intento by remember { mutableIntStateOf(0) }
    LaunchedEffect(p, intento) {
        error = false
        try {
            val (n, todas) = kaori.anilist.obrasDe(p.staffId, incluirAdultos = p.adulto != "no")
            if (n.isNotEmpty()) nombre = n
            obras = todas.filter { (ParaTi.adultoOk(it, p.adulto) || p.adulto == "all") && ParaTi.romanceOk(it, p.romance) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            error = true
        }
    }
    Column(Modifier.fillMaxSize()) {
        Cabecera(nombre, alVolver = { navegacion.volver() })
        val lista = obras
        when {
            error -> Aviso("No se pudieron cargar sus obras", "AniList no respondió.", "Reintentar", { intento++ })
            lista == null -> Cargando()
            else -> RejillaAniList(lista, nota = { it.rol }) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text("${lista.size} obras en AniList · de la más popular a la menos", color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 6.dp, bottom = 8.dp))
                }
            }
        }
    }
}

