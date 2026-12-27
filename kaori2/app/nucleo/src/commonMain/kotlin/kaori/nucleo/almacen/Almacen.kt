package kaori.nucleo.almacen

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import okio.FileSystem
import okio.IOException
import okio.Path

/** Kaori's small JSON files (remembered titles, hidden series, caches…) under one folder.
 *  Written to a temporary file and moved into place, so a crash never leaves half a file. */
class Almacen(private val sistema: FileSystem, val raiz: Path) {
    // encodeDefaults: every key written, as Kaori 1 writes them (it reads entry["score"] without a fallback)
    val json = Json { ignoreUnknownKeys = true; prettyPrint = false; encodeDefaults = true }

    fun ruta(nombre: String): Path = raiz / nombre

    fun leerTexto(nombre: String): String? = try {
        sistema.read(ruta(nombre)) { readUtf8() }
    } catch (e: IOException) {
        null
    }

    fun escribirTexto(nombre: String, texto: String) {
        val destino = ruta(nombre)
        try {
            destino.parent?.let { sistema.createDirectories(it) }
            val temporal = destino.parent!! / (destino.name + ".tmp")
            sistema.write(temporal) { writeUtf8(texto) }
            sistema.atomicMove(temporal, destino)
        } catch (e: IOException) {
            // Like Kaori 1: a cache that can't be written is not worth stopping the app for
        }
    }

    fun <T> leer(nombre: String, serializador: KSerializer<T>): T? =
        leerTexto(nombre)?.let { runCatching { json.decodeFromString(serializador, it) }.getOrNull() }

    fun <T> escribir(nombre: String, serializador: KSerializer<T>, valor: T) =
        escribirTexto(nombre, json.encodeToString(serializador, valor))

    /** Seconds since the file was last written (null if it doesn't exist): for caches with a lifetime. */
    fun antiguedad(nombre: String, ahoraMs: Long): Double? = try {
        sistema.metadataOrNull(ruta(nombre))?.lastModifiedAtMillis?.let { (ahoraMs - it) / 1000.0 }
    } catch (e: IOException) {
        null
    }
}
