package kaori.ui.pantallas

import androidx.compose.foundation.layout.Arrangement
import kaori.ui.comun.ConAyuda
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kaori.app.VersionExtension
import kaori.nucleo.modelos.Extension
import kaori.nucleo.texto.errorAmigable
import kaori.ui.LocalKaori
import kaori.ui.LocalNavegacion
import kaori.ui.comun.Aviso
import kaori.ui.comun.Cabecera
import kaori.ui.comun.Cargando
import kaori.ui.comun.Selector
import kaori.ui.comun.arrastrable
import kaori.ui.comun.panel
import kotlinx.coroutines.launch

/**
 * The extensions (Kaori 1's extension cards): the installed ones, to update or remove, and the ones the repositories
 * offer in the user's languages, to install. A change reloads the sources, so Explorar shows it at once.
 */
@Composable
fun PantallaExtensiones() {
    val kaori = LocalKaori.current
    val navegacion = LocalNavegacion.current
    val alcance = rememberCoroutineScope()
    var extensiones by remember { mutableStateOf<List<Extension>?>(null) }
    var fallo by remember { mutableStateOf<String?>(null) }
    var recarga by remember { mutableIntStateOf(0) }
    var pestana by remember { mutableIntStateOf(0) }
    var texto by remember { mutableStateOf("") }
    var todosLosIdiomas by remember { mutableStateOf(false) }
    // The extensions being installed, updated or removed, with what is happening to each
    val ocupadas = remember { mutableStateMapOf<String, String>() }
    var porQuitar by remember { mutableStateOf<Extension?>(null) }
    var porVolver by remember { mutableStateOf<Pair<Extension, VersionExtension>?>(null) }
    // Bumped when a going-back is asked for (the rows say so)
    var vueltas by remember { mutableIntStateOf(0) }
    val idiomas by produceState(listOf("es")) { value = runCatching { kaori.servidor.idiomasExplorar() }.getOrNull() ?: listOf("es") }
    val fijadas = kaori.ajustes.valores.collectAsState().value.extensionesFijadas

    androidx.compose.runtime.DisposableEffect(Unit) {
        pestanaExtensionesDePrueba = { pestana = it }
        onDispose { pestanaExtensionesDePrueba = null }
    }
    LaunchedEffect(recarga) {
        fallo = null
        try {
            extensiones = kaori.servidor.extensiones()
        } catch (e: Exception) {
            fallo = errorAmigable(e.message)
        }
    }

    fun cambiar(e: Extension, haciendo: String, hecho: String, instalar: Boolean = false, actualizar: Boolean = false, desinstalar: Boolean = false) {
        if (e.paquete in ocupadas) return
        ocupadas[e.paquete] = haciendo
        alcance.launch {
            try {
                // The version an update replaces, kept first: the server deletes it (an update can break a source)
                val guardada = actualizar && kaori.guardarVersionExtension(e)
                kaori.servidor.cambiarExtension(e.paquete, instalar, actualizar, desinstalar)
                if (desinstalar) kaori.ajustes.cambiar { it.copy(extensionesFijadas = it.extensionesFijadas - e.paquete) }
                // The whole list again: an obsolete one removed is gone, and the server says what each one is now
                extensiones = runCatching { kaori.servidor.extensiones() }.getOrNull() ?: extensiones
                runCatching { kaori.cargarFuentes() }
                kaori.avisar("«${e.nombre}» $hecho" + if (guardada) " (la v${e.version} queda guardada por si la nueva falla)" else "")
            } catch (x: Exception) {
                kaori.avisar("No se pudo cambiar «${e.nombre}»: ${errorAmigable(x.message)}")
            } finally {
                ocupadas.remove(e.paquete)
            }
        }
    }

    /** Pinned: kept at the version installed now (or let go). */
    fun fijar(e: Extension) {
        val fijar = e.paquete !in fijadas
        kaori.ajustes.cambiar { a ->
            a.copy(extensionesFijadas = if (fijar) a.extensionesFijadas + (e.paquete to e.version) else a.extensionesFijadas - e.paquete)
        }
        kaori.avisar(if (fijar) "«${e.nombre}» se queda en v${e.version}: no se actualizará" else "«${e.nombre}» vuelve a actualizarse")
    }

    val todas = extensiones
    val instaladas = todas.orEmpty().filter { it.instalada }
    Column(Modifier.fillMaxSize()) {
        Cabecera("Extensiones", "${instaladas.size} instaladas", alVolver = { navegacion.volver() }) {
            Selector(listOf("Instaladas", "Disponibles"), pestana, { pestana = it })
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(texto, { texto = it }, singleLine = true, placeholder = { Text("Buscar extensiones") }, modifier = Modifier.weight(1f))
            // The pinned ones stay as they are
            val pendientes = instaladas.filter { it.actualizable && it.paquete !in ocupadas && it.paquete !in fijadas }
            if (pestana == 0 && pendientes.size > 1) {
                Spacer(Modifier.width(12.dp))
                Button(onClick = { pendientes.forEach { cambiar(it, "Actualizando…", "actualizada", actualizar = true) } }) {
                    Text("Actualizar todas (${pendientes.size})")
                }
            }
            if (pestana == 1) {
                Spacer(Modifier.width(12.dp))
                Checkbox(todosLosIdiomas, { todosLosIdiomas = it })
                Text("Todos los idiomas")
            }
            ConAyuda("Buscar de nuevo en los repositorios") { IconButton(onClick = { extensiones = null; recarga++ }, enabled = todas != null || fallo != null) {
                Icon(Icons.Default.Refresh, "Buscar de nuevo en los repositorios")
            } }
        }
        if (kaori.servidorDeKaori1) {
            Text(
                "Kaori 2 usa el servidor de Kaori 1: lo que instales o quites aquí también cambia en Kaori 1.",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 4.dp),
            )
        }
        when {
            todas == null && fallo != null -> Aviso("No se pudieron cargar las extensiones", fallo, "Reintentar", { recarga++ })
            todas == null -> Cargando("Consultando los repositorios de extensiones…")
            else -> {
                val buscado = texto.trim().lowercase()
                val visibles = (if (pestana == 0) instaladas.sortedWith(compareByDescending<Extension> { it.actualizable }.thenBy { it.nombre.lowercase() })
                else todas.filter { !it.instalada && !it.obsoleta && (todosLosIdiomas || it.idioma in idiomas || it.idioma.substringBefore('-') in idiomas || it.idioma == "all") }
                    .sortedBy { it.nombre.lowercase() })
                    .filter { buscado.isEmpty() || buscado in it.nombre.lowercase() }
                if (visibles.isEmpty()) {
                    Aviso(
                        when {
                            buscado.isNotEmpty() -> "Ninguna extensión se llama así"
                            pestana == 0 -> "No tienes extensiones instaladas"
                            else -> "No hay más extensiones en tus idiomas"
                        },
                        if (pestana == 1 && !todosLosIdiomas) "Marca «Todos los idiomas» para ver las demás." else null,
                    )
                } else {
                    val lista = rememberLazyListState()
                    LazyColumn(
                        Modifier.fillMaxSize().padding(horizontal = 14.dp).arrastrable(lista), lista,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 10.dp),
                    ) {
                        items(visibles, key = { it.paquete }) { e ->
                            val anterior = remember(e, ocupadas[e.paquete]) { if (e.instalada) kaori.versionAnterior(e) else null }
                            val vuelta = remember(e, vueltas) { kaori.vueltaProgramada(e.paquete) }
                            FilaExtension(
                                e, ocupadas[e.paquete], fijadas[e.paquete], anterior?.version, vuelta?.version,
                                alInstalar = { cambiar(e, "Instalando…", "instalada", instalar = true) },
                                alActualizar = { cambiar(e, "Actualizando…", "actualizada", actualizar = true) },
                                alQuitar = { porQuitar = e },
                                alFijar = { fijar(e) },
                                alVolver = { anterior?.let { porVolver = e to it } },
                            )
                        }
                    }
                }
            }
        }
    }

    porVolver?.let { (e, v) ->
        val reinicia = kaori.servidorEsPropio
        AlertDialog(
            onDismissRequest = { porVolver = null },
            title = { Text("¿Volver «${e.nombre}» a la v${v.version}?") },
            text = {
                Text(buildString {
                    append("Se quita la v${e.version} y vuelve la v${v.version}, la que tenías antes de actualizar. Queda fijada, ")
                    append("así «Actualizar todas» no la cambia; la v${e.version} también se guarda. ")
                    append(
                        when {
                            !reinicia -> "El servidor no puede cambiarla mientras funciona: se hará la próxima vez que abras Kaori 2."
                            kaori.servidorInterno -> "El servidor no puede cambiarla mientras funciona: Kaori 2 se cerrará y se volverá a abrir solo."
                            else -> "El servidor no puede cambiarla mientras funciona: se reiniciará (unos segundos)."
                        },
                    )
                })
            },
            confirmButton = {
                Button(onClick = {
                    porVolver = null
                    kaori.programarVuelta(v)
                    vueltas++
                    if (reinicia) {
                        ocupadas[e.paquete] = "Volviendo a la v${v.version}…"
                        alcance.launch {
                            try {
                                if (kaori.reiniciarServidor()) {
                                    extensiones = runCatching { kaori.servidor.extensiones() }.getOrNull() ?: extensiones
                                }
                            } finally {
                                ocupadas.remove(e.paquete)
                                vueltas++
                            }
                        }
                    } else {
                        kaori.avisar("«${e.nombre}» volverá a la v${v.version} la próxima vez que abras Kaori 2")
                    }
                }) { Text(if (reinicia) "Volver y reiniciar" else "Volver") }
            },
            dismissButton = { TextButton(onClick = { porVolver = null }) { Text("Cancelar") } },
        )
    }

    porQuitar?.let { e ->
        AlertDialog(
            onDismissRequest = { porQuitar = null },
            title = { Text("¿Quitar «${e.nombre}»?") },
            text = {
                Text(buildString {
                    append("Sus fuentes desaparecerán de Explorar, y las series de tu biblioteca que vengan de ellas no cargarán capítulos ")
                    append("hasta que la vuelvas a instalar. Lo descargado se conserva.")
                    if (kaori.servidorDeKaori1) append(" También se quitará en Kaori 1, que usa el mismo servidor.")
                })
            },
            confirmButton = { Button(onClick = { porQuitar = null; cambiar(e, "Quitando…", "quitada", desinstalar = true) }) { Text("Quitar") } },
            dismissButton = { TextButton(onClick = { porQuitar = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun FilaExtension(
    e: Extension, ocupada: String?, fijada: String?, anterior: String?, vuelta: String?,
    alInstalar: () -> Unit, alActualizar: () -> Unit, alQuitar: () -> Unit, alFijar: () -> Unit, alVolver: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().panel(RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        AsyncImage(e.icono, null, modifier = Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)))
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(e.nombre, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                buildString {
                    append("v${e.version} · ${e.idioma.uppercase()}")
                    if (e.adultos) append(" · +18")
                    if (fijada != null) append(if (fijada == e.version) " · fijada en esta versión" else " · fijada en v$fijada")
                    if (e.actualizable) append(if (fijada != null) " · hay una versión nueva (no se instala)" else " · hay una versión nueva")
                    if (e.obsoleta) append(" · ya no está en el repositorio")
                    if (vuelta != null && vuelta != e.version) append(" · vuelve a la v$vuelta al reiniciar")
                },
                style = MaterialTheme.typography.labelMedium,
                color = if (e.obsoleta) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (ocupada != null) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            Text(ocupada, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 10.dp))
        } else if (!e.instalada) {
            Button(onClick = alInstalar) { Text("Instalar") }
        } else {
            if (e.actualizable && fijada == null) {
                Button(onClick = alActualizar) { Text("Actualizar") }
                Spacer(Modifier.width(8.dp))
            }
            if (anterior != null && vuelta == null) {
                val ayudaVolver = "Volver a la v$anterior (la de antes de actualizar)"
                ConAyuda(ayudaVolver) {
                    IconButton(onClick = alVolver) { Icon(Icons.Filled.Restore, ayudaVolver, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            val ayudaFijar = if (fijada != null) "Fijada: no se actualiza. Pulsa para dejar que se actualice" else "Fijar esta versión (no actualizarla)"
            ConAyuda(ayudaFijar) {
                IconButton(onClick = alFijar) {
                    Icon(if (fijada != null) Icons.Filled.PushPin else Icons.Outlined.PushPin, ayudaFijar,
                        tint = if (fijada != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.width(4.dp))
            OutlinedButton(onClick = alQuitar) { Text("Quitar") }
        }
    }
}

/** Switches the open Extensiones screen's tab (0 installed, 1 available), for the self-test script. */
var pestanaExtensionesDePrueba: ((Int) -> Unit)? = null
