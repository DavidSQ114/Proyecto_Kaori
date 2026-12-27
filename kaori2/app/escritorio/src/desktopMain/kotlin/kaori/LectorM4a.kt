package kaori

import net.sourceforge.jaad.SampleBuffer
import net.sourceforge.jaad.aac.Decoder
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioInputStream
import javax.sound.sampled.AudioSystem

/**
 * Fragmented M4A ("DASH", as YouTube's audio comes: `ftyp dash`, the frames in `moof` + `mdat` pieces instead of the
 * `moov` tables) decoded to 16-bit PCM. JAAD's own reader only follows the `moov` tables, which are empty here; this
 * finds the frames itself and hands them to JAAD's AAC decoder. Null if the file isn't a fragmented M4A.
 */
internal fun abrirM4aFragmentado(archivo: File): AudioInputStream? {
    val indice = IndiceM4a.leer(archivo) ?: return null
    if (!indice.fragmentado || indice.tamanos.isEmpty()) return null
    return FlujoM4a(archivo, indice).abrir()
}

/** Where the AAC frames of the first audio track are, and its decoder setup (AudioSpecificConfig). */
internal class IndiceM4a(val configuracion: ByteArray, val fragmentado: Boolean, val posiciones: LongArray, val tamanos: IntArray) {
    companion object {
        fun leer(archivo: File): IndiceM4a? = RandomAccessFile(archivo, "r").use { f ->
            var asc: ByteArray? = null
            var fragmentado = false
            var tamanoPorDefecto = 0
            val posiciones = ArrayList<Long>()
            val tamanos = ArrayList<Int>()
            var tamanoFragmento = 0  // the current `traf`'s default sample size
            var siguienteDato = 0L   // where a `trun` without a data offset starts

            // Walks the boxes in [desde, hasta); `moof` is where the current fragment starts (offsets count from it)
            fun recorrer(desde: Long, hasta: Long, moof: Long) {
                var p = desde
                while (p + 8 <= hasta) {
                    f.seek(p)
                    var tam = f.readInt().toLong() and 0xFFFFFFFFL
                    val tipo = ByteArray(4).also { f.readFully(it) }.toString(Charsets.ISO_8859_1)
                    var cabecera = 8L
                    if (tam == 1L) { tam = f.readLong(); cabecera = 16 } else if (tam == 0L) tam = hasta - p
                    if (tam < cabecera || p + tam > hasta) break
                    val dentro = p + cabecera
                    val fin = p + tam
                    when (tipo) {
                        "moov", "trak", "mdia", "minf", "stbl", "traf" -> recorrer(dentro, fin, moof)
                        "mvex" -> { fragmentado = true; recorrer(dentro, fin, moof) }
                        "moof" -> recorrer(dentro, fin, p)
                        "trex" -> { f.seek(dentro + 4 + 12); tamanoPorDefecto = f.readInt() }
                        "stsd" -> if (asc == null) recorrer(dentro + 8, fin, moof)  // version/flags + entry count
                        // AudioSampleEntry: 28 bytes of fields, then its boxes (esds)
                        "mp4a" -> if (asc == null) recorrer(dentro + 28, fin, moof)
                        "esds" -> if (asc == null) asc = leerEsds(f, dentro + 4, fin)
                        "tfhd" -> {
                            f.seek(dentro)
                            val banderas = f.readInt() and 0xFFFFFF
                            f.readInt()  // track id: DASH audio has one track
                            if (banderas and 0x01 != 0) f.readLong()
                            if (banderas and 0x02 != 0) f.readInt()
                            if (banderas and 0x08 != 0) f.readInt()
                            if (banderas and 0x10 != 0) tamanoFragmento = f.readInt()
                        }
                        "trun" -> {
                            f.seek(dentro)
                            val banderas = f.readInt() and 0xFFFFFF
                            val cuantas = f.readInt()
                            var pos = if (banderas and 0x01 != 0) moof + f.readInt() else siguienteDato
                            if (banderas and 0x04 != 0) f.readInt()
                            repeat(cuantas) {
                                if (banderas and 0x100 != 0) f.readInt()
                                val t = if (banderas and 0x200 != 0) f.readInt() else tamanoFragmento.takeIf { it > 0 } ?: tamanoPorDefecto
                                if (banderas and 0x400 != 0) f.readInt()
                                if (banderas and 0x800 != 0) f.readInt()
                                posiciones += pos; tamanos += t; pos += t
                            }
                            siguienteDato = pos
                        }
                    }
                    if (tipo == "traf") tamanoFragmento = 0
                    p = fin
                }
            }
            recorrer(0, f.length(), 0)
            asc?.let { IndiceM4a(it, fragmentado, posiciones.toLongArray(), tamanos.toIntArray()) }
        }

        /** The DecoderSpecificInfo (tag 5) inside the ES descriptor (tag 3) › DecoderConfig (tag 4). */
        private fun leerEsds(f: RandomAccessFile, desde: Long, hasta: Long): ByteArray? {
            f.seek(desde)
            fun longitud(): Int { var n = 0; repeat(4) { val b = f.readUnsignedByte(); n = (n shl 7) or (b and 0x7F); if (b and 0x80 == 0) return n }; return n }
            while (f.filePointer < hasta) {
                val etiqueta = f.readUnsignedByte()
                val largo = longitud()
                when (etiqueta) {
                    3 -> {
                        f.readUnsignedShort()
                        val banderas = f.readUnsignedByte()
                        if (banderas and 0x80 != 0) f.readUnsignedShort()
                        if (banderas and 0x40 != 0) f.skipBytes(f.readUnsignedByte())
                        if (banderas and 0x20 != 0) f.readUnsignedShort()
                    }
                    4 -> f.skipBytes(13)
                    5 -> return ByteArray(largo).also { f.readFully(it) }
                    else -> f.skipBytes(largo)
                }
            }
            return null
        }
    }
}

/** Decodes frame after frame as it's read (a 45 MB file isn't held decoded: ~10 MB a minute of PCM). */
private class FlujoM4a(archivo: File, private val indice: IndiceM4a) : InputStream() {
    private val f = RandomAccessFile(archivo, "r")
    private val decodificador = Decoder.create(indice.configuracion)
    private val muestras = SampleBuffer().apply { setBigEndian(false) }
    private var siguiente = 0
    private var actual = ByteArray(0)
    private var leido = 0

    fun abrir(): AudioInputStream {
        if (!rellenar()) throw IOException("el M4A no tiene audio que se pueda decodificar")
        if (muestras.bitsPerSample != 16) throw IOException("el decodificador AAC dio ${muestras.bitsPerSample} bits")
        val formato = AudioFormat(muestras.sampleRate.toFloat(), 16, muestras.channels, true, false)
        return AudioInputStream(this, formato, AudioSystem.NOT_SPECIFIED.toLong())
    }

    /** Decodes the next frame that gives sound; false at the end. A damaged frame is skipped, not the whole song. */
    private fun rellenar(): Boolean {
        while (siguiente < indice.tamanos.size) {
            val i = siguiente++
            val trama = ByteArray(indice.tamanos[i])
            f.seek(indice.posiciones[i]); f.readFully(trama)
            if (runCatching { decodificador.decodeFrame(trama, muestras) }.isFailure) continue
            actual = muestras.data ?: continue
            leido = 0
            if (actual.isNotEmpty()) return true
        }
        return false
    }

    override fun read(): Int {
        val uno = ByteArray(1)
        return if (read(uno, 0, 1) == 1) uno[0].toInt() and 0xFF else -1
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        if (leido >= actual.size && !rellenar()) return -1
        val n = minOf(len, actual.size - leido)
        System.arraycopy(actual, leido, b, off, n)
        leido += n
        return n
    }

    override fun available() = actual.size - leido

    override fun close() = f.close()
}
