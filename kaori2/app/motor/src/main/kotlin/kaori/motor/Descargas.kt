package kaori.motor

import kaori.nucleo.modelos.Descarga
import kaori.nucleo.modelos.EstadoDescargas
import kaori.nucleo.modelos.IdNombre
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

/**
 * The phone's downloads, as Suwayomi's on the PC: a queue (kept across restarts in the engine's meta), one chapter
 * at a time, page by page into `files\descargas\<capítulo>\001.jpg…`; a chapter is downloaded once its `completo`
 * mark is written, and then it reads without internet. A page that fails is tried again (3 times per chapter); after
 * that the chapter stays in the queue as ERROR. Downloads run while Kaori is open (Android would show a system
 * notification to run them with the app closed, and Kaori only gives notices inside the app).
 */
internal class Descargas(
    private val carpeta: File,
    private val datos: Datos,
    /** The chapter's page count (asking its source). */
    private val contar: suspend (capitulo: Int) -> Int,
    /** One page from the source. */
    private val bajar: suspend (capitulo: Int, indice: Int) -> Imagen,
) {
    private class Elemento(val capitulo: Int, val manga: Int, var estado: String = "QUEUED", var progreso: Double = 0.0, var intentos: Int = 0)

    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cerrojo = Mutex()
    private val cola = ArrayList<Elemento>()
    @Volatile private var activa = false
    private var trabajo: Job? = null

    init {
        carpeta.mkdirs()
        // The queue as it was; a half-done chapter starts again where its pages are
        datos.meta(META_COLA)?.split(',')?.mapNotNull { it.toIntOrNull() }?.forEach { id ->
            datos.capitulo(id)?.let { cola += Elemento(id, it.manga) }
        }
        activa = datos.meta(META_ESTADO) == "STARTED"
        if (activa && cola.isNotEmpty()) arrancar()
    }

    private fun dir(capitulo: Int) = File(carpeta, capitulo.toString())
    fun descargado(capitulo: Int) = File(dir(capitulo), COMPLETO).isFile

    /** The downloaded pages' files, in order (empty if not downloaded). */
    fun archivos(capitulo: Int): List<File> =
        if (!descargado(capitulo)) emptyList()
        else dir(capitulo).listFiles { f -> f.isFile && f.name != COMPLETO && !f.name.endsWith(".tmp") }.orEmpty().sortedBy { it.name }

    fun pagina(capitulo: Int, indice: Int): Imagen? {
        val f = archivos(capitulo).getOrNull(indice) ?: return null
        return Imagen(f.readBytes(), tipoDeNombre(f.name))
    }

    /** The downloaded chapters (ids). */
    fun descargados(): List<Int> =
        carpeta.listFiles { f -> f.isDirectory && File(f, COMPLETO).isFile }.orEmpty().mapNotNull { it.name.toIntOrNull() }

    fun cuantosDe(manga: Int): Int = descargados().count { datos.capitulo(it)?.manga == manga }

    private fun guardarCola() {
        datos.ponerMeta(META_COLA, cola.joinToString(",") { it.capitulo.toString() })
        datos.ponerMeta(META_ESTADO, if (activa) "STARTED" else "STOPPED")
    }

    suspend fun estado(): EstadoDescargas = cerrojo.withLock {
        val mangas = datos.mangas(cola.map { it.manga }.toSet()).associateBy { it.id }
        EstadoDescargas(
            estado = if (activa && trabajo?.isActive == true) "STARTED" else "STOPPED",
            cola = cola.map { e ->
                val c = datos.capitulo(e.capitulo)
                Descarga(
                    capitulo = IdNombre(e.capitulo, name = c?.nombre),
                    manga = IdNombre(e.manga, title = mangas[e.manga]?.titulo),
                    progreso = e.progreso, estado = e.estado, intentos = e.intentos,
                )
            },
        )
    }

    suspend fun encolar(ids: List<Int>) {
        cerrojo.withLock {
            for (id in ids) {
                if (descargado(id) || cola.any { it.capitulo == id }) continue
                val c = datos.capitulo(id) ?: continue
                cola += Elemento(id, c.manga)
            }
            activa = true
            guardarCola()
        }
        arrancar()
    }

    suspend fun quitar(capitulo: Int) = cerrojo.withLock {
        cola.removeAll { it.capitulo == capitulo }
        guardarCola()
    }

    suspend fun reordenar(capitulo: Int, posicion: Int) = cerrojo.withLock {
        val i = cola.indexOfFirst { it.capitulo == capitulo }
        if (i < 0) return@withLock
        val e = cola.removeAt(i)
        cola.add(posicion.coerceIn(0, cola.size), e)
        guardarCola()
    }

    suspend fun vaciar() = cerrojo.withLock { cola.clear(); guardarCola() }

    suspend fun iniciar() {
        cerrojo.withLock {
            activa = true
            cola.filter { it.estado == "ERROR" }.forEach { it.estado = "QUEUED"; it.intentos = 0 }
            guardarCola()
        }
        arrancar()
    }

    suspend fun parar() = cerrojo.withLock {
        activa = false
        cola.filter { it.estado == "DOWNLOADING" }.forEach { it.estado = "QUEUED" }
        guardarCola()
    }

    /** Deletes a downloaded chapter; returns how many its series keeps. */
    fun borrar(capitulo: Int): Int {
        val manga = datos.capitulo(capitulo)?.manga
        dir(capitulo).deleteRecursively()
        return manga?.let(::cuantosDe) ?: 0
    }

    private fun arrancar() {
        synchronized(this) {
            if (trabajo?.isActive == true) return
            trabajo = alcance.launch { bucle() }
        }
    }

    private suspend fun bucle() {
        while (currentCoroutineContext().isActive && activa) {
            val e = cerrojo.withLock { cola.firstOrNull { it.estado == "QUEUED" }?.also { it.estado = "DOWNLOADING"; it.progreso = 0.0 } } ?: break
            val bien = runCatching { bajarCapitulo(e) }.onFailure { println("[descargas] capítulo ${e.capitulo}: $it") }.isSuccess
            cerrojo.withLock {
                if (!cola.contains(e)) return@withLock  // removed meanwhile
                if (bien) cola.remove(e)
                else if (e.estado == "DOWNLOADING") {
                    e.intentos++
                    e.estado = if (e.intentos >= INTENTOS) "ERROR" else "QUEUED"
                }
                guardarCola()
            }
            if (!bien) delay(2_000)
        }
    }

    private suspend fun bajarCapitulo(e: Elemento) {
        val d = dir(e.capitulo).apply { mkdirs() }
        val n = contar(e.capitulo)
        for (i in 0 until n) {
            if (!activa || !cerrojo.withLock { cola.contains(e) }) throw IllegalStateException("parada")
            val ya = d.listFiles { f -> f.name.startsWith(nombreBase(i) + ".") && !f.name.endsWith(".tmp") }.orEmpty().firstOrNull()
            if (ya == null || ya.length() == 0L) {
                var img: Imagen? = null
                var ultimo: Throwable? = null
                repeat(3) { intento ->
                    if (img == null) runCatching { bajar(e.capitulo, i) }.onSuccess { img = it }.onFailure { ultimo = it; delay(1_000L * (intento + 1)) }
                }
                val imagen = img ?: throw ultimo ?: IllegalStateException("página $i")
                val temporal = File(d, nombreBase(i) + "." + extension(imagen) + ".tmp")
                temporal.writeBytes(imagen.bytes)
                temporal.renameTo(File(d, nombreBase(i) + "." + extension(imagen)))
            }
            e.progreso = (i + 1).toDouble() / n
        }
        File(d, COMPLETO).writeText(n.toString())
    }

    private fun nombreBase(i: Int) = "%03d".format(i + 1)

    private fun extension(img: Imagen): String = when {
        img.tipo?.contains("png") == true -> "png"
        img.tipo?.contains("webp") == true -> "webp"
        img.tipo?.contains("gif") == true -> "gif"
        img.tipo?.contains("avif") == true -> "avif"
        img.bytes.size > 3 && img.bytes[0] == 0x89.toByte() && img.bytes[1] == 'P'.code.toByte() -> "png"
        img.bytes.size > 12 && String(img.bytes, 8, 4, Charsets.ISO_8859_1) == "WEBP" -> "webp"
        else -> "jpg"
    }

    private fun tipoDeNombre(nombre: String): String? = when (nombre.substringAfterLast('.')) {
        "png" -> "image/png"; "webp" -> "image/webp"; "gif" -> "image/gif"; "avif" -> "image/avif"; "jpg" -> "image/jpeg"
        else -> null
    }

    companion object {
        const val COMPLETO = "completo"
        const val INTENTOS = 3
        const val META_COLA = "descargas.cola"
        const val META_ESTADO = "descargas.estado"
    }
}
