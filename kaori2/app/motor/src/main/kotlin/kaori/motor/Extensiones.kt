package kaori.motor

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import dalvik.system.DelegateLastClassLoader
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.SourceFactory
import kaori.nucleo.servidor.ErrorServidor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromByteArray
import kotlinx.serialization.protobuf.ProtoBuf
import kotlinx.serialization.protobuf.ProtoNumber
import java.io.File
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

/** An extension the repository offers. */
data class Disponible(
    val paquete: String,
    val nombre: String,
    val idioma: String,
    val version: String,
    val codigo: Long,
    val lib: String,
    val apk: String,
    val icono: String,
    /** SAFE, MIXED or NSFW */
    val aviso: String,
)

/** An extension installed in the engine, with its sources loaded. */
class Instalada(
    val paquete: String,
    val nombre: String,
    val version: String,
    val codigo: Long,
    val aviso: String,
    val archivo: File,
    val fuentes: List<Source>,
)

/**
 * The extensions: Keiyoushi's repository (the one Kaori uses on the PC) and the ones installed. As Mihon does
 * (ExtensionLoader, Apache 2.0) but «private»: the APK isn't installed in Android, it is kept in the app's folder
 * (read-only, as Android 14 asks), checked against the repository's signing key, and its classes loaded from it.
 * An APK not signed with that key is never loaded.
 */
class Extensiones(
    private val contexto: Context,
    private val red: NetworkHelper,
    private val indice: String = INDICE_KEIYOUSHI,
    private val clave: String = CLAVE_KEIYOUSHI,
) {
    private val carpeta = File(contexto.filesDir, "extensiones").apply { mkdirs() }
    private val cerrojo = Mutex()
    private var instaladas = LinkedHashMap<String, Instalada>()
    private var cargadas = false
    private var repositorio: List<Disponible>? = null

    /** The installed extensions (loaded the first time). */
    suspend fun instaladas(): List<Instalada> = cerrojo.withLock {
        if (!cargadas) {
            withContext(Dispatchers.IO) {
                carpeta.listFiles().orEmpty().filter { it.isFile && it.name.endsWith(".ext") }.sortedBy { it.name }.forEach { f ->
                    runCatching { cargar(f) }.onSuccess { instaladas[it.paquete] = it }
                        .onFailure { println("[motor] no se cargó ${f.name}: $it") }
                }
            }
            cargadas = true
        }
        instaladas.values.toList()
    }

    /** What the repository offers (asked again when [deNuevo] or never asked). */
    suspend fun repositorio(deNuevo: Boolean = true): List<Disponible> {
        if (!deNuevo) repositorio?.let { return it }
        return withContext(Dispatchers.IO) {
            val r = red.client.newCall(GET(indice)).awaitSuccess()
            val bytes = r.body.bytes().let { if (it.size > 1 && it[0] == 0x1f.toByte() && it[1] == 0x8b.toByte()) GZIPInputStream(it.inputStream()).readBytes() else it }
            val tienda = ProtoBuf.decodeFromByteArray<Tienda>(bytes)
            require(tienda.clave == clave) { "El repositorio cambió de clave de firma" }
            val lista = tienda.lista ?: tienda.urlLista?.let { url ->
                ProtoBuf.decodeFromByteArray<ListaExtensiones>(red.client.newCall(GET(url)).awaitSuccess().body.bytes())
            } ?: ListaExtensiones(emptyList())
            lista.extensiones.map { e ->
                val idiomas = e.fuentes.map { idiomaAntiguo(it.idioma) }.toSet()
                Disponible(
                    paquete = e.paquete, nombre = nombreLimpio(e.nombre), idioma = idiomas.singleOrNull() ?: "all",
                    version = e.version, codigo = e.codigo, lib = e.lib, apk = e.recursos.apk, icono = e.recursos.icono,
                    aviso = when (e.aviso) { 2 -> "MIXED"; 3 -> "NSFW"; else -> "SAFE" },
                )
            }.also { repositorio = it }
        }
    }

    /** Downloads [paquete] from the repository, checks it and loads it (replacing the installed one). */
    suspend fun instalar(paquete: String): Instalada {
        val d = repositorio(deNuevo = repositorio == null).firstOrNull { it.paquete == paquete }
            ?: throw ErrorServidor("$paquete no está en el repositorio")
        if (d.lib.toDoubleOrNull() !in LIBS) throw ErrorServidor("${d.nombre} usa la versión ${d.lib} de las extensiones (Kaori admite ${LIBS.joinToString()})")
        instaladas()
        return withContext(Dispatchers.IO) {
            val temporal = File(carpeta, "$paquete.descarga")
            temporal.delete()
            red.client.newCall(GET(d.apk)).awaitSuccess().body.byteStream().use { e -> temporal.outputStream().use { e.copyTo(it) } }
            try {
                val info = leer(temporal) ?: throw ErrorServidor("${d.nombre}: el archivo descargado no es una extensión")
                if (info.packageName != paquete) throw ErrorServidor("${d.nombre}: el archivo es de otro paquete (${info.packageName})")
                comprobar(info, d.nombre)
                val destino = File(carpeta, "$paquete.ext")
                cerrojo.withLock {
                    destino.setWritable(true)
                    destino.delete()
                    if (!temporal.renameTo(destino)) throw ErrorServidor("${d.nombre}: no se pudo guardar")
                    val nueva = cargar(destino)
                    instaladas[paquete] = nueva
                    nueva
                }
            } finally {
                temporal.delete()
            }
        }
    }

    suspend fun desinstalar(paquete: String) = cerrojo.withLock {
        instaladas.remove(paquete)
        File(carpeta, "$paquete.ext").apply { setWritable(true); delete() }
        Unit
    }

    private fun leer(f: File): PackageInfo? =
        contexto.packageManager.getPackageArchiveInfo(f.absolutePath, BANDERAS)?.also { info ->
            info.applicationInfo?.apply {
                if (sourceDir == null) sourceDir = f.absolutePath
                if (publicSourceDir == null) publicSourceDir = f.absolutePath
            }
        }

    /** That it's an extension of a version Kaori loads, signed with the repository's key. */
    private fun comprobar(info: PackageInfo, nombre: String) {
        if (info.reqFeatures.orEmpty().none { it.name == "tachiyomi.extension" }) throw ErrorServidor("$nombre no es una extensión")
        val meta = info.applicationInfo?.metaData ?: throw ErrorServidor("$nombre: extensión incompleta")
        val lib = meta.getFloat("tachiyomix.extensionLib").takeIf { it != 0f }?.toString()?.toDouble()
        if (lib !in LIBS) throw ErrorServidor("$nombre usa la versión $lib de las extensiones (Kaori admite ${LIBS.joinToString()})")
        if (clave !in firmas(info)) throw ErrorServidor("$nombre no está firmada por el repositorio: no se carga")
    }

    /** Loads an installed APK: checked again (a file changed on disk is never loaded), then its sources made. */
    private fun cargar(f: File): Instalada {
        if (f.canWrite()) f.setReadOnly()
        val info = leer(f) ?: error("no es una extensión")
        val nombre = nombreLimpio(info.applicationInfo?.metaData?.getString("tachiyomix.name") ?: info.packageName)
        comprobar(info, nombre)
        val meta = info.applicationInfo!!.metaData
        val cargador = DelegateLastClassLoader(f.absolutePath, null, contexto.classLoader)
        val clases = meta.getString("tachiyomi.extension.class")?.takeIf { it.isNotBlank() } ?: error("$nombre no dice su clase")
        val fuentes = clases.split(";").map { it.trim() }.filter { it.isNotEmpty() }
            .map { if (it.startsWith(".")) info.packageName + it else it }
            .flatMap { c ->
                when (val o = Class.forName(c, false, cargador).getDeclaredConstructor().newInstance()) {
                    is Source -> listOf(o)
                    is SourceFactory -> o.createSources()
                    else -> error("clase desconocida ${o.javaClass}")
                }
            }
        return Instalada(
            paquete = info.packageName, nombre = nombre, version = info.versionName.orEmpty(), codigo = info.longVersionCode,
            aviso = when (meta.getInt("tachiyomix.contentWarning")) { 1 -> "MIXED"; 2 -> "NSFW"; else -> "SAFE" },
            archivo = f, fuentes = fuentes,
        )
    }

    private fun firmas(info: PackageInfo): List<String> {
        val s = info.signingInfo ?: return emptyList()
        val certificados = if (s.hasMultipleSigners()) s.apkContentsSigners else s.signingCertificateHistory
        return certificados.orEmpty().map { c -> MessageDigest.getInstance("SHA-256").digest(c.toByteArray()).joinToString("") { "%02x".format(it) } }
    }

    companion object {
        const val INDICE_KEIYOUSHI = "https://github.com/keiyoushi/extensions/raw/repo/index.pb"
        const val CLAVE_KEIYOUSHI = "9add655a78e96c4ec7a53ef89dccb557cb5d767489fac5e785d671a5a75d4da2"
        val LIBS = listOf(1.6)

        @Suppress("DEPRECATION")
        private val BANDERAS = PackageManager.GET_CONFIGURATIONS or PackageManager.GET_META_DATA or PackageManager.GET_SIGNING_CERTIFICATES

        fun nombreLimpio(n: String) = n.removePrefix("Tachiyomi: ").removePrefix("Mihon: ")
        fun idiomaAntiguo(l: String) = when (l) { "mul" -> "all"; "und" -> "other"; else -> l }
    }
}

// The repository's index (protobuf), as Mihon reads it (NetworkExtensionStore, Apache 2.0)
@Serializable
private class Tienda(
    @ProtoNumber(1) val nombre: String,
    @ProtoNumber(3) val clave: String,
    @ProtoNumber(101) val lista: ListaExtensiones? = null,
    @ProtoNumber(102) val urlLista: String? = null,
)

@Serializable
private class ListaExtensiones(@ProtoNumber(1) val extensiones: List<ExtensionIndice>)

@Serializable
private class ExtensionIndice(
    @ProtoNumber(1) val nombre: String,
    @ProtoNumber(2) val paquete: String,
    @ProtoNumber(3) val recursos: Recursos,
    @ProtoNumber(4) val lib: String,
    @ProtoNumber(5) val codigo: Long,
    @ProtoNumber(6) val version: String,
    /** 0 unspecified, 1 safe, 2 mixed, 3 NSFW */
    @ProtoNumber(7) val aviso: Int = 0,
    @ProtoNumber(8) val fuentes: List<FuenteIndice> = emptyList(),
)

@Serializable
private class Recursos(@ProtoNumber(1) val apk: String, @ProtoNumber(2) val icono: String)

@Serializable
private class FuenteIndice(
    @ProtoNumber(1) val id: Long,
    @ProtoNumber(2) val nombre: String,
    @ProtoNumber(3) val idioma: String,
)
