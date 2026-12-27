package kaori.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.widthIn
import kaori.ui.comun.ConAyuda
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.key
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import kaori.app.Navegacion
import kaori.app.Pantalla
import kaori.nucleo.lecturas.AvisoCapitulo
import kaori.nucleo.modelos.Manga
import kaori.nucleo.red.epochMs
import kaori.ui.comun.Portada
import kaori.ui.comun.arrastrable
import kaori.ui.pantallas.haceCuanto
import kotlinx.coroutines.delay

/** Opens the bell's panel, for the self-test script (Guion's "campana"). */
var abrirAvisosDePrueba: (() -> Unit)? = null

/**
 * The bell in the side bar: the new chapters Kaori found (every few hours, and every half hour on the day a series
 * usually comes out), with how many you haven't seen. Opening it marks them as seen; a notice opens its series.
 */
@Composable
fun CampanaAvisos(navegacion: Navegacion) {
    val kaori = LocalKaori.current
    val todos by kaori.buzon.lista.collectAsState()
    // +18 hidden: their notices stay out of the bell and its count (they come back with «Mostrar»)
    val oculta = rememberOcultaEnListas()
    LaunchedEffect(todos.size) { runCatching { kaori.cargarInfo(todos.map { it.mangaId }.distinct()) } }
    val avisos = remember(todos, oculta) { todos.filterNot { oculta(it.mangaId, it.titulo) } }
    val sinVer = avisos.count { !it.visto }
    var abierta by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { abrirAvisosDePrueba = { abierta = true }; onDispose { abrirAvisosDePrueba = null } }
    Box {
        ConAyuda("Avisos de capítulos nuevos") { IconButton(onClick = { abierta = true }) {
            BadgedBox(badge = { if (sinVer > 0) Badge { Text(if (sinVer > 9) "9+" else "$sinVer") } }) {
                Icon(if (sinVer > 0) Icons.Filled.Notifications else Icons.Outlined.Notifications, "Avisos de capítulos nuevos")
            }
        } }
        DropdownMenu(abierta, onDismissRequest = { abierta = false; kaori.buzon.marcarVistos() }, offset = DpOffset(0.dp, 4.dp)) {
            PanelAvisos(avisos, alAbrir = { a ->
                abierta = false
                kaori.buzon.marcarVistos()
                navegacion.abrir(Pantalla.Serie(a.mangaId, a.titulo))
            })
        }
    }
}

@Composable
private fun PanelAvisos(avisos: List<AvisoCapitulo>, alAbrir: (AvisoCapitulo) -> Unit) {
    val kaori = LocalKaori.current
    // "hace X min" stays right while it's open
    var ahora by remember { mutableLongStateOf(epochMs()) }
    LaunchedEffect(Unit) { while (true) { delay(60_000); ahora = epochMs() } }
    Column(Modifier.widthIn(max = 400.dp).fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Avisos", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (avisos.isNotEmpty()) TextButton(onClick = { kaori.buzon.vaciar() }) { Text("Borrar todo") }
        }
        if (avisos.isEmpty()) {
            Text("Todavía no hay avisos. Kaori revisa tus lecturas cada pocas horas y, el día que suele salir cada serie " +
                "(lo aprende el Calendario), cada media hora.",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 12.dp))
            return@Column
        }
        // A plain scrolling column: a menu measures its content in a way lazy lists don't allow (it crashed), and
        // there are 100 notices at most
        val desplazamiento = rememberScrollState()
        Column(Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(desplazamiento).arrastrable(desplazamiento),
            verticalArrangement = Arrangement.spacedBy(2.dp)) {
            avisos.forEach { a -> key(a.clave) { FilaAviso(a, ahora) { alAbrir(a) } } }
        }
    }
}

@Composable
private fun FilaAviso(a: AvisoCapitulo, ahora: Long, alPulsar: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
            .background(if (a.visto) Color.Transparent else MaterialTheme.colorScheme.primary.copy(alpha = 0.10f))
            .clickable(onClick = alPulsar).padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Portada(a.portada, a.titulo, Modifier.size(42.dp, 60.dp), difuminada(Manga(a.mangaId, a.titulo)), anchoMaximo = 120)
        Column(Modifier.weight(1f)) {
            Text(a.titulo, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (a.nuevos > 1) "${a.nuevos} capítulos nuevos · hasta ${a.capitulo}" else "Nuevo: ${a.capitulo}",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            Text(listOfNotNull(haceCuanto(((ahora / 1000) - a.cuando.toLong()).coerceAtLeast(0)), a.motivo).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!a.visto) Box(Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
    }
}
