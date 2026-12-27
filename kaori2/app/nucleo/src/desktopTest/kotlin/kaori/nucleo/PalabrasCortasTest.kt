package kaori.nucleo

import kaori.nucleo.texto.coincidenciaFlexible
import kaori.nucleo.texto.consultasFlexibles
import kaori.nucleo.texto.consultasMasFlexibles
import kaori.nucleo.texto.sinPalabrasCortas
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** NHentai.to finds nothing when the query has a word of one or two letters («mo», «de»): Kaori retries without them. */
class PalabrasCortasTest {
    private val titulo = "(C101) [UGC (Sasaki Akira)] Shuumatsu mo Heijitsu mo Kita mama de Onegaishimasu! (Amagami)"

    @Test
    fun quitaLasPalabrasDeUnaODosLetras() {
        assertEquals("(C101) [UGC (Sasaki Akira)] Shuumatsu Heijitsu Kita mama Onegaishimasu! (Amagami)", sinPalabrasCortas(titulo))
        assertEquals("Shuumatsu Heijitsu", sinPalabrasCortas("Shuumatsu mo Heijitsu"))
        assertEquals("Vol 2 One Piece", sinPalabrasCortas("Vol 2 de One Piece"))  // numbers stay
    }

    @Test
    fun sinPalabrasCortasNoHayAlternativa() {
        assertNull(sinPalabrasCortas("Operación amor verdadero"))
        assertNull(sinPalabrasCortas("yo"))  // nothing would be left
        assertNull(sinPalabrasCortas(null))
    }

    @Test
    fun vaDespuesDeLasDeKaori1YFiltra() {
        val todas = consultasMasFlexibles(titulo)
        assertEquals(consultasFlexibles(titulo), todas.dropLast(1))
        assertEquals(sinPalabrasCortas(titulo) to true, todas.last())
        assertTrue(coincidenciaFlexible(titulo, titulo))
        assertTrue(!coincidenciaFlexible(titulo, "(C102) [UGC (Sasaki Akira)] Otra cosa (Amagami)"))
    }
}
