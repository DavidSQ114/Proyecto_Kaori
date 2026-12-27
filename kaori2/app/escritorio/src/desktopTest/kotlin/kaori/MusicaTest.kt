package kaori

import java.io.ByteArrayInputStream
import java.io.File
import java.util.ServiceLoader
import javax.sound.sampled.AudioFileFormat
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioInputStream
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.spi.AudioFileReader
import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertTrue

/** The background music's formats: decoded without playing anything (no sound card needed). */
class MusicaTest {
    private fun bytesDecodificados(f: File, cuantos: Int = 200_000): Int {
        val (bruto, pcm) = abrirPcm(f)
        try {
            val buf = ByteArray(8192)
            var total = 0
            var distintos = 0
            while (total < cuantos) {
                val n = pcm.read(buf)
                if (n <= 0) break
                total += n
                if (distintos == 0) distintos += (0 until n).count { buf[it] != 0.toByte() }
            }
            assertTrue(distintos > 0, "${f.name}: solo silencio")
            assertTrue(pcm.format.encoding == AudioFormat.Encoding.PCM_SIGNED && pcm.format.sampleSizeInBits == 16)
            return total
        } finally { pcm.close(); bruto.close() }
    }

    @Test
    fun losPluginsDeMp3OggYFlacEstanCargados() {
        val lectores = ServiceLoader.load(AudioFileReader::class.java).map { it.javaClass.name }
        println("[musica] lectores: $lectores")
        assertTrue(lectores.any { "mpeg" in it.lowercase() }, "falta MP3")
        assertTrue(lectores.any { "vorbis" in it.lowercase() }, "falta OGG")
        assertTrue(lectores.any { "flac" in it.lowercase() }, "falta FLAC")
    }

    @Test
    fun decodificaWav() {
        val frecuencia = 44100f
        val formato = AudioFormat(frecuencia, 16, 2, true, false)
        val muestras = ByteArray(44100 * 4)
        for (i in 0 until 44100) {
            val v = (sin(2 * PI * 440 * i / frecuencia) * 8000).toInt()
            for (c in 0..1) { muestras[i * 4 + c * 2] = v.toByte(); muestras[i * 4 + c * 2 + 1] = (v shr 8).toByte() }
        }
        val f = File.createTempFile("tono", ".wav").apply { deleteOnExit() }
        AudioSystem.write(AudioInputStream(ByteArrayInputStream(muestras), formato, 44100), AudioFileFormat.Type.WAVE, f)
        assertTrue(bytesDecodificados(f) > 100_000)
    }

    /** With a real MP3 of the PC's (-Dkaori.mp3Prueba=<file>), when there's one. */
    @Test
    fun decodificaMp3SiHayUno() {
        val ruta = System.getProperty("kaori.mp3Prueba") ?: System.getenv("KAORI_MP3_PRUEBA") ?: return
        val f = File(ruta).takeIf { it.isFile } ?: return
        val n = bytesDecodificados(f)
        println("[musica] ${f.name}: $n bytes decodificados")
        assertTrue(n >= 200_000)
    }

    /** Real M4As (env KAORI_M4A_PRUEBA, separated by ";"), decoded to the end: sound, not silence, and no frame lost. */
    @Test
    fun decodificaM4aSiHayUno() {
        val rutas = System.getenv("KAORI_M4A_PRUEBA") ?: return
        for (f in rutas.split(';').map(::File).filter { it.isFile }) {
            val formato = abrirPcm(f).let { (b, p) -> p.format.also { b.close() } }
            val n = bytesDecodificados(f, Int.MAX_VALUE)
            println("[musica] ${f.name}: formato real ${formatoReal(f)}, $formato, ${n / formato.frameSize / formato.sampleRate.toInt()} s")
            assertTrue(n >= 2_000_000)
        }
    }

    /** The player itself on the sound card, almost silent (only with KAORI_PROBAR_SONIDO=1: it needs a sound card). */
    @Test
    fun suenaYCambiaDePista() {
        if (System.getenv("KAORI_PROBAR_SONIDO") != "1") return
        val dir = kotlin.io.path.createTempDirectory("musica").toFile()
        for (nombre in listOf("a.wav", "b.wav")) {
            val formato = AudioFormat(44100f, 16, 2, true, false)
            val muestras = ByteArray(44100 * 4 * 3)
            for (i in 0 until 44100 * 3) {
                val v = (sin(2 * PI * 330 * i / 44100f) * 6000).toInt()
                for (c in 0..1) { muestras[i * 4 + c * 2] = v.toByte(); muestras[i * 4 + c * 2 + 1] = (v shr 8).toByte() }
            }
            AudioSystem.write(AudioInputStream(ByteArrayInputStream(muestras), formato, 44100L * 3), AudioFileFormat.Type.WAVE, File(dir, nombre))
        }
        val r = ReproductorMusica(dir)
        r.configurar(true, 0.02, false)
        Thread.sleep(1500)
        println("[musica] ${r.estado.value}")
        assertTrue(r.estado.value.sonando && r.estado.value.pista == "a.wav")
        r.siguiente()
        Thread.sleep(2000)
        println("[musica] ${r.estado.value}")
        assertTrue(r.estado.value.pista == "b.wav")
        r.alternarPausa()
        Thread.sleep(1500)
        assertTrue(!r.estado.value.sonando && r.estado.value.pausada)
        r.cerrar()
        dir.deleteRecursively()
    }

    /** A file is known by its bytes, not its name: an M4A renamed to .mp3 ("ftyp dash", as YouTube's) plays; a WEBM doesn't. */
    @Test
    fun reconoceUnM4aDisfrazado() {
        val f = File.createTempFile("disfrazado", ".mp3").apply { deleteOnExit() }
        f.writeBytes(byteArrayOf(0, 0, 0, 0x18) + "ftypdash".toByteArray() + ByteArray(64))
        assertTrue(formatoReal(f) == "m4a")
        assertTrue(problemaDe(f) == null)  // an M4A plays now, whatever its name
        val webm = File.createTempFile("disfrazado", ".mp3").apply { deleteOnExit() }
        webm.writeBytes(byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte()) + ByteArray(64))
        assertTrue(problemaDe(webm)?.contains("WEBM (Opus) aunque se llame .mp3") == true)
        val wav = File.createTempFile("tono", ".wav").apply { deleteOnExit() }
        AudioSystem.write(AudioInputStream(ByteArrayInputStream(ByteArray(4000)), AudioFormat(8000f, 16, 1, true, false), 2000),
            AudioFileFormat.Type.WAVE, wav)
        assertTrue(problemaDe(wav) == null)
    }
}
