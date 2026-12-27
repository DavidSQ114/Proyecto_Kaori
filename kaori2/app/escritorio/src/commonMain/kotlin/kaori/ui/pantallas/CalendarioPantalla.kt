package kaori.ui.pantallas

import androidx.compose.foundation.background
import kaori.ui.comun.LocalEstrecha
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.ui.input.pointer.PointerEventType
import kaori.ui.comun.onPointerEvent
import kaori.nucleo.servidor.FUENTE_QUITADA
import kaori.ui.comun.ConAyuda
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import kaori.app.Pantalla
import kaori.nucleo.lecturas.Calendario
import kaori.nucleo.lecturas.Horario
import kaori.nucleo.lecturas.diaSemana
import kaori.nucleo.lecturas.hoyLocal
import kaori.nucleo.modelos.Manga
import kaori.nucleo.modelos.SerieCalendario
import kaori.nucleo.red.epochMs
import kaori.ui.LocalKaori
import kaori.ui.rememberOcultaEnListas
import kaori.ui.comun.arrastrable
import kaori.ui.LocalNavegacion
import kaori.ui.difuminada
import kaori.ui.comun.Aviso
import kaori.ui.comun.Cabecera
import kaori.ui.comun.Cargando
import kaori.ui.comun.Insignia
import kaori.ui.comun.Portada
import kaori.ui.comun.Selector
import kaori.ui.recordar
import kotlinx.coroutines.delay

private val DIAS_CORTOS = listOf("lun", "mar", "mié", "jue", "vie", "sáb", "dom")

/** Kaori 1's sizes: the week's covers and the narrowest card of the sections under it. */
private val PORTADA_DIA = DpSize(112.dp, 160.dp)
private val ANCHO_FILA = 280.dp

/** "mar 21 oct" (Kaori 1's day_text). */
private fun textoDia(dia: Int): String {
    val (_, mes, d) = civil(dia)
    return "${DIAS_CORTOS[diaSemana(dia)]} $d ${MESES[mes - 1]}"
}

/** "hoy", "mañana", "ayer", "el viernes" or the date. */
private fun relativo(dia: Int, hoy: Int): String = when (val n = dia - hoy) {
    0 -> "hoy"
    1 -> "mañana"
    -1 -> "ayer"
    in 2..6 -> "el ${Calendario.DIAS[diaSemana(dia)]}"
    else -> textoDia(dia)
}

/** "Cap. 12" / "Cap. 12.5". */
private fun textoCapitulo(n: Double): String = if (n == kotlin.math.floor(n)) "Cap. ${n.toLong()}" else "Cap. ${n.toString().trimEnd('0')}"

/** A series with what Calendario knows about it. */
class SerieEnCalendario(val serie: SerieCalendario, val horario: Horario, val ultimo: Double?, val nuevos: Int) {
    /** Already out this week (shown on the day it came out). */
    var salio = false
}

class EstadoCalendario {
    var series by mutableStateOf<List<SerieEnCalendario>?>(null)
    var dia by mutableIntStateOf(0)
    var para by mutableStateOf<String?>(null)
    /** Why the server couldn't be read (shown with Reintentar instead of «vacío»). */
    var error by mutableStateOf<String?>(null)
    var reintento by mutableIntStateOf(0)
}

/**
 * Calendario (Kaori 1's): what comes out each day of this week for the series you read (and, if you want, your
 * library). Each series' day is learned from its own chapter dates (nucleo's Calendario): nothing here asks the
 * sites, so it opens at once.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PantallaCalendario() {
    val kaori = LocalKaori.current
    val a by kaori.ajustes.valores.collectAsState()
    val historial by kaori.historial.lista.collectAsState()
    val comprobando by kaori.comprobando.collectAsState()
    val ultimaComprobacion by kaori.ultimaComprobacion.collectAsState()
    val estado = recordar("calendario") { EstadoCalendario() }
    var hoy by remember { mutableIntStateOf(hoyLocal(epochMs())) }
    LaunchedEffect(Unit) {
        while (true) {  // a new day moves "Hoy"
            delay(600_000)
            hoy = hoyLocal(epochMs())
        }
    }
    val para = "${a.alcanceCalendario}|${historial.map { it.mangaId to it.capitulosNuevos }}|$ultimaComprobacion|$hoy|${estado.reintento}"
    LaunchedEffect(para) {
        if (estado.para == para && estado.series != null) return@LaunchedEffect
        estado.para = para
        val ids = historial.map { it.mangaId }.toMutableList()
        if (a.alcanceCalendario == "library") {
            runCatching { kaori.cargarBiblioteca() }
            kaori.biblioteca.value.orEmpty().forEach { if (it.id !in ids) ids += it.id }
        }
        val nuevos = historial.associate { it.mangaId to it.capitulosNuevos }
        val series = runCatching { kaori.servidor.datosCalendario(ids) }.getOrElse { e ->
            // Not «empty»: say so, and ask again next time (it used to stay empty until something else changed)
            println("[calendario] no se pudo leer: $e")
            estado.error = e.message ?: e.toString()
            estado.para = null
            estado.series = emptyList()
            return@LaunchedEffect
        }
        estado.error = null
        runCatching { kaori.cargarInfo(ids) }  // their +18, in one request
        estado.series = series.map { s ->
            SerieEnCalendario(s, Calendario.analizar(s.capitulos, s.estado, hoy), s.capitulos.map { it.numero }.filter { it >= 0 }.maxOrNull(), nuevos[s.id] ?: 0)
        }
        estado.dia = hoy
    }

    val oculta = rememberOcultaEnListas()  // +18 hidden: not in the calendar either
    val lunes = hoy - diaSemana(hoy)
    val domingo = lunes + 6
    val (_, mesL, diaL) = civil(lunes)
    val (_, mesD, diaD) = civil(domingo)
    Column(Modifier.fillMaxSize()) {
        Cabecera("Calendario", "Esta semana · $diaL ${MESES[mesL - 1]} – $diaD ${MESES[mesD - 1]}") {
            Selector(listOf("Tus Lecturas", "+ Biblioteca"), if (a.alcanceCalendario == "library") 1 else 0, { i ->
                kaori.ajustes.cambiar { it.copy(alcanceCalendario = if (i == 1) "library" else "reading") }
            })
            ConAyuda("Buscar capítulos nuevos ahora (revisa los sitios)") { IconButton(onClick = { kaori.buscarNovedades() }, enabled = !comprobando) {
                Icon(Icons.Default.Refresh, "Buscar capítulos nuevos ahora (revisa los sitios)")
            } }
        }
        val lista = (estado.series ?: run { Cargando(); return@Column }).filterNot { oculta(it.serie.id, it.serie.titulo) }
        estado.error?.let { e ->
            Aviso("No se pudo leer el calendario", "El servidor de Kaori no respondió bien ($e).", accion = "Reintentar",
                alPulsar = { estado.series = null; estado.reintento++ })
            return@Column
        }

        val dias = List(7) { mutableListOf<SerieEnCalendario>() }
        val irregulares = mutableListOf<SerieEnCalendario>()
        val pausadas = mutableListOf<SerieEnCalendario>()
        val aprendiendo = mutableListOf<SerieEnCalendario>()
        for (s in lista) {
            val h = s.horario
            when {
                h.estado == "finalizada" -> {}
                h.estado == "en_pausa" -> pausadas += s
                h.estado == "sin_datos" -> aprendiendo += s
                h.ultimo != null && h.ultimo!! in lunes..domingo -> { s.salio = true; dias[diaSemana(h.ultimo!!)] += s }  // already out this week
                h.dia != null -> { s.salio = false; dias[h.dia!!] += s }  // expected on its usual day
                else -> irregulares += s
            }
        }
        if (dias.all { it.isEmpty() } && irregulares.isEmpty() && pausadas.isEmpty() && aprendiendo.isEmpty()) {
            Aviso("Tu calendario está vacío", "Lee algunas series en emisión: Kaori aprende qué día sale cada una y te lo muestra aquí.")
            return@Column
        }
        val salieron = dias.sumOf { d -> d.count { it.salio } }
        val esperadas = dias.sumOf { d -> d.count { !it.salio } }
        val retrasadas = lista.count { it.horario.estado == "retrasada" && !it.salio }
        val sinFuente = lista.count { it.serie.fuente == FUENTE_QUITADA }
        val desplazamiento = rememberScrollState()
        Column(Modifier.fillMaxSize().verticalScroll(desplazamiento).arrastrable(desplazamiento).padding(start = 20.dp, end = 20.dp, bottom = 30.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)) {
            // The week at a glance
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Resumen("✓", "$salieron ya salieron", MaterialTheme.colorScheme.primary)
                Resumen("•", "$esperadas por salir", MaterialTheme.colorScheme.secondary)
                if (retrasadas > 0) Resumen("!", "$retrasadas retrasadas", Color(0xFFFFB74D))
                if (irregulares.isNotEmpty()) Resumen("~", "${irregulares.size} sin día fijo", MaterialTheme.colorScheme.onSurfaceVariant)
                if (sinFuente > 0) Resumen("×", "$sinFuente con la fuente quitada", MaterialTheme.colorScheme.error)
            }
            // Out first, then by how sure the day is
            fun delDia(i: Int) = dias[i].sortedWith(compareBy({ !it.salio }, { -it.horario.confianza }, { it.serie.titulo }))
            // A phone upright: the days one under another, their series side by side
            if (LocalEstrecha.current) Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (i in 0 until 7) ColumnaDia(lunes + i, hoy, delDia(i), Modifier.fillMaxWidth(), enFila = true)
            } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (i in 0 until 7) ColumnaDia(lunes + i, hoy, delDia(i), Modifier.weight(1f))
            }
            if (irregulares.isNotEmpty()) {
                Seccion("Sin día fijo", irregulares.size, "Publican, pero cada vez un día distinto: cuándo podría salir el próximo")
                FilasSeries(irregulares.sortedBy { it.horario.siguiente ?: hoy }) { s, m ->
                    FilaSerie(s, s.horario.siguiente?.let { "Próximo ~${relativo(it, hoy)}" }.orEmpty(),
                        s.horario.etiqueta.replace("Sin día fijo · ", "").replaceFirstChar { it.uppercase() }, m)
                }
            }
            if (pausadas.isNotEmpty()) {
                Seccion("En pausa", pausadas.size, "Dejaron de salir: vuelven solas al calendario en cuanto salga un capítulo")
                FilasSeries(pausadas.sortedBy { it.horario.diasDesde ?: 0 }) { s, m ->
                    FilaSerie(s, "Sin capítulos hace ${s.horario.diasDesde} días",
                        (s.ultimo?.let { "Último: ${textoCapitulo(it)} · " } ?: "Último: ") + (s.horario.ultimo?.let(::textoDia) ?: ""), m)
                }
            }
            if (aprendiendo.isNotEmpty()) {
                Seccion("Aprendiendo su día", aprendiendo.size, "Su sitio no dice cuándo publica cada capítulo: Kaori lo aprende al ver salir los próximos (en unas semanas estarán en el calendario)")
                FilasSeries(aprendiendo.sortedBy { it.serie.titulo }) { s, m ->
                    FilaSerie(s, if (s.horario.lanzamientos > 0) "Ha visto salir ${s.horario.lanzamientos} de ${Calendario.MINIMO} capítulos" else "Aún no ha visto salir ninguno",
                        s.ultimo?.let { "Último: ${textoCapitulo(it)}" }.orEmpty(), m)
                }
            }
        }
    }
}

@Composable
private fun Seccion(titulo: String, cuantas: Int, subtitulo: String) {
    Column(Modifier.padding(top = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(titulo, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("$cuantas", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                modifier = Modifier.background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 2.dp))
        }
        Text(subtitulo, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ColumnaDia(dia: Int, hoy: Int, series: List<SerieEnCalendario>, modifier: Modifier, enFila: Boolean = false) {
    val esHoy = dia == hoy
    val forma = RoundedCornerShape(14.dp)
    Column(
        modifier.clip(forma)
            .background(if (esHoy) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
            .then(if (esHoy) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f), forma) else Modifier)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val pasado = dia < hoy
        // Day header: name, date and how many series (today's on an accent pill)
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                .background(if (esHoy) MaterialTheme.colorScheme.primary else Color.Transparent).padding(vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val color = when {
                esHoy -> MaterialTheme.colorScheme.onPrimary
                pasado -> MaterialTheme.colorScheme.onSurfaceVariant
                else -> Color.Unspecified
            }
            Text(if (esHoy) "Hoy" else Calendario.DIAS[diaSemana(dia)].replaceFirstChar { it.uppercase() }, fontWeight = FontWeight.Bold, color = color)
            val (_, mes, d) = civil(dia)
            Text("$d ${MESES[mes - 1]}" + if (series.isNotEmpty()) " · ${series.size}" else "", style = MaterialTheme.typography.labelSmall,
                color = if (esHoy) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (series.isEmpty()) Text(if (pasado) "No salió nada" else "Nada previsto", style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 12.dp))
        if (enFila) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            series.forEach { TarjetaDia(it, Modifier.width(PORTADA_DIA.width)) }
        } else series.forEach { TarjetaDia(it, Modifier.fillMaxWidth()) }
    }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun TarjetaDia(s: SerieEnCalendario, modifier: Modifier) {
    val navegacion = LocalNavegacion.current
    val h = s.horario
    var encima by remember { mutableStateOf(false) }
    val fondo by animateColorAsState(if (encima) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f) else Color.Transparent, tween(150))
    Column(modifier.clip(RoundedCornerShape(10.dp)).background(fondo)
        .onPointerEvent(PointerEventType.Enter) { encima = true }.onPointerEvent(PointerEventType.Exit) { encima = false }
        .clickable { navegacion.abrir(Pantalla.Serie(s.serie.id, s.serie.titulo)) }.padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)) {
        // Kaori 1's fixed 112x160 cover, centred; it only shrinks when the window is too narrow for the week
        Box(Modifier.align(Alignment.CenterHorizontally).widthIn(max = PORTADA_DIA.width).fillMaxWidth()) {
            Portada(s.serie.portada, s.serie.titulo, Modifier.fillMaxWidth().aspectRatio(PORTADA_DIA.width / PORTADA_DIA.height),
                difuminar = difuminadaId(s.serie.id, s.serie.titulo), anchoMaximo = 240)
            when {
                s.salio -> Insignia("✓ Ya salió", Modifier.align(Alignment.TopStart))
                h.estado == "retrasada" -> Insignia("Retrasada ${h.diasRetraso} d", Modifier.align(Alignment.TopStart), Color(0xFFFFB74D), Color.Black)
                h.estado == "sin_dia_fijo" -> Insignia("Irregular", Modifier.align(Alignment.TopStart), MaterialTheme.colorScheme.secondary, Color.Black)
            }
        }
        Text(s.serie.titulo, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
            color = if (encima) MaterialTheme.colorScheme.primary else Color.Unspecified)
        var detalle = when {
            s.salio && s.ultimo != null -> textoCapitulo(s.ultimo) + if (s.nuevos > 0) " · sin leer" else ""
            s.ultimo != null -> "Esperado: ${textoCapitulo(s.ultimo + 1)}"
            else -> "Esperado"
        }
        if (h.tambien != null && !s.salio) detalle += " · a veces ${DIAS_CORTOS[h.tambien!!]}"
        Text(detalle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextoFuente(s.serie.fuente)
    }
}

/** The sections under the week: equal cards filling the width, 2 to 10 a line (Kaori 1's homogeneous FlowBox). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilasSeries(series: List<SerieEnCalendario>, tarjeta: @Composable (SerieEnCalendario, Modifier) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val espacio = 8.dp
        val columnas = ((maxWidth + espacio) / (ANCHO_FILA + espacio)).toInt().coerceIn(2, 10)
        val ancho = (maxWidth - espacio * (columnas - 1)) / columnas
        FlowRow(horizontalArrangement = Arrangement.spacedBy(espacio), verticalArrangement = Arrangement.spacedBy(espacio), maxItemsInEachRow = columnas) {
            series.forEach { tarjeta(it, Modifier.width(ancho)) }
        }
    }
}

/** A series in the sections under the week (small cover and its texts). */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun FilaSerie(s: SerieEnCalendario, detalle: String, extra: String, modifier: Modifier) {
    val navegacion = LocalNavegacion.current
    var encima by remember { mutableStateOf(false) }
    val fondo by animateColorAsState(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (encima) 0.7f else 0.35f), tween(150))
    Row(
        modifier.clip(RoundedCornerShape(10.dp)).background(fondo)
            .onPointerEvent(PointerEventType.Enter) { encima = true }.onPointerEvent(PointerEventType.Exit) { encima = false }
            .clickable { navegacion.abrir(Pantalla.Serie(s.serie.id, s.serie.titulo)) }.padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Portada(s.serie.portada, s.serie.titulo, Modifier.width(72.dp).height(104.dp), difuminar = difuminadaId(s.serie.id, s.serie.titulo), anchoMaximo = 160)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(s.serie.titulo, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            if (detalle.isNotEmpty()) Text(detalle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (extra.isNotEmpty()) Text(extra, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextoFuente(s.serie.fuente)
        }
    }
}

/** The week's summary chips («✓ 3 ya salieron»…). */
@Composable
private fun Resumen(simbolo: String, texto: String, color: Color) {
    Row(
        Modifier.clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(simbolo, color = color, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
        Text(texto, style = MaterialTheme.typography.labelMedium)
    }
}

/** The series' source, in red when it is no longer installed (its chapters can't be checked any more). */
@Composable
private fun TextoFuente(fuente: String) {
    val quitada = fuente == FUENTE_QUITADA
    Text(fuente, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
        color = if (quitada) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
}

/** The +18 blur of a series known only by its id (Calendario, Galería): its genres and source from the server. */
@Composable
fun difuminadaId(mangaId: Int, titulo: String): Boolean {
    val kaori = LocalKaori.current
    val info by kaori.infoMangas.collectAsState()
    LaunchedEffect(mangaId) { runCatching { kaori.cargarInfo(listOf(mangaId)) } }
    return difuminada(info[mangaId] ?: Manga(mangaId, titulo))
}
