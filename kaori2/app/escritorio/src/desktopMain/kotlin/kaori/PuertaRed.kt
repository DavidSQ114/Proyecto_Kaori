package kaori

import kaori.app.AccesoRed
import java.io.BufferedInputStream
import java.io.InputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.Base64

/**
 * Kaori 2's door for the user's network: on [puerto] (all the PC's addresses) it asks the browser for a user and
 * password (HTTP Basic) and, once given, passes the connection through to the server on this PC ([destino], which
 * stays on 127.0.0.1). Only devices of a private network (192.168.x, 10.x, 172.16-31.x) are let in. Each connection
 * is checked on its first request; the browser sends the password again on every new one. Bytes are passed as they
 * come, so the web interface's live updates (WebSocket) go through too.
 */
class PuertaRed(private val destino: Int, override val puerto: Int, private val webEncendida: () -> Boolean) : AccesoRed {
    @Volatile private var servidor: ServerSocket? = null
    @Volatile private var usuario = ""
    @Volatile private var huella = ""

    override val abierta: Boolean get() = servidor?.isClosed == false
    override val webPreparada: Boolean get() = webEncendida()

    @Synchronized
    override fun aplicar(abrir: Boolean, usuario: String, huella: String): String? {
        if (!abrir) { cerrar(); return null }
        if (usuario.isBlank() || huella.isBlank()) return "Pon un usuario y una contraseña"
        this.usuario = usuario; this.huella = huella
        if (abierta) return null
        return try {
            val s = ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(puerto)) }
            servidor = s
            Thread({ aceptar(s) }, "puerta-red").apply { isDaemon = true }.start()
            println("[red] abierta en el puerto $puerto: ${direcciones()}")
            null
        } catch (e: Exception) {
            "No se pudo abrir el puerto $puerto (${e.message}); ¿otro programa lo usa?"
        }
    }

    @Synchronized
    fun cerrar() {
        servidor?.let { runCatching { it.close() }; println("[red] cerrada") }
        servidor = null
    }

    override fun direcciones(): List<String> = runCatching {
        NetworkInterface.networkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && !it.isVirtual && !VIRTUALES.containsMatchIn(it.displayName + " " + it.name) }
            .flatMap { i -> i.inetAddresses().toList().filterIsInstance<Inet4Address>().filter { it.isSiteLocalAddress }.map { i to it } }
            // Wi-Fi and cable first, the usual home ranges first
            .sortedBy { (_, a) -> if (a.hostAddress.startsWith("192.168.")) 0 else 1 }
            .map { (_, a) -> "http://${a.hostAddress}:$puerto" }
            .distinct()
    }.getOrDefault(emptyList())

    private fun aceptar(s: ServerSocket) {
        while (!s.isClosed) {
            val c = runCatching { s.accept() }.getOrNull() ?: break
            Thread({ runCatching { atender(c) } }, "puerta-red-conexion").apply { isDaemon = true }.start()
        }
    }

    private fun atender(c: Socket) = c.use {
        val desde = c.inetAddress
        if (!(desde.isSiteLocalAddress || desde.isLoopbackAddress || desde.isLinkLocalAddress)) return
        c.soTimeout = 30_000
        val entrada = BufferedInputStream(c.getInputStream())
        val cabecera = leerCabecera(entrada) ?: return
        val salida = c.getOutputStream()
        if (!autorizada(String(cabecera, Charsets.ISO_8859_1))) {
            val cuerpo = "Kaori 2: hace falta el usuario y la contraseña que pusiste en Apariencia › Acceso desde tu red.".toByteArray()
            salida.write(("HTTP/1.1 401 Unauthorized\r\nWWW-Authenticate: Basic realm=\"Kaori 2\", charset=\"UTF-8\"\r\n" +
                "Content-Type: text/plain; charset=utf-8\r\nContent-Length: ${cuerpo.size}\r\nConnection: close\r\n\r\n").toByteArray())
            salida.write(cuerpo); salida.flush()
            return
        }
        Socket("127.0.0.1", destino).use { arriba ->
            c.soTimeout = 0
            val haciaArriba = arriba.getOutputStream()
            haciaArriba.write(cabecera); haciaArriba.flush()
            val subida = Thread({
                runCatching { entrada.copyTo(haciaArriba) }
                runCatching { arriba.shutdownOutput() }
            }, "puerta-red-subida").apply { isDaemon = true; start() }
            runCatching { arriba.getInputStream().copyTo(salida) }
            runCatching { c.shutdownOutput() }
            subida.join(2_000)
        }
    }

    private fun autorizada(cabecera: String): Boolean {
        val valor = cabecera.lineSequence().firstOrNull { it.startsWith("Authorization:", ignoreCase = true) }
            ?.substringAfter(':')?.trim() ?: return false
        if (!valor.startsWith("Basic ", ignoreCase = true)) return false
        val texto = runCatching { String(Base64.getDecoder().decode(valor.substring(6).trim()), Charsets.UTF_8) }.getOrNull() ?: return false
        val u = texto.substringBefore(':'); val clave = texto.substringAfter(':', "")
        if (u != usuario) return false
        return MessageDigest.isEqual(AccesoRed.huella(u, clave).toByteArray(), huella.toByteArray())
    }

    companion object {
        private val VIRTUALES = Regex("virtual|vethernet|hyper-v|vmware|vbox|bluetooth|wsl|tap-|tunnel|loopback", RegexOption.IGNORE_CASE)

        /** The request's head (up to the blank line), at most 64 KB; null if the connection ends first. */
        fun leerCabecera(entrada: InputStream): ByteArray? {
            val b = java.io.ByteArrayOutputStream()
            var fin = 0
            while (b.size() < 65_536) {
                val x = entrada.read()
                if (x < 0) return null
                b.write(x)
                fin = when {
                    x == '\r'.code && (fin == 0 || fin == 2) -> fin + 1
                    x == '\n'.code && (fin == 1 || fin == 3) -> fin + 1
                    else -> 0
                }
                if (fin == 4) return b.toByteArray()
            }
            return null
        }
    }
}
