package kaori

import kaori.app.AccesoRed
import kaori.app.ServidorPropio
import kaori.app.VersionExtension
import kaori.nucleo.servidor.Servidor
import kaori.nucleo.servidor.Suwayomi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.net.URLClassLoader
import kotlin.system.exitProcess
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/**
 * Where Kaori's server comes from: Kaori 1's folder (the library shared with Kaori 1), or Kaori 2's own — installed
 * alone, with the jar in its servidor\ folder, the server's data inside Kaori 2's data folder, started the first time
 * from a clean copy with the extensions already in (servidor\plantilla, Kaori 1's data-limpia).
 */
class InstalacionKaori(
    val jar: File,
    /** Suwayomi's rootDir: library, downloads, extensions, its browser (KCEF). */
    val datosServidor: File,
    val flaresolverr: File,
    /** The folder the server runs in (Kaori 1's: its own folder, as its launcher). */
    val trabajo: File,
    /** Kaori 1's folder, when it's Kaori 1's server (its Java, its alias without accents). */
    val kaori1: File? = null,
    /** The clean server data to start from (own server only). */
    val plantilla: File? = null,
) {
    companion object {
        /** From Kaori 1's data folder (…\kaori\data). */
        fun de(datosKaori1: File?): InstalacionKaori? = datosKaori1?.parentFile?.let(::deKaori1)?.takeIf { it.jar.isFile }

        fun deKaori1(raiz: File) = InstalacionKaori(File(raiz, "app/share/kaori/Suwayomi-Server.jar"), File(raiz, "data/suwayomi"),
            File(raiz, "flaresolverr/flaresolverr.exe"), raiz, kaori1 = raiz)

        /** Kaori 2 installed on its own: …\Kaori 2\servidor (next to Kaori2.exe); its data in [datos]. */
        fun propia(carpetaExe: File?, datos: File): InstalacionKaori? = carpetaExe?.let { File(it, "servidor") }?.let { s ->
            InstalacionKaori(File(s, "Suwayomi-Server.jar"), File(datos, "suwayomi"), File(s, "flaresolverr/flaresolverr.exe"), datos,
                plantilla = File(s, "plantilla"))
        }?.takeIf { it.jar.isFile }
    }
}

/**
 * Kaori's own server, started by Kaori 2 like Kaori 1's launcher (launcher\Kaori.cs) and main.py do: the same Java
 * arguments, its data inside Kaori's folder, only on this PC, and the whole process tree stopped on closing (KCEF's
 * Chromium helpers would otherwise outlive Java). If a server already answers (Kaori 1 open, or one left running)
 * that one is used and never stopped. Logs go to Kaori 2's data folder: Kaori 1's is only read.
 */
class ServidorLocal(
    private val instalacion: InstalacionKaori?,
    private val url: String,
    private val datos: File,
) : ServidorPropio {
    private var proceso: Process? = null
    private var flare: Process? = null
    // The server running inside Kaori 2 (see arrancarDentro), and why it stopped if it did
    private var dentro = false
    @Volatile private var fallo: String? = null
    private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build()

    override val propio: Boolean get() = proceso != null || dentro

    /** Whether the user asked for the door to their network (Apariencia): read when the server starts. */
    var conRed: () -> Boolean = { false }
    // Whether this start turned the server's web interface on (only then the door has something to show)
    @Volatile private var webEncendida = false
    private val puerta = PuertaRed(destino = 4567, puerto = PUERTO_RED) { webEncendida }
    override val accesoRed: AccesoRed get() = puerta

    override val interno: Boolean get() = dentro

    override val deKaori1: Boolean get() = instalacion?.kaori1 != null

    // Kept versions of extensions, in Kaori 2's data (see VersionesExtensiones)
    private val versiones = instalacion?.let {
        VersionesExtensiones(File(datos, "respaldos/extensiones"), File(it.datosServidor, "extensions"), File(it.datosServidor, "database"), it.jar)
    }
    @Volatile private var avisos: List<String> = emptyList()

    override fun guardarVersion(v: VersionExtension): Boolean = versiones?.guardar(v) == true
    override fun versionesGuardadas(paquete: String): List<VersionExtension> = versiones?.guardadas(paquete).orEmpty()
    override fun programarVuelta(v: VersionExtension) { versiones?.programar(v) }
    override fun vueltaProgramada(paquete: String): VersionExtension? = versiones?.programada(paquete)
    override fun avisosDeArranque(): List<String> = avisos.also { avisos = emptyList() }

    init {
        // A crash or a closed console still stops what Kaori 2 started (else Kaori 1 couldn't start its own)
        Runtime.getRuntime().addShutdownHook(Thread { apagar() })
    }

    private fun responde(): Boolean = try {
        val peticion = HttpRequest.newBuilder(URI("${url.trimEnd('/')}/api/graphql")).timeout(Duration.ofSeconds(3))
            .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString("""{"query":"{ aboutServer { version } }"}""")).build()
        val r = http.send(peticion, HttpResponse.BodyHandlers.ofString())
        r.statusCode() == 200 && "aboutServer" in r.body()
    } catch (e: Exception) {
        false
    }

    override suspend fun asegurar(avance: (String) -> Unit): String? = withContext(Dispatchers.IO) {
        if (responde()) return@withContext null  // Kaori 1 open, or a server left running: that one
        val inst = instalacion ?: return@withContext "No encontré el servidor de Kaori (Suwayomi-Server.jar). Vuelve a instalar Kaori 2 " +
            "o, si usas Kaori 1, abre Kaori 1 antes."
        avance("Iniciando el servidor…")
        iniciarFlareSolverr(inst)  // its Chrome warms up while the server starts, as in Kaori 1
        arrancar(inst)?.let { return@withContext it }
        val limite = System.currentTimeMillis() + ESPERA_MAXIMA_MS
        while (System.currentTimeMillis() < limite) {
            fallo?.let { return@withContext "El servidor se detuvo al arrancar: $it. Detalles en ${File(datos, "kaori2.log")}." }
            val p = proceso
            if (p == null && !dentro) return@withContext "El servidor se cerró al arrancar."
            if (p != null && !p.isAlive) {
                proceso = null
                return@withContext "El servidor se cerró al arrancar (código ${p.exitValue()}). Detalles en ${File(datos, "servidor.log")}."
            }
            if (responde()) return@withContext null
            delay(500)
        }
        "El servidor no respondió en ${ESPERA_MAXIMA_MS / 1000} s. Detalles en ${File(datos, "servidor.log")}."
    }

    override suspend fun reiniciar(avance: (String) -> Unit): String? {
        if (dentro) return reabrirKaori2()
        if (proceso == null) return "Este servidor no lo abrió Kaori 2: ciérralo desde donde se abrió."
        withContext(Dispatchers.IO) { pararServidor() }
        return asegurar(avance)
    }

    /**
     * The server inside Kaori 2 can't be stopped alone: Kaori 2 opens again (a moment later, once this one has let go of
     * the port) and closes. From Gradle (no .exe) it only says so.
     */
    private fun reabrirKaori2(): String {
        val exe = System.getProperty("jpackage.app-path") ?: return "El servidor va dentro de Kaori 2: cierra y vuelve a abrir Kaori 2."
        ProcessBuilder("cmd.exe", "/c", "timeout /t 4 /nobreak >nul & start \"\" \"$exe\"").start()
        apagar()
        exitProcess(0)
    }

    /** Kaori 1's server with its folder seen without accents (see [sinAcentos]); Kaori 2's own server needs none. */
    private fun conAlias(inst: InstalacionKaori): InstalacionKaori {
        val k = inst.kaori1 ?: return inst
        val alias = sinAcentos(k)
        return if (alias == k) inst else InstalacionKaori.deKaori1(alias)
    }

    /** Kaori 2's own server, the first time: its data from the clean copy (extensions already in, empty library). */
    private fun prepararDatos(inst: InstalacionKaori) {
        val p = inst.plantilla ?: return
        if (File(inst.datosServidor, "server.conf").isFile || !p.isDirectory) return
        p.copyRecursively(inst.datosServidor, overwrite = false)
        println("[servidor] datos del servidor creados desde la plantilla ($p)")
    }

    /** Java can't start from a folder with accents ("could not find java.dll"): Kaori 1's junction without them. */
    private fun sinAcentos(raiz: File): File {
        if (raiz.path.all { it.code < 128 }) return raiz
        return try {
            val base = File(System.getenv("ProgramData") ?: "C:\\ProgramData", "Kaori").apply { mkdirs() }
            // The same name Kaori 1's launcher gives it (FNV-1a of the lower-case path), so both share one alias
            var hash = 2166136261L
            for (c in raiz.path.lowercase()) hash = ((hash xor c.code.toLong()) * 16777619L) and 0xFFFFFFFFL
            val alias = File(base, "%08x".format(hash))
            if (!File(alias, "Kaori.exe").exists()) {
                if (alias.exists()) alias.delete()  // a stale junction: removes only the link
                ProcessBuilder("cmd.exe", "/c", "mklink", "/J", alias.path, raiz.path).redirectErrorStream(true).start().waitFor()
            }
            if (File(alias, "Kaori.exe").exists()) alias else raiz
        } catch (e: Exception) {
            raiz
        }
    }

    /**
     * A Java 21 or newer: Kaori's own (jre\), else the PATH's, else JAVA_HOME's. Not just "java": Windows looks
     * first in the folder of the program starting it, which is Kaori 2's own Java (17, too old for Suwayomi).
     */
    private fun java(kaori1: File?): String? {
        // Kaori 2's own Java first (24: enough), then Kaori 1's
        val candidatos = listOf(File(System.getProperty("java.home"), "bin/java.exe")) + listOfNotNull(kaori1?.let { File(it, "jre/bin/java.exe") }) +
            System.getenv("PATH").orEmpty().split(File.pathSeparator).filter { it.isNotBlank() }.map { File(it.trim('"'), "java.exe") } +
            listOfNotNull(System.getenv("JAVA_HOME")?.let { File(it, "bin/java.exe") })
        return candidatos.filter { it.isFile }.distinctBy { it.canonicalPath }.firstOrNull { (versionJava(it) ?: 0) >= JAVA_MINIMO }?.path
    }

    /** The major version of a java.exe ("21.0.2" -> 21, "1.8.0_401" -> 8). */
    private fun versionJava(java: File): Int? = try {
        val p = ProcessBuilder(java.path, "-version").redirectErrorStream(true).also { it.environment().remove("JAVA_TOOL_OPTIONS") }.start()
        val salida = p.inputStream.bufferedReader().readText()
        p.waitFor()
        Regex("""version "(\d+)(?:\.(\d+))?""").find(salida)?.groupValues?.let { g -> if (g[1] == "1") g[2].toIntOrNull() else g[1].toIntOrNull() }
    } catch (e: Exception) {
        null
    }

    /** Null when started; else why not. Inside Kaori 2 when it can, else as its own process (Kaori 1's way). */
    private fun arrancar(original: InstalacionKaori): String? {
        val inst = conAlias(original)
        prepararDatos(inst)
        // An extension to put back: now, before the server loads it and opens its database
        versiones?.let { v -> avisos = runCatching { v.aplicarPendientes() }.getOrElse { listOf("No se pudo volver a la versión anterior: $it") } }
        if (System.getProperty("kaori.servidorAparte") == null && Runtime.version().feature() >= JAVA_MINIMO) {
            if (arrancarDentro(inst)) return null
            println("[servidor] no pudo ir dentro de Kaori 2: como proceso aparte")
        }
        return arrancarAparte(inst)
    }

    /**
     * Suwayomi inside Kaori 2's own Java: no second Java, one memory instead of two, and it starts sooner. Its jar
     * gets a class loader of its own (its Kotlin, Ktor and OkHttp never meet Kaori 2's); its settings are the same
     * as Kaori 1's launcher gives it, as Java properties. It can't be stopped on its own: it ends with Kaori 2.
     */
    private fun arrancarDentro(inst: InstalacionKaori): Boolean = try {
        // (paths with Kaori 1's alias when its folder has accents: see conAlias)
        mapOf(
            "suwayomi.tachidesk.config.server.rootDir" to inst.datosServidor.path,
            "suwayomi.tachidesk.config.server.ip" to "127.0.0.1",
            "suwayomi.tachidesk.config.server.systemTrayEnabled" to "false",
            "suwayomi.tachidesk.config.server.initialOpenInBrowserEnabled" to "false",
            "suwayomi.tachidesk.config.server.webUIEnabled" to webParaRed().toString(),
            "suwayomi.tachidesk.config.server.webUIUpdateCheckInterval" to "0",
            "suwayomi.tachidesk.config.server.kcefEnabled" to "true",
        ).forEach { (k, v) -> System.setProperty(k, v) }
        val cargador = CargadorSuwayomi(inst.jar)
        val principal = cargador.loadClass("suwayomi.tachidesk.MainKt").getMethod("main", Array<String>::class.java)
        Thread({
            try {
                principal.invoke(null, arrayOf<String>())
            } catch (e: Throwable) {
                println("[servidor] se detuvo dentro de Kaori 2: ${(e.cause ?: e)}")
                fallo = (e.cause ?: e).toString()
            }
        }, "suwayomi").apply { contextClassLoader = cargador; isDaemon = true }.start()
        dentro = true
        println("[servidor] iniciado dentro de Kaori 2 (Java ${Runtime.version().feature()}) con datos en ${inst.datosServidor}")
        true
    } catch (e: Throwable) {
        println("[servidor] no se pudo cargar dentro de Kaori 2: $e")
        false
    }

    private fun arrancarAparte(inst: InstalacionKaori): String? {
        val raiz = inst.trabajo
        val temporal = File(inst.datosServidor.parentFile, "tmp").apply { mkdirs() }
        datos.mkdirs()
        val java = java(inst.kaori1) ?: return "Kaori necesita Java $JAVA_MINIMO o superior para su servidor y no lo encontré. " +
            "Instálalo (por ejemplo desde adoptium.net) y pulsa Reintentar."
        val orden = listOf(
            java,
            // Server data and Java's temp files (GBs of page cache) inside Kaori's folder, as Kaori 1
            "-Dsuwayomi.tachidesk.config.server.rootDir=" + inst.datosServidor.path,
            "-Djava.io.tmpdir=" + temporal.path,
            "-Dsuwayomi.tachidesk.config.server.systemTrayEnabled=false",
            "-Dsuwayomi.tachidesk.config.server.initialOpenInBrowserEnabled=false",
            "-Dsuwayomi.tachidesk.config.server.webUIEnabled=" + webParaRed(),
            "-Dsuwayomi.tachidesk.config.server.webUIUpdateCheckInterval=0",
            // KCEF (hidden Chromium) for extensions whose site only works in a browser (Ikigai's search)
            "-Dsuwayomi.tachidesk.config.server.kcefEnabled=true",
            "-jar", inst.jar.path,
        )
        val pb = ProcessBuilder(orden).directory(raiz).redirectErrorStream(true)
            .redirectOutput(ProcessBuilder.Redirect.appendTo(File(datos, "servidor.log")))
        // Only on this PC (and not the options Kaori 2 itself was started with)
        pb.environment()["JAVA_TOOL_OPTIONS"] = "-Dsuwayomi.tachidesk.config.server.ip=127.0.0.1"
        return try {
            proceso = pb.start()
            println("[servidor] iniciado (pid ${proceso!!.pid()}) con $java desde $raiz")
            null
        } catch (e: Exception) {
            "No se pudo iniciar el servidor (${e.message})."
        }
    }

    /** The whole tree: KCEF's Chromium would otherwise outlive Java. */
    private fun matar(p: Process) {
        runCatching { ProcessBuilder("taskkill", "/F", "/T", "/PID", p.pid().toString()).redirectErrorStream(true).start().waitFor() }
        runCatching { p.waitFor() }
    }

    private fun pararServidor() {
        proceso?.let { matar(it); println("[servidor] parado") }
        proceso = null
    }

    // --- FlareSolverr (Kaori 1's integrations/flaresolverr.py) ---

    private val carpetaFlare get() = File(datos, "flaresolverr")

    /** Its Chrome makes a 500-800 MB profile on every start and never deletes it: kept in Kaori 2's folder, cleared. */
    private fun limpiarPerfiles(): File {
        val tmp = File(carpetaFlare, "tmp")
        tmp.listFiles()?.forEach { it.deleteRecursively() }
        tmp.mkdirs()
        return tmp
    }

    private fun flareResponde(): Boolean = try {
        val r = http.send(HttpRequest.newBuilder(URI(URL_FLARE)).timeout(Duration.ofSeconds(1)).GET().build(), HttpResponse.BodyHandlers.ofString())
        "FlareSolverr" in r.body()
    } catch (e: Exception) {
        false
    }

    private fun iniciarFlareSolverr(inst: InstalacionKaori) {
        if (!inst.flaresolverr.isFile || flare?.isAlive == true || flareResponde()) return
        val tmp = limpiarPerfiles()
        val pb = ProcessBuilder(inst.flaresolverr.path).directory(inst.flaresolverr.parentFile).redirectErrorStream(true)
            .redirectOutput(ProcessBuilder.Redirect.appendTo(File(datos, "flaresolverr.log")))
        val env = pb.environment()
        // LANG: its Chrome in English. In Spanish Cloudflare's page says «Un momento…», FlareSolverr (which looks
        // for "Just a moment...") takes it for the real page and the server gets an empty series
        env.putAll(mapOf("HOST" to "127.0.0.1", "PORT" to PUERTO_FLARE.toString(), "LOG_LEVEL" to "info", "LANG" to "en_US",
            "TEMP" to tmp.path, "TMP" to tmp.path, "TMPDIR" to tmp.path, "APPDATA" to carpetaFlare.path))
        env.remove("JAVA_TOOL_OPTIONS")
        flare = runCatching { pb.start() }.onFailure { println("[flaresolverr] no se pudo iniciar: $it") }.getOrNull()
        if (flare != null) println("[flaresolverr] iniciado")
    }

    /** Tells the server to use it once it answers (off meanwhile: every protected page would fail on 8191). */
    override suspend fun despuesDeArrancar(servidor: Servidor) {
        if (flare == null) return  // not ours (Kaori 1 open) or not installed: the server's settings stay as they are
        if (servidor !is Suwayomi) return  // FlareSolverr is a Suwayomi setting
        servidor.cambiarAjustes(buildJsonObject { put("flareSolverrEnabled", false) })
        repeat(ESPERA_FLARE_S) {
            if (withContext(Dispatchers.IO) { flareResponde() }) {
                servidor.cambiarAjustes(buildJsonObject {
                    put("flareSolverrEnabled", true)
                    put("flareSolverrUrl", URL_FLARE)
                    put("flareSolverrAsResponseFallback", true)
                    // s per page: a check it can't solve (Turnstile) must fail before the extension's own 30 s limit
                    put("flareSolverrTimeout", 25)
                })
                println("[flaresolverr] listo")
                return
            }
            if (flare?.isAlive != true) return
            delay(1000)
        }
        println("[flaresolverr] no respondió: queda desactivado")
    }

    @Synchronized
    /** On (and remembered) when the door to the network is asked for: the web other devices see. */
    private fun webParaRed(): Boolean = runCatching { conRed() }.getOrDefault(false).also { webEncendida = it }

    override fun apagar() {
        puerta.cerrar()
        pararServidor()
        flare?.let { matar(it); limpiarPerfiles() }
        flare = null
    }

    companion object {
        const val ESPERA_MAXIMA_MS = 90_000L  // Kaori 1's READY_TIMEOUT
        const val JAVA_MINIMO = 21  // Suwayomi-Server v2.4
        /** The door for the user's network (Suwayomi itself, 4567, stays on this PC). */
        const val PUERTO_RED = 4568
        const val PUERTO_FLARE = 8191
        const val URL_FLARE = "http://127.0.0.1:$PUERTO_FLARE"
        const val ESPERA_FLARE_S = 90
    }
}

/**
 * Suwayomi's jar on its own (over Java's platform classes only, never Kaori 2's), with one class swapped: its
 * extension loader, for Kaori 2's copy (suwayomi\tachidesk\manga\impl\util\ChildFirstURLClassLoader.kt), which
 * finds the Tachiyomi classes here instead of in Java's system class loader.
 */
class CargadorSuwayomi(jar: File) : URLClassLoader("suwayomi", arrayOf(jar.toURI().toURL()), getPlatformClassLoader()) {
    override fun findClass(name: String): Class<*> {
        if (name == CARGADOR_EXTENSIONES) {
            val bytes = CargadorSuwayomi::class.java.classLoader.getResourceAsStream(name.replace('.', '/') + ".class")?.use { it.readBytes() }
            if (bytes != null) return defineClass(name, bytes, 0, bytes.size)
        }
        return super.findClass(name)
    }

    companion object {
        const val CARGADOR_EXTENSIONES = "suwayomi.tachidesk.manga.impl.util.ChildFirstURLClassLoader"
    }
}
