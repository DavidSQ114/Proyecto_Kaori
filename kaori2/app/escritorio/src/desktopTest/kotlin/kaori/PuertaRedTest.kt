package kaori

import kaori.app.AccesoRed
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URI
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PuertaRedTest {
    private fun libre() = ServerSocket(0).use { it.localPort }

    /** A stand-in for the server on this PC: answers every request with "hola". */
    private fun servidorFalso(): ServerSocket {
        val s = ServerSocket(0)
        Thread {
            while (!s.isClosed) {
                val c = runCatching { s.accept() }.getOrNull() ?: break
                Thread {
                    c.use {
                        PuertaRed.leerCabecera(c.getInputStream())
                        c.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 4\r\nConnection: close\r\n\r\nhola".toByteArray())
                    }
                }.start()
            }
        }.apply { isDaemon = true }.start()
        return s
    }

    private fun pedir(puerto: Int, credenciales: String?): Pair<Int, String> {
        val c = URI("http://127.0.0.1:$puerto/").toURL().openConnection() as HttpURLConnection
        credenciales?.let { c.setRequestProperty("Authorization", "Basic " + Base64.getEncoder().encodeToString(it.toByteArray())) }
        val codigo = c.responseCode
        val cuerpo = runCatching { (if (codigo < 400) c.inputStream else c.errorStream).readBytes().decodeToString() }.getOrDefault("")
        c.disconnect()
        return codigo to cuerpo
    }

    @Test
    fun pideContrasenaYDejaPasarConLaBuena() {
        val falso = servidorFalso()
        val puerto = libre()
        val puerta = PuertaRed(falso.localPort, puerto) { true }
        try {
            assertFalse(puerta.abierta)
            assertEquals(null, puerta.aplicar(true, "kaori", AccesoRed.huella("kaori", "secreta")))
            assertTrue(puerta.abierta)
            assertEquals(401, pedir(puerto, null).first)
            assertEquals(401, pedir(puerto, "kaori:otra").first)
            assertEquals(401, pedir(puerto, "otro:secreta").first)
            assertEquals(200 to "hola", pedir(puerto, "kaori:secreta"))
            // A new password replaces the old one without reopening
            puerta.aplicar(true, "kaori", AccesoRed.huella("kaori", "nueva"))
            assertEquals(401, pedir(puerto, "kaori:secreta").first)
            assertEquals(200, pedir(puerto, "kaori:nueva").first)
            puerta.aplicar(false, "", "")
            assertFalse(puerta.abierta)
        } finally {
            puerta.cerrar(); falso.close()
        }
    }

    @Test
    fun noAbreSinContrasena() {
        val puerta = PuertaRed(1, libre()) { true }
        assertTrue(puerta.aplicar(true, "kaori", "") != null)
        assertFalse(puerta.abierta)
    }

    @Test
    fun laHuellaNoEsLaContrasena() {
        val h = AccesoRed.huella("kaori", "secreta")
        assertEquals(64, h.length)
        assertFalse("secreta" in h)
        assertEquals(h, AccesoRed.huella("kaori", "secreta"))
    }
}
