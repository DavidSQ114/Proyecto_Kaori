package kaori.app

import kaori.nucleo.servidor.Suwayomi
import kotlinx.serialization.Serializable

/**
 * The server Kaori 2 runs on (phase 4). On the PC it's Kaori's own Suwayomi, started by Kaori 2 when none answers
 * and stopped on closing; when Kaori 1 is open (or a server was left running) that one is used as it is.
 */
interface ServidorPropio {
    /** Makes sure a server answers, starting Kaori's own if needed. Null when ready; else why not, in words. */
    suspend fun asegurar(avance: (String) -> Unit): String?

    /** Whether Kaori 2 started it (and so can restart it, and stops it on closing). */
    val propio: Boolean

    /** Whether it runs inside Kaori 2 itself (no Java process of its own); restarting it reopens Kaori 2. */
    val interno: Boolean get() = false

    /** Whether it's Kaori 1's server (its folder): installing or removing an extension changes Kaori 1 too. */
    val deKaori1: Boolean get() = false

    /** Stops and starts it again (unsticks a source whose hidden browser hung). Null when ready again. */
    suspend fun reiniciar(avance: (String) -> Unit): String?

    /** Once it answers: what goes with it (FlareSolverr). In the background. */
    suspend fun despuesDeArrancar(servidor: Suwayomi) {}

    fun apagar()

    // --- Kept versions of extensions (an update can break a source: Ikigai 1.6.44) ---

    /** Keeps the installed version before it's updated (the server deletes it). False when it can't. */
    fun guardarVersion(v: VersionExtension): Boolean = false

    /** The versions kept of an extension, newest first. */
    fun versionesGuardadas(paquete: String): List<VersionExtension> = emptyList()

    /** Puts [v] back the next time the server starts: it can't change an extension while it runs. */
    fun programarVuelta(v: VersionExtension) {}

    /** The version an extension goes back to on the next start, if one was asked for. */
    fun vueltaProgramada(paquete: String): VersionExtension? = null

    /** What happened at the last start that the user should hear about (an extension put back, or why not). */
    fun avisosDeArranque(): List<String> = emptyList()
}

/** One version of an extension as the server keeps it: [apk] names its jar (<apk without .apk>.jar). */
@Serializable
data class VersionExtension(val paquete: String, val nombre: String, val apk: String, val version: String, val codigo: Long)

sealed interface EstadoServidor {
    data class Arrancando(val texto: String) : EstadoServidor
    data object Listo : EstadoServidor
    data class Fallo(val texto: String) : EstadoServidor
}
