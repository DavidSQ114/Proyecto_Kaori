package kaori.app

import kotlinx.coroutines.flow.StateFlow

/**
 * This build of Kaori 2, as the updates count them (1, 2, 3…). `publicar-actualizacion.ps1` raises it on every
 * published update; the app compares it with the published latest.json.
 */
const val VERSION_KAORI2 = 23

/** Where an update stands (Apariencia › Actualizaciones, and the dot on the palette in the side bar). */
sealed interface EstadoActualizacion {
    data object Nada : EstadoActualizacion
    data object Buscando : EstadoActualizacion
    data class AlDia(val cuando: Long) : EstadoActualizacion
    data class Descargando(val version: Int, val fraccion: Float) : EstadoActualizacion
    /** Downloaded and checked: it goes in when Kaori 2 closes (or now, with «Reiniciar y actualizar»). */
    data class Lista(val version: Int, val notas: String) : EstadoActualizacion
    data class Fallo(val texto: String) : EstadoActualizacion
    /** This copy isn't updated by itself (run from Gradle, while developing). */
    data object NoDisponible : EstadoActualizacion
}

/**
 * Kaori 2 updating itself (Kaori 1's updater, for Kaori 2): latest.json and a zip published on the web; a newer one is
 * downloaded, its SHA-256 checked, unpacked aside, and put in place once Kaori 2 has closed (its files are in use while
 * it runs). Given by the platform (Windows: Actualizador).
 */
interface Actualizaciones {
    val estado: StateFlow<EstadoActualizacion>

    /** This copy's version, as its updates count it (Windows: VERSION_KAORI2; Android: the APK's versionCode). */
    val version: Int get() = VERSION_KAORI2
    /** How a downloaded one goes in (after «está descargada: »). */
    val comoSeInstala: String get() = "se instala al cerrar Kaori 2"
    /** The button that puts it in now. */
    val botonInstalar: String get() = "Reiniciar y actualizar"

    /**
     * Android: Kaori holds «Instalar apps desconocidas» (asked the first time it updates itself). Some bank apps
     * (Yape) won't open while an app outside the Play Store holds it, so Apariencia offers to take it back.
     */
    val tienePermisoInstalar: Boolean get() = false
    /** Opens Android's page where that permission is switched off. */
    fun quitarPermisoInstalar() {}

    /** Looks for a newer version and, if there is one, downloads it. [manual]: from the button (says "al día" too). */
    suspend fun buscar(manual: Boolean)

    /** Closes Kaori 2, puts the update in place and opens it again. */
    fun reiniciarYActualizar()

    /** Closing with an update ready: put it in place (without opening Kaori 2 again). */
    fun alCerrar()
}
