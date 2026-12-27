package kaori.ui.pantallas

import androidx.compose.foundation.background
import kaori.ui.comun.LocalEstrecha
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kaori.app.Pantalla
import kaori.nucleo.anilist.Creador
import kaori.nucleo.anilist.EntradaAniList
import kaori.nucleo.identidad.Sinopsis
import kaori.ui.LocalKaori
import kaori.ui.comun.arrastrable
import kaori.ui.LocalNavegacion
import kaori.ui.comun.Aviso
import kaori.ui.comun.Cabecera
import kaori.ui.comun.ESPACIADO_PAGINA
import kaori.ui.comun.Etiqueta
import kaori.ui.comun.Portada
import kaori.ui.comun.panel
import kaori.ui.comun.abrirEnlace
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

private val ESTADOS_ANILIST = mapOf(
    "FINISHED" to "Finalizado", "RELEASING" to "En publicación", "NOT_YET_RELEASED" to "Próximamente",
    "CANCELLED" to "Cancelado", "HIATUS" to "En pausa",
)

private fun JsonObject.obj(clave: String) = this[clave] as? JsonObject
private fun JsonObject.txt(clave: String) = (this[clave] as? JsonPrimitive)?.contentOrNull
private fun JsonObject.num(clave: String) = (this[clave] as? JsonPrimitive)?.intOrNull

/** 12345 -> "12.345". */
private fun miles(n: Int) = n.toString().reversed().chunked(3).joinToString(".").reversed()

/**
 * A series as AniList knows it (Kaori 1's RankingDetailPage): cover, names, publication, genres, who made it,
 * the synopsis in Spanish and the community's reviews; "Buscar en mis fuentes" looks it up under every name.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PantallaFichaAniList(e: EntradaAniList) {
    val kaori = LocalKaori.current
    val navegacion = LocalNavegacion.current
    val ajustes by kaori.ajustes.valores.collectAsState()
    val alcance = rememberCoroutineScope()
    var media by remember(e.id) { mutableStateOf<JsonObject?>(null) }
    var error by remember(e.id) { mutableStateOf<String?>(null) }
    var intento by remember { mutableIntStateOf(0) }
    var sinopsis by remember(e.id) { mutableStateOf<String?>(null) }
    var nota by remember(e.id) { mutableStateOf("") }
    var creadores by remember(e.id) { mutableStateOf<List<Creador>>(emptyList()) }
    var buscando by remember { mutableStateOf(false) }

    LaunchedEffect(e.id, intento) {
        error = null
        try {
            media = kaori.anilist.detalles(e.id)
        } catch (x: CancellationException) {
            throw x
        } catch (x: Exception) {
            error = x.message ?: "AniList no respondió"
        }
    }
    LaunchedEffect(media) {
        val m = media ?: return@LaunchedEffect
        val descripcion = m.txt("description")
        if (Sinopsis.limpiar(descripcion).isEmpty()) {
            sinopsis = "AniList no tiene sinopsis de esta serie."
            return@LaunchedEffect
        }
        val (texto, traducida) = runCatching { kaori.sinopsis.enEspanol(e.id, descripcion) }.getOrDefault("" to false)
        sinopsis = texto.ifEmpty { Sinopsis.limpiar(descripcion) }
        nota = if (traducida) "Sinopsis y reseñas de AniList, traducidas automáticamente"
        else "Sinopsis de AniList en inglés: el traductor no está disponible ahora (se reintentará)"
    }
    LaunchedEffect(e.id) { creadores = runCatching { kaori.anilist.creadoresDe(e.id) }.getOrDefault(emptyList()) }

    val m = media
    val titulo = m?.obj("title")
    val otros = listOfNotNull(titulo?.txt("romaji"), titulo?.txt("native")).filter { it.isNotEmpty() && it != e.titulo }
    val datos = m?.let {
        val inicio = it.obj("startDate")?.num("year")
        val fin = it.obj("endDate")?.num("year")
        listOfNotNull(
            ESTADOS_ANILIST[it.txt("status")],
            inicio?.let { a -> "$a–${fin ?: ""}" },
            it.num("chapters")?.let { n -> "$n capítulos" },
            it.num("volumes")?.let { n -> "$n tomos" },
            it.num("favourites")?.takeIf { n -> n > 0 }?.let { n -> "♥ ${miles(n)} favoritos" },
        ).joinToString("  ·  ")
    }
    val portada = m?.obj("coverImage")?.txt("extraLarge") ?: e.portada
    val web = m?.txt("siteUrl")
    val resenas = (m?.obj("reviews")?.get("nodes") as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()

    Column(Modifier.fillMaxSize()) {
        Cabecera(e.titulo, alVolver = { navegacion.volver() })
        val lista = rememberLazyListState()
        LazyColumn(Modifier.fillMaxSize().arrastrable(lista), lista, contentPadding = ESPACIADO_PAGINA) {
            item {
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp).panel().padding(if (LocalEstrecha.current) 14.dp else 20.dp), horizontalArrangement = Arrangement.spacedBy(if (LocalEstrecha.current) 14.dp else 26.dp)) {
                    Portada(portada, e.titulo, Modifier.width(if (LocalEstrecha.current) 120.dp else 230.dp).height(if (LocalEstrecha.current) 178.dp else 340.dp),
                        difuminar = e.adulto && ajustes.contenidoAdulto == "difuminar", anchoMaximo = 1000)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(e.titulo, style = if (LocalEstrecha.current) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        if (otros.isNotEmpty()) Text(otros.joinToString(" · "), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            listOfNotNull(e.puesto.takeIf { it > 0 }?.let { "#$it en el ranking" }, e.nota?.takeIf { it > 0 }?.let { "★ $it" } ?: "★ sin nota", e.tipo,
                                if (e.adulto) "+18" else null, if (e.bl) "BL" else null, if (e.gl) "GL" else null).joinToString("  ·  "),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        if (!datos.isNullOrEmpty()) Text(datos, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        val generos = (m?.get("genres") as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: e.generos.orEmpty()
                        if (generos.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            generos.forEach { Etiqueta(generoEs(it)) }
                        }
                        if (creadores.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            creadores.forEach { c ->
                                Etiqueta("${c.rol}: ${c.nombre ?: "?"}") {
                                    navegacion.abrir(Pantalla.Autor(c.id, c.nombre ?: "", ajustes.paraTiAdultoVisible, ajustes.modoRomance))
                                }
                            }
                        }
                        FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Button(enabled = !buscando, onClick = {
                                buscando = true
                                alcance.launch { try { buscarEnMisFuentes(kaori, navegacion, e) } finally { buscando = false } }
                            }) { Text(if (buscando) "Preparando nombres…" else "Buscar en mis fuentes") }
                            OutlinedButton(enabled = web != null, onClick = { web?.let(::abrirEnlace) }) { Text("Ver en AniList") }
                        }
                    }
                }
            }
            when {
                error != null && m == null -> item {
                    Aviso("No se pudo cargar la información", error, "Reintentar", { intento++ }, Modifier.fillMaxWidth())
                }
                m == null -> item { Row(Modifier.padding(24.dp)) { CircularProgressIndicator() } }
                else -> {
                    item {
                        Column(Modifier.padding(top = 10.dp).fillMaxWidth().panel().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("De qué trata", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            SelectionContainer {
                                Text(sinopsis ?: "Traduciendo la sinopsis…", color = if (sinopsis == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onBackground)
                            }
                            if (nota.isNotEmpty()) Text(nota, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    item {
                        Column(Modifier.padding(top = 18.dp, start = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Reseñas de la comunidad", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            if (resenas.isEmpty()) Text("Todavía no hay reseñas.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    items(resenas) { r -> Resena(r) }
                }
            }
        }
    }
}

@Composable
private fun Resena(r: JsonObject) {
    val kaori = LocalKaori.current
    val resumen = r.txt("summary").orEmpty()
    var traducido by remember(resumen) { mutableStateOf(resumen) }
    LaunchedEffect(resumen) { if (resumen.isNotEmpty()) traducido = runCatching { kaori.sinopsis.corto(resumen) }.getOrDefault(resumen) }
    Column(
        Modifier.fillMaxWidth().padding(vertical = 5.dp).panel(RoundedCornerShape(12.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("“$traducido”", fontWeight = FontWeight.SemiBold)
        Text("★ ${r.num("score") ?: "?"}/100  ·  por ${r.obj("user")?.txt("name") ?: "?"}  ·  ${r.num("rating") ?: 0} de ${r.num("ratingAmount") ?: 0} lo encontraron útil",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
