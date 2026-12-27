package kaori.ui.lector

import androidx.compose.ui.graphics.ImageBitmap

/** A page ready to draw: strips of at most [ALTO_TIRA] px (a webtoon page can be 800×15000 px, more than a
 *  graphics card draws in one piece), decoded at the width it's shown. */
class PaginaDecodificada(val tiras: List<ImageBitmap>, val ancho: Int, val alto: Int, val anchoOriginal: Int, val altoOriginal: Int) {
    val bytes: Long get() = ancho.toLong() * alto * 4
}

const val ALTO_TIRA = 4096

/** Decodes [datos] at [ancho] px wide at most (never wider than the original). Off the interface thread. */
expect suspend fun decodificarPagina(datos: ByteArray, ancho: Int): PaginaDecodificada

/** Encodes a cut-out as JPEG (Galería). */
expect fun codificarJpeg(imagen: ImageBitmap, calidad: Int = 92): ByteArray

/** A page's width / height read from its header alone (no decoding), or null if it can't be read. */
expect fun medirPagina(datos: ByteArray): Float?
