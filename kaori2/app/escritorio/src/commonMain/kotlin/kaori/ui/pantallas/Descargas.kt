package kaori.ui.pantallas

import androidx.compose.foundation.clickable
import kaori.ui.comun.ConAyuda
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kaori.app.Lectura
import kaori.app.Pantalla
import kaori.nucleo.modelos.Capitulo
import kaori.nucleo.modelos.EstadoDescargas
import kaori.nucleo.modelos.SerieDescargada
import kaori.ui.LocalKaori
import kaori.ui.comun.arrastrable
import kaori.ui.LocalNavegacion
import kaori.ui.comun.Aviso
import kaori.ui.comun.Cabecera
import kaori.ui.comun.Cargando
import kaori.ui.comun.Selector
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Descargas (Kaori 1's two tabs): what is downloading, and what is on disk (reads without internet). */
@Composable
fun PantallaDescargas() {
    var pestana by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Cabecera("Descargas") { Selector(listOf("En cola", "Descargados"), pestana, { pestana = it }) }
        if (pestana == 0) EnCola() else Descargados()
    }
}

@Composable
private fun EnCola() {
    val kaori = LocalKaori.current
    val cola = rememberLazyListState()
    val alcance = rememberCoroutineScope()
    var estado by remember { mutableStateOf<EstadoDescargas?>(null) }
    var vaciar by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            estado = runCatching { kaori.servidor.estadoDescargas() }.getOrNull() ?: estado
            delay(1000)
        }
    }
    fun orden(accion: suspend () -> Unit) = alcance.launch { runCatching { accion() }.onFailure { kaori.avisar("No se pudo: ${it.message}") } }
    val e = estado
    if (e == null) { Cargando(); return }
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(if (e.estado == "STARTED") "Descargando" else "En pausa", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.weight(1f))
        ConAyuda(if (e.estado == "STARTED") "Pausar descargas" else "Empezar descargas") {
            IconButton(onClick = { orden { if (e.estado == "STARTED") kaori.servidor.pararDescargas() else kaori.servidor.iniciarDescargas() } }) {
                Icon(if (e.estado == "STARTED") Icons.Default.Pause else Icons.Default.PlayArrow, if (e.estado == "STARTED") "Pausar descargas" else "Empezar descargas")
            }
        }
        ConAyuda("Vaciar la cola") { IconButton(onClick = { vaciar = true }, enabled = e.cola.isNotEmpty()) { Icon(Icons.Outlined.DeleteSweep, "Vaciar la cola") } }
    }
    if (e.cola.isEmpty()) {
        Aviso("No hay descargas en curso", "Los capítulos que mandes a descargar aparecerán aquí. Los ya descargados están en «Descargados»")
    } else LazyColumn(Modifier.fillMaxSize().arrastrable(cola), cola) {
        e.cola.groupBy { it.mangaTitulo }.forEach { (serie, descargas) ->
            item(serie) { Text(serie, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 22.dp, top = 14.dp)) }
            items(descargas, key = { it.capituloId }) { d ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(d.capituloNombre)
                        LinearProgressIndicator(progress = { d.progreso.toFloat() }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                        if (d.estado == "ERROR") Text("Falló tras ${d.intentos} intentos", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                    }
                    if (d.estado == "ERROR") ConAyuda("Reintentar") { IconButton(onClick = { orden { kaori.servidor.quitarDeCola(d.capituloId); kaori.servidor.encolar(d.capituloId) } }) { Icon(Icons.Default.Refresh, "Reintentar") } }
                    ConAyuda("Quitar de la cola") { IconButton(onClick = { orden { kaori.servidor.quitarDeCola(d.capituloId) } }) { Icon(Icons.Default.Delete, "Quitar de la cola") } }
                }
            }
        }
    }
    if (vaciar) AlertDialog(
        onDismissRequest = { vaciar = false },
        title = { Text("¿Vaciar la cola de descargas?") },
        text = { Text("Se quitarán todos los capítulos en espera. Los que ya se descargaron se quedan.") },
        confirmButton = { TextButton(onClick = { vaciar = false; orden { kaori.servidor.vaciarCola() } }) { Text("Vaciar") } },
        dismissButton = { TextButton(onClick = { vaciar = false }) { Text("Cancelar") } },
    )
}

@Composable
private fun Descargados() {
    val kaori = LocalKaori.current
    val descargados = rememberLazyListState()
    val navegacion = LocalNavegacion.current
    val alcance = rememberCoroutineScope()
    var series by remember { mutableStateOf<List<SerieDescargada>?>(null) }
    var recarga by remember { mutableIntStateOf(0) }
    var borrar by remember { mutableStateOf<Pair<SerieDescargada, Capitulo>?>(null) }
    LaunchedEffect(recarga) { series = runCatching { kaori.servidor.capitulosDescargados() }.getOrDefault(emptyList()) }
    val lista = series
    when {
        lista == null -> Cargando()
        lista.isEmpty() -> Aviso("Todavía no has descargado nada", "Descarga capítulos desde la ficha de una serie para leerlos sin internet")
        else -> LazyColumn(Modifier.fillMaxSize().arrastrable(descargados), descargados) {
            lista.forEach { s ->
                item("s${s.id}") {
                    Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 12.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(s.titulo, fontWeight = FontWeight.Bold)
                            Text("${s.fuente} · ${s.capitulos.size} ${if (s.capitulos.size == 1) "capítulo descargado" else "capítulos descargados"}",
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = { navegacion.abrir(Pantalla.Serie(s.id, s.titulo)) }) { Text("Ver serie") }
                    }
                }
                items(s.capitulos, key = { "c${it.id}" }) { c ->
                    Row(Modifier.fillMaxWidth().clickable { navegacion.leer(Lectura(s.id, c.id, if (c.leido) 0 else maxOf(0, c.ultimaPaginaLeida - 1))) }
                        .padding(horizontal = 22.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(c.nombre)
                            when {
                                c.leido -> Text("Leído", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                c.ultimaPaginaLeida > 0 -> Text("Ibas por la página ${c.ultimaPaginaLeida}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        ConAyuda("Borrar la descarga") { IconButton(onClick = { borrar = s to c }) { Icon(Icons.Default.Delete, "Borrar la descarga") } }
                    }
                }
            }
        }
    }
    borrar?.let { (s, c) ->
        AlertDialog(
            onDismissRequest = { borrar = null },
            title = { Text("¿Borrar la descarga?") },
            text = { Text("«${c.nombre}» de ${s.titulo} se borrará del disco. Podrás volver a leerlo con internet o descargarlo otra vez.") },
            confirmButton = { TextButton(onClick = { borrar = null; alcance.launch { runCatching { kaori.servidor.borrarDescarga(c.id) }; recarga++ } }) { Text("Borrar") } },
            dismissButton = { TextButton(onClick = { borrar = null }) { Text("Cancelar") } },
        )
    }
}
