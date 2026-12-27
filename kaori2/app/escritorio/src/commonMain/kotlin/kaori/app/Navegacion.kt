package kaori.app

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import kaori.nucleo.anilist.EntradaAniList
import kaori.nucleo.modelos.Fuente

/** Kaori 1's sidebar, same order and names. */
enum class Seccion(val clave: String, val nombre: String, val icono: ImageVector) {
    INICIO("inicio", "Inicio", Icons.Default.Home),
    TUS_LECTURAS("lecturas", "Tus Lecturas", Icons.Outlined.History),
    CALENDARIO("calendario", "Calendario", Icons.Default.DateRange),
    PARA_TI("parati", "Para ti", Icons.Default.Favorite),
    GALERIA("galeria", "Galería", Icons.Outlined.PhotoCamera),
    RANKING("ranking", "Ranking", Icons.Default.Star),
    BIBLIOTECA("biblioteca", "Biblioteca", Icons.AutoMirrored.Outlined.LibraryBooks),
    BUSCAR("buscar", "Buscar", Icons.Default.Search),
    EXPLORAR("explorar", "Explorar", Icons.Outlined.Explore),
    /** The new look's home of the old Inicio (carousel and a row per source); the classic look shows it as Inicio. */
    DESCUBRIR("descubrir", "Descubrir", Icons.Outlined.AutoAwesome),
    DESCARGAS("descargas", "Descargas", Icons.Outlined.FileDownload);

    companion object {
        fun de(clave: String) = entries.firstOrNull { it.clave == clave } ?: INICIO
    }
}

/** A screen pushed inside a section (its root is the section itself). */
sealed interface Pantalla {
    data class Serie(val mangaId: Int, val titulo: String = "") : Pantalla
    data class DeFuente(val fuente: Fuente) : Pantalla
    /** A global search with every name of a series (from Para ti, Ranking or a series' "Buscar en otras fuentes"). */
    data class Busqueda(val nombres: List<String>, val comparar: Boolean = false) : Pantalla
    /** A series as AniList knows it (Ranking, Para ti): synopsis, reviews, "Buscar en mis fuentes". */
    data class FichaAniList(val entrada: EntradaAniList) : Pantalla
    /** Everything an author or artist made. [adulto] / [romance]: the filters of the page that opened it. */
    data class Autor(val staffId: Int, val nombre: String, val adulto: String = "no", val romance: String = "all") : Pantalla
    data object Apariencia : Pantalla
    /** The same series in every source that has it: chapters, freshness and image quality side by side. */
    data class Comparar(val consulta: String, val nombres: List<String>, val resultados: List<Pair<Fuente, List<kaori.nucleo.modelos.Manga>>>) : Pantalla {
        override fun toString() = "Comparar($consulta)"  // a short key for what the screen keeps
    }
    /** Installed sources ranked by Kaori's own measurements (Explorar › Ranking de fuentes). */
    data object SaludFuentes : Pantalla
    /** Install, update or remove extensions (Explorar › Extensiones). */
    data object Extensiones : Pantalla
    /** Every capture of one series, in reading order (Galería). */
    data class CapturasDeSerie(val mangaId: Int, val titulo: String) : Pantalla
}

/** The reader, over everything (the sidebar too), like Kaori 1. */
data class Lectura(val mangaId: Int, val capituloId: Int, val pagina: Int = 0)

/**
 * Where the user is: the section, each section's own stack of screens (going to another section and back keeps
 * where you were), and the reader on top.
 */
class Navegacion(inicial: Seccion) {
    var seccion by mutableStateOf(inicial)
        private set
    private val pilas = Seccion.entries.associateWith { mutableStateListOf<Pantalla>() }
    var lectura by mutableStateOf<Lectura?>(null)
        private set

    fun pila(s: Seccion = seccion): List<Pantalla> = pilas.getValue(s)
    val actual: Pantalla? get() = pilas.getValue(seccion).lastOrNull()

    // Kaori 1 keeps every section alive: what a screen loaded (and where it was scrolled) waits for it while
    // you are elsewhere, and is forgotten once you leave that screen with Volver
    private val memoria = HashMap<String, Any>()
    /** Called with a screen's key when it is closed (its saved scroll positions go too). */
    var alOlvidar: (String) -> Unit = {}

    private fun clave(s: Seccion, nivel: Int): String = "${s.clave}/$nivel/" + (pilas.getValue(s).getOrNull(nivel - 1)?.toString() ?: "raiz")
    /** The screen being shown, as a key for what it keeps. */
    val claveActual: String get() = clave(seccion, pilas.getValue(seccion).size)

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> guardado(clave: String, crear: () -> T): T = memoria.getOrPut(clave, crear) as T

    private fun olvidar(clave: String) {
        memoria.keys.removeAll { it.startsWith("$clave#") }
        alOlvidar(clave)
    }

    /** Clicking the section already shown goes back to its root (like Kaori 1). */
    fun ir(s: Seccion) {
        if (s != seccion) {
            seccion = s
            return
        }
        val pila = pilas.getValue(s)
        while (pila.isNotEmpty()) {
            olvidar(clave(s, pila.size))
            pila.removeAt(pila.lastIndex)
        }
    }

    fun abrir(p: Pantalla) {
        val pila = pilas.getValue(seccion)
        if (pila.lastOrNull() != p) pila.add(p)
    }

    /** Opens a screen in another section ("Ver en Tus Lecturas"…). */
    fun abrirEn(s: Seccion, p: Pantalla) {
        seccion = s
        abrir(p)
    }

    /** "Buscar en mis fuentes" (Ranking, Para ti): the Buscar section, from its start, searching these names. */
    fun buscar(nombres: List<String>) {
        if (seccion != Seccion.BUSCAR) seccion = Seccion.BUSCAR
        ir(Seccion.BUSCAR)  // leaves any series opened there
        abrir(Pantalla.Busqueda(nombres))
    }

    fun volver(): Boolean {
        val pila = pilas.getValue(seccion)
        if (pila.isEmpty()) return false
        olvidar(claveActual)
        pila.removeAt(pila.lastIndex)
        return true
    }

    fun leer(l: Lectura) {
        lectura = l
    }

    fun cerrarLector() {
        lectura = null
    }
}
