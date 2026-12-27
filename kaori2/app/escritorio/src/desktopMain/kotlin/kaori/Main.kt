package kaori

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import coil3.ImageLoader
import coil3.compose.setSingletonImageLoaderFactory
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.ktor3.KtorNetworkFetcherFactory
import coil3.request.crossfade
import kaori.app.Ajustes
import kaori.app.Kaori
import kaori.app.conKaori1
import kaori.nucleo.importar.ImportarKaori1
import kaori.nucleo.red.epochMs
import kaori.app.Navegacion
import kaori.app.Seccion
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.runtime.snapshotFlow
import kaori.ui.Raiz
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import okio.Path.Companion.toPath
import java.io.File
import kotlin.system.exitProcess
import java.io.FileOutputStream
import java.io.OutputStream
import java.io.PrintStream
import java.time.LocalDateTime

/** Kaori's data folder: next to the program (never C:). */
fun carpetaDatos(): File {
    System.getProperty("kaori.datos")?.let { return File(it) }
    // Packaged: ...\Kaori2\Kaori2.exe -> ...\Kaori2\datos ; from Gradle: the project's .\datos
    val exe = System.getProperty("jpackage.app-path")?.let { File(it).parentFile }
    // Inside the project — the test build (…\app\escritorio\build\…, emptied on every rebuild) or the copy in
    // kaori_Version_2.0\Kaori2 opened from the desktop — the project's own datos\, so both share it and nothing is lost
    exe?.let { e ->
        generateSequence(e) { it.parentFile }.firstOrNull { File(it, "app/settings.gradle.kts").isFile }?.let { return File(it, "datos") }
    }
    // Installed by Kaori 2's own installer (it brings its server in servidor): the data goes where Windows keeps each
    // user's app data, so updates and uninstalling never touch it. A datos next to the program (the first friends'
    // copies, inside Kaori 1's folder) is kept where it is
    exe?.let { e ->
        if (!File(e, "datos").isDirectory && File(e, "servidor").isDirectory) System.getenv("LOCALAPPDATA")?.let { return File(it, "Kaori2") }
    }
    return File(exe ?: File(System.getProperty("user.dir")).parentFile, "datos")
}

/**
 * The packaged Kaori 2 has no console: what it prints (server, FlareSolverr, errors) also goes to [archivo], as
 * Kaori 1's data\kaori.log. Started again when it passes 5 MB.
 */
private fun registrarEn(archivo: File) = runCatching {
    if (archivo.length() > 5_000_000) archivo.delete()
    val registro = FileOutputStream(archivo, true)
    registro.write("\n=== Kaori 2 · ${LocalDateTime.now().withNano(0)} ===\n".toByteArray())
    fun doble(consola: PrintStream) = PrintStream(object : OutputStream() {
        override fun write(b: Int) { consola.write(b); registro.write(b) }
        override fun write(b: ByteArray, desde: Int, cuantos: Int) { consola.write(b, desde, cuantos); registro.write(b, desde, cuantos) }
        override fun flush() { consola.flush(); registro.flush() }
    }, true, "UTF-8")
    System.setOut(doble(System.out))
    System.setErr(doble(System.err))
}

fun main() {
    val datos = carpetaDatos().apply { mkdirs() }
    // Java's temp files in Kaori's data (never C:): the server, running inside Kaori 2, keeps GBs of page cache there.
    // First thing: Java reads it once, the first time anything asks for a temporary file
    System.setProperty("java.io.tmpdir", File(datos, "tmp").apply { mkdirs() }.path)
    registrarEn(File(datos, "kaori2.log"))
    // Skia's native libraries are unpacked to ~/.skiko (C:) unless told otherwise
    System.setProperty("skiko.data.path", File(datos, "skiko").path)
    // Development: draw the icon files (-Dkaori.icono=<carpeta>) and leave
    System.getProperty("kaori.icono")?.let { generarIconos(File(it)); return }
    // Development: draw the installer's images (-Dkaori.arteInstalador=<carpeta>) and leave
    System.getProperty("kaori.arteInstalador")?.let { generarArteInstalador(File(it)); return }

    // The interface's thread; one failed task is logged and never takes the others (or the window) down
    val alcance = CoroutineScope(SupervisorJob() + Dispatchers.Main + CoroutineExceptionHandler { _, e -> println("[kaori] error sin atender: $e") })
    // Phase 3: the first time, Kaori 1's data (readings, tracker, captures, settings…) is brought in, before the
    // services read their files. Kaori 1's folder is only read
    val sistema = FileSystem.SYSTEM
    val datos2 = datos.toOkioPath()
    val teniaAjustes = sistema.exists(datos2 / "usuario" / Ajustes.ARCHIVO)
    // Kaori 1's folder: its data (brought once) and its server (Kaori 2 starts it when none answers)
    val datosKaori1 = ImportarKaori1.buscar(sistema, datos2, listOfNotNull(System.getProperty("kaori.kaori1")?.toPath()))
    val importacion = if (ImportarKaori1.marca(sistema, datos2) != null) null else datosKaori1?.let { origen ->
        runCatching { ImportarKaori1.importar(sistema, origen, datos2, epochMs() / 1000.0) }
            .onFailure { println("[importar] no se pudieron traer los datos de Kaori 1: $it") }.getOrNull()
    }
    // Phase 4: Kaori 2 runs Kaori's server itself (unless told to use another one with -Dkaori.servidor)
    val urlServidor = System.getProperty("kaori.servidor") ?: "http://127.0.0.1:4567"
    val servidorLocal = if (System.getProperty("kaori.servidor") != null) null
        // Kaori 2's own server once it has its data (installed alone, or moved off Kaori 1: Kaori 1 is retired);
        // else Kaori 1's when Kaori 1 is there (one library for both); else Kaori 2's own, started from its template
        else InstalacionKaori.propia(System.getProperty("jpackage.app-path")?.let { File(it).parentFile }, datos).let { propia ->
            val elegida = propia?.takeIf { File(it.datosServidor, "server.conf").isFile }
                ?: InstalacionKaori.de(datosKaori1?.toFile()) ?: propia
            ServidorLocal(elegida, urlServidor, datos)
        }
    // Updates (only the .exe: from Gradle there's nothing to update); -Dkaori.actualizaciones=<web or folder> to try them
    val actualizador = Actualizador(System.getProperty("jpackage.app-path")?.let(::File), datos,
        System.getProperty("kaori.actualizaciones") ?: URL_ACTUALIZACIONES)
    val kaori = Kaori(sistema, datos2, urlServidor, alcance, servidorLocal, actualizador, LimpiezaCache(datos),
        ReproductorMusica(File(datos, "usuario/musica")))
    actualizador.cerrarKaori = { kaori.cerrar(); exitProcess(0) }
    // The door to the user's network: the server reads whether to turn its web on when it starts; the door opens now
    servidorLocal?.conRed = { kaori.ajustes.actuales.redAbierta }
    kaori.ajustes.actuales.let { a ->
        if (a.redAbierta) kaori.accesoRed?.aplicar(true, a.redUsuario, a.redHuella)?.let { println("[red] $it") }
    }
    importacion?.let { r ->
        if (!teniaAjustes) kaori.ajustes.cambiar { it.conKaori1(r.ajustes, r.fondo?.toString()) }
        kaori.avisar("Traje tus datos de Kaori 1: ${r.resumen.joinToString(", ")}")
        println("[importar] desde ${r.origen}: ${r.resumen}")
    }
    kaori.arrancar()
    // Once a day, a copy of the user's data (datos\copias), apart from the window
    Thread({ runCatching { CopiaSeguridad.hacerSiToca(datos) }.onFailure { println("[copia] no se pudo hacer: $it") } }, "copia-datos")
        .apply { isDaemon = true; priority = Thread.MIN_PRIORITY }.start()
    val guion = System.getProperty("kaori.guion")?.let(::File)

    // Not ending Java on closing the window: what follows (an update to install, then the exit) must still run
    application(exitProcessOnExit = false) {
        val estado = rememberWindowState(placement = WindowPlacement.Maximized, size = DpSize(1400.dp, 900.dp))
        val ventana = remember(estado) { PantallaCompleta(estado) }
        Window(
            onCloseRequest = { kaori.cerrar(); exitApplication() }, title = "Kaori 2", state = estado,
            // F11 anywhere (Esc leaves it from the reader); Ctrl+Shift+H hides the +18 content at once, and brings it back
            onPreviewKeyEvent = { e ->
                when {
                    e.type != KeyEventType.KeyDown -> false
                    e.key == Key.F11 -> { ventana.ponerPantallaCompleta(!ventana.pantallaCompleta); true }
                    e.key == Key.H && e.isCtrlPressed && e.isShiftPressed && !e.isAltPressed -> { kaori.alternarAdulto(); true }
                    else -> false
                }
            },
            // M pauses or resumes the music (only when no text field took the key)
            onKeyEvent = { e ->
                if (e.type == KeyEventType.KeyDown && e.key == Key.M && !e.isCtrlPressed && !e.isAltPressed && kaori.ajustes.actuales.musica) {
                    kaori.musica?.alternarPausa(); true
                } else false
            },
        ) {
            ventana.ventana = window
            // Minimized: the music goes quiet meanwhile
            LaunchedEffect(estado) { snapshotFlow { estado.isMinimized }.collect { kaori.musica?.ventanaOculta(it) } }
            // Our icon, not Java's cup (the .exe's own comes from kaori2.ico)
            LaunchedEffect(Unit) { window.iconImage = java.awt.Toolkit.getDefaultToolkit().createImage(dibujarIcono(256).encodeToData(org.jetbrains.skia.EncodedImageFormat.PNG)!!.bytes) }
            pantallaDePrueba = ventana
            setSingletonImageLoaderFactory { contexto ->
                ImageLoader.Builder(contexto)
                    .components { add(KtorNetworkFetcherFactory()) }
                    .memoryCache { MemoryCache.Builder().maxSizePercent(contexto, 0.20).build() }
                    .diskCache {
                        DiskCache.Builder()
                            .directory(File(datos, "imagenes").toOkioPath())
                            .maxSizeBytes(512L * 1024 * 1024)
                            .build()
                    }
                    .crossfade(true)
                    .build()
            }
            // The new look always opens on its title screen; the classic one where you left it
            val navegacion = remember { Navegacion(if (kaori.ajustes.actuales.diseno == "clasico") Seccion.de(kaori.ajustes.actuales.seccion) else Seccion.INICIO) }
            if (guion == null) Raiz(kaori, ventana, navegacion)
            else {
                // Development self-test: the window's picture is kept in a layer so the script can save it
                val capa = rememberGraphicsLayer()
                Box(Modifier.fillMaxSize().drawWithContent { capa.record { this@drawWithContent.drawContent() }; drawLayer(capa) }) {
                    Raiz(kaori, ventana, navegacion)
                }
                LaunchedEffect(Unit) { ejecutarGuion(guion, kaori, navegacion, capa, salir = { kaori.cerrar(); exitApplication() }) }
            }
        }
    }
    // An update downloaded meanwhile goes in now, once this Java has ended
    actualizador.alCerrar()
    // The window is closed: the server inside Kaori 2 (Jetty's threads) would keep Java alive
    exitProcess(0)
}
