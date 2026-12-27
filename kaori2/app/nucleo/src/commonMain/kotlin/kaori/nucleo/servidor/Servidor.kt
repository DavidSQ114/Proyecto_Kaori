package kaori.nucleo.servidor

import kaori.nucleo.lecturas.LecturaServidor
import kaori.nucleo.modelos.Capitulo
import kaori.nucleo.modelos.ConexionCapitulos
import kaori.nucleo.modelos.EstadoDescargas
import kaori.nucleo.modelos.Extension
import kaori.nucleo.modelos.Filtro
import kaori.nucleo.modelos.Fuente
import kaori.nucleo.modelos.Manga
import kaori.nucleo.modelos.PaginaFuente
import kaori.nucleo.modelos.PaginasCapitulo
import kaori.nucleo.modelos.PreferenciaFuente
import kaori.nucleo.modelos.SerieCalendario
import kaori.nucleo.modelos.SerieDescargada
import kaori.nucleo.modelos.TipoListado
import kaori.nucleo.texto.regexUnicode
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * Everything Kaori asks of the place its series come from: the sources and their extensions, the series and their
 * chapters, the pages, the library and the downloads. On the PC it is Kaori's Suwayomi server ([Suwayomi], over
 * GraphQL); on Android, where Suwayomi can't run, an engine inside the app that loads the extensions itself.
 * The screens and the rest of nucleo only see this.
 */
interface Servidor {
    /** A picture or page address as the screens load it (relative ones made whole). */
    fun url(ruta: String?): String?

    /** A page (or any file the server gives) as it comes: to measure image quality. */
    suspend fun bytes(direccion: String): ByteArray

    // --- Series ---

    suspend fun biblioteca(): List<Manga>

    /** The series with its chapters, asked to its site (and saved). */
    suspend fun manga(id: Int): Manga

    /** The series and its chapters as last saved, without asking the site. Null if its chapters were never loaded. */
    suspend fun mangaGuardada(id: Int): Manga?

    /** The series as saved (its chapters may be none yet). Null if unknown. */
    suspend fun mangaBD(id: Int): Manga?

    /** The chapters saved (no request to the site). */
    suspend fun capitulosGuardados(mangaId: Int): ConexionCapitulos

    suspend fun capitulosDescargados(): List<SerieDescargada>

    /**
     * The last chapters read on the server, newest first (one per series): what another device read by the server's
     * web, for Tus Lecturas. Empty where the server keeps no such record (the phone's own engine).
     */
    suspend fun ultimasLecturas(cuantas: Int = 60): List<LecturaServidor> = emptyList()
    suspend fun datosCalendario(ids: List<Int>): List<SerieCalendario>
    suspend fun ponerEnBiblioteca(id: Int, enBiblioteca: Boolean): Manga
    suspend fun descripciones(ids: List<Int>): Map<Int, String>

    /** Which source each series comes from (saved data, no network). */
    suspend fun fuentesDeMangas(ids: List<Int>): Map<Int, String>

    /** Title, genres and source of these series as saved (no request to the sites). */
    suspend fun mangasPorId(ids: List<Int>): List<Manga>

    /** Every series known with its genres: (source id, genres). For the +18 statistics. */
    suspend fun generosPorFuente(): List<Pair<String, List<String>>>

    /** Every series known: (title, genres). For learning BL/GL titles. */
    suspend fun titulosYGeneros(): List<Pair<String, List<String>>>

    /** Asks the series' site for its genres (and keeps them). */
    suspend fun generosDe(mangaId: Int): List<String>

    // --- Sources ---

    suspend fun fuentes(): List<Fuente>

    /** The languages chosen in Explorar; null if never chosen. */
    suspend fun idiomasExplorar(): List<String>?
    suspend fun ponerIdiomasExplorar(idiomas: List<String>)

    /** One page of a source (popular, latest or a search). */
    suspend fun paginaFuente(
        fuenteId: String,
        tipo: TipoListado = TipoListado.POPULAR,
        pagina: Int = 1,
        texto: String? = null,
        filtros: JsonArray? = null,
    ): PaginaFuente

    suspend fun filtrosFuente(fuenteId: String): List<Filtro>
    suspend fun preferenciasFuente(fuenteId: String): List<PreferenciaFuente>

    /** [tipo]: SwitchPreference, CheckBoxPreference, ListPreference, EditTextPreference or MultiSelectListPreference. */
    suspend fun cambiarPreferencia(fuenteId: String, posicion: Int, tipo: String, valor: JsonElement)

    /** Some extensions hide +18 series behind their own settings (Ikigai "Mostrar contenido NSFW", MangaDex
     *  "Clasificación de contenido" without Erótico/Pornográfico, MangaOni "Ocultar contenido +18"): turn
     *  everything on, so every source lists all its series and Kaori's own +18 setting decides what is seen.
     *  Returns what it changed, for the log. */
    suspend fun desbloquearAdulto(fuente: Fuente): List<String> {
        val cambios = mutableListOf<String>()
        for (pref in preferenciasFuente(fuente.id)) {
            val titulo = "${pref.titulo} ${pref.clave.orEmpty()}"
            if (pref.tipo == "MultiSelectListPreference" && PREF_CLASIFICACION.containsMatchIn(titulo)) {
                val todo = pref.valoresEntradas
                val actual = (pref.valor as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
                if (todo.isNotEmpty() && actual.toSet() != todo.toSet()) {
                    cambiarPreferencia(fuente.id, pref.posicion, pref.tipo, JsonArray(todo.map(::JsonPrimitive)))
                    cambios += "«${pref.titulo}» con todo el contenido"
                }
            } else if ((pref.tipo == "SwitchPreference" || pref.tipo == "CheckBoxPreference") && PREF_ADULTOS.containsMatchIn(titulo)) {
                val deseado = !PREF_OCULTAR.containsMatchIn(titulo)  // "mostrar +18" on, "ocultar +18" off
                if ((pref.valor as? JsonPrimitive)?.booleanOrNull != deseado) {
                    cambiarPreferencia(fuente.id, pref.posicion, pref.tipo, JsonPrimitive(deseado))
                    cambios += "«${pref.titulo}» = $deseado"
                }
            }
        }
        return cambios
    }

    // --- Extensions ---

    /** Asks the extension repositories again and lists everything (installed or not). */
    suspend fun extensiones(): List<Extension>
    suspend fun cambiarExtension(paquete: String, instalar: Boolean = false, actualizar: Boolean = false, desinstalar: Boolean = false): Extension

    // --- Reading ---

    suspend fun paginasCapitulo(capituloId: Int): PaginasCapitulo

    /**
     * The site's own page of a series (or of one of its chapters), for a browser the user drives: a site that asks
     * for a click or a check before it gives pages (the extension says «ábrela en WebView»). Null: there's none.
     */
    suspend fun paginaWeb(mangaId: Int, capituloId: Int? = null): String? = null

    /** Read / bookmarked / last page read of one chapter; returns it with the series' unread count. */
    suspend fun cambiarCapitulo(id: Int, leido: Boolean? = null, marcado: Boolean? = null, ultimaPagina: Int? = null): Pair<Capitulo, Int>

    /** Several chapters read / unread at once. */
    suspend fun cambiarCapitulos(ids: List<Int>, leido: Boolean): List<Capitulo>

    // --- Downloads ---

    suspend fun estadoDescargas(): EstadoDescargas
    suspend fun encolar(capituloId: Int)
    suspend fun encolarVarios(ids: List<Int>)
    suspend fun quitarDeCola(capituloId: Int)
    suspend fun reordenar(capituloId: Int, posicion: Int)
    suspend fun vaciarCola()
    suspend fun iniciarDescargas()
    suspend fun pararDescargas()

    /** Deletes a downloaded chapter; returns how many downloads its series keeps. */
    suspend fun borrarDescarga(capituloId: Int): Int

    companion object {
        /** The sources Kaori shows: the chosen languages ("es" also takes "es-419"), plus the local source. */
        fun fuentesVisibles(todas: List<Fuente>, idiomas: List<String>): List<Fuente> {
            fun habla(f: Fuente) = f.idioma in idiomas || f.idioma.substringBefore('-') in idiomas || f.id == Fuente.LOCAL
            val enSuIdioma = todas.filter(::habla)
            val cubiertas = enSuIdioma.mapNotNull { it.extension?.pkgName?.ifEmpty { null } }.toSet()
            // An installed extension with nothing in the chosen languages (NHentai.to, an English-only site) still
            // shows: its English source, or else all of them. Installed is installed.
            val resto = todas.filter { !habla(it) && !it.extension?.pkgName.isNullOrEmpty() && it.extension!!.pkgName !in cubiertas }
                .groupBy { it.extension!!.pkgName }.values
                .flatMap { grupo ->
                    grupo.filter { it.idioma == "all" }.ifEmpty { grupo.filter { it.idioma.substringBefore('-') == "en" } }.ifEmpty { grupo }
                }
            return enSuIdioma + resto
        }
    }
}

/** Source settings that hide adult series (see [Servidor.desbloquearAdulto]). */
private val PREF_CLASIFICACION = regexUnicode("content.?rating|clasificaci[oó]n de contenido")
private val PREF_ADULTOS = regexUnicode("nsfw|\\+18|adult|er[oó]tic|hentai|madur")
private val PREF_OCULTAR = regexUnicode("ocultar|hide|esconder|block|bloquear")
