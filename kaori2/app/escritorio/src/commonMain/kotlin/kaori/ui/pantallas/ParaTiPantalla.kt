@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package kaori.ui.pantallas

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.background
import kaori.ui.comun.LocalEstrecha
import kaori.ui.comun.ConAyuda
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kaori.app.Pantalla
import kaori.nucleo.anilist.Candidato
import kaori.nucleo.anilist.EntradaAniList
import kaori.nucleo.anilist.GrupoCreador
import kaori.nucleo.anilist.Identificada
import kaori.nucleo.anilist.ParaTi
import kaori.nucleo.anilist.Recomendacion
import kaori.nucleo.filtros.ModoRomance
import kaori.nucleo.red.epochMs
import kaori.ui.LocalKaori
import kaori.ui.comun.arrastrable
import kaori.ui.LocalNavegacion
import kaori.ui.comun.Cabecera
import kaori.ui.comun.Cargando
import kaori.ui.comun.Desplegable
import kaori.ui.comun.Portada
import kaori.ui.comun.Selector
import kaori.ui.recordar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

private const val TANDA_RECOMENDACIONES = 30  // added each time the end of the tab is reached
private const val TANDA_AUTORES = 5
private val MODOS_ADULTO = listOf("no" to "Sin +18", "all" to "Incluir +18", "only" to "Solo +18")
/** Tendencias: which country's rising series. */
private data class Pais(val clave: String, val nombre: String, val titulo: String, val subtitulo: String)
private val PAISES = listOf(
    Pais("manhwa", "Corea", "En tendencia en Corea", "Los manhwa que más están subiendo en AniList estos días"),
    Pais("manga", "Japón", "En tendencia en Japón", "Los manga que más están subiendo en AniList estos días"),
    Pais("manhua", "China", "En tendencia en China", "Los manhua que más están subiendo en AniList estos días"),
    Pais("all", "Todo", "En tendencia en todo el mundo", "Manga, manhwa y manhua que más están subiendo en AniList"),
)

/** What Para ti found, kept while you visit other sections (it takes a while: dozens of AniList requests). */
class EstadoParaTi {
    var identificadas by mutableStateOf<List<Identificada>?>(null)
    var progreso by mutableStateOf("Analizando tus lecturas…")
    var recomendaciones by mutableStateOf<List<Recomendacion>>(emptyList())
    var mostradas by mutableIntStateOf(0)
    val tendencias = mutableStateListOf<EntradaAniList>()
    var paginaTendencias by mutableIntStateOf(1)
    var hayMasTendencias by mutableStateOf(false)
    var cargandoTendencias by mutableStateOf(false)
    var paisTendencias by mutableStateOf("")
    val grupos = mutableStateListOf<GrupoCreador>()
    var candidatos: MutableList<Candidato> = mutableListOf()
    var cargandoAutores by mutableStateOf(false)
    var listo by mutableStateOf(false)
    /** The filters and readings the results are for; another value loads them again. */
    var para by mutableStateOf<String?>(null)
    var pestana by mutableIntStateOf(0)
}

/** Para ti (Kaori 1's): recommendations from everything you read, the authors and artists behind it, and what's trending. */
@Composable
fun PantallaParaTi() {
    val kaori = LocalKaori.current
    val a by kaori.ajustes.valores.collectAsState()
    val historial by kaori.historial.lista.collectAsState()
    val estado = recordar("parati") { EstadoParaTi() }
    val alcance = rememberCoroutineScope()
    var recarga by remember { mutableIntStateOf(0) }
    val adulto = a.paraTiAdultoVisible
    val romance = a.modoRomance
    val pais = a.paisTendencias
    val para = "$adulto|$romance|${historial.size}"
    fun quedan(l: List<EntradaAniList>) = l.filter { ParaTi.romanceOk(it, romance) }
    fun ahora() = epochMs() / 1000.0
    suspend fun ranking(o: String, p: String, n: Int, ad: String) = kaori.anilist.ranking(o, p, n, ad)

    suspend fun masAutores() {
        val identificadas = estado.identificadas ?: return
        estado.cargandoAutores = true
        try {
            var anadidos = 0
            while (estado.candidatos.isNotEmpty() && anadidos < TANDA_AUTORES) {
                val persona = estado.candidatos.removeAt(0)
                val grupo = ParaTi.grupoCreador(persona, identificadas, adulto) { id, ad -> kaori.anilist.obrasDe(id, ad) } ?: continue
                val obras = quedan(grupo.obras)
                if (obras.isNotEmpty()) { estado.grupos += grupo.copy(obras = obras); anadidos++ }
            }
        } finally {
            estado.cargandoAutores = false
        }
        // The next ones in the background, so scrolling down shows them at once
        for (persona in estado.candidatos.take(TANDA_AUTORES * 2)) runCatching { kaori.anilist.obrasDe(persona.id, adulto != "no") }
    }

    LaunchedEffect(para, recarga) {
        if (estado.para == para && estado.listo && recarga == 0) return@LaunchedEffect
        estado.para = para
        estado.listo = false
        try {
            val actuales = estado.identificadas
            if (actuales == null || actuales.size != historial.size) {
                estado.identificadas = ParaTi.identificarHistorial(
                    historial, { kaori.servidor.descripciones(it) }, { id, t, d -> kaori.identidad.identificar(id, t, d) },
                ) { i, n -> estado.progreso = "Reconociendo tus series en AniList y MangaUpdates… ${i + 1} de $n" }
            }
            val identificadas = estado.identificadas!!
            estado.progreso = "Buscando recomendaciones…"
            estado.recomendaciones = ParaTi.recomendar(identificadas, adulto, ahora()) { id, ad -> kaori.anilist.recomendacionesDe(id, ad) }
                .filter { ParaTi.romanceOk(it.entrada, romance) }
            estado.mostradas = minOf(estado.recomendaciones.size, 1 + TANDA_RECOMENDACIONES)
            val (tendencias, mas) = ParaTi.tendencias(adulto, ParaTi.leyendo(identificadas), 1, pais, ::ranking)
            estado.tendencias.clear(); estado.tendencias += quedan(tendencias)
            estado.paginaTendencias = 1; estado.hayMasTendencias = mas; estado.paisTendencias = pais
            estado.grupos.clear()
            estado.listo = true
            // The authors last: many slow AniList lookups
            estado.cargandoAutores = true
            estado.candidatos = ParaTi.candidatosCreadores(identificadas, ahora()) { kaori.anilist.creadoresDe(it) }.toMutableList()
            masAutores()
        } catch (e: CancellationException) {
            estado.cargandoAutores = false
            throw e
        }
    }

    // Another country in Tendencias: only that tab again
    LaunchedEffect(pais, estado.listo) {
        val identificadas = estado.identificadas
        if (!estado.listo || identificadas == null || estado.paisTendencias == pais) return@LaunchedEffect
        estado.cargandoTendencias = true
        estado.tendencias.clear()
        try {
            val (tendencias, mas) = ParaTi.tendencias(adulto, ParaTi.leyendo(identificadas), 1, pais, ::ranking)
            estado.tendencias += quedan(tendencias)
            estado.paginaTendencias = 1; estado.hayMasTendencias = mas; estado.paisTendencias = pais
        } finally {
            estado.cargandoTendencias = false
        }
    }

    Column(Modifier.fillMaxSize()) {
        Cabecera("Para ti") {
            Selector(listOf("Para ti", "Autores y artistas", "Tendencias"), estado.pestana, { estado.pestana = it })
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (a.contenidoAdulto != "ocultar") Selector(MODOS_ADULTO.map { it.second }, MODOS_ADULTO.indexOfFirst { it.first == adulto }, { i ->
                kaori.ajustes.cambiar { it.copy(paraTiAdulto = MODOS_ADULTO[i].first) }
            })
            // The same BL / GL choice as Apariencia (it hides them everywhere), like Kaori 1
            Desplegable(ModoRomance.entries.map { it.clave to it.texto }, romance, { v ->
                kaori.ajustes.cambiar { it.copy(modoRomance = v) }; kaori.filtro.avisarCambio()
            })
            Spacer(Modifier.weight(1f))
            ConAyuda("Volver a analizar tus lecturas") { IconButton(onClick = { estado.identificadas = null; recarga++ }) { Icon(Icons.Default.Refresh, "Volver a analizar tus lecturas") } }
        }
        val identificadas = estado.identificadas
        when {
            !estado.listo -> Cargando(estado.progreso)
            identificadas == null -> Cargando()
            estado.pestana == 0 -> PestanaRecomendaciones(estado, identificadas, pais)
            estado.pestana == 1 -> PestanaAutores(estado, adulto, romance) { alcance.launch { masAutores() } }
            else -> PestanaTendencias(estado, pais, alFinal = {
                if (!estado.cargandoTendencias && estado.hayMasTendencias) {
                    estado.cargandoTendencias = true
                    alcance.launch {
                        try {
                            val (mas, siguen) = ParaTi.tendencias(adulto, ParaTi.leyendo(identificadas), estado.paginaTendencias + 1, pais, ::ranking)
                            estado.tendencias += quedan(mas).filter { e -> estado.tendencias.none { it.id == e.id } }
                            estado.paginaTendencias++; estado.hayMasTendencias = siguen
                        } finally {
                            estado.cargandoTendencias = false
                        }
                    }
                }
            })
        }
    }
}

@Composable
private fun PestanaRecomendaciones(estado: EstadoParaTi, identificadas: List<Identificada>, pais: String) {
    val recs = estado.recomendaciones
    val conocidas = identificadas.count { it.second?.anilistId?.takeIf { id -> id != 0 } != null }
    RejillaAniList(
        recs.drop(1).take(maxOf(0, estado.mostradas - 1)).map { it.entrada },
        nota = { e -> ParaTi.porque(recs.firstOrNull { it.entrada.id == e.id }?.razones.orEmpty()) },
        alFinal = { if (estado.mostradas < recs.size) estado.mostradas = minOf(recs.size, estado.mostradas + TANDA_RECOMENDACIONES) },
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) { Resumen(identificadas) }
        if (recs.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    if (conocidas > 0) "Sin recomendaciones con este filtro."
                    else "Aún no reconocemos ninguna de tus lecturas: sigue leyendo y Kaori las irá reconociendo en AniList.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(6.dp),
                )
            }
            // Never an empty tab (a friend's first days): what's trending meanwhile
            if (estado.tendencias.isNotEmpty()) {
                val p = PAISES.first { it.clave == pais }
                item(span = { GridItemSpan(maxLineSpan) }) { TituloSeccion("Mientras tanto", p.titulo) }
                estado.tendencias.take(TANDA_RECOMENDACIONES).forEachIndexed { i, e ->
                    item(key = "t${e.id}") { TarjetaAniList(e, puesto = i + 1) }
                }
            }
        } else {
            item(span = { GridItemSpan(maxLineSpan) }) { Destacada(recs.first()) }
            if (recs.size > 1) item(span = { GridItemSpan(maxLineSpan) }) {
                TituloSeccion("Más para ti", "Lo que más recomiendan los lectores de lo que tú lees")
            }
        }
    }
}

/** "Según 18 de tus 30 lecturas" and the ones not recognised, to open them. */
@Composable
private fun Resumen(identificadas: List<Identificada>) {
    val navegacion = LocalNavegacion.current
    val desconocidas = identificadas.filter { it.second?.anilistId?.takeIf { id -> id != 0 } == null }.map { it.first }
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.padding(start = 6.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Según ${identificadas.size - desconocidas.size} de tus ${identificadas.size} lecturas", color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (desconocidas.isNotEmpty()) Box {
            TextButton(onClick = { menu = true }) { Text("${desconocidas.size} sin reconocer") }
            DropdownMenu(menu, { menu = false }) {
                Text("AniList no las reconoció; ábrelas para verlas:", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                for (e in desconocidas) DropdownMenuItem({ Text(e.titulo) }, onClick = { menu = false; navegacion.abrir(Pantalla.Serie(e.mangaId, e.titulo)) })
            }
        }
    }
}

/** The best match, big: its blurred cover behind, the reasons, and what to do with it. */
@Composable
private fun Destacada(r: Recomendacion) {
    val kaori = LocalKaori.current
    val navegacion = LocalNavegacion.current
    val ajustes by kaori.ajustes.valores.collectAsState()
    val alcance = rememberCoroutineScope()
    var buscando by remember { mutableStateOf(false) }
    val e = r.entrada
    val difuminar = e.adulto && ajustes.contenidoAdulto == "difuminar"
    val estrecha = LocalEstrecha.current
    Box(Modifier.fillMaxWidth().padding(vertical = 10.dp).then(if (estrecha) Modifier.heightIn(min = 240.dp) else Modifier.height(330.dp))
        .clip(RoundedCornerShape(18.dp))) {
        Portada(e.portada, null, Modifier.matchParentSize().blur(40.dp), anchoMaximo = 200)
        Box(Modifier.matchParentSize().background(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.82f), Color.Black.copy(alpha = 0.45f)))))
        Row((if (estrecha) Modifier.fillMaxWidth() else Modifier.fillMaxSize()).padding(if (estrecha) 14.dp else 24.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (LocalEstrecha.current) 14.dp else 24.dp)) {
            Portada(e.portada, e.titulo, Modifier.width(if (LocalEstrecha.current) 110.dp else 190.dp).height(if (LocalEstrecha.current) 158.dp else 272.dp), difuminar, anchoMaximo = 480)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("TU MEJOR COINCIDENCIA", style = MaterialTheme.typography.labelMedium, letterSpacing = 1.5.sp,
                    color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                Text(e.titulo, style = if (estrecha) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(e.tipo, e.nota?.takeIf { it > 0 }?.let { "★ $it" }, if (e.adulto) "+18" else null).joinToString("  ·  "),
                    style = MaterialTheme.typography.titleMedium)
                if (!e.generos.isNullOrEmpty()) Text(e.generos.orEmpty().take(5).joinToString(", ", transform = ::generoEs), color = MaterialTheme.colorScheme.onSurfaceVariant)
                ParaTi.porque(r.razones).takeIf { it.isNotEmpty() }?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(enabled = !buscando, onClick = {
                        buscando = true
                        alcance.launch { try { buscarEnMisFuentes(kaori, navegacion, e) } finally { buscando = false } }
                    }) { Text(if (buscando) "Preparando nombres…" else "Buscar en mis fuentes") }
                    OutlinedButton(onClick = { navegacion.abrir(Pantalla.FichaAniList(e)) }) { Text("Ver ficha") }
                }
            }
        }
    }
}

@Composable
private fun PestanaAutores(estado: EstadoParaTi, adulto: String, romance: String, alFinal: () -> Unit) {
    val navegacion = LocalNavegacion.current
    val lista = rememberLazyListState()
    LaunchedEffect(lista) {
        snapshotFlow { lista.layoutInfo.let { (it.visibleItemsInfo.lastOrNull()?.index ?: 0) >= it.totalItemsCount - 2 } }
            .distinctUntilChanged().collect { if (it && !estado.cargandoAutores && estado.candidatos.isNotEmpty()) alFinal() }
    }
    LazyColumn(Modifier.fillMaxSize().arrastrable(lista), lista, PaddingValues(start = 22.dp, end = 22.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        item {
            Text(
                if (estado.grupos.isEmpty() && !estado.cargandoAutores) "Aún no conocemos a los autores de lo que lees."
                else "Otras obras de quienes escribieron o dibujaron tus series. Pulsa un nombre para ver todas sus obras.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp),
            )
        }
        items(estado.grupos, key = { it.id }) { g ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(42.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
                        Text(g.nombre.take(1).uppercase().ifEmpty { "?" }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    Column {
                        Text(g.nombre, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable { navegacion.abrir(Pantalla.Autor(g.id, g.nombre, adulto, romance)) })
                        Text("${g.rol}  ·  ${ParaTi.porque(g.porque)}", style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                val obras = rememberLazyListState()
                LazyRow(Modifier.arrastrable(obras, horizontal = true), obras, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(g.obras, key = { it.id }) { e -> TarjetaAniList(e, Modifier.width(158.dp)) }
                }
            }
        }
        if (estado.cargandoAutores) item { Cargando("Buscando a los autores y artistas de lo que lees…", Modifier.fillMaxWidth().height(90.dp)) }
    }
}

@Composable
private fun PestanaTendencias(estado: EstadoParaTi, pais: String, alFinal: () -> Unit) {
    val kaori = LocalKaori.current
    val p = PAISES.first { it.clave == pais }
    RejillaAniList(estado.tendencias, numerada = true, cargandoMas = estado.cargandoTendencias, alFinal = alFinal) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(start = 6.dp, top = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Selector(PAISES.map { it.nombre }, PAISES.indexOf(p), { i -> kaori.ajustes.cambiar { it.copy(paisTendencias = PAISES[i].clave) } })
                TituloSeccion(p.titulo, p.subtitulo, Modifier.padding(start = 0.dp))
            }
        }
        if (estado.tendencias.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
            Text("No se pudieron cargar las tendencias.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(24.dp))
        }
    }
}
