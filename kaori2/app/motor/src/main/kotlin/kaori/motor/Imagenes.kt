package kaori.motor

import kotlinx.coroutines.runBlocking
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors

/** An image as the site sent it. */
class Imagen(val bytes: ByteArray, val tipo: String?)

/**
 * The pictures (covers and pages) for the screens, as Suwayomi gives them on the PC: a tiny web server inside the
 * app, only on this phone (127.0.0.1) and only for whoever knows its key, which fetches each picture through its
 * source (its headers, cookies and Cloudflare pass). So the screens load them like any address, with no change.
 * The port and key are kept, so what Coil saved on disk is still found the next time.
 */
internal class Imagenes(
    puerto: Int,
    val clave: String,
    private val darPortada: suspend (mangaId: Int) -> Imagen,
    private val darPagina: suspend (capituloId: Int, indice: Int) -> Imagen,
) {
    private val socket = runCatching { ServerSocket(puerto, 50, InetAddress.getByName("127.0.0.1")) }
        .getOrElse { ServerSocket(0, 50, InetAddress.getByName("127.0.0.1")) }
    val puerto: Int get() = socket.localPort
    val base = "http://127.0.0.1:${socket.localPort}/$clave"
    private val hilos = Executors.newFixedThreadPool(6) { r -> Thread(r, "kaori-imagenes").apply { isDaemon = true } }

    init {
        Thread({
            while (!socket.isClosed) {
                val cliente = runCatching { socket.accept() }.getOrNull() ?: continue
                hilos.execute { runCatching { atender(cliente) } }
            }
        }, "kaori-imagenes-puerta").apply { isDaemon = true }.start()
    }

    fun portada(mangaId: Int, version: String?) = "$base/portada/$mangaId" + (version?.let { "?v=$it" } ?: "")
    fun pagina(capituloId: Int, indice: Int) = "$base/pagina/$capituloId/$indice"

    private fun atender(cliente: Socket) = cliente.use { s ->
        s.soTimeout = 30_000
        val entrada = BufferedInputStream(s.getInputStream())
        val linea = leerLinea(entrada) ?: return
        while (true) { val h = leerLinea(entrada) ?: break; if (h.isEmpty()) break }
        val partes = linea.split(' ')
        val ruta = partes.getOrNull(1)?.substringBefore('?').orEmpty().trim('/').split('/')
        val salida = BufferedOutputStream(s.getOutputStream())
        val respuesta = runCatching<Imagen?> {
            if (partes.firstOrNull() != "GET" || ruta.firstOrNull() != clave) return@runCatching null
            runBlocking<Imagen?> {
                when (ruta.getOrNull(1)) {
                    "portada" -> ruta.getOrNull(2)?.toIntOrNull()?.let { darPortada(it) }
                    "pagina" -> {
                        val c = ruta.getOrNull(2)?.toIntOrNull()
                        val i = ruta.getOrNull(3)?.toIntOrNull()
                        if (c != null && i != null) darPagina(c, i) else null
                    }
                    else -> null
                }
            }
        }
        val img = respuesta.getOrNull()
        if (img == null) {
            val error = respuesta.exceptionOrNull()
            val (codigo, texto) = if (error == null) "404 Not Found" to "no existe" else "502 Bad Gateway" to (error.message ?: error.toString())
            val cuerpo = texto.toByteArray()
            salida.write("HTTP/1.1 $codigo\r\nContent-Type: text/plain; charset=utf-8\r\nContent-Length: ${cuerpo.size}\r\nConnection: close\r\n\r\n".toByteArray())
            salida.write(cuerpo)
        } else {
            salida.write(
                ("HTTP/1.1 200 OK\r\nContent-Type: ${img.tipo ?: tipoDe(img.bytes)}\r\nContent-Length: ${img.bytes.size}\r\n" +
                    "Cache-Control: max-age=604800\r\nConnection: close\r\n\r\n").toByteArray(),
            )
            salida.write(img.bytes)
        }
        salida.flush()
    }

    private fun leerLinea(e: BufferedInputStream): String? {
        val b = StringBuilder()
        while (true) {
            val c = e.read()
            if (c < 0) return if (b.isEmpty()) null else b.toString()
            if (c == '\n'.code) return b.toString().trimEnd('\r')
            b.append(c.toChar())
            if (b.length > 8192) return null
        }
    }

    private fun tipoDe(b: ByteArray): String = when {
        b.size > 3 && b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte() -> "image/jpeg"
        b.size > 8 && b[0] == 0x89.toByte() && b[1] == 'P'.code.toByte() -> "image/png"
        b.size > 12 && String(b, 8, 4, Charsets.US_ASCII) == "WEBP" -> "image/webp"
        b.size > 3 && String(b, 0, 3, Charsets.US_ASCII) == "GIF" -> "image/gif"
        else -> "application/octet-stream"
    }
}
