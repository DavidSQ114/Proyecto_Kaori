package kaori.ui.pantallas

import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kaori.nucleo.texto.sinConexion
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kaori.app.Pantalla
import kaori.nucleo.busqueda.Analisis
import kaori.nucleo.busqueda.Comparar
import kaori.nucleo.busqueda.SaludFuente
import kaori.nucleo.busqueda.Salud
import kaori.nucleo.modelos.Fuente
import kaori.nucleo.modelos.Manga
import kaori.nucleo.red.epochMs
import kaori.nucleo.texto.errorFuente
import kaori.nucleo.texto.formatoActualizado
import kaori.nucleo.texto.mejorCoincidencia
import kaori.ui.LocalKaori
import kaori.ui.comun.arrastrable
import kaori.ui.LocalNavegacion
import kaori.ui.difuminada
import kaori.ui.comun.Aviso
import kaori.ui.comun.Cabecera
import kaori.ui.comun.Portada
import kaori.ui.recordar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

private const val A_LA_VEZ = 3  // sources analysed at the same time

/** 12.0 -> "12", 12.5 -> "12.5" (Python's :g). */
private fun numero(x: Double) = if (x == kotlin.math.floor(x)) x.toLong().toString() else x.toString()

/** One source in the comparison: the series it found and, once measured, what it has. */
class FilaComparacion(val fuente: Fuente, val manga: Manga, val otraSerie: Boolean) {
    var analisis by mutableStateOf<Analisis?>(null)
    var error by mutableStateOf<String?>(null)
    var insignias by mutableStateOf<List<Comparar.Insignia>>(if (otraSerie) listOf(Comparar.Insignia.OTRA_SERIE) else emptyList())
}

class EstadoComparacion {
    val filas = mutableStateListOf<FilaComparacion>()
    var hechas by mutableIntStateOf(0)
    var terminada by mutableStateOf(false)
}

/** A small badge: «Recomendada» in the accent colour, «Otra serie» as a warning. */
@Composable
private fun Distintivo(i: Comparar.Insignia) {
    val (fondo, color) = when (i) {
        Comparar.Insignia.RECOMENDADA -> MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.onPrimary
        Comparar.Insignia.OTRA_SERIE -> Color(0xFFFFB74D) to Color.Black
        else -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurface
    }
    Text(i.texto, style = MaterialTheme.typography.labelSmall, color = color, fontWeight = FontWeight.Bold,
        modifier = Modifier.background(fondo, RoundedCornerShape(6.dp)).padding(horizontal = 7.dp, vertical = 2.dp))
}

/**
 * Comparar fuentes (Kaori 1's ComparePage): the same series in every source that has it, with its chapters, last
 * update and image quality (two pages of the newest chapter); other series flagged, the best first.
 */
@Composable
fun PantallaComparar(p: Pantalla.Comparar) {
    val kaori = LocalKaori.current
    val navegacion = LocalNavegacion.current
    val fuentes by kaori.fuentes.collectAsState()
    val lista = rememberLazyListState()
    val estado = recordar("comparar") {
        EstadoComparacion().apply {
            val nombres = p.nombres.ifEmpty { listOf(p.consulta) }
            val elegidas = p.resultados.mapNotNull { (f, mangas) -> mejorCoincidencia(nombres, mangas) { it.titulo }?.let { f to it } }
            val otra = Comparar.otraSerie(elegidas.map { it.second.titulo }, p.nombres)
            elegidas.forEachIndexed { i, (f, m) -> filas += FilaComparacion(f, m, otra[i]) }
        }
    }
    LaunchedEffect(Unit) {
        if (estado.terminada) return@LaunchedEffect
        estado.hechas = 0
        val turno = Semaphore(A_LA_VEZ)
        coroutineScope {
            estado.filas.map { fila ->
                async {
                    turno.withPermit {
                        analizarFila(kaori.servidor, fila)
                    }
                    estado.hechas++
                }
            }.awaitAll()
        }
        // Best first: the complete ones, then the sharpest and freshest
        val (orden, insignias) = Comparar.ordenar(estado.filas.map { Comparar.Fila(it.analisis, it.otraSerie) })
        val filas = estado.filas.toList()
        filas.forEachIndexed { i, f -> f.insignias = insignias.getValue(i) }
        estado.filas.clear()
        estado.filas += orden.map { filas[it] }
        estado.terminada = true
        lista.scrollToItem(0)  // the reorder would otherwise keep the screen on the row that was on top
    }

    val total = estado.filas.size
    val alcance = rememberCoroutineScope()
    Column(Modifier.fillMaxSize()) {
        Cabecera("Comparar: ${p.consulta}", alVolver = { navegacion.volver() })
        if (total == 0) {
            Aviso("Ninguna fuente lo tiene", "No hubo resultados parecidos al título buscado.")
            return@Column
        }
        Text(
            if (!estado.terminada) "Analizando $total fuentes… (${estado.hechas}/$total)"
            else "$total ${if (total == 1) "fuente tiene" else "fuentes tienen"} «${p.consulta}» · primero las más completas, y entre ellas la de mejor calidad",
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 22.dp),
        )
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 14.dp).arrastrable(lista), lista, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(estado.filas, key = { it.fuente.id }) { fila ->
                FilaFuente(fila, fila.fuente.titulo(fuentes)) { alcance.launch { fila.error = null; analizarFila(kaori.servidor, fila) } }
            }
            item {
                Text("La calidad se mide descargando 2 páginas del capítulo más reciente de cada fuente. Más ancho = imagen más nítida.",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 14.dp))
            }
        }
    }
}

/** One source's analysis; a connection that didn't get through is tried once more (a phone switching networks). */
private suspend fun analizarFila(servidor: kaori.nucleo.servidor.Servidor, fila: FilaComparacion) {
    for (intento in 1..2) {
        try {
            fila.analisis = Comparar.analizar(servidor, fila.manga.id)
            fila.error = null
            return
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (intento == 1 && sinConexion(e.message)) { delay(2_000); continue }
            fila.error = errorFuente(e.message, e::class.simpleName.orEmpty().contains("Timeout"))
            return
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilaFuente(fila: FilaComparacion, nombreFuente: String, alReintentar: () -> Unit) {
    val navegacion = LocalNavegacion.current
    val a = fila.analisis
    Row(
        Modifier.fillMaxWidth().widthIn(max = 1100.dp).clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
            .clickable { navegacion.abrir(Pantalla.Serie(fila.manga.id, fila.manga.titulo)) }.padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Portada(fila.manga.portada, fila.manga.titulo, Modifier.size(64.dp, 92.dp), difuminada(fila.manga), anchoMaximo = 160)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            // The badges wrap under the name on a phone instead of squeezing it
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically) {
                Text(nombreFuente, fontWeight = FontWeight.Bold)
                fila.insignias.forEach { Distintivo(it) }
            }
            Text(fila.manga.titulo, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            when {
                a != null -> {
                    Text("${a.capitulos} capítulos · último: ${if (a.ultimo > 0) numero(a.ultimo) else "?"} · ${formatoActualizado(a.actualizado, epochMs() / 1000.0)}")
                    Text(if (a.ancho > 0) "Calidad ${a.calidad} · ${a.ancho} px de ancho · ${a.formato} · ~${a.kb} KB por página"
                        else "No se pudo medir la calidad de imagen", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                fila.error != null -> {
                    Text("No se pudo analizar esta fuente")
                    Text(fila.error!!, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = alReintentar, contentPadding = PaddingValues(horizontal = 0.dp)) { Text("Reintentar") }
                }
                else -> Text("Analizando…")
            }
        }
        if (a == null && fila.error == null) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
    }
}

// --- Ranking de fuentes ---

/** One source in the ranking and its measurement once done. */
class FilaSalud(val fuente: Fuente) {
    var resultado by mutableStateOf<SaludFuente?>(null)
}

class EstadoSalud {
    val filas = mutableStateListOf<FilaSalud>()
    var hechas by mutableIntStateOf(0)
    var terminada by mutableStateOf(false)
    var medicion by mutableIntStateOf(0)
    /** «Volver a medir»: ignore the measurements kept for a day. */
    var forzar = false
}

/**
 * Ranking de fuentes (Kaori 1's SourceHealthPage): the installed sources in your languages ranked by Kaori's own
 * measurements (works, speed, catalogue, image quality, activity), kept a day.
 */
@Composable
fun PantallaSaludFuentes() {
    val kaori = LocalKaori.current
    val navegacion = LocalNavegacion.current
    val fuentes by kaori.fuentes.collectAsState()
    val estado = recordar("salud") { EstadoSalud() }
    val lista = rememberLazyListState()
    LaunchedEffect(estado.medicion, fuentes) {
        if (fuentes.isEmpty() || (estado.terminada && !estado.forzar)) return@LaunchedEffect
        val forzar = estado.forzar
        estado.forzar = false
        estado.terminada = false
        estado.hechas = 0
        estado.filas.clear()
        estado.filas += fuentes.map { FilaSalud(it) }
        val turno = Semaphore(A_LA_VEZ)
        coroutineScope {
            estado.filas.map { fila ->
                async {
                    fila.resultado = (if (forzar) null else kaori.salud.guardada(fila.fuente.id))
                        ?: turno.withPermit { runCatching { kaori.salud.medir(fila.fuente) }.getOrNull() }
                    estado.hechas++
                }
            }.awaitAll()
        }
        // Best first: by score, then the fastest
        val ordenadas = estado.filas.sortedWith(compareByDescending<FilaSalud> { it.resultado?.puntaje ?: -1 }.thenBy { it.resultado?.segundos ?: 0.0 })
        estado.filas.clear()
        estado.filas += ordenadas
        estado.terminada = true
        lista.scrollToItem(0)  // the reorder would otherwise keep the screen on the row that was on top
    }

    val total = estado.filas.size
    Column(Modifier.fillMaxSize()) {
        Cabecera("Ranking de fuentes", alVolver = { navegacion.volver() }) {
            OutlinedButton(onClick = { estado.forzar = true; estado.medicion++ }, enabled = estado.terminada) { Text("Volver a medir") }
        }
        Text(
            if (!estado.terminada) "Midiendo tus fuentes… (${estado.hechas}/$total). Cada una tarda unos segundos la primera vez."
            else "$total fuentes instaladas en tus idiomas, de mejor a peor.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 22.dp),
        )
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 14.dp).arrastrable(lista), lista, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(estado.filas, key = { it.fuente.id }) { fila ->
                val r = fila.resultado
                val puesto = if (estado.terminada && r?.ok == true) estado.filas.indexOf(fila) + 1 else null
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                        .clickable { navegacion.abrir(Pantalla.DeFuente(fila.fuente)) }.padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(puesto?.let { "#$it" } ?: "", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(40.dp))
                    AsyncImage(fila.fuente.icono, null, modifier = Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("${fila.fuente.nombre}  ·  ${fila.fuente.idioma}", fontWeight = FontWeight.Bold)
                        when {
                            r == null -> Text("Midiendo…")
                            !r.ok -> Text("No funciona: ${r.error}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            else -> {
                                Text("Funciona · ${r.segundos} s en cargar · ${Salud.describirCatalogo(r)}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${if (r.ancho > 0) "Calidad ${r.calidad} (${r.ancho} px)" else "Calidad sin medir"} · último capítulo: ${formatoActualizado(r.actualizado, epochMs() / 1000.0)}",
                                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    Text(
                        when { r == null -> "…"; !r.ok -> "✕"; else -> r.puntaje.toString() },
                        style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                        color = if (r?.ok == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item {
                Text("Puntaje de 0 a 100 medido por Kaori: velocidad (20), tamaño del catálogo (25), calidad de imagen (30) y actividad (25). Se guarda un día; «Volver a medir» lo actualiza.",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 14.dp))
            }
        }
    }
}
