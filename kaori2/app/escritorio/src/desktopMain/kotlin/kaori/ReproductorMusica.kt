package kaori

import kaori.app.EstadoMusica
import kaori.app.Musica
import kaori.app.PedidoMusica
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioInputStream
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.SourceDataLine
import kotlin.math.abs

/** A music file as it is and decoded to 16-bit PCM (little-endian), whatever its format. */
internal fun abrirPcm(archivo: File): Pair<AudioInputStream, AudioInputStream> {
    // An M4A goes straight to the AAC reader: the MP3 plug-in, asked first, finds bytes that look like MPEG frames in
    // it and "plays" noise or silence
    val bruto = when (formatoReal(archivo)) {
        "m4a" -> abrirM4aFragmentado(archivo) ?: net.sourceforge.jaad.spi.javasound.AACAudioFileReader().getAudioInputStream(archivo)
        "aac" -> net.sourceforge.jaad.spi.javasound.AACAudioFileReader().getAudioInputStream(archivo)
        else -> AudioSystem.getAudioInputStream(archivo)
    }
    val origen = bruto.format
    val canales = origen.channels.coerceAtLeast(1)
    val frecuencia = if (origen.sampleRate > 0) origen.sampleRate else 44100f
    val pcm = AudioFormat(AudioFormat.Encoding.PCM_SIGNED, frecuencia, 16, canales, canales * 2, frecuencia, false)
    return bruto to if (origen.matches(pcm)) bruto else AudioSystem.getAudioInputStream(pcm, bruto)
}

/**
 * What a file really is, by its first bytes (renaming an M4A to .mp3 doesn't convert it): mp3, ogg, flac, wav, aiff,
 * au, m4a, aac (ADTS), webm (Opus, which Kaori can't play), or null if unknown.
 */
internal fun formatoReal(archivo: File): String? {
    val b = runCatching { archivo.inputStream().use { it.readNBytes(12) } }.getOrNull() ?: return null
    if (b.size < 4) return null
    fun texto(desde: Int, n: Int) = if (b.size >= desde + n) String(b, desde, n, Charsets.ISO_8859_1) else ""
    return when {
        texto(4, 4) == "ftyp" -> "m4a"
        texto(0, 4) == "OggS" -> "ogg"
        b[0].toInt() and 0xFF == 0x1A && b[1].toInt() and 0xFF == 0x45 && b[2].toInt() and 0xFF == 0xDF -> "webm"
        texto(0, 4) == "fLaC" -> "flac"
        texto(0, 4) == "RIFF" -> "wav"
        texto(0, 4) == "FORM" -> "aiff"
        texto(0, 4) == ".snd" -> "au"
        // ADTS (raw AAC) also starts with a 0xFFF sync word, but its layer bits are 00
        b[0].toInt() and 0xFF == 0xFF && b[1].toInt() and 0xF6 == 0xF0 -> "aac"
        texto(0, 3) == "ID3" || (b[0].toInt() and 0xFF == 0xFF && b[1].toInt() and 0xE0 == 0xE0) -> "mp3"
        else -> null
    }
}

/** Why Kaori can't play this file, in the user's words; null if it can. */
internal fun problemaDe(archivo: File): String? {
    val real = formatoReal(archivo)
    val nombre = archivo.extension.lowercase()
    return when {
        real == "webm" -> "Es un WEBM (Opus)" + (if (nombre != "webm") " aunque se llame .$nombre" else "") +
            ": Kaori no lo puede reproducir. Descarga el M4A o el MP3 (cambiar la extensión no lo convierte)."
        real == null -> "No parece un archivo de audio que Kaori conozca (MP3, M4A, OGG, FLAC, WAV, AIFF)."
        else -> null
    }
}

/** What Kaori plays: Java's own WAV/AIFF/AU, plus MP3, OGG Vorbis and FLAC through their plug-ins (build.gradle.kts). */
val FORMATOS_MUSICA = setOf("mp3", "ogg", "oga", "flac", "wav", "aiff", "aif", "au", "m4a", "mp4", "aac")

private const val FUNDIDO_S = 0.9  // seconds for a fade in or out
private const val BAJA = 0.3       // «Bajar al 30 %»
private const val TROZO = 4096     // bytes written to the sound card at a time (~23 ms at 44.1 kHz stereo)

/**
 * The background music on its own thread (never the window's). Each file is decoded to 16-bit PCM and its volume
 * applied sample by sample, so every change (volume, pause, screen, track) is a smooth fade and no sound card
 * control is needed. A paused or silenced track keeps its place; turning the music off closes it.
 */
class ReproductorMusica(private val dir: File) : Musica {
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
    /** A track the user chose (or «siguiente»): the current one fades out and this one starts. */
    @Volatile private var saltarA: String? = null
    private var hilo: Thread? = null
    private val tocadas = ArrayDeque<String>()  // for «anterior»

    override fun pistas(): List<String> =
        dir.listFiles().orEmpty().filter { it.isFile && it.extension.lowercase() in FORMATOS_MUSICA }.map { it.name }.sortedBy { it.lowercase() }

    override fun problema(nombre: String): String? = problemaDe(File(dir, nombre))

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
        // A screen with its own track starts it; going back to the list from it moves on to the list's next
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

    override fun tocar(nombre: String) {
        saltarA = nombre
        pausada = false
        despertar()
    }

    override fun elegirYAnadir(alTerminar: (Int) -> Unit) = alTerminar(elegirYAnadirYa())

    private fun elegirYAnadirYa(): Int {
        val dialogo = FileDialog(null as Frame?, "Añadir música a Kaori", FileDialog.LOAD).apply { isMultipleMode = true }
        dialogo.setFilenameFilter { _, nombre -> nombre.substringAfterLast('.').lowercase() in FORMATOS_MUSICA }
        dialogo.isVisible = true
        dir.mkdirs()
        var n = 0
        for (f in dialogo.files.orEmpty()) {
            if (f.extension.lowercase() !in FORMATOS_MUSICA) continue
            val destino = File(dir, f.name)
            if (destino.exists()) continue
            runCatching { f.copyTo(destino) }.onSuccess { n++ }.onFailure { println("[musica] no se pudo copiar ${f.name}: $it") }
        }
        if (n > 0) despertar()
        return n
    }

    override fun quitar(nombre: String) {
        if (_estado.value.pista == nombre) saltarA = ""
        despertar()
        // The decoder may still hold it a moment
        Thread { repeat(20) { if (File(dir, nombre).delete() || !File(dir, nombre).exists()) return@Thread; Thread.sleep(150) } }.start()
    }

    override fun ventanaOculta(si: Boolean) { oculta = si; despertar() }

    override fun cerrar() {
        cerrado = true
        despertar()
    }

    private fun despertar() {
        synchronized(cerrojo) { cerrojo.notifyAll() }
        if (activa && hilo == null && !cerrado) {
            hilo = Thread(::bucle, "musica").apply { isDaemon = true; priority = Thread.NORM_PRIORITY + 1; start() }
        }
    }

    private fun esperar(ms: Long) = synchronized(cerrojo) { cerrojo.wait(ms) }

    /** The volume the track should have now (0 = silent). */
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
                p is PedidoMusica.Pista && p.nombre in lista && salto == null && problema(p.nombre) == null -> p.nombre
                else -> {
                    val buenas = lista.filter { it !in fallidas && problema(it) == null }
                    if (buenas.isEmpty()) {
                        _estado.value = EstadoMusica(error = "Ninguna pista se puede reproducir (mira la sala de música)")
                        fallidas.clear()
                        esperar(5000)
                        continue
                    }
                    if (aleatoria && buenas.size > 1) buenas.filter { it != actual }.random()
                    else buenas[(buenas.indexOf(actual) + 1).mod(buenas.size)]
                }
            }
            problema(actual)?.let { motivo ->
                println("[musica] $actual: $motivo")
                fallidas += actual
                _estado.value = EstadoMusica(error = "«${actual.substringBeforeLast('.')}» no se puede reproducir")
                esperar(1500)
                continue
            }
            synchronized(tocadas) { tocadas.addLast(actual); if (tocadas.size > 50) tocadas.removeFirst() }
            val bien = runCatching { tocarArchivo(File(dir, actual)) }
                .onFailure { println("[musica] no se pudo reproducir $actual: $it") }.isSuccess
            if (!bien) {
                fallidas += actual
                _estado.value = EstadoMusica(error = "No se pudo reproducir «$actual»")
                esperar(500)
            } else fallidas -= actual
        }
        _estado.value = EstadoMusica()
    }

    /** Plays one file to its end, or until it's skipped or the music is turned off (fading out first). */
    private fun tocarArchivo(archivo: File) {
        val (bruto, flujo) = abrirPcm(archivo)
        val origen = bruto.format
        val pcm = flujo.format
        val canales = pcm.channels
        val frecuencia = pcm.sampleRate
        val linea: SourceDataLine = AudioSystem.getSourceDataLine(pcm)
        try {
            linea.open(pcm, (frecuencia * canales * 2 / 4).toInt() / (canales * 2) * (canales * 2))  // ~250 ms
            linea.start()
            println("[musica] suena ${archivo.name} (${origen.encoding}, ${frecuencia.toInt()} Hz)")
            val buf = ByteArray(TROZO)
            val pasoPorTrozo = TROZO / (frecuencia * canales * 2) / FUNDIDO_S
            var ganancia = 0.0
            while (true) {
                if (cerrado) break
                val quiere = objetivo()
                val salir = saltarA != null || !activa
                val meta = if (salir) 0.0 else quiere
                _estado.value = EstadoMusica(archivo.name, sonando = meta > 0.0, pausada = pausada)
                if (ganancia <= 0.0 && meta <= 0.0) {
                    if (salir) break
                    // Paused, hidden or a silent screen: hold the place without using the sound card
                    linea.stop()
                    while (objetivo() <= 0.0 && saltarA == null && activa && !cerrado) esperar(500)
                    linea.start()
                    continue
                }
                val leidos = flujo.read(buf, 0, buf.size)
                if (leidos <= 0) break
                val nueva = if (abs(meta - ganancia) <= pasoPorTrozo) meta else ganancia + if (meta > ganancia) pasoPorTrozo else -pasoPorTrozo
                aplicar(buf, leidos, curva(ganancia), curva(nueva))
                ganancia = nueva
                linea.write(buf, 0, leidos - leidos % 2)
            }
            if (!cerrado && saltarA == null && activa) linea.drain()
        } finally {
            runCatching { linea.stop(); linea.close() }
            runCatching { flujo.close(); bruto.close() }
        }
    }

    /** Loudness feels logarithmic: the slider's half sounds like half. */
    private fun curva(v: Double) = v * v

    /** 16-bit little-endian samples times a gain going from [de] to [a] across the chunk (no clicks). */
    private fun aplicar(buf: ByteArray, n: Int, de: Double, a: Double) {
        val muestras = n / 2
        if (muestras == 0) return
        for (i in 0 until muestras) {
            val g = de + (a - de) * i / muestras
            val j = i * 2
            val s = ((buf[j + 1].toInt() shl 8) or (buf[j].toInt() and 0xFF)).toShort().toInt()
            val r = (s * g).toInt().coerceIn(-32768, 32767)
            buf[j] = r.toByte()
            buf[j + 1] = (r shr 8).toByte()
        }
    }
}
