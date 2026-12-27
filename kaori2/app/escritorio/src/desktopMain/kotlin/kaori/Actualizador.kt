package kaori

import kaori.app.Actualizaciones
import kaori.app.EstadoActualizacion
import kaori.app.VERSION_KAORI2
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.security.MessageDigest
import java.time.Duration
import java.util.zip.ZipInputStream

/** Where Kaori 2's updates are published: a folder of the same repository as Kaori 1's (nothing there yet). */
const val URL_ACTUALIZACIONES = "https://raw.githubusercontent.com/DavidSQ114/Proyecto_Kaori/main/actualizaciones-kaori2/"

/** latest.json: the newest update. */
@Serializable
private data class Ultima(
    val release: Int,
    val notes: String = "",
    val file: String,
    val sha256: String,
    val size: Long = 0,
)

/** The update's own list: every file of that version with its SHA-256 (what isn't listed is deleted). */
@Serializable
private data class Manifiesto(val release: Int, val files: Map<String, String>)

/**
 * Kaori 2's updater on Windows (Kaori 1's updater.py, for Kaori 2). A published update is latest.json plus
 * kaori2-N.zip: `manifiesto.json` (every file of version N) and `archivos\` (only the files that differ from the
 * installer's version, so it works whatever version a friend comes from; usually just Kaori 2's own jars). A newer
 * one is downloaded into datos\actualizacion, its SHA-256 checked (and every file's), unpacked into `pendiente\`; it is
 * put in place by a small visible batch file (aplicar.cmd) once Kaori 2 has closed — its jars and Java are in use while it runs.
 * Only app\, runtime\ and Kaori2.exe can be written, inside Kaori 2's own folder.
 */
class Actualizador(
    /** Kaori2.exe; null when run from Gradle (then there's nothing to update). */
    private val exe: File?,
    datos: File,
    /** latest.json's folder: a web address, or a folder on disk (to try updates before publishing them). */
    private val origen: String,
) : Actualizaciones {
    private val carpeta = File(datos, "actualizacion")
    private val pendiente = File(carpeta, "pendiente")
    private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).followRedirects(HttpClient.Redirect.NORMAL).build()
    private val json = Json { ignoreUnknownKeys = true }
    private val _estado = MutableStateFlow<EstadoActualizacion>(if (exe == null) EstadoActualizacion.NoDisponible else EstadoActualizacion.Nada)
    override val estado: StateFlow<EstadoActualizacion> = _estado

    /** What reiniciarYActualizar does after starting the script: close Kaori 2 (set by Main). */
    var cerrarKaori: () -> Unit = {}

    init {
        // One downloaded before and not installed yet (or already installed: then it's only cleared)
        leerLista()?.let { (version, notas) ->
            if (version > VERSION_KAORI2) _estado.value = EstadoActualizacion.Lista(version, notas)
            else carpeta.deleteRecursively()
        }
    }

    private fun leerLista(): Pair<Int, String>? = runCatching {
        val texto = File(pendiente, "LISTA").readText()
        texto.substringBefore('\n').trim().toInt() to texto.substringAfter('\n', "")
    }.getOrNull()

    private fun abrir(nombre: String): Pair<InputStream, Long> {
        if (origen.startsWith("http://") || origen.startsWith("https://")) {
            val r = http.send(HttpRequest.newBuilder(URI(origen.trimEnd('/') + "/" + nombre)).timeout(Duration.ofMinutes(10)).GET().build(),
                HttpResponse.BodyHandlers.ofInputStream())
            if (r.statusCode() == 404) throw SinPublicar()
            if (r.statusCode() !in 200..299) { r.body().close(); throw IllegalStateException("el sitio de las actualizaciones respondió ${r.statusCode()}") }
            return r.body() to r.headers().firstValueAsLong("content-length").orElse(-1)
        }
        val f = File(origen.removePrefix("file:///").removePrefix("file:"), nombre)
        if (!f.isFile) throw SinPublicar()
        return f.inputStream() to f.length()
    }

    private class SinPublicar : Exception()

    override suspend fun buscar(manual: Boolean) = withContext(Dispatchers.IO) {
        if (exe == null) return@withContext
        when (_estado.value) {
            is EstadoActualizacion.Buscando, is EstadoActualizacion.Descargando, is EstadoActualizacion.Lista -> return@withContext
            else -> {}
        }
        _estado.value = EstadoActualizacion.Buscando
        try {
            val ultima = abrir("latest.json").first.use { json.decodeFromString(Ultima.serializer(), it.readBytes().decodeToString()) }
            if (ultima.release <= VERSION_KAORI2) {
                _estado.value = EstadoActualizacion.AlDia(System.currentTimeMillis())
                return@withContext
            }
            descargar(ultima)
        } catch (e: SinPublicar) {
            _estado.value = EstadoActualizacion.AlDia(System.currentTimeMillis())  // nothing published yet: nothing newer
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            println("[actualizar] $e")
            carpeta.deleteRecursively()
            _estado.value = EstadoActualizacion.Fallo(explicar(e))
        }
    }

    private fun explicar(e: Exception): String = when (e) {
        is java.net.ConnectException, is java.net.UnknownHostException, is java.net.http.HttpConnectTimeoutException ->
            "Sin conexión con el sitio de las actualizaciones: se reintenta mañana"
        else -> "No se pudo actualizar: ${e.message ?: e}"
    }

    private fun descargar(u: Ultima) {
        require(u.size in 0..TAMANO_MAXIMO) { "la actualización es demasiado grande (${u.size / 1_048_576} MB)" }
        carpeta.deleteRecursively()
        carpeta.mkdirs()
        val zip = File(carpeta, u.file.substringAfterLast('/'))
        _estado.value = EstadoActualizacion.Descargando(u.release, 0f)
        val digest = MessageDigest.getInstance("SHA-256")
        val (entrada, largo) = abrir(u.file)
        val total = if (u.size > 0) u.size else largo
        entrada.use { i ->
            zip.outputStream().use { o ->
                val buf = ByteArray(1 shl 16)
                var hecho = 0L
                while (true) {
                    val n = i.read(buf)
                    if (n < 0) break
                    o.write(buf, 0, n)
                    digest.update(buf, 0, n)
                    hecho += n
                    if (hecho > TAMANO_MAXIMO) throw IllegalStateException("la descarga es demasiado grande")
                    if (total > 0) _estado.value = EstadoActualizacion.Descargando(u.release, (hecho.toFloat() / total).coerceIn(0f, 1f))
                }
            }
        }
        val hash = digest.digest().joinToString("") { "%02x".format(it) }
        check(hash.equals(u.sha256, ignoreCase = true)) { "la descarga llegó dañada (no coincide su SHA-256)" }
        desempaquetar(zip)
        zip.delete()
        File(pendiente, "LISTA").writeText("${u.release}\n${u.notes}")
        _estado.value = EstadoActualizacion.Lista(u.release, u.notes)
        println("[actualizar] versión ${u.release} lista: se instala al cerrar")
    }

    /** manifiesto.json and archivos\…, each file checked against the manifest; nothing outside the allowed folders. */
    private fun desempaquetar(zip: File) {
        val sumas = HashMap<String, String>()
        var manifiesto: Manifiesto? = null
        ZipInputStream(zip.inputStream().buffered()).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                if (e.isDirectory) continue
                val nombre = e.name.replace('\\', '/')
                when {
                    nombre == "manifiesto.json" -> manifiesto = json.decodeFromString(Manifiesto.serializer(), z.readBytes().decodeToString())
                    nombre.startsWith("archivos/") -> {
                        val rel = nombre.removePrefix("archivos/")
                        check(permitido(rel)) { "la actualización trae un archivo no permitido ($rel)" }
                        val destino = File(pendiente, "archivos/$rel")
                        destino.parentFile.mkdirs()
                        val d = MessageDigest.getInstance("SHA-256")
                        destino.outputStream().use { o ->
                            val buf = ByteArray(1 shl 16)
                            while (true) {
                                val n = z.read(buf)
                                if (n < 0) break
                                o.write(buf, 0, n)
                                d.update(buf, 0, n)
                            }
                        }
                        sumas[rel] = d.digest().joinToString("") { "%02x".format(it) }
                    }
                }
            }
        }
        val m = manifiesto ?: error("a la actualización le falta su manifiesto")
        check(m.files.keys.all(::permitido)) { "el manifiesto nombra archivos no permitidos" }
        check(m.files.keys.any { it.startsWith("app/") }) { "el manifiesto está vacío" }
        for ((rel, suma) in sumas) check(m.files[rel].equals(suma, ignoreCase = true)) { "un archivo llegó dañado ($rel)" }
        File(pendiente, "manifiesto.json").writeText(json.encodeToString(Manifiesto.serializer(), m))
    }

    private fun permitido(rel: String): Boolean =
        !rel.contains("..") && !rel.startsWith("/") && !rel.contains(':') &&
            (rel.startsWith("app/") || rel.startsWith("runtime/") || rel == "Kaori2.exe" || rel == "Kaori2.ico")

    override fun reiniciarYActualizar() {
        if (aplicar(relanzar = true)) cerrarKaori()
    }

    override fun alCerrar() {
        aplicar(relanzar = false)
    }

    /** Starts the script that waits for Kaori 2 to close, copies the update in and (if asked) opens it again. */
    private fun aplicar(relanzar: Boolean): Boolean {
        val e = exe ?: return false
        if (_estado.value !is EstadoActualizacion.Lista || !File(pendiente, "manifiesto.json").isFile) return false
        return try {
            // What this copy has in app\ and runtime\ that the new version no longer lists: the script deletes it
            val m = json.decodeFromString(Manifiesto.serializer(), File(pendiente, "manifiesto.json").readText())
            val destino = e.parentFile
            val sobran = listOf("app", "runtime").flatMap { d ->
                File(destino, d).walkTopDown().filter { it.isFile }.map { it.relativeTo(destino).path.replace('\\', '/') }.toList()
            }.filter { it !in m.files }
            File(pendiente, "borrar.txt").writeText(sobran.joinToString("\r\n") { it.replace('/', '\\') })
            val guion = File(carpeta, "aplicar.cmd").apply { writeText(GUION_APLICAR) }
            ProcessBuilder(
                "cmd.exe", "/c", guion.path, pendiente.path, destino.path, e.path,
                ProcessHandle.current().pid().toString(), if (relanzar) "1" else "0",
            ).also { it.environment().remove("JAVA_TOOL_OPTIONS") }.start()
            println("[actualizar] se instala al cerrar (${if (relanzar) "y se vuelve a abrir" else "sin volver a abrir"})")
            true
        } catch (x: Exception) {
            println("[actualizar] no se pudo preparar la instalación: $x")
            false
        }
    }

    companion object {
        const val TAMANO_MAXIMO = 400L * 1024 * 1024

        /**
         * Puts the update in place once Kaori 2 has closed. A plain, visible batch file (robocopy, del): what an
         * antivirus expects from an updater, unlike a hidden PowerShell. ASCII only; the paths come as arguments.
         */
        private val GUION_APLICAR = """
            @echo off
            setlocal
            title Kaori 2
            echo Actualizando Kaori 2... no cierres esta ventana, se cierra sola.
            set "ORIGEN=%~1"
            set "DESTINO=%~2"
            set "EXE=%~3"
            set "PID=%~4"
            set "RELANZAR=%~5"
            set "LOG=%~dp0aplicar.log"
            rem Kaori 2 closes first: its files are in use while it runs
            set /a VUELTAS=0
            :esperar
            tasklist /FI "PID eq %PID%" /NH 2>nul | find /i "Kaori2" >nul
            if errorlevel 1 goto cerrado
            set /a VUELTAS+=1
            if %VUELTAS% GEQ 120 goto cerrado
            timeout /t 1 /nobreak >nul
            goto esperar
            :cerrado
            timeout /t 2 /nobreak >nul
            if exist "%ORIGEN%\archivos" (
                robocopy "%ORIGEN%\archivos" "%DESTINO%" /E /R:5 /W:2 /NFL /NDL /NJH /NJS /NP >nul
                if errorlevel 8 (
                    echo %date% %time% fallo al copiar>>"%LOG%"
                    goto fin
                )
            )
            rem What the new version no longer has (old jars: their names carry a hash)
            if exist "%ORIGEN%\borrar.txt" for /f "usebackq delims=" %%f in ("%ORIGEN%\borrar.txt") do del /f /q "%DESTINO%\%%f" 2>nul
            for /f "usebackq delims=" %%v in ("%ORIGEN%\LISTA") do (
                echo %date% %time% version %%v instalada>>"%LOG%"
                goto borrado
            )
            :borrado
            rmdir /s /q "%ORIGEN%"
            :fin
            if "%RELANZAR%"=="1" start "" "%EXE%"
            endlocal
        """.trimIndent().replace("\n", "\r\n")
    }
}
