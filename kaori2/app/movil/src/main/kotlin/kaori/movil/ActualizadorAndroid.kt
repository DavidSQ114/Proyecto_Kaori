package kaori.movil

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import androidx.core.content.FileProvider
import kaori.app.Actualizaciones
import kaori.app.EstadoActualizacion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Where the APK's updates are said: the same folder as the PC's, its own file (latest-android.json); see build.gradle.kts. */
val URL_ACTUALIZACIONES_ANDROID: String = BuildConfig.ACTUALIZACIONES

/**
 * Kaori 2 updating itself on Android. latest-android.json says `{release, notes, url, sha256, size}`: `release` is
 * the APK's versionCode, `url` the APK (a GitHub release's file; a bare name is taken from latest-android.json's
 * folder). A newer one is downloaded into the cache, its SHA-256 checked, and handed to Android's own installer
 * («Instalar»): Android asks the first time whether Kaori may install apps, and checks that it is signed with the
 * same key as the one installed (firma\, never in the repository). Debug builds don't update themselves (their key
 * is another one).
 */
class ActualizadorAndroid(private val contexto: Context, private val origen: String = URL_ACTUALIZACIONES_ANDROID) : Actualizaciones {
    private val carpeta = File(contexto.cacheDir, "actualizacion")
    private val apk = File(carpeta, "kaori2.apk")
    private val depuracion = contexto.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    override val version: Int = contexto.packageManager.getPackageInfo(contexto.packageName, 0).longVersionCode.toInt()
    override val comoSeInstala = "toca «Instalar» (Android pregunta la primera vez si Kaori puede instalar apps)"
    override val botonInstalar = "Instalar"

    override val tienePermisoInstalar: Boolean get() = contexto.packageManager.canRequestPackageInstalls()

    override fun quitarPermisoInstalar() {
        contexto.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            android.net.Uri.parse("package:${contexto.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    private val _estado = MutableStateFlow<EstadoActualizacion>(if (depuracion) EstadoActualizacion.NoDisponible else EstadoActualizacion.Nada)
    override val estado: StateFlow<EstadoActualizacion> = _estado

    init {
        // One downloaded before: still newer → ready; already installed → cleared
        runCatching {
            val (v, notas) = File(carpeta, "LISTA").readText().let { it.substringBefore('\n').trim().toInt() to it.substringAfter('\n', "") }
            if (v > version && apk.isFile) _estado.value = EstadoActualizacion.Lista(v, notas) else carpeta.deleteRecursively()
        }
    }

    private fun abrir(url: String): Pair<InputStream, Long> {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 60_000
        c.instanceFollowRedirects = true
        val codigo = c.responseCode
        if (codigo == 404) { c.disconnect(); throw SinPublicar() }
        if (codigo !in 200..299) { c.disconnect(); throw IllegalStateException("el sitio de las actualizaciones respondió $codigo") }
        return c.inputStream to c.contentLengthLong
    }

    private class SinPublicar : Exception()

    override suspend fun buscar(manual: Boolean) = withContext(Dispatchers.IO) {
        if (depuracion) return@withContext
        when (_estado.value) {
            is EstadoActualizacion.Buscando, is EstadoActualizacion.Descargando, is EstadoActualizacion.Lista -> return@withContext
            else -> {}
        }
        _estado.value = EstadoActualizacion.Buscando
        try {
            val j = JSONObject(abrir(origen).first.use { it.readBytes().decodeToString() }.removePrefix("\uFEFF"))
            val release = j.getInt("release")
            if (release <= version) {
                _estado.value = EstadoActualizacion.AlDia(System.currentTimeMillis())
                return@withContext
            }
            val nombre = j.optString("url").ifEmpty { j.getString("file") }
            val url = if (nombre.startsWith("https://")) nombre else origen.substringBeforeLast('/') + "/" + nombre
            descargar(release, j.optString("notes"), url, j.getString("sha256"), j.optLong("size", 0))
        } catch (e: SinPublicar) {
            _estado.value = EstadoActualizacion.AlDia(System.currentTimeMillis())
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            println("[actualizar] $e")
            carpeta.deleteRecursively()
            _estado.value = EstadoActualizacion.Fallo(when (e) {
                is java.net.UnknownHostException, is java.net.ConnectException, is java.net.SocketTimeoutException ->
                    "Sin conexión con el sitio de las actualizaciones: se reintenta mañana"
                else -> "No se pudo actualizar: ${e.message ?: e}"
            })
        }
    }

    private fun descargar(release: Int, notas: String, url: String, sha256: String, tamano: Long) {
        require(tamano in 0..TAMANO_MAXIMO) { "la actualización es demasiado grande (${tamano / 1_048_576} MB)" }
        carpeta.deleteRecursively()
        carpeta.mkdirs()
        _estado.value = EstadoActualizacion.Descargando(release, 0f)
        val digest = MessageDigest.getInstance("SHA-256")
        val (entrada, largo) = abrir(url)
        val total = if (tamano > 0) tamano else largo
        entrada.use { i ->
            apk.outputStream().use { o ->
                val buf = ByteArray(1 shl 16)
                var hecho = 0L
                while (true) {
                    val n = i.read(buf)
                    if (n < 0) break
                    o.write(buf, 0, n)
                    digest.update(buf, 0, n)
                    hecho += n
                    check(hecho <= TAMANO_MAXIMO) { "la descarga es demasiado grande" }
                    if (total > 0) _estado.value = EstadoActualizacion.Descargando(release, (hecho.toFloat() / total).coerceIn(0f, 1f))
                }
            }
        }
        val hash = digest.digest().joinToString("") { "%02x".format(it) }
        check(hash.equals(sha256, ignoreCase = true)) { "la descarga llegó dañada (no coincide su SHA-256)" }
        File(carpeta, "LISTA").writeText("$release\n$notas")
        _estado.value = EstadoActualizacion.Lista(release, notas)
    }

    /** Android's installer with the downloaded APK (Kaori closes itself when it's replaced). */
    override fun reiniciarYActualizar() {
        if (!apk.isFile) return
        val uri = FileProvider.getUriForFile(contexto, contexto.packageName + ".archivos", apk)
        contexto.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    override fun alCerrar() {}

    private companion object {
        const val TAMANO_MAXIMO = 400L * 1_048_576
    }
}
