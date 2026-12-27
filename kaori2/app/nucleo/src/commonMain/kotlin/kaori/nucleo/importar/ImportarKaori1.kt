package kaori.nucleo.importar

import kaori.nucleo.almacen.Almacen
import kaori.nucleo.filtros.FiltroContenido
import kaori.nucleo.filtros.Ocultos
import kaori.nucleo.lecturas.Captura
import kaori.nucleo.lecturas.EntradaHistorial
import kaori.nucleo.lecturas.Historial
import kaori.nucleo.lecturas.Tracker
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath

/**
 * Bringing Kaori 1's data into Kaori 2 (phase 3). Kaori 1's folder is only read, never changed. Everything is
 * merged, never replaced, so it can run again without losing what was done in Kaori 2 or repeating anything:
 * - Tus Lecturas: every series of both, the most recent reading of each wins (at most 50, as in both).
 * - Tracker: Kaori 1's statuses, except where one was already chosen in Kaori 2.
 * - Hidden series and Galería captures: added together (captures by id, with their images).
 * - Caches (series recognised, names, synopses, AniList answers, sources' ranking): what Kaori 2 lacks.
 * - The background image, copied into Kaori 2's folder.
 * Kaori 1's settings are read and returned as they are; the app decides which ones apply (and only when Kaori 2
 * had none of its own).
 */
object ImportarKaori1 {
    const val MARCA = "importado-kaori1.json"
    const val GRUPO_AJUSTES = "io/github/riyaniii/Kaori"
    private val CACHES = listOf("identity.json", "names.json", "synopsis.json", "adult_titles.json", "romance_titles.json",
        "hd_covers.json", "source-health.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    /** What was brought, and from where (shown in Apariencia). */
    @Serializable
    data class Marca(val desde: String, val cuando: Double, val resumen: List<String>)

    /** What one run brought: a line per kind of data, Kaori 1's settings as they were, and the background copied. */
    data class Resultado(val origen: Path, val resumen: List<String>, val ajustes: Map<String, String>, val fondo: Path?)

    private fun usuario1(origen: Path) = origen / "share" / "kaori"
    private fun cache1(origen: Path) = origen / "cache" / "kaori"
    private fun ajustes1(origen: Path) = origen / "config" / "glib-2.0" / "settings" / "keyfile"

    /** Is this Kaori 1's data folder (…\kaori\data)? */
    fun esDatosKaori1(sistema: FileSystem, d: Path) =
        sistema.exists(usuario1(d) / Historial.ARCHIVO) || sistema.exists(ajustes1(d))

    /** Kaori 1's data folder, given it or Kaori 1's own folder (the one with Kaori.exe). */
    fun carpetaDatos(sistema: FileSystem, carpeta: Path): Path? =
        listOf(carpeta, carpeta / "data").firstOrNull { runCatching { esDatosKaori1(sistema, it) }.getOrDefault(false) }

    /** Looks around Kaori 2's data folder: Kaori 2 inside Kaori 1's folder, or both side by side ("…\kaori"). */
    fun buscar(sistema: FileSystem, datosKaori2: Path, otros: List<Path> = emptyList()): Path? {
        val candidatos = otros.toMutableList()
        var carpeta: Path? = datosKaori2.parent
        repeat(12) {  // the packaged Kaori2.exe keeps its data deep in the build folder (10 levels under Proyectos)
            val c = carpeta ?: return@repeat
            candidatos += listOf(c, c / "kaori", c / "Kaori")
            carpeta = c.parent
        }
        return candidatos.firstNotNullOfOrNull { carpetaDatos(sistema, it) }
    }

    fun marca(sistema: FileSystem, datosKaori2: Path): Marca? = Almacen(sistema, datosKaori2 / "usuario").leer(MARCA, Marca.serializer())

    /** Kaori 1's settings ("[io/github/riyaniii/Kaori]" of its GSettings keyfile), values without their quotes. */
    fun leerAjustes(texto: String): Map<String, String> {
        val salida = LinkedHashMap<String, String>()
        var grupo = ""
        for (bruta in texto.lines()) {
            val linea = bruta.trim()
            if (linea.startsWith("[") && linea.endsWith("]")) { grupo = linea.substring(1, linea.length - 1); continue }
            if (grupo != GRUPO_AJUSTES || linea.startsWith("#") || '=' !in linea) continue
            var valor = linea.substringAfter('=').trim()
            if (valor.length >= 2 && (valor[0] == '\'' || valor[0] == '"') && valor.last() == valor[0]) valor = desescapar(valor.substring(1, valor.length - 1))
            salida[linea.substringBefore('=').trim()] = valor
        }
        return salida
    }

    /** GVariant text: \\ \' \" \n \t \uXXXX. */
    private fun desescapar(s: String): String {
        val r = StringBuilder()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c != '\\' || i + 1 >= s.length) { r.append(c); i++; continue }
            when (val n = s[i + 1]) {
                'n' -> r.append('\n')
                't' -> r.append('\t')
                'u' -> if (i + 5 < s.length) { r.append(s.substring(i + 2, i + 6).toInt(16).toChar()); i += 4 } else r.append(n)
                else -> r.append(n)
            }
            i += 2
        }
        return r.toString()
    }

    private fun texto(sistema: FileSystem, p: Path): String? = try {
        sistema.read(p) { readUtf8() }
    } catch (e: IOException) {
        null
    }

    private fun copiar(sistema: FileSystem, de: Path, a: Path): Boolean = try {
        a.parent?.let { sistema.createDirectories(it) }
        sistema.read(de) { val datos = readByteArray(); sistema.write(a) { write(datos) } }
        true
    } catch (e: IOException) {
        false
    }

    /** Two JSON caches: objects key by key and lists item by item, what Kaori 2 already had winning. */
    private fun unirJson(de1: JsonElement, de2: JsonElement): JsonElement = when {
        de1 is JsonObject && de2 is JsonObject -> JsonObject(de1 + de2)
        de1 is JsonArray && de2 is JsonArray -> JsonArray((de2 + de1).distinct())
        else -> de2
    }

    fun importar(sistema: FileSystem, origen: Path, datosKaori2: Path, ahora: Double): Resultado {
        val usuario = Almacen(sistema, datosKaori2 / "usuario")
        val cache = Almacen(sistema, datosKaori2 / "cache")
        val origenUsuario = usuario1(origen)
        val resumen = mutableListOf<String>()

        // Tus Lecturas: the most recent reading of each series; the newest 50
        val historial = MapSerializer(String.serializer(), EntradaHistorial.serializer())
        texto(sistema, origenUsuario / Historial.ARCHIVO)?.let { runCatching { json.decodeFromString(historial, it) }.getOrNull() }?.let { de1 ->
            val de2 = usuario.leer(Historial.ARCHIVO, historial).orEmpty()
            val unidas = (de1.keys + de2.keys).associateWith { k -> listOfNotNull(de1[k], de2[k]).maxBy { it.leidoEn } }
            val guardadas = unidas.values.sortedByDescending { it.leidoEn }.take(Historial.MAXIMO).associateBy { it.mangaId.toString() }
            usuario.escribir(Historial.ARCHIVO, historial, guardadas)
            resumen += "${de1.size} ${if (de1.size == 1) "serie" else "series"} de Tus Lecturas"
        }

        // Tracker: what was chosen in Kaori 2 stays
        val tracker = MapSerializer(String.serializer(), String.serializer())
        texto(sistema, origenUsuario / Tracker.ARCHIVO)?.let { runCatching { json.decodeFromString(tracker, it) }.getOrNull() }?.let { de1 ->
            usuario.escribir(Tracker.ARCHIVO, tracker, de1 + usuario.leer(Tracker.ARCHIVO, tracker).orEmpty())
            if (de1.isNotEmpty()) resumen += "${de1.size} ${if (de1.size == 1) "estado" else "estados"} de tu biblioteca"
        }

        // Hidden series: both lists
        texto(sistema, origenUsuario / FiltroContenido.ARCHIVO_OCULTOS)?.let { runCatching { json.decodeFromString(Ocultos.serializer(), it) }.getOrNull() }?.let { de1 ->
            val de2 = usuario.leer(FiltroContenido.ARCHIVO_OCULTOS, Ocultos.serializer()) ?: Ocultos()
            usuario.escribir(FiltroContenido.ARCHIVO_OCULTOS, Ocultos.serializer(),
                Ocultos((de2.ids + de1.ids).distinct().sorted(), (de2.titles + de1.titles).distinct().sorted()))
            val n = de1.ids.size + de1.titles.size
            if (n > 0) resumen += "$n ${if (n == 1) "serie oculta" else "series ocultas"}"
        }

        // Galería: the captures Kaori 2 doesn't have, with their images
        val capturas1 = origenUsuario / "capturas"
        val capturas2 = datosKaori2 / "usuario" / "capturas"
        val lista = ListSerializer(Captura.serializer())
        texto(sistema, capturas1 / "captures.json")?.let { runCatching { json.decodeFromString(lista, it) }.getOrNull() }?.let { de1 ->
            val de2 = texto(sistema, capturas2 / "captures.json")?.let { runCatching { json.decodeFromString(lista, it) }.getOrNull() }.orEmpty()
            val nuevas = de1.filter { c -> de2.none { it.id == c.id } }.filter { c ->
                val relativa = c.archivo.replace('\\', '/')
                val destino = capturas2 / relativa
                sistema.exists(destino) || copiar(sistema, capturas1 / relativa, destino)
            }
            if (nuevas.isNotEmpty() || de2.isEmpty()) {
                sistema.createDirectories(capturas2)
                val temporal = capturas2 / "captures.json.tmp"
                sistema.write(temporal) { writeUtf8(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(lista, de2 + nuevas)) }
                sistema.atomicMove(temporal, capturas2 / "captures.json")
            }
            if (nuevas.isNotEmpty()) resumen += "${nuevas.size} ${if (nuevas.size == 1) "captura" else "capturas"} de la Galería"
        }

        // Caches: what Kaori 2 lacks (they only save time: recognising series, translating, asking AniList)
        var caches = 0
        for (nombre in CACHES) {
            val de1 = texto(sistema, cache1(origen) / nombre)?.let { runCatching { json.parseToJsonElement(it) }.getOrNull() } ?: continue
            val de2 = cache.leerTexto(nombre)?.let { runCatching { json.parseToJsonElement(it) }.getOrNull() }
            cache.escribirTexto(nombre, (if (de2 == null) de1 else unirJson(de1, de2)).toString())
            caches++
        }
        val anilist1 = cache1(origen) / "anilist"
        val anilist2 = datosKaori2 / "cache" / "anilist"
        val respuestas = runCatching { sistema.list(anilist1) }.getOrDefault(emptyList())
            .count { !sistema.exists(anilist2 / it.name) && copiar(sistema, it, anilist2 / it.name) }
        if (caches > 0 || respuestas > 0) resumen += "lo que Kaori 1 ya sabía de tus series (reconocimientos, sinopsis, AniList)"

        // Settings, and the background image into Kaori 2's folder
        val ajustes = texto(sistema, ajustes1(origen))?.let(::leerAjustes).orEmpty()
        val fondo = ajustes["theme-image"]?.takeIf { it.isNotBlank() }?.let { ruta ->
            val nombre = ruta.substringAfterLast('\\').substringAfterLast('/')
            val de = origenUsuario / "fondo" / nombre
            // Kaori 1 keeps the chosen picture in its own folder; else where it was picked
            val original = listOf(de, ruta.toPath()).firstOrNull { runCatching { sistema.exists(it) }.getOrDefault(false) }
            val destino = datosKaori2 / "usuario" / "fondo" / nombre
            when {
                sistema.exists(destino) -> destino
                original != null && copiar(sistema, original, destino) -> destino
                else -> null
            }
        }
        if (fondo != null) resumen += "tu imagen de fondo"

        usuario.escribir(MARCA, Marca.serializer(), Marca(origen.toString(), ahora, resumen))
        return Resultado(origen, resumen, ajustes, fondo)
    }
}
