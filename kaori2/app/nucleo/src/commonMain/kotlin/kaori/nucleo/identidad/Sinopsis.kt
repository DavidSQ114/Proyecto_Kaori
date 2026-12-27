package kaori.nucleo.identidad

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import kaori.nucleo.almacen.Almacen
import kaori.nucleo.red.clienteServicio
import kaori.nucleo.texto.desescaparHtml
import kaori.nucleo.texto.regexUnicode
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject

/**
 * What AniList knows about a series, in Spanish, for the sources that leave the page empty (Kaori 1's
 * integrations/synopsis.py): the synopsis machine-translated with MyMemory, cached per series in synopsis.json.
 */
class Sinopsis(
    private val cache: Almacen?,
    http: HttpClient? = null,
    private val urlTraductor: String = "https://api.mymemory.translated.net/get",
) {
    private val http = clienteServicio(http, 20)
    private val json = Json { ignoreUnknownKeys = true }
    private val serializador = MapSerializer(String.serializer(), String.serializer())
    private val traducidas: MutableMap<String, String> = cache?.leer(ARCHIVO, serializador)?.toMutableMap() ?: mutableMapOf()

    /** (text, translated): the Spanish synopsis, or the English one if translating failed (then not cached). */
    suspend fun enEspanol(anilistId: Int, descripcion: String?): Pair<String, Boolean> {
        val clave = anilistId.toString()
        traducidas[clave]?.let { return it to true }
        val ingles = limpiar(descripcion)
        if (ingles.isEmpty()) return "" to false
        val parrafos = mutableListOf<String>()
        for (parrafo in ingles.split("\n")) {
            if (parrafo.isBlank()) {
                parrafos += ""
                continue
            }
            val partes = mutableListOf<String>()
            for (parte in trozos(parrafo.trim())) partes += traducir(parte) ?: return ingles to false
            parrafos += partes.joinToString(" ")
        }
        val texto = parrafos.joinToString("\n").replace(TRES_SALTOS, "\n\n").trim()
        traducidas[clave] = texto
        guardar()
        return texto to true
    }

    /** A short text (a review's title) in Spanish; the original if it can't be translated now. */
    suspend fun corto(texto: String): String {
        val clave = "t:$texto"
        traducidas[clave]?.let { return it }
        if (texto.length > TROZO || texto.isBlank()) return texto
        val traducido = traducir(texto) ?: return texto
        traducidas[clave] = traducido
        guardar()
        return traducido
    }

    suspend fun traducir(texto: String): String? {
        val respuesta = try {
            json.parseToJsonElement(http.get(urlTraductor) {
                parameter("q", texto)
                parameter("langpair", "en|es")
            }.bodyAsText()).jsonObject
        } catch (e: Exception) {
            return null
        }
        if ((respuesta["responseStatus"] as? JsonPrimitive)?.intOrNull != 200) return null
        val resultado = ((respuesta["responseData"] as? JsonObject)?.get("translatedText") as? JsonPrimitive)?.contentOrNull.orEmpty()
        // Out of the daily quota MyMemory answers with a warning instead of a translation
        if (resultado.isEmpty() || "MYMEMORY WARNING" in resultado.uppercase()) return null
        return desescaparHtml(resultado)
    }

    private fun guardar() = cache?.escribir(ARCHIVO, serializador, traducidas)

    companion object {
        const val ARCHIVO = "synopsis.json"
        const val TROZO = 450  // MyMemory takes up to 500 characters per request
        const val DESCRIPCION_MINIMA = 60  // a source description shorter than this says nothing ("Sin descripción")

        val GENEROS_ES = mapOf(
            "Action" to "Acción", "Adventure" to "Aventura", "Comedy" to "Comedia", "Drama" to "Drama", "Ecchi" to "Ecchi",
            "Fantasy" to "Fantasía", "Horror" to "Terror", "Mahou Shoujo" to "Mahou Shoujo", "Mecha" to "Mecha",
            "Music" to "Música", "Mystery" to "Misterio", "Psychological" to "Psicológico", "Romance" to "Romance",
            "Sci-Fi" to "Ciencia ficción", "Slice of Life" to "Recuentos de la vida", "Sports" to "Deportes",
            "Supernatural" to "Sobrenatural", "Thriller" to "Suspenso", "Hentai" to "Hentai",
        )
        val ESTADOS = mapOf("RELEASING" to "ONGOING", "FINISHED" to "COMPLETED", "CANCELLED" to "CANCELLED", "HIATUS" to "ON_HIATUS")

        private val ESPACIOS = regexUnicode("\\s+", ignorarMayusculas = false)
        private val SALTO_HTML = regexUnicode("<br\\s*/?>")
        private val ETIQUETA = Regex("<[^>]+>")
        private val FUENTE_AL_FINAL = regexUnicode("\\(\\s*source:[^)]*\\)\\s*$", ignorarMayusculas = true, multilinea = true)
        private val TRES_SALTOS = Regex("\n{3,}")
        private val FIN_DE_FRASE = regexUnicode("(?<=[.!?…])\\s+", ignorarMayusculas = false)

        fun faltaDescripcion(descripcion: String?) = (descripcion ?: "").replace(ESPACIOS, " ").trim().codePointCount() < DESCRIPCION_MINIMA

        /** AniList's text without its HTML and the trailing "(Source: …)" credit. */
        fun limpiar(descripcion: String?): String {
            var texto = (descripcion ?: "").replace(SALTO_HTML, "\n")
            texto = desescaparHtml(texto.replace(ETIQUETA, ""))
            texto = texto.trimPython().replace(FUENTE_AL_FINAL, "")
            texto = texto.replace(TRES_SALTOS, "\n\n")
            return texto.trimPython()
        }

        /** Whole sentences, at most TROZO characters each. */
        fun trozos(parrafo: String): List<String> {
            val salida = mutableListOf<String>()
            var actual = ""
            for (frase0 in parrafo.split(FIN_DE_FRASE)) {
                var frase = frase0
                while (frase.length > TROZO) {  // a single huge sentence: cut it at a comma or space
                    val corte = maxOf(frase.lastIndexOf(", ", TROZO - 2).let { if (it + 2 > TROZO) -1 else it },
                        frase.lastIndexOf(" ", TROZO - 1))
                    val c = if (corte > 0) corte else TROZO
                    salida += frase.substring(0, c)
                    frase = frase.substring(c).trimStart(',', ' ')
                }
                if (actual.isNotEmpty() && actual.length + 1 + frase.length > TROZO) {
                    salida += actual
                    actual = frase
                } else {
                    actual = "$actual $frase".trimPython()
                }
            }
            if (actual.isNotEmpty()) salida += actual
            return salida
        }
    }
}

/** Python's str.strip(): Unicode whitespace at both ends. */
internal fun String.trimPython() = trim { it.isWhitespace() || it == '\u001C' || it == '\u001D' || it == '\u001E' || it == '\u001F' }
