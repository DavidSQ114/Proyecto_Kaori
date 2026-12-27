package kaori.nucleo

import kaori.nucleo.lecturas.EntradaHistorial
import kaori.nucleo.lecturas.Pasarela
import kaori.nucleo.lecturas.TipoPasarela
import kaori.nucleo.modelos.FechaSubida
import kaori.nucleo.modelos.Manga
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Descubrir's carousel: a mix (go on / pick up / discover) instead of always the library's first six. */
class PasarelaTest {
    private val ahora = 1_800_000_000.0
    private val dia = 86400.0

    private fun serie(id: Int, sinLeer: Int = 0, novedad: Double = 0.0) =
        Manga(id, "Serie $id", sinLeer = sinLeer, ultimoSubido = FechaSubida(((ahora - novedad * dia) * 1000).toLong().toString()))

    private fun leida(id: Int, haceDias: Double, nuevos: Int = 0) =
        EntradaHistorial(id, titulo = "Serie $id", leidoEn = ahora - haceDias * dia, capitulosNuevos = nuevos)

    // 1-6 being read with chapters to read; 7-9 read long ago; 10-12 never opened
    private val biblioteca = (1..6).map { serie(it, sinLeer = it, novedad = it.toDouble()) } +
        (7..9).map { serie(it) } + (10..12).map { serie(it) }
    private val historial = (1..6).map { leida(it, 2.0, nuevos = if (it == 1) 3 else 0) } + (7..9).map { leida(it, 45.0) }
    private val nuevas = (100..104).map { Manga(it, "Nueva $it") to "Popular en LeerManhwas" }

    @Test
    fun mezclaSeguirRetomarYDescubrir() {
        val e = Pasarela.elegir(biblioteca, historial, nuevas, emptySet(), ahora, 7)
        assertEquals(6, e.size)
        assertEquals(listOf(TipoPasarela.SEGUIR, TipoPasarela.RETOMAR, TipoPasarela.SEGUIR, TipoPasarela.DESCUBRIR, TipoPasarela.SEGUIR, TipoPasarela.RETOMAR),
            e.map { it.tipo })
        assertTrue(e.filter { it.tipo == TipoPasarela.SEGUIR }.all { it.manga.id in 1..6 })
        assertTrue(e.filter { it.tipo == TipoPasarela.RETOMAR }.all { it.manga.id in 7..12 })
        assertEquals("Popular en LeerManhwas", e.single { it.tipo == TipoPasarela.DESCUBRIR }.motivo)
        assertEquals(6, e.map { it.manga.id }.toSet().size)  // no series twice
    }

    @Test
    fun losMotivos() {
        assertEquals("3 capítulos nuevos", Pasarela.motivoSeguir(biblioteca[0], historial[0]))
        assertEquals("2 capítulos por leer", Pasarela.motivoSeguir(biblioteca[1], historial[1]))
        assertEquals("La tienes pendiente", Pasarela.motivoRetomar(null, ahora))
        assertEquals("No la abres desde hace un mes", Pasarela.motivoRetomar(leida(7, 45.0), ahora))
        assertEquals("No la abres desde hace 3 meses", Pasarela.motivoRetomar(leida(7, 95.0), ahora))
    }

    @Test
    fun loDeLaVezAnteriorNoSeRepiteSiHayOtras() {
        val primera = Pasarela.elegir(biblioteca, historial, nuevas, emptySet(), ahora, 1)
        val segunda = Pasarela.elegir(biblioteca, historial, nuevas, primera.map { it.manga.id }.toSet(), ahora, 2)
        val repetidas = primera.map { it.manga.id }.toSet() intersect segunda.map { it.manga.id }.toSet()
        // 6 to go on with (3 each time), 6 to pick up (2 each), 5 new (1 each): room for no repeats at all
        assertTrue(repetidas.isEmpty(), "repetidas: $repetidas")
    }

    @Test
    fun laMismaSemillaDaLoMismo() {
        assertEquals(Pasarela.elegir(biblioteca, historial, nuevas, emptySet(), ahora, 42), Pasarela.elegir(biblioteca, historial, nuevas, emptySet(), ahora, 42))
    }

    @Test
    fun loQueYaEstaEnLaBibliotecaNoSeDescubre() {
        val e = Pasarela.elegir(biblioteca, historial, listOf(Manga(500, "Serie 3") to "X", Manga(3, "Serie 3") to "X"), emptySet(), ahora, 3)
        assertFalse(e.any { it.tipo == TipoPasarela.DESCUBRIR })
        assertEquals(6, e.size)  // the library fills the place
    }

    @Test
    fun conPocaBibliotecaSaleLoQueHay() {
        val e = Pasarela.elegir(listOf(serie(1, sinLeer = 2)), listOf(leida(1, 1.0)), emptyList(), emptySet(), ahora, 5)
        assertEquals(listOf(1), e.map { it.manga.id })
        assertTrue(Pasarela.elegir(emptyList(), emptyList(), emptyList(), emptySet(), ahora, 5).isEmpty())
    }
}
