package kaori.nucleo.lecturas

import kaori.nucleo.red.Reloj
import kaori.nucleo.red.RelojSistema
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okio.FileSystem
import okio.IOException
import okio.Path

/** A panel cut out of a page, and where it came from (Kaori 1's captures.json entry, same keys). */
@Serializable
data class Captura(
    val id: String,
    /** Relative to the captures folder: "<manga id>/<id>.jpg". */
    @SerialName("file") val archivo: String,
    @SerialName("manga_id") val mangaId: Int,
    @SerialName("title") val titulo: String = "",
    @SerialName("thumbnail_url") val portada: String? = null,
    @SerialName("chapter_id") val capituloId: Int = 0,
    @SerialName("chapter_name") val capituloNombre: String = "",
    @SerialName("chapter_number") val capituloNumero: Double = 0.0,
    /** 1-based. */
    @SerialName("page") val pagina: Int = 1,
    @SerialName("width") val ancho: Int = 0,
    @SerialName("height") val alto: Int = 0,
    /** Seconds since 1970. */
    @SerialName("created") val creada: Double = 0.0,
)

/**
 * Galería: panels cut out while reading (Kaori 1's captures.py). Images in <carpeta>/<manga id>/, the index in
 * <carpeta>/captures.json. The image is already encoded (JPEG) by the interface.
 */
class Capturas(
    private val sistema: FileSystem,
    val carpeta: Path,
    private val reloj: Reloj = RelojSistema,
) {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }  // every key, like Kaori 1
    private val indice = carpeta / "captures.json"
    private val _lista = MutableStateFlow(leer())
    val lista: StateFlow<List<Captura>> = _lista

    private fun leer(): List<Captura> = try {
        json.decodeFromString(ListSerializer(Captura.serializer()), sistema.read(indice) { readUtf8() })
    } catch (e: Exception) {
        emptyList()
    }

    fun ruta(c: Captura): Path = carpeta / c.archivo.replace('\\', '/')

    /** Reads the index again (after bringing Kaori 1's captures in). */
    fun recargar() {
        _lista.value = leer()
    }

    /** Saves a cut-out (JPEG bytes) and remembers where it came from. */
    fun agregar(
        jpeg: ByteArray, ancho: Int, alto: Int, mangaId: Int, titulo: String, portada: String?,
        capituloId: Int, capituloNombre: String, capituloNumero: Double, pagina: Int,
    ): Captura {
        val creada = reloj.epochMs() / 1000.0
        val id = reloj.epochMs().toString()
        val relativa = "$mangaId/$id.jpg"
        val destino = carpeta / relativa
        destino.parent?.let { sistema.createDirectories(it) }
        sistema.write(destino) { write(jpeg) }
        val captura = Captura(id, relativa, mangaId, titulo, portada, capituloId, capituloNombre, capituloNumero, pagina, ancho, alto, creada)
        guardar(_lista.value + captura)
        return captura
    }

    fun quitar(id: String) {
        val (borrar, quedan) = _lista.value.partition { it.id == id }
        for (c in borrar) {
            try { sistema.delete(ruta(c)) } catch (e: IOException) { }
        }
        guardar(quedan)
    }

    /** One series' captures in reading order: by chapter, then page, then when taken. */
    fun deSerie(mangaId: Int): List<Captura> =
        _lista.value.filter { it.mangaId == mangaId }.sortedWith(compareBy({ it.capituloNumero }, { it.pagina }, { it.creada }))

    /** [(manga id, captures in reading order)], the series with the newest capture first. */
    fun porSerie(): List<Pair<Int, List<Captura>>> =
        _lista.value.groupBy { it.mangaId }.entries
            .sortedByDescending { (_, cs) -> cs.maxOf { it.creada } }
            .map { (id, _) -> id to deSerie(id) }

    private fun guardar(nuevas: List<Captura>) {
        sistema.createDirectories(carpeta)
        val temporal = carpeta / "captures.json.tmp"
        sistema.write(temporal) { writeUtf8(json.encodeToString(ListSerializer(Captura.serializer()), nuevas)) }
        sistema.atomicMove(temporal, indice)
        _lista.value = nuevas
    }
}
