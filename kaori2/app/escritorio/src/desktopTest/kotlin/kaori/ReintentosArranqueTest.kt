package kaori

import kaori.app.conReintentos
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The sources and the library are asked again when the server is slow right after starting (Inicio without covers). */
class ReintentosArranqueTest {
    @Test
    fun repiteHastaQueResponde() = runTest {
        var llamadas = 0
        val ok = conReintentos("fuentes") { if (++llamadas < 3) error("Socket timeout has expired") }
        assertTrue(ok)
        assertEquals(3, llamadas)
        assertEquals(2_000L + 4_000L, currentTime)  // waited 2 s and 4 s
    }

    @Test
    fun seRindeTrasLosIntentos() = runTest {
        var llamadas = 0
        assertFalse(conReintentos("biblioteca", intentos = 4) { llamadas++; error("caído") })
        assertEquals(4, llamadas)
        assertEquals(2_000L + 4_000L + 8_000L, currentTime)
    }

    @Test
    fun siRespondeALaPrimeraNoEspera() = runTest {
        assertTrue(conReintentos("fuentes") {})
        assertEquals(0L, currentTime)
    }
}
