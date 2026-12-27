package kaori.movil

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.provider.OpenableColumns
import kaori.Android
import kaori.app.EstadoMusica
import kaori.app.Musica
import kaori.app.PedidoMusica
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import kotlin.math.abs

/** What Android plays without help (MediaPlayer); Opus in WEBM too, unlike the PC. */
private val FORMATOS = setOf("mp3", "ogg", "oga", "opus", "flac", "wav", "m4a", "mp4", "aac", "webm", "mid", "midi")

private const val FUNDIDO_S = 0.9
private const val BAJA = 0.3
private const val PASO_MS = 50L

/**
 * The background music on the phone, as on the PC (the user's own files in datos\usuario\musica, Kaori brings
 * none): its own thread, Android's MediaPlayer, and every change of volume, screen, pause or track a fade.
 * The app out of sight (another app, the screen off): silent until it's back.
 */
class ReproductorAndroid(private val contexto: Context, private val dir: File) : Musica {
    private val _estado = MutableStateFlow(EstadoMusica())
    override val estado: StateFlow<EstadoMusica> = _estado
    override val carpeta: String get() = dir.absolutePath

    private val cerrojo = Object()
    @Volatile private var activa = false
    @Volatile private var volumen = 0.5
    @Volatile private var aleatoria = false
    @Volatile private var pedido: PedidoMusica = PedidoMusica.Lista
    @Volatile private var pausada = false
    @Volatile private var oculta = false
    @Volatile private var cerrado = false
    @Volatile private var saltarA: String? = null
    private var hilo: Thread? = null
    private val tocadas = ArrayDeque<String>()

    override fun pistas(): List<String> =
        dir.listFiles().orEmpty().filter { it.isFile && it.extension.lowercase() in FORMATOS }.map { it.name }.sortedBy { it.lowercase() }

    override fun problema(nombre: String): String? {
        val f = File(dir, nombre)
        return when {
            !f.isFile -> "No está en la carpeta de música"
            f.extension.lowercase() !in FORMATOS -> "No parece un archivo de audio que el móvil conozca (MP3, M4A, OGG, FLAC, WAV)."
            else -> null
        }
    }

    override fun configurar(activa: Boolean, volumen: Double, aleatoria: Boolean) {
        this.volumen = volumen.coerceIn(0.0, 1.0)
        this.aleatoria = aleatoria
        if (this.activa != activa) {
            this.activa = activa
            if (activa) pausada = false
        }
        despertar()
    }

    override fun pedir(pedido: PedidoMusica) {
        if (this.pedido == pedido) return
        val antes = this.pedido
        this.pedido = pedido
        if (pedido is PedidoMusica.Pista && _estado.value.pista != pedido.nombre) saltarA = pedido.nombre
        else if (antes is PedidoMusica.Pista && pedido !is PedidoMusica.Pista && pedido != PedidoMusica.Silencio) saltarA = ""
        despertar()
    }

    override fun siguiente() { saltarA = ""; pausada = false; despertar() }

    override fun anterior() {
        val previa = synchronized(tocadas) { if (tocadas.size >= 2) { tocadas.removeLast(); tocadas.removeLast() } else null }
        saltarA = previa ?: ""
        pausada = false
        despertar()
    }

    override fun alternarPausa() {
        pausada = !pausada
        _estado.value = _estado.value.copy(pausada = pausada)
        despertar()
    }

    override fun tocar(nombre: String) { saltarA = nombre; pausada = false; despertar() }

    /** Android's file picker (several at once); the chosen files are copied into the music folder. */
    override fun elegirYAnadir(alTerminar: (Int) -> Unit) {
        val elegir = Android.elegirArchivos ?: return alTerminar(0)
        elegir(arrayOf("audio/*"), true) { uris ->
            Thread({
                dir.mkdirs()
                var n = 0
                for (u in uris) {
                    val nombre = nombreDe(u) ?: continue
                    if (nombre.substringAfterLast('.').lowercase() !in FORMATOS) continue
                    val destino = File(dir, nombre.replace(Regex("[\\\\/:*?\"<>|]"), "_"))
                    if (destino.exists()) continue
                    runCatching { contexto.contentResolver.openInputStream(u)!!.use { e -> destino.outputStream().use { e.copyTo(it) } } }
                        .onSuccess { n++ }.onFailure { destino.delete(); println("[musica] no se pudo copiar $nombre: $it") }
                }
                if (n > 0) despertar()
                Android.enPrincipal { alTerminar(n) }
            }, "musica-copia").start()
        }
    }

    private fun nombreDe(u: Uri): String? = runCatching {
        contexto.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: u.lastPathSegment?.substringAfterLast('/')

    override fun quitar(nombre: String) {
        if (_estado.value.pista == nombre) saltarA = ""
        despertar()
        Thread { repeat(20) { if (File(dir, nombre).delete() || !File(dir, nombre).exists()) return@Thread; Thread.sleep(150) } }.start()
    }

    override fun ventanaOculta(si: Boolean) { oculta = si; despertar() }

    override fun cerrar() { cerrado = true; despertar() }

    private fun despertar() {
        synchronized(cerrojo) { cerrojo.notifyAll() }
        if (activa && hilo == null && !cerrado) hilo = Thread(::bucle, "musica").apply { isDaemon = true; start() }
    }

    private fun esperar(ms: Long) = synchronized(cerrojo) { cerrojo.wait(ms) }

    private fun objetivo(): Double = when {
        !activa || pausada || oculta || cerrado -> 0.0
        pedido == PedidoMusica.Silencio -> 0.0
        pedido == PedidoMusica.Baja -> volumen * BAJA
        else -> volumen
    }

    private fun bucle() {
        var actual: String? = null
        val fallidas = HashSet<String>()
        while (!cerrado) {
            if (!activa) { _estado.value = EstadoMusica(); esperar(1000); continue }
            val lista = pistas()
            if (lista.isEmpty()) { _estado.value = EstadoMusica(error = "No hay música en la carpeta"); esperar(2000); continue }
            val salto = saltarA
            saltarA = null
            val p = pedido
            actual = when {
                !salto.isNullOrEmpty() && salto in lista -> salto
                p is PedidoMusica.Pista && p.nombre in lista && salto == null -> p.nombre
                else -> {
                    val buenas = lista.filter { it !in fallidas }
                    if (buenas.isEmpty()) {
                        _estado.value = EstadoMusica(error = "Ninguna pista se puede reproducir (mira la sala de música)")
                        fallidas.clear(); esperar(5000); continue
                    }
                    if (aleatoria && buenas.size > 1) buenas.filter { it != actual }.random()
                    else buenas[(buenas.indexOf(actual) + 1).mod(buenas.size)]
                }
            }
            synchronized(tocadas) { tocadas.addLast(actual); if (tocadas.size > 50) tocadas.removeFirst() }
            val bien = runCatching { tocarArchivo(File(dir, actual)) }.onFailure { println("[musica] no se pudo reproducir $actual: $it") }.isSuccess
            if (!bien) {
                fallidas += actual
                _estado.value = EstadoMusica(error = "No se pudo reproducir «$actual»")
                esperar(500)
            } else fallidas -= actual
        }
        _estado.value = EstadoMusica()
    }

    /** One file to its end, or until skipped or turned off (fading out first). */
    private fun tocarArchivo(archivo: File) {
        val reproductor = MediaPlayer()
        try {
            reproductor.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            reproductor.setDataSource(archivo.absolutePath)
            reproductor.prepare()
            var terminada = false
            reproductor.setOnCompletionListener { terminada = true; despertar() }
            reproductor.setVolume(0f, 0f)
            val paso = PASO_MS / 1000.0 / FUNDIDO_S
            var ganancia = 0.0
            var sonando = false
            while (!cerrado && !terminada) {
                val salir = saltarA != null || !activa
                val meta = if (salir) 0.0 else objetivo()
                _estado.value = EstadoMusica(archivo.name, sonando = meta > 0.0, pausada = pausada)
                if (ganancia <= 0.0 && meta <= 0.0) {
                    if (salir) break
                    if (sonando) { reproductor.pause(); sonando = false }
                    esperar(500)
                    continue
                }
                if (!sonando) { reproductor.start(); sonando = true }
                ganancia = if (abs(meta - ganancia) <= paso) meta else ganancia + if (meta > ganancia) paso else -paso
                val g = (ganancia * ganancia).toFloat()
                reproductor.setVolume(g, g)
                esperar(PASO_MS)
            }
        } finally {
            runCatching { reproductor.stop() }
            reproductor.release()
        }
    }
}
