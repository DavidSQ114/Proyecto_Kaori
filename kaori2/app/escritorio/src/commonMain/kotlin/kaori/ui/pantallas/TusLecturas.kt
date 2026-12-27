package kaori.ui.pantallas

import kaori.nucleo.lecturas.dondeSeguir
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kaori.app.Lectura
import kaori.app.Pantalla
import kaori.nucleo.lecturas.EntradaHistorial
import kaori.nucleo.lecturas.diaLocal
import kaori.nucleo.modelos.Manga
import kaori.nucleo.red.epochMs
import kaori.ui.LocalKaori
import kaori.ui.historialVisible
import kaori.ui.LocalNavegacion
import kaori.ui.comun.colorPanel
import kaori.ui.comun.Aviso
import kaori.ui.comun.Cabecera
import kaori.ui.comun.ESPACIADO_PAGINA
import kaori.ui.comun.Insignia
import kaori.ui.comun.Portada
import kaori.ui.comun.TarjetaManga
import kaori.ui.comun.arrastrable
import kaori.ui.difuminada
import kotlinx.coroutines.delay

/** Kaori 1's groups, in this order (history.py SECTION_ORDER). */
private val GRUPOS = listOf("Con capítulos nuevos", "Hoy", "Esta semana", "Este mes", "Antes")

/** Which group a reading goes in: new chapters first, then by the day it was last read (the PC's days). */
private fun grupo(e: EntradaHistorial, hoy: Int): String {
    if (e.capitulosNuevos > 0) return GRUPOS[0]
    val dias = hoy - diaLocal(e.leidoEn.toLong())
    return when {
        dias <= 0 -> GRUPOS[1]
        dias <= 6 -> GRUPOS[2]
        dias <= 29 -> GRUPOS[3]
        else -> GRUPOS[4]
    }
}

/** "8 h 33 min" / "12 min" / "menos de 1 min". */
private fun duracion(segundos: Double): String {
    val minutos = (segundos / 60).toInt()
    if (minutos < 1) return "menos de 1 min"
    return if (minutos >= 60) "${minutos / 60} h ${minutos % 60} min" else "$minutos min"
}

private fun capitulosNuevos(n: Int) = if (n == 1) "1 capítulo nuevo" else "$n capítulos nuevos"

/** "Capítulo 78 · Página 2 de 17", or short for the cards: "Cap. 78 · 2/17". */
private fun posicion(e: EntradaHistorial, corta: Boolean = false): String {
    if (corta) {
        val cap = e.capituloNombre.replace("Capítulo", "Cap.").replace("Capitulo", "Cap.")
        return if (e.paginas > 0) "$cap · ${e.pagina}/${e.paginas}" else "$cap · pág. ${e.pagina}"
    }
    return if (e.paginas > 0) "${e.capituloNombre} · Página ${e.pagina} de ${e.paginas}" else "${e.capituloNombre} · Página ${e.pagina}"
}

private fun progreso(e: EntradaHistorial) = if (e.paginas > 0) (e.pagina.toFloat() / e.paginas).coerceAtMost(1f) else 0f

/**
 * Tus Lecturas (Kaori 1's history page): the most recent reading on top, big, to go on with it; the rest below
 * grouped — with new chapters, today, this week, this month, before. A card continues reading; its name opens
 * the series; right click for more.
 */
@Composable
fun PantallaTusLecturas() {
    val kaori = LocalKaori.current
    val todas by kaori.historial.lista.collectAsState()
    val entradas = historialVisible()  // +18 hidden: «Continuar» is the last general one, and the rest are general too
    val comprobando by kaori.comprobando.collectAsState()
    val ultima by kaori.ultimaComprobacion.collectAsState()
    val info by kaori.infoMangas.collectAsState()
    LaunchedEffect(todas.size) { runCatching { kaori.cargarInfo(todas.map { it.mangaId }) } }
    // "hace X min" stays right while the page is open
    var ahora by remember { mutableLongStateOf(epochMs()) }
    LaunchedEffect(Unit) { while (true) { delay(60_000); ahora = epochMs() } }
    // Read on the phone meanwhile (the server's web): it shows up here while the page is open
    LaunchedEffect(Unit) { while (true) { kaori.traerLecturas(); delay(30_000) } }

    Column(Modifier.fillMaxSize()) {
        Cabecera(
            "Tus Lecturas",
            when {
                comprobando -> "Buscando capítulos nuevos…"
                ultima > 0 -> "Última revisión: ${haceCuanto((ahora - ultima) / 1000)} · Kaori revisa sola cada pocas horas mientras está abierta"
                else -> "Kaori buscará capítulos nuevos de tus lecturas en unos minutos"
            },
        ) { TextButton(onClick = { kaori.buscarNovedades() }, enabled = !comprobando) { Text("Buscar capítulos nuevos") } }
        if (entradas.isEmpty()) {
            Aviso("Todavía no has leído nada", "Lo que leas aparecerá aquí para seguir donde lo dejaste.")
            return@Column
        }
        val hoy = diaLocal(ahora / 1000)
        val grupos = remember(entradas, hoy) { entradas.drop(1).groupBy { grupo(it, hoy) } }
        val rejilla = rememberLazyGridState()
        LazyVerticalGrid(GridCells.Adaptive(172.dp), Modifier.fillMaxSize().arrastrable(rejilla), rejilla, ESPACIADO_PAGINA) {
            item(span = { GridItemSpan(maxLineSpan) }) { Destacada(entradas.first(), ahora, info[entradas.first().mangaId]) }
            for (nombre in GRUPOS) {
                val del = grupos[nombre] ?: continue
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Row(Modifier.padding(start = 6.dp, top = 18.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(nombre, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        Text("${del.size}", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                    }
                }
                items(del, key = { it.mangaId }) { e -> Tarjeta(e, info[e.mangaId], ahora) }
            }
        }
    }
}

/** The most recent reading, big (Kaori 1's hero): where you left it, how long you've read it, and Continuar. */
@Composable
private fun Destacada(e: EntradaHistorial, ahora: Long, info: Manga?) {
    val kaori = LocalKaori.current
    val navegacion = LocalNavegacion.current
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp).background(colorPanel, RoundedCornerShape(16.dp))
            .padding(18.dp),
        horizontalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        Portada(e.portada, e.titulo, Modifier.width(150.dp).height(220.dp), difuminada(info ?: Manga(e.mangaId, e.titulo)), anchoMaximo = 480)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("CONTINUAR LEYENDO", style = MaterialTheme.typography.labelMedium, letterSpacing = 1.2.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold)
            Text(e.titulo, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable { navegacion.abrir(Pantalla.Serie(e.mangaId, e.titulo)) })
            if (e.capitulosNuevos > 0) Insignia(capitulosNuevos(e.capitulosNuevos), Modifier.padding(start = 0.dp))
            Text(posicion(e), style = MaterialTheme.typography.titleMedium)
            if (e.paginas > 0) LinearProgressIndicator(progress = { progreso(e) }, modifier = Modifier.widthIn(max = 360.dp))
            Text("Leído ${duracion(e.segundos)} en total · ${haceCuanto((ahora / 1000 - e.leidoEn.toLong()).coerceAtLeast(0))}",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            // Re-reading an earlier chapter: where you were stays one click away
            val version by kaori.progreso.version.collectAsState()
            val lejos = remember(version, e.mangaId, e.capituloId) {
                val todos = kaori.progreso.de(e.mangaId)
                kaori.progreso.masLejos(e.mangaId)?.takeIf { (id, p) -> id != e.capituloId && p.numero > (todos[e.capituloId]?.numero ?: Double.MAX_VALUE) }
            }
            lejos?.let { (_, p) ->
                Text("Estás repasando: ibas por el ${p.nombre}", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
            }
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { continuar(kaori, navegacion, e) }) {
                    Icon(Icons.Default.PlayArrow, null)
                    Text("  Continuar")
                }
                lejos?.let { (id, p) ->
                    FilledTonalButton(onClick = {
                        kaori.historial.marcarVisto(e.mangaId)
                        navegacion.leer(Lectura(e.mangaId, id, (p.pagina - 1).coerceAtLeast(0)))
                    }) { Text("Volver a donde ibas") }
                }
            }
        }
    }
}

/** Steam-library style card: cover with its progress, +N new chapters, name (a link to the series), where you are. */
@Composable
private fun Tarjeta(e: EntradaHistorial, info: Manga?, ahora: Long) {
    val kaori = LocalKaori.current
    val navegacion = LocalNavegacion.current
    var menu by remember { mutableStateOf(false) }
    Box {
        TarjetaManga(
            e.titulo, e.portada,
            subtitulo = posicion(e, corta = true),
            insignia = if (e.capitulosNuevos > 0) "+${e.capitulosNuevos}" else null,
            progreso = if (e.paginas > 0) progreso(e) else null,
            difuminar = difuminada(info ?: Manga(e.mangaId, e.titulo)),
            alPulsar = { continuar(kaori, navegacion, e) },
            alClicDerecho = { menu = true },
            alPulsarTitulo = { navegacion.abrir(Pantalla.Serie(e.mangaId, e.titulo)) },
        )
        DropdownMenu(menu, onDismissRequest = { menu = false }) {
            Text("Leído ${duracion(e.segundos)} · ${haceCuanto((ahora / 1000 - e.leidoEn.toLong()).coerceAtLeast(0))}",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
            DropdownMenuItem({ Text("Continuar leyendo") }, onClick = { menu = false; continuar(kaori, navegacion, e) })
            DropdownMenuItem({ Text("Ver capítulos") }, onClick = { menu = false; navegacion.abrir(Pantalla.Serie(e.mangaId, e.titulo)) })
            DropdownMenuItem({ Text("Quitar de Tus Lecturas") }, onClick = { menu = false; kaori.historial.quitar(e.mangaId); kaori.historial.guardar() })
            MarcasAdulto(info ?: Manga(e.mangaId, e.titulo)) { menu = false }
        }
    }
}

private fun continuar(kaori: kaori.app.Kaori, navegacion: kaori.app.Navegacion, e: EntradaHistorial) {
    kaori.historial.marcarVisto(e.mangaId)
    // Read further on another device by the server's web (Acceso desde tu red)? Go on from there. The server's saved
    // chapters only (no trip to the site): if it doesn't answer, where Kaori left it.
    kaori.alcance.launch {
        val s = runCatching { kaori.servidor.capitulosGuardados(e.mangaId).nodes }.getOrNull()
            ?.let { dondeSeguir(it, e, null) }
        navegacion.leer(s?.let { Lectura(e.mangaId, it.capitulo.id, it.pagina) } ?: Lectura(e.mangaId, e.capituloId, (e.pagina - 1).coerceAtLeast(0)))
    }
}

/** "ahora", "hace 5 min", "hace 3 h", "ayer", "hace 4 días" (Kaori 1's format_ago). */
fun haceCuanto(segundos: Long): String = when {
    segundos < 60 -> "ahora"
    segundos < 3600 -> "hace ${segundos / 60} min"
    segundos < 86400 -> "hace ${segundos / 3600} h"
    segundos < 172800 -> "ayer"
    else -> "hace ${segundos / 86400} días"
}
