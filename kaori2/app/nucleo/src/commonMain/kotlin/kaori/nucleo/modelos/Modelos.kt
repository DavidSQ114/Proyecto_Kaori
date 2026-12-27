package kaori.nucleo.modelos

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

// What the Suwayomi server returns (GraphQL names in @SerialName), with Spanish names for Kaori's code.
// Immutable: a change is a new copy, which is what Compose's lists need to redraw only what changed.

@Serializable
data class Capitulo(
    val id: Int,
    @SerialName("sourceOrder") val orden: Int = 0,
    @SerialName("chapterNumber") val numero: Double = 0.0,
    @SerialName("name") val nombre: String = "",
    @SerialName("pageCount") val paginas: Int = 0,
    /** Milliseconds as text ("0" when the site gives no date). */
    @SerialName("uploadDate") val fechaSubida: String = "",
    @SerialName("isBookmarked") val marcado: Boolean = false,
    @SerialName("isDownloaded") val descargado: Boolean = false,
    @SerialName("isRead") val leido: Boolean = false,
    /** 0-based page where it was left (Kaori writes it with «Progreso en el servidor»; the server's web always does). */
    @SerialName("lastPageRead") val ultimaPaginaLeida: Int = 0,
    /** Seconds as text: when it was last read on the server ("0": never). Another device reading by the web sets it. */
    @SerialName("lastReadAt") val leidoEnServidor: String = "",
    /** Seconds as text: when the server first saw it. */
    @SerialName("fetchedAt") val obtenidoEn: String = "",
)

@Serializable
data class ConexionCapitulos(
    val nodes: List<Capitulo> = emptyList(),
    val totalCount: Int? = null,
)

@Serializable
data class FechaSubida(val uploadDate: String? = null)

@Serializable
data class FechaObtenido(val fetchedAt: String? = null)

@Serializable
data class Manga(
    val id: Int,
    @SerialName("title") val titulo: String = "",
    @SerialName("author") val autor: String? = null,
    @SerialName("artist") val artista: String? = null,
    @SerialName("description") val descripcion: String? = null,
    @SerialName("genre") val generos: List<String> = emptyList(),
    @SerialName("status") val estado: String? = null,
    @SerialName("initialized") val inicializada: Boolean = false,
    @SerialName("inLibrary") val enBiblioteca: Boolean = false,
    @SerialName("unreadCount") val sinLeer: Int = 0,
    @SerialName("realUrl") val urlReal: String? = null,
    /** Absolute address once it went through the client (the server gives "/api/v1/manga/1/thumbnail"). */
    @SerialName("thumbnailUrl") val portada: String? = null,
    @SerialName("sourceId") val fuenteId: String? = null,
    @SerialName("firstUnreadChapter") val primerSinLeer: Capitulo? = null,
    @SerialName("lastReadChapter") val ultimoLeido: Capitulo? = null,
    @SerialName("inLibraryAt") val enBibliotecaDesde: String? = null,
    @SerialName("chapters") val conexionCapitulos: ConexionCapitulos? = null,
    @SerialName("latestUploadedChapter") val ultimoSubido: FechaSubida? = null,
    @SerialName("latestFetchedChapter") val ultimoObtenido: FechaObtenido? = null,
) {
    val capitulos: List<Capitulo> get() = conexionCapitulos?.nodes.orEmpty()
    val totalCapitulos: Int get() = conexionCapitulos?.totalCount ?: capitulos.size

    /** Seconds: when its newest chapter came out (or was first seen, for sites without dates). */
    val ultimaNovedad: Double
        get() {
            val subido = ultimoSubido?.uploadDate?.toLongOrNull()
            if (subido != null && subido > 0) return subido / 1000.0
            return ultimoObtenido?.fetchedAt?.toDoubleOrNull() ?: 0.0
        }
}

@Serializable
data class ExtensionBreve(val pkgName: String = "", val name: String = "")

@Serializable
data class Fuente(
    val id: String,
    @SerialName("name") val nombre: String = "",
    @SerialName("lang") val idioma: String = "",
    @SerialName("iconUrl") val icono: String? = null,
    @SerialName("isConfigurable") val configurable: Boolean = false,
    @SerialName("isNsfw") val adultos: Boolean = false,
    val extension: ExtensionBreve? = null,
) {
    /** "MangaDex (ES-419)" when another source shows with the same name. */
    fun titulo(todas: List<Fuente>) =
        if (todas.count { it.nombre == nombre } > 1) "$nombre (${idioma.uppercase()})" else nombre

    companion object {
        const val LOCAL = "0"
    }
}

@Serializable
data class Extension(
    @SerialName("pkgName") val paquete: String,
    @SerialName("iconUrl") val icono: String? = null,
    @SerialName("name") val nombre: String = "",
    @SerialName("lang") val idioma: String = "",
    @SerialName("versionName") val version: String = "",
    @SerialName("versionCode") val codigo: Long = 0,
    /** The installed apk (the server keeps it as <apkName without .apk>.jar): what a kept version is saved by. */
    @SerialName("apkName") val apkNombre: String? = null,
    @SerialName("apkUrl") val apk: String? = null,
    @SerialName("jarUrl") val jar: String? = null,
    @SerialName("isInstalled") val instalada: Boolean = false,
    @SerialName("isNsfw") val adultos: Boolean = false,
    @SerialName("contentWarning") val aviso: String? = null,
    @SerialName("hasUpdate") val actualizable: Boolean = false,
    @SerialName("isObsolete") val obsoleta: Boolean = false,
)

@Serializable
data class IdNombre(val id: Int, val name: String? = null, val title: String? = null)

@Serializable
data class Descarga(
    @SerialName("chapter") val capitulo: IdNombre,
    @SerialName("manga") val manga: IdNombre,
    @SerialName("progress") val progreso: Double = 0.0,
    /** QUEUED, DOWNLOADING, FINISHED, ERROR */
    @SerialName("state") val estado: String = "",
    @SerialName("tries") val intentos: Int = 0,
) {
    val capituloId get() = capitulo.id
    val capituloNombre get() = capitulo.name.orEmpty()
    val mangaId get() = manga.id
    val mangaTitulo get() = manga.title.orEmpty()
}

@Serializable
data class EstadoDescargas(
    /** STARTED / STOPPED */
    @SerialName("state") val estado: String = "STOPPED",
    @SerialName("queue") val cola: List<Descarga> = emptyList(),
)

/** One page of a source's list (popular, latest or a search). */
data class PaginaFuente(val mangas: List<Manga>, val hayMas: Boolean)

enum class TipoListado { POPULAR, LATEST, SEARCH }

/** A source's filter (genre, status, order…): what the extension offers in its search. */
data class Filtro(
    val tipo: String,
    val nombre: String,
    /** Varies by type: true/false, a number, a text or {index, ascending}. */
    val defecto: JsonElement?,
    val valores: List<String>,
    val hijos: List<Filtro>,
)

/** One of the extension's own settings (show NSFW, cover quality, domain…). */
data class PreferenciaFuente(
    /** SwitchPreference, CheckBoxPreference, ListPreference, EditTextPreference, MultiSelectListPreference */
    val tipo: String,
    val posicion: Int,
    val clave: String?,
    val titulo: String,
    val resumen: String,
    val valor: JsonElement?,
    val entradas: List<String>,
    val valoresEntradas: List<String>,
    val visible: Boolean,
)

/** A chapter's pages as the reader needs them. */
data class PaginasCapitulo(
    val urls: List<String>,
    val paginas: Int,
    val descargado: Boolean,
    val mangaId: Int,
    val descargasDeLaSerie: Int,
)

/** A series with the chapters it has downloaded (Descargas › Descargados). */
data class SerieDescargada(val id: Int, val titulo: String, val fuente: String, val capitulos: List<Capitulo>)

/** What the Calendario learns from: each chapter's number and dates. */
data class SerieCalendario(
    val id: Int,
    val titulo: String,
    val estado: String,
    val portada: String?,
    val fuente: String,
    val capitulos: List<CapituloCalendario>,
)

data class CapituloCalendario(val numero: Double, val fechaSubida: String, val obtenidoEn: String)
