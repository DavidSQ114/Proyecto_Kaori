package kaori.ui.pantallas

import kaori.ui.comun.recordarIntro
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kaori.nucleo.anilist.EntradaAniList
import kaori.nucleo.modelos.Manga
import kaori.ui.LocalKaori
import kaori.ui.comun.arrastrable
import kaori.ui.comun.Portada
import kotlinx.coroutines.CancellationException

/**
 * Link a series to its AniList entry by hand, when Kaori couldn't tell which one it is (Kaori 1's LinkDialog):
 * search it under its English or original name and pick the right one, so Para ti and the authors count it.
 */
@Composable
fun VincularSerie(m: Manga, alCerrar: () -> Unit, alVincular: () -> Unit) {
    val kaori = LocalKaori.current
    var texto by remember { mutableStateOf(m.titulo) }
    var busqueda by remember { mutableIntStateOf(0) }
    var resultados by remember { mutableStateOf<List<EntradaAniList>?>(null) }
    var estado by remember { mutableStateOf("") }
    LaunchedEffect(busqueda) {
        val consulta = texto.trim()
        if (consulta.isEmpty()) return@LaunchedEffect
        resultados = null
        estado = "Buscando…"
        try {
            val encontradas = kaori.anilist.buscar(consulta)
            resultados = encontradas
            estado = if (encontradas.isEmpty()) "Sin resultados: prueba con el nombre en inglés" else ""
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            estado = "No se pudo consultar AniList"
        }
    }
    Dialog(onDismissRequest = alCerrar, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.widthIn(max = 600.dp).fillMaxWidth().height(660.dp).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surface).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Vincular con AniList", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                TextButton(onClick = alCerrar) { Text("Cerrar") }
            }
            val intro = recordarIntro { busqueda++ }
            OutlinedTextField(
                texto, { texto = it }, singleLine = true, leadingIcon = { Icon(Icons.Default.Search, null) },
                placeholder = { Text("Nombre en inglés, romaji o coreano") },
                keyboardOptions = intro.teclado, keyboardActions = intro.acciones,
                modifier = Modifier.fillMaxWidth().then(intro.modificador),
            )
            Text("Kaori no reconoció esta serie. Búscala con su nombre en inglés o el original y elige la correcta: así funcionan las recomendaciones.",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (estado.isNotEmpty()) Text(estado, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
            val lista = rememberLazyListState()
            LazyColumn(Modifier.arrastrable(lista), lista, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(resultados.orEmpty(), key = { it.id }) { e ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable {
                            kaori.identidad.vincular(m.id, e.id, e.titulo)
                            kaori.avisar("«${m.titulo}» quedó vinculada a «${e.titulo}»")
                            alVincular()
                        }.padding(6.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Portada(e.portada?.takeIf { it.isNotEmpty() }, e.titulo, Modifier.size(46.dp, 66.dp), anchoMaximo = 100)
                        Column(Modifier.weight(1f)) {
                            Text(e.titulo, fontWeight = FontWeight.SemiBold)
                            val otros = e.titulosBusqueda.drop(1).take(2).filter { it != e.titulo }
                            val datos = listOfNotNull(e.tipo, e.nota?.takeIf { it > 0 }?.let { "★ $it" }, if (e.adulto) "+18" else null)
                            Text(datos.joinToString("  ·  ") + if (otros.isNotEmpty()) "  ·  ${otros.joinToString(", ")}" else "",
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
    // The series' own title first, like Kaori 1
    LaunchedEffect(Unit) { busqueda++ }
}
