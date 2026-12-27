package kaori.ui.lector

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kaori.app.Lectura
import kaori.app.Pantalla
import kaori.nucleo.busqueda.CapituloEnOtraFuente
import kaori.nucleo.busqueda.OtraFuente
import kaori.nucleo.modelos.Capitulo
import kaori.nucleo.modelos.Manga
import kaori.ui.LocalKaori
import kaori.ui.LocalNavegacion
import kaori.ui.comun.panel

/**
 * «Leer en otra fuente»: the chapter its own site won't give (blocked, empty), looked for in the user's other
 * sources by the series' names and the chapter's number; the ones that have it, to read there with one click.
 */
@Composable
fun DialogoOtraFuente(manga: Manga, capitulo: Capitulo, alCerrar: () -> Unit) {
    val kaori = LocalKaori.current
    val navegacion = LocalNavegacion.current
    val hallados = remember { mutableStateListOf<CapituloEnOtraFuente>() }
    var nombres by remember { mutableStateOf(listOf(manga.titulo)) }
    var avance by remember { mutableStateOf(0 to 0) }
    var terminado by remember { mutableStateOf(false) }
    val conNumero = capitulo.numero > 0.0

    LaunchedEffect(manga.id, capitulo.id) {
        nombres = runCatching { kaori.nombres.paraTexto(manga.titulo) }.getOrNull()?.ifEmpty { null } ?: listOf(manga.titulo)
        if (!conNumero) { terminado = true; return@LaunchedEffect }
        if (kaori.fuentes.value.isEmpty()) runCatching { kaori.cargarFuentes() }
        try {
            OtraFuente(kaori.servidor).buscar(nombres, kaori.fuentes.value.filterNot { kaori.fuenteOculta(it) }, excepto = manga.fuenteId, numero = capitulo.numero,
                alAvanzar = { a, b -> avance = a to b }) { h ->
                hallados += h
                println("[otra-fuente] ${manga.titulo} cap. ${capitulo.numero}: ${h.fuente.nombre} lo tiene (${h.capitulo.nombre}, serie ${h.manga.id})")
            }
        } finally {
            terminado = true
            println("[otra-fuente] ${manga.titulo} cap. ${capitulo.numero}: ${hallados.size} fuentes con el capítulo")
        }
    }

    fun compararFuentes() {
        alCerrar()
        navegacion.cerrarLector()
        navegacion.abrir(Pantalla.Busqueda(nombres, comparar = true))
    }

    val numero = capitulo.numero.let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() }
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(if (conNumero) "El capítulo $numero en otra fuente" else "Leer en otra fuente") },
        text = {
            Column(Modifier.widthIn(max = 520.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when {
                    !conNumero -> Text("«${capitulo.nombre}» no tiene número de capítulo, así que no puedo buscarlo en las demás fuentes. " +
                        "Compara las fuentes que tienen la serie y elige una.")
                    !terminado -> {
                        val (hechas, total) = avance
                        Text("Buscando «${manga.titulo}» en tus otras fuentes… ($hechas de ${maxOf(total, hechas)})",
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        LinearProgressIndicator(progress = { if (total == 0) 0f else hechas.toFloat() / total }, modifier = Modifier.fillMaxWidth())
                    }
                    hallados.isEmpty() -> Text("Ninguna otra fuente tiene el capítulo $numero de esta serie (o no respondieron). " +
                        "Prueba a comparar fuentes: quizá alguna la llama de otra forma.")
                    else -> Text("Lo tienen estas fuentes:", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (hallados.isNotEmpty()) {
                    LazyColumn(Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(hallados.toList(), key = { it.fuente.id }) { h ->
                            Row(Modifier.fillMaxWidth().panel(RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(h.fuente.titulo(kaori.fuentes.value), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${h.capitulo.nombre} · ${h.manga.titulo}", style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Button(onClick = { alCerrar(); navegacion.leer(Lectura(h.manga.id, h.capitulo.id, 0)) }) { Text("Leer aquí") }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = alCerrar) { Text("Cerrar") } },
        dismissButton = { TextButton(onClick = ::compararFuentes) { Text("Comparar fuentes") } },
    )
}
