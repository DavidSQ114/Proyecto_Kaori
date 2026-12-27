package kaori.app

import kaori.nucleo.almacen.Almacen
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

/** Kaori 2's settings (ajustes.json). Same choices as Kaori 1's Apariencia and lector. */
@Serializable
data class ValoresAjustes(
    /** all / no-bl / none (BL y GL: todo / Sin BL / Sin BL ni GL). */
    val modoRomance: String = "all",
    /** mostrar / difuminar / ocultar (+18). A new install starts with it hidden (for everyone); each user turns it
     *  on in Apariencia › Contenido +18 or with Ctrl+Shift+H. Existing ajustes.json files keep theirs (they save it). */
    val contenidoAdulto: String = "ocultar",
    /** The PC opened to other devices of the user's network (Apariencia › Acceso desde tu red): the user, and
     *  [AccesoRed.huella] of the user and password (the password itself is never kept). */
    val redAbierta: Boolean = false,
    val redUsuario: String = "",
    val redHuella: String = "",
    /** webtoon / pagina / doble */
    val modoLector: String = "webtoon",
    /** Page mode's direction: ltr / rtl (manga: the next page is on the left). */
    val direccionLector: String = "ltr",
    /** px per second of the automatic reading. */
    val velocidadLectura: Int = 60,
    /** Width of the webtoon strip: 1.0 = 40% of the window (Kaori 1's webtoon-zoom). Ctrl + wheel changes it. */
    val anchoWebtoon: Double = 1.0,
    /** Mouse wheel speed in the reader: 150 px per notch × this (Kaori 1's scroll-speed). */
    val velocidadRueda: Double = 1.0,
    /** Write read chapters and the last page to the server (shared with Kaori 1). Off while Kaori 2 is being
     *  built, so tests never change the user's chapter markers. */
    val sincronizarProgreso: Boolean = false,
    /** Background image (a path) and its darkening (0-1). */
    val fondo: String? = null,
    val oscurecerFondo: Double = 0.55,
    /** Blur the background image so it doesn't distract (Kaori 1's "Desenfocar"). */
    val desenfocarFondo: Boolean = false,
    /** Accent colour (ARGB). */
    val acento: Long = 0xFFB79CFF,
    /** The base of the panels, side bar and labels (dark by default), and how opaque the panels are over the background. */
    val colorPaneles: Long = 0xFF17151C,
    val opacidadPaneles: Double = 0.62,
    /** Hours between new-chapter checks (0 = only when opening). */
    val horasNovedades: Int = 6,
    /** Last section shown, to reopen there. */
    val seccion: String = "inicio",
    val ordenBiblioteca: String = "updated",
    /** Biblioteca: all / no / only (+18) and its cards' size (small / medium / large). */
    val bibliotecaAdulto: String = "all",
    val tamanoBiblioteca: String = "medium",
    /** Para ti: no / all / only (+18) and where Tendencias come from (manhwa / manga / manhua / all). */
    val paraTiAdulto: String = "no",
    val paisTendencias: String = "manhwa",
    /** Calendario: the series of Tus Lecturas ("reading") or those plus the library ("library"). */
    val alcanceCalendario: String = "reading",
    /** Ranking's filters (Kaori 1 forgot them on closing; Kaori 2 keeps them). */
    val rankingOrden: String = "score",
    val rankingTipo: String = "all",
    val rankingAdulto: String = "no",
    val rankingRomance: String = "all",
    /** Descubrir's carousel last time (ids): the next session avoids repeating them. */
    val pasarelaAnterior: List<Int> = emptyList(),
    /** Extensions kept at a version that works (package -> version): never updated, not even by «Actualizar todas»
     *  (Ikigai 1.6.44 broke its search on this server; 1.6.41 works). */
    val extensionesFijadas: Map<String, String> = mapOf("eu.kanade.tachiyomi.extension.es.ikigaimangas" to "1.6.41"),
    /** Explorar: source (lower-case name) -> general / mixta / adulta, when the user changed Kaori's guess. */
    val clasesFuente: Map<String, String> = emptyMap(),
    /** Series the user marked general or +18, by normalised title (it wins over genres and source). */
    val marcasAdulto: Map<String, MarcaAdulto> = emptyMap(),
    /** The look: "vn" (a title screen like a visual novel's, then a bar of icons) or "clasico" (Kaori 1's side bar
     *  and Inicio with the carousel). */
    val diseno: String = "vn",
    /** The logo fading in from black when Kaori opens (once per session; a click skips it). */
    val introLogo: Boolean = true,
    /** The title screen's three big cards, in order (continuar / parati / ranking / hoy / buscar / novedades). */
    val tarjetasTitulo: List<String> = listOf("continuar", "parati", "ranking"),
    /** Background music (datos\usuario\musica): on or off, volume (0-1), shuffled or in order. */
    val musica: Boolean = false,
    val volumenMusica: Double = 0.5,
    val musicaAleatoria: Boolean = false,
    /** Each screen's mood (Apariencia › Ambiente): background, music, petals, panels. Missing = [AMBIENTES_INICIALES]. */
    val ambientes: Map<String, Ambiente> = emptyMap(),
) {
    /** What AniList is asked (Para ti, authors, Ranking): with +18 set to «Ocultar», never +18, whatever those chose. */
    val paraTiAdultoVisible: String get() = if (contenidoAdulto == "ocultar") "no" else paraTiAdulto
    val rankingAdultoVisible: String get() = if (contenidoAdulto == "ocultar") "no" else rankingAdulto
}

/** One screen's mood. */
/** A series marked by hand: its title as shown and whether it is +18. */
@Serializable
data class MarcaAdulto(val titulo: String, val adulto: Boolean)

@Serializable
data class Ambiente(
    /** general (Apariencia › Imagen de fondo) / serie (AniList's illustration of what you read last) / propio / ninguno */
    val fondo: String = "general",
    val fondoPropio: String? = null,
    /** general (the whole list) / pista (one track, [pista]) / baja (the list at 30 %) / silencio */
    val musica: String = "general",
    val pista: String? = null,
    /** Sakura petals falling over the screen. */
    val petalos: Boolean = false,
    /** The panels' opacity here; null: Apariencia's own. */
    val opacidad: Double? = null,
)

/** The screens that can have their own mood, with their names in Apariencia. */
val PANTALLAS_AMBIENTE = listOf("titulo" to "Pantalla de título", "lector" to "Lector", "galeria" to "Galería",
    "calendario" to "Calendario", "resto" to "Las demás")

/** What each screen has until the user changes it. */
val AMBIENTES_INICIALES = mapOf(
    "titulo" to Ambiente(fondo = "serie", petalos = true),
    "galeria" to Ambiente(petalos = true),
    "lector" to Ambiente(musica = "baja"),
)

fun ValoresAjustes.ambiente(clave: String): Ambiente = ambientes[clave] ?: AMBIENTES_INICIALES[clave] ?: Ambiente()
val ValoresAjustes.clasico: Boolean get() = diseno == "clasico"

/** The webtoon strip's width setting: from 15% of the window to all of it (× 0.4). */
const val ANCHO_WEBTOON_MIN = 0.375
const val ANCHO_WEBTOON_MAX = 2.5

/** Kaori 1's automatic reading levels (1-10), in px/s (widgets/reader/webtoon.py AUTO_READ_SPEEDS). */
private val VELOCIDADES_KAORI1 = listOf(18, 28, 40, 55, 72, 92, 115, 145, 185, 240)

/**
 * Kaori 1's settings (its GSettings, as ImportarKaori1 reads them) in Kaori 2's terms. A key Kaori 1 never
 * wrote had Kaori 1's default, which is what the user saw: that one is used where Kaori 2's differs.
 */
fun ValoresAjustes.conKaori1(k: Map<String, String>, fondoCopiado: String?): ValoresAjustes {
    fun si(clave: String) = k[clave] == "true"
    fun de(clave: String, validos: Set<String>) = k[clave]?.takeIf { it in validos }
    val color = (k["theme-primary"] ?: "#87CEEB").removePrefix("#").takeIf { it.length == 6 }?.toLongOrNull(16)
    return copy(
        contenidoAdulto = if (si("hide-adult")) "ocultar" else if (si("discreet-mode")) "difuminar" else "mostrar",
        modoRomance = de("romance-filter", setOf("all", "no-bl", "none")) ?: modoRomance,
        paraTiAdulto = de("foryou-adult", setOf("no", "all", "only")) ?: paraTiAdulto,
        paisTendencias = de("trends-country", setOf("manhwa", "manga", "manhua", "all")) ?: paisTendencias,
        alcanceCalendario = de("calendar-scope", setOf("reading", "library")) ?: alcanceCalendario,
        ordenBiblioteca = de("library-sort", setOf("updated", "name", "progress", "added")) ?: ordenBiblioteca,
        acento = color?.let { 0xFF000000L or it } ?: acento,
        fondo = fondoCopiado ?: fondo,
        oscurecerFondo = ((k["theme-image-dim"]?.toIntOrNull() ?: 75) / 100.0).coerceIn(0.0, 0.9),
        desenfocarFondo = si("theme-image-blur"),
        velocidadLectura = VELOCIDADES_KAORI1[((k["auto-read-speed"]?.toIntOrNull() ?: 4) - 1).coerceIn(0, 9)].coerceAtLeast(20),
        horasNovedades = k["updates-interval-hours"]?.toIntOrNull() ?: 3,
        anchoWebtoon = (k["webtoon-zoom"]?.toDoubleOrNull() ?: 1.0).coerceIn(ANCHO_WEBTOON_MIN, ANCHO_WEBTOON_MAX),
        velocidadRueda = (k["scroll-speed"]?.toDoubleOrNull() ?: 1.0).coerceIn(0.25, 5.0),
    )
}

class Ajustes(private val almacen: Almacen?) {
    private val _valores = MutableStateFlow(almacen?.leer(ARCHIVO, ValoresAjustes.serializer()) ?: ValoresAjustes())
    val valores: StateFlow<ValoresAjustes> = _valores
    val actuales: ValoresAjustes get() = _valores.value

    fun cambiar(cambio: (ValoresAjustes) -> ValoresAjustes) {
        val nuevos = cambio(_valores.value)
        if (nuevos == _valores.value) return
        _valores.value = nuevos
        almacen?.escribir(ARCHIVO, ValoresAjustes.serializer(), nuevos)
    }

    companion object {
        const val ARCHIVO = "ajustes.json"
    }
}
