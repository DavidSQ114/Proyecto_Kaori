package kaori.nucleo

import kaori.nucleo.lecturas.EntradaHistorial
import kaori.nucleo.lecturas.Historial
import kaori.nucleo.lecturas.LecturaServidor
import kaori.nucleo.red.Reloj
import kotlinx.coroutines.test.runTest
import kaori.nucleo.lecturas.dondeSeguir
import kaori.nucleo.modelos.Capitulo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DondeSeguirTest {
    private fun cap(n: Int, leido: Boolean = false, pagina: Int = 0, leidoEn: Long = 0) =
        Capitulo(id = n, orden = n, numero = n.toDouble(), nombre = "Capítulo $n", leido = leido, ultimaPaginaLeida = pagina,
            leidoEnServidor = leidoEn.toString())

    @Test fun loLeidoEnOtroDispositivoDespuesGanaAKaori() {
        // Kaori left chapter 1 on page 2 at t=1000; the phone read chapter 1 up to page 12 (index 11) at t=2000
        val caps = listOf(cap(1, pagina = 11, leidoEn = 2000), cap(2), cap(3))
        val s = dondeSeguir(caps, EntradaHistorial(1, capituloId = 1, pagina = 2, leidoEn = 1000.0), caps[0])!!
        assertEquals(1, s.capitulo.id); assertEquals(11, s.pagina); assertTrue(s.conProgreso)
    }

    @Test fun unCapituloTerminadoFueraLlevaAlSiguiente() {
        val caps = listOf(cap(1, leido = true, leidoEn = 3000), cap(2, leido = true, pagina = 20, leidoEn = 4000), cap(3))
        val s = dondeSeguir(caps, null, caps[2])!!
        assertEquals(3, s.capitulo.id); assertEquals(0, s.pagina)
    }

    @Test fun loDeKaoriGanaSiEsMasReciente() {
        // With «Progreso en el servidor» Kaori itself writes there a moment before saving Tus Lecturas
        val caps = listOf(cap(1, leido = true, leidoEn = 1000), cap(2, pagina = 4, leidoEn = 5002), cap(3))
        val s = dondeSeguir(caps, EntradaHistorial(1, capituloId = 2, pagina = 7, leidoEn = 5000.0), caps[1])!!
        assertEquals(2, s.capitulo.id); assertEquals(6, s.pagina)
    }

    @Test fun sinNadaLeidoSeEmpiezaPorElPrimero() {
        val caps = listOf(cap(2), cap(1), cap(3))
        val s = dondeSeguir(caps, null, caps[1])!!
        assertEquals(1, s.capitulo.id); assertFalse(s.conProgreso)
    }

    private class RelojFijo(var ms: Long) : Reloj {
        override fun monotonicoMs() = ms
        override fun epochMs() = ms
    }

    private fun leida(manga: Int, cap: Int, pagina: Int, en: Long, leido: Boolean = false) =
        LecturaServidor(manga, "Serie $manga", "/api/v1/manga/$manga/thumbnail", cap, "Capítulo $cap", pagina, 22, leido, en)

    @Test fun loLeidoEnElServidorEntraEnTusLecturas() = runTest {
        val reloj = RelojFijo(10_000_000)  // 10 000 s
        val h = Historial(null, this, reloj)
        h.registrar(1, "Serie 1", null, 1, "Capítulo 1", 2, 22, capitulosDeLaSerie = 167)  // Kaori: page 2 at 10 000 s
        reloj.ms += 200_000  // later, back on the PC
        val cambios = h.traerDelServidor(listOf(
            leida(1, 1, 11, en = 10_100),           // the phone, later: page 12
            leida(2, 7, 0, en = 9_000, leido = true),  // a series only read on the phone, finished
            leida(3, 4, 5, en = 99_999),            // a clock ahead of this PC's: ignored
        ))
        assertEquals(2, cambios)
        assertEquals(12, h.de(1)!!.pagina); assertEquals(10_100.0, h.de(1)!!.leidoEn)
        assertEquals(167, h.de(1)!!.capitulosConocidos)  // what Kaori knew stays
        assertEquals(22, h.de(2)!!.pagina); assertEquals("Serie 2", h.de(2)!!.titulo)
        assertEquals(null, h.de(3))
        assertEquals(listOf(1, 2), h.entradas().map { it.mangaId })
    }

    @Test fun loQueKaoriMismoEscribioEnElServidorNoCambiaNada() = runTest {
        val reloj = RelojFijo(10_000_000)
        val h = Historial(null, this, reloj)
        h.registrar(1, "Serie 1", null, 1, "Capítulo 1", 5, 22, capitulosDeLaSerie = 0)
        assertEquals(0, h.traerDelServidor(listOf(leida(1, 1, 4, en = 10_002))))
        assertEquals(5, h.de(1)!!.pagina)
    }

    @Test fun unaPortadaSinDireccionCompletaSeRepara() = runTest {
        val reloj = RelojFijo(10_000_000)
        val h = Historial(null, this, reloj)
        h.registrar(1, "Serie 1", "/api/v1/manga/1/thumbnail", 1, "Capítulo 1", 5, 22, capitulosDeLaSerie = 0)
        val buena = leida(1, 1, 4, en = 9_000).copy(portada = "http://127.0.0.1:4567/api/v1/manga/1/thumbnail")
        assertEquals(1, h.traerDelServidor(listOf(buena)))
        assertEquals("http://127.0.0.1:4567/api/v1/manga/1/thumbnail", h.de(1)!!.portada)
        assertEquals(5, h.de(1)!!.pagina)  // the reading itself stays
    }
}

