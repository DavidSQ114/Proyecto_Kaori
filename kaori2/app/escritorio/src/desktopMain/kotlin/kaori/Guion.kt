package kaori

import kaori.nucleo.filtros.ClaseFuente
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import kaori.app.Kaori
import kaori.app.Lectura
import kaori.app.VERSION_KAORI2
import kaori.app.Navegacion
import kaori.app.Pantalla
import kaori.app.Seccion
import kaori.nucleo.anilist.EntradaAniList
import kaori.ui.pantallas.buscarEnFuenteDePrueba
import kaori.ui.pantallas.pasarelaDePrueba
import kaori.ui.pantallas.contarFuenteDePrueba
import kaori.ui.pantallas.EstadoInicio
import kaori.ui.abrirAvisosDePrueba
import kaori.ui.BASE_KAORI
import kaori.ui.comun.leerHex
import kaori.ui.pantallas.EstadoParaTi
import kaori.ui.lector.capturaDePrueba
import kaori.ui.lector.capituloDePrueba
import kaori.ui.lector.desplazarDePrueba
import kaori.ui.lector.atajosDePrueba
import kaori.ui.pantallas.bibliotecaDePrueba
import kaori.ui.pantallas.galeriaDePrueba
import kaori.ui.pantallas.tituloDePrueba
import kaori.ui.pantallas.contarBibliotecaDePrueba
import kaori.ui.lector.otraFuenteDePrueba
import kaori.ui.lector.pausaDePrueba
import kaori.ui.lector.posicionDePrueba
import kaori.ui.pantallas.pestanaExtensionesDePrueba
import kaori.ui.lector.zoomDePrueba
import androidx.compose.ui.geometry.Rect
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.io.File
import kotlin.time.TimeSource

/** The window's full screen, for the script (set by Main). */
internal var pantallaDePrueba: PantallaCompleta? = null

/**
 * Development self-test (-Dkaori.guion=archivo.txt): moves around Kaori 2 like a user and saves what the window
 * shows, so screens can be checked without anyone at the computer. One order per line:
 *   seccion <clave> · serie <id> · fuente <nombre> · buscar <texto> · leer <manga> <capitulo> [pagina]
 *   ficha <anilistId> <titulo> · autor <staffId> · pestana <n> (Para ti) · capturar <x0 y0 x1 y1> (fracciones)
 *   capitulo <-1|1> · desplazar <px> · posicion (dónde está el lector) · cerrarLector · volver · apariencia · completa <1|0> · inicio <0|1> · esperar <s> · esperarFuentes · captura <nombre> · memoria · salir
 */
suspend fun ejecutarGuion(archivo: File, kaori: Kaori, navegacion: Navegacion, capa: GraphicsLayer, salir: () -> Unit) {
    val carpeta = File(archivo.parentFile, "capturas").apply { mkdirs() }
    val registro = File(carpeta, "guion.log").apply { writeText("") }
    val inicio = TimeSource.Monotonic.markNow()
    fun anotar(texto: String) {
        val linea = "[%7.1f s] %s".format(inicio.elapsedNow().inWholeMilliseconds / 1000.0, texto)
        println("[guion] $linea")
        registro.appendText(linea + "\n")
    }
    // What Kaori tells the user (snackbars) goes to the log too
    val avisos = kaori.alcance.launch { kaori.avisos.collect { anotar("  aviso: $it") } }
    try {
        recorrer(archivo, kaori, navegacion, capa, salir, ::anotar)
    } finally {
        avisos.cancel()
    }
}

private suspend fun recorrer(archivo: File, kaori: Kaori, navegacion: Navegacion, capa: GraphicsLayer, salir: () -> Unit, anotar: (String) -> Unit) {
    val carpeta = File(archivo.parentFile, "capturas")
    for (bruta in archivo.readLines()) {
        val linea = bruta.substringBefore('#').trim()
        if (linea.isEmpty()) continue
        val orden = linea.substringBefore(' ')
        val resto = linea.substringAfter(' ', "").trim()
        anotar(linea)
        runCatching {
            when (orden) {
                "seccion" -> {
                    val s = Seccion.de(resto)
                    navegacion.ir(s)
                    if (navegacion.actual != null) navegacion.ir(s)
                }
                "serie" -> navegacion.abrir(Pantalla.Serie(resto.toInt()))
                "fuente" -> {
                    val f = kaori.fuentes.value.firstOrNull { it.nombre.equals(resto, ignoreCase = true) } ?: error("no hay fuente «$resto»")
                    navegacion.abrir(Pantalla.DeFuente(f))
                }
                "buscar" -> navegacion.abrir(Pantalla.Busqueda(listOf(resto)))
                // Inside the open source (Explorar › a source › Buscar), and how many it shows
                "buscarFuente" -> buscarEnFuenteDePrueba?.invoke(resto) ?: error("no hay una fuente abierta")
                "contarFuente" -> anotar("  fuente: ${contarFuenteDePrueba?.invoke() ?: error("no hay lista de fuente")}")
                // Like a series' «Buscar en otras fuentes»: the search, then the comparison by itself
                "comparar" -> navegacion.abrir(Pantalla.Busqueda(resto.split('|').map { it.trim() }, comparar = true))
                "salud" -> navegacion.abrir(Pantalla.SaludFuentes)
                "extensiones" -> navegacion.abrir(Pantalla.Extensiones)
                "pestanaExtensiones" -> pestanaExtensionesDePrueba?.invoke(resto.toInt()) ?: error("Extensiones no está abierta")
                "leer" -> {
                    val n = resto.split(' ').map { it.toInt() }
                    navegacion.leer(Lectura(n[0], n[1], n.getOrElse(2) { 0 }))
                }
                "ficha" -> navegacion.abrir(Pantalla.FichaAniList(EntradaAniList(resto.substringBefore(' ').toInt(), titulo = resto.substringAfter(' ', ""))))
                "autor" -> navegacion.abrir(Pantalla.Autor(resto.toInt(), ""))
                // Para ti's tab (0 recommendations, 1 authors, 2 trending): its state is kept per screen
                "pestana" -> navegacion.guardado(navegacion.claveActual + "#parati") { EstadoParaTi() }.pestana = resto.toInt()
                // Inicio's tab: 0 Recomendados, 1 Novedades
                "inicio" -> navegacion.guardado(navegacion.claveActual + "#inicio") { EstadoInicio() }.novedades = resto.toInt() == 1
                // A capture in the open reader: x0 y0 x1 y1 as fractions of the window
                "capturar" -> {
                    val f = resto.split(' ').map { it.toFloat() }
                    val (w, h) = capa.size.width to capa.size.height
                    (capturaDePrueba ?: error("no hay lector abierto"))(Rect(f[0] * w, f[1] * h, f[2] * w, f[3] * h))
                }
                // The reader's zoom as Ctrl + wheel does it (factor: 1.25 one notch in, 0.8 one out); its mode
                "zoom" -> (zoomDePrueba ?: error("no hay lector abierto"))(resto.toFloat())
                "modo" -> kaori.ajustes.cambiar { it.copy(modoLector = resto.takeIf { m -> m in listOf("pagina", "doble") } ?: "webtoon") }
                // The panels' base colour (no "#": it starts a comment here) and opacity: paneles 141B2D 0.8
                "paneles" -> {
                    val (hex, alfa) = resto.split(' ')
                    kaori.ajustes.cambiar { it.copy(colorPaneles = leerHex(hex) ?: BASE_KAORI, opacidadPaneles = alfa.toDouble()) }
                }
                // The new-chapter checks: all of Tus Lecturas, or only what the calendar expects today; the bell's panel
                "novedades" -> kaori.buscarNovedades()
                "vigilar" -> kaori.vigilarCalendario()
                "campana" -> abrirAvisosDePrueba?.invoke() ?: error("no hay campana")
                "avisos" -> anotar("  avisos: ${kaori.buzon.lista.value.joinToString { "${it.titulo} · ${it.capitulo} · ${it.motivo}" }.ifEmpty { "ninguno" }}")
                // The open reader to the previous or next chapter (-1 | 1)
                "capitulo" -> capituloDePrueba?.invoke(resto.toInt()) ?: error("no hay lector abierto")
                "desplazar" -> desplazarDePrueba?.invoke(resto.toFloat()) ?: error("no hay lector abierto")
                "otraFuente" -> otraFuenteDePrueba?.invoke() ?: error("no hay lector abierto")
                // +18: adulto mostrar|difuminar|ocultar · claseFuente <nombre>=general|mixta|adulta · marcar <título>=general|adulto|nada
                "adulto" -> { kaori.ajustes.cambiar { it.copy(contenidoAdulto = resto) }; kaori.filtro.avisarCambio() }
                "claseFuente" -> {
                    val (nombre, clase) = resto.split('=').map { it.trim() }
                    val f = kaori.fuentes.value.firstOrNull { it.nombre.equals(nombre, true) } ?: error("no hay fuente «$nombre»")
                    kaori.cambiarClaseFuente(f, ClaseFuente.de(clase) ?: error("clase «$clase»"))
                }
                "marcar" -> {
                    val (titulo, marca) = resto.split('=').map { it.trim() }
                    kaori.marcarSerie(titulo, when (marca) { "adulto" -> true; "general" -> false; else -> null })
                }
                "fuentesVisibles" -> anotar("  fuentes: " + kaori.fuentes.value.groupBy { kaori.claseFuente(it).clave }
                    .map { (c, l) -> "$c ${l.size}" }.joinToString(" · ") + " · ocultas ${kaori.fuentes.value.count { kaori.fuenteOculta(it) }}")
                // What the user's own lists show (+18 «Ocultar» leaves those series out): Tus Lecturas, its «Continuar», counts, bell
                "listas" -> {
                    runCatching { kaori.cargarInfo(kaori.historial.entradas().map { it.mangaId } + kaori.buzon.lista.value.map { it.mangaId }) }
                    val h = kaori.historial.entradas()
                    val vis = h.filterNot { kaori.ocultaEnListas(it.mangaId, it.titulo) }
                    val av = kaori.buzon.lista.value
                    anotar("  listas (${kaori.ajustes.actuales.contenidoAdulto}): lecturas ${vis.size}/${h.size} · continuar «${vis.firstOrNull()?.titulo}»" +
                        " · nuevos ${vis.sumOf { it.capitulosNuevos }}/${h.sumOf { it.capitulosNuevos }}" +
                        " · avisos ${av.count { !kaori.ocultaEnListas(it.mangaId, it.titulo) }}/${av.size}")
                    anotar("  ocultas: " + h.filter { kaori.ocultaEnListas(it.mangaId, it.titulo) }.joinToString(" · ") { it.titulo })
                }
                "atajoAdulto" -> kaori.alternarAdulto()
                "pasarela" -> anotar("  pasarela: ${pasarelaDePrueba?.invoke() ?: error("Descubrir no está abierto")}")
                "bibAdulto" -> kaori.ajustes.cambiar { it.copy(bibliotecaAdulto = resto) }
                "bibTamano" -> kaori.ajustes.cambiar { it.copy(tamanoBiblioteca = resto) }
                "bibBuscar" -> bibliotecaDePrueba?.invoke(resto) ?: error("Biblioteca no está abierta")
                "bibContar" -> anotar("  biblioteca: ${contarBibliotecaDePrueba?.invoke() ?: error("Biblioteca no está abierta")}")
                // The new look: diseno vn|clasico · intro 0|1 · titulo derecha|izquierda|arriba|abajo|intro · galeria <pestaña> <página>
                "diseno" -> kaori.ajustes.cambiar { it.copy(diseno = resto) }
                "intro" -> kaori.ajustes.cambiar { it.copy(introLogo = resto == "1") }
                "titulo" -> anotar("  título: ${tituloDePrueba?.invoke(resto) ?: error("la pantalla de título no está abierta")}")
                "galeria" -> {
                    val (p, n) = (resto.split(' ').map { it.toInt() } + 0).take(2)
                    galeriaDePrueba?.invoke(p, n) ?: error("Galería no está abierta")
                }
                // The music: musica on|off · musica volumen 0.4 · musica siguiente|pausa · musica estado
                "musica" -> {
                    val m = kaori.musica ?: error("sin música")
                    val partes = resto.split(' ')
                    when (partes[0]) {
                        "on" -> kaori.ajustes.cambiar { it.copy(musica = true) }
                        "off" -> kaori.ajustes.cambiar { it.copy(musica = false) }
                        "volumen" -> kaori.ajustes.cambiar { it.copy(volumenMusica = partes[1].toDouble()) }
                        "siguiente" -> m.siguiente()
                        "pausa" -> m.alternarPausa()
                        "tocar" -> m.tocar(partes.drop(1).joinToString(" "))
                    }
                    anotar("  música: ${m.estado.value} · pistas ${m.pistas()}")
                }
                "atajos" -> atajosDePrueba?.invoke() ?: error("no hay lector abierto")
                "pausaFreno" -> pausaDePrueba?.invoke(resto.toLong()) ?: error("no hay lector abierto")
                "posicion" -> anotar("  posición: ${posicionDePrueba?.invoke() ?: error("no hay lector abierto")}")
                "cerrarLector" -> navegacion.cerrarLector()
                "volver" -> navegacion.volver()
                "apariencia" -> navegacion.abrir(Pantalla.Apariencia)
                // A pointer event sent to the window itself (the real mouse doesn't move): raton x y moves it there;
                // central x y presses and releases the middle button (fractions of the window)
                "raton", "central" -> {
                    val w = pantallaDePrueba?.ventana ?: error("sin ventana")
                    val (fx, fy) = resto.split(' ').map { it.toDouble() }
                    run {  // the script already runs on the window's thread
                        val raiz = w.contentPane
                        val x = (raiz.width * fx).toInt()
                        val y = (raiz.height * fy).toInt()
                        val destino = javax.swing.SwingUtilities.getDeepestComponentAt(raiz, x, y) ?: raiz
                        val p = javax.swing.SwingUtilities.convertPoint(raiz, x, y, destino)
                        fun enviar(tipo: Int, boton: Int, mascara: Int) = destino.dispatchEvent(
                            java.awt.event.MouseEvent(destino, tipo, System.currentTimeMillis(), mascara, p.x, p.y, 1, false, boton))
                        if (orden == "raton") enviar(java.awt.event.MouseEvent.MOUSE_MOVED, 0, 0)
                        else {
                            enviar(java.awt.event.MouseEvent.MOUSE_PRESSED, java.awt.event.MouseEvent.BUTTON2, java.awt.event.InputEvent.BUTTON2_DOWN_MASK)
                            enviar(java.awt.event.MouseEvent.MOUSE_RELEASED, java.awt.event.MouseEvent.BUTTON2, 0)
                        }
                    }
                }
                // rueda x y n: n wheel notches (positive: down) at a point (fractions of the window)
                "rueda" -> {
                    val w = pantallaDePrueba?.ventana ?: error("sin ventana")
                    val (fx, fy, n) = resto.split(' ').map { it.toDouble() }
                    val raiz = w.contentPane
                    val x = (raiz.width * fx).toInt()
                    val y = (raiz.height * fy).toInt()
                    val destino = javax.swing.SwingUtilities.getDeepestComponentAt(raiz, x, y) ?: raiz
                    val p = javax.swing.SwingUtilities.convertPoint(raiz, x, y, destino)
                    repeat(kotlin.math.abs(n.toInt())) {
                        destino.dispatchEvent(java.awt.event.MouseWheelEvent(destino, java.awt.event.MouseEvent.MOUSE_WHEEL, System.currentTimeMillis(),
                            0, p.x, p.y, 0, false, java.awt.event.MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, if (n > 0) 1 else -1))
                        delay(30)
                    }
                }
                // Real full screen on or off (1|0), and how the window ended up
                // Kaori 2's updater: look now (as the button) and say how it went
                "actualizar" -> {
                    val a = kaori.actualizaciones ?: error("sin actualizador")
                    a.buscar(manual = true)
                    anotar("  actualización: ${a.estado.value} (esta es la versión $VERSION_KAORI2)")
                }
                "completa" -> {
                    val p = pantallaDePrueba ?: error("sin ventana")
                    p.ponerPantallaCompleta(resto == "1")
                    delay(1500)
                    val w = p.ventana!!
                    anotar("  ventana: sin marco=${w.isUndecorated} ${w.bounds} monitor=${w.graphicsConfiguration.bounds} visible=${w.isVisible}")
                }
                "esperar" -> delay((resto.toDouble() * 1000).toLong())
                // The server may still be starting (~20-60 s)
                "esperarFuentes" -> withTimeoutOrNull(150_000) { while (kaori.fuentes.value.isEmpty()) delay(200) }
                    .also { anotar("  ${kaori.fuentes.value.size} fuentes · servidor: ${kaori.estadoServidor.value}") }
                "captura" -> {
                    val imagen = Image.makeFromBitmap(capa.toImageBitmap().asSkiaBitmap())
                    val png = imagen.encodeToData(EncodedImageFormat.PNG) ?: error("no se pudo codificar")
                    File(carpeta, "$resto.png").writeBytes(png.bytes)
                }
                "memoria" -> {
                    val r = Runtime.getRuntime()
                    anotar("  memoria Java: ${(r.totalMemory() - r.freeMemory()) / 1_048_576} MB usados de ${r.totalMemory() / 1_048_576} MB")
                    // The whole process (Skia's images live outside Java's memory), as the Task Manager shows it
                    val pid = ProcessHandle.current().pid()
                    val fila = ProcessBuilder("tasklist", "/FI", "PID eq $pid", "/FO", "CSV", "/NH").start().inputStream.bufferedReader().readText()
                    anotar("  memoria del proceso: ${fila.split("\",\"").lastOrNull()?.trim('"', ' ', '\r', '\n')}")
                    // A server started as its own Java (not inside Kaori 2), to compare both ways
                    ProcessHandle.current().descendants().filter { it.info().command().orElse("").endsWith("java.exe") }.forEach { h ->
                        val otra = ProcessBuilder("tasklist", "/FI", "PID eq ${h.pid()}", "/FO", "CSV", "/NH").start().inputStream.bufferedReader().readText()
                        anotar("  memoria del servidor aparte: ${otra.split("\",\"").lastOrNull()?.trim('"', ' ', '\r', '\n')}")
                    }
                }
                "salir" -> { anotar("fin"); salir(); return }
                else -> anotar("  orden desconocida")
            }
        }.onFailure { anotar("  ERROR: $it") }
    }
    anotar("fin del guion")
}
