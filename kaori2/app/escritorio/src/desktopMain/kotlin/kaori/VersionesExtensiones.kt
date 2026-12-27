package kaori

import kaori.app.VersionExtension
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.net.URLClassLoader
import java.sql.Connection
import java.sql.Driver
import java.util.Properties
import java.util.zip.ZipFile

/**
 * The versions an update replaced, kept so a broken one can be undone (Ikigai 1.6.44 broke its search; going back
 * to 1.6.41 by hand took swapping the jar and fixing its row in the server's database). Each kept version is its
 * jar plus what the server knows of it, in [carpeta]\<package>\. Going back can't happen while the server runs (it
 * has the jar loaded and the database open): it's written down and done by [aplicarPendientes] just before the
 * server starts.
 */
class VersionesExtensiones(
    /** Kaori 2's own: …\datos\respaldos\extensiones. */
    private val carpeta: File,
    /** The server's extensions folder (rootDir\extensions). */
    private val extensiones: File,
    /** The server's database, without .mv.db (rootDir\database). */
    private val base: File,
    /** The server's jar: it brings the database's driver (H2). */
    private val jarServidor: File,
) {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    private val pendientes get() = File(carpeta, "vueltas.json")
    private val serializadorPendientes = MapSerializer(String.serializer(), VersionExtension.serializer())

    /** Copies the installed jar of [v] aside. True if it's kept (or already was). */
    fun guardar(v: VersionExtension): Boolean {
        val jar = File(extensiones, nombreJar(v.apk))
        if (!jar.isFile) return false
        val dir = File(carpeta, carpetaDe(v.paquete)).apply { mkdirs() }
        val destino = File(dir, jar.name)
        if (!destino.isFile || destino.length() != jar.length()) jar.copyTo(destino, overwrite = true)
        File(dir, jar.nameWithoutExtension + ".json").writeText(json.encodeToString(VersionExtension.serializer(), v))
        // The last few are enough: each is 0.1-3 MB
        guardadas(v.paquete).drop(MAXIMO).forEach { vieja ->
            File(dir, nombreJar(vieja.apk)).delete()
            File(dir, nombreJar(vieja.apk).removeSuffix(".jar") + ".json").delete()
        }
        return true
    }

    /** The kept versions of [paquete] whose jar is there, newest first. */
    fun guardadas(paquete: String): List<VersionExtension> {
        val dir = File(carpeta, carpetaDe(paquete))
        return dir.listFiles { f -> f.extension == "json" }.orEmpty()
            .mapNotNull { runCatching { json.decodeFromString(VersionExtension.serializer(), it.readText()) }.getOrNull() }
            .filter { it.paquete == paquete && File(dir, nombreJar(it.apk)).isFile }
            .sortedByDescending { it.codigo }
    }

    fun programar(v: VersionExtension) {
        carpeta.mkdirs()
        escribirPendientes(leerPendientes() + (v.paquete to v))
    }

    fun programada(paquete: String): VersionExtension? = leerPendientes()[paquete]

    /**
     * Puts back what was asked for. Only with the server stopped. For each: the kept jar goes into the server's
     * folder, its row in the database says that version (name, code, apk; "has an update", as the newer one is
     * still offered), and the jar it replaces is kept in turn. If the database can't be changed nothing is touched.
     * Returns what to tell the user.
     */
    fun aplicarPendientes(): List<String> {
        val lista = leerPendientes().values.toList()
        if (lista.isEmpty()) return emptyList()
        val avisos = mutableListOf<String>()
        try {
            // One copy of the database as it was, in case (the last one is enough)
            File(base.path + ".mv.db").takeIf { it.isFile }?.copyTo(File(carpeta, "database-antes-de-volver.mv.db"), overwrite = true)
            conectar().use { conexion ->
                for (v in lista) avisos += runCatching { volver(conexion, v) }
                    .getOrElse { "No se pudo volver «${v.nombre}» a la v${v.version}: ${it.message ?: it}" }
                        .also { println("[extensiones] $it") }
            }
        } catch (e: Exception) {
            println("[extensiones] no se pudo abrir la base del servidor: $e")
            avisos += "No se pudo volver a la versión anterior de las extensiones: ${e.message ?: e}"
        }
        escribirPendientes(emptyMap())
        return avisos
    }

    private fun volver(conexion: Connection, v: VersionExtension): String {
        val guardado = File(File(carpeta, carpetaDe(v.paquete)), nombreJar(v.apk))
        require(guardado.isFile) { "falta la copia ${guardado.name}" }
        val actual = conexion.prepareStatement(
            "SELECT NAME, APK_NAME, VERSION_NAME, VERSION_CODE, CLASS_NAME FROM EXTENSION WHERE PKG_NAME = ? AND IS_INSTALLED",
        ).use { s ->
            s.setString(1, v.paquete)
            s.executeQuery().use { r ->
                require(r.next()) { "no está instalada" }
                Actual(r.getString(1), r.getString(2), r.getString(3), r.getLong(4), r.getString(5).orEmpty())
            }
        }
        if (actual.apk == v.apk) return "«${v.nombre}» ya estaba en la v${v.version}"
        // The server opens the extension by this class: the old jar has to have it
        if (actual.clase.isNotEmpty()) ZipFile(guardado).use { z ->
            require(z.getEntry(actual.clase.replace('.', '/') + ".class") != null) { "la copia no tiene ${actual.clase}" }
        }
        val nuevoJar = File(extensiones, nombreJar(v.apk))
        val jarActual = File(extensiones, nombreJar(actual.apk))
        guardado.copyTo(nuevoJar, overwrite = true)
        try {
            conexion.prepareStatement(
                "UPDATE EXTENSION SET APK_NAME = ?, VERSION_NAME = ?, VERSION_CODE = ?, HAS_UPDATE = TRUE WHERE PKG_NAME = ?",
            ).use { s ->
                s.setString(1, v.apk); s.setString(2, v.version); s.setLong(3, v.codigo); s.setString(4, v.paquete)
                check(s.executeUpdate() == 1) { "la base no la cambió" }
            }
        } catch (e: Exception) {
            if (nuevoJar != jarActual) nuevoJar.delete()
            throw e
        }
        // The newer one is kept too (one could go forward again), then out of the server's folder
        if (jarActual.isFile && jarActual != nuevoJar) {
            guardar(VersionExtension(v.paquete, v.nombre, actual.apk, actual.version, actual.codigo))
            jarActual.delete()
        }
        return "«${v.nombre}» volvió a la v${v.version} (estaba en la v${actual.version}) y queda fijada"
    }

    private class Actual(val nombre: String, val apk: String, val version: String, val codigo: Long, val clase: String)

    /** The server's own H2, from its jar (Kaori 2 doesn't bring one). */
    private fun conectar(): Connection {
        val cargador = URLClassLoader(arrayOf(jarServidor.toURI().toURL()), ClassLoader.getPlatformClassLoader())
        val driver = cargador.loadClass("org.h2.Driver").getDeclaredConstructor().newInstance() as Driver
        val propiedades = Properties().apply { put("user", ""); put("password", "") }
        // IFEXISTS: never a new empty database
        val conexion = driver.connect("jdbc:h2:${base.path.replace('\\', '/')};IFEXISTS=TRUE", propiedades)
            ?: error("el driver no aceptó la base")
        return object : Connection by conexion {
            override fun close() {
                runCatching { conexion.close() }
                runCatching { cargador.close() }
            }
        }
    }

    private fun leerPendientes(): Map<String, VersionExtension> =
        runCatching { json.decodeFromString(serializadorPendientes, pendientes.readText()) }.getOrNull().orEmpty()

    private fun escribirPendientes(m: Map<String, VersionExtension>) {
        if (m.isEmpty()) pendientes.delete() else pendientes.writeText(json.encodeToString(serializadorPendientes, m))
    }

    companion object {
        const val MAXIMO = 3
        fun nombreJar(apk: String) = apk.removeSuffix(".apk") + ".jar"
        private fun carpetaDe(paquete: String) = paquete.filter { it.isLetterOrDigit() || it == '.' || it == '_' }
    }
}
