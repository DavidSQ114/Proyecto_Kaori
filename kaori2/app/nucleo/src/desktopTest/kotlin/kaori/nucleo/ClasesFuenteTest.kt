package kaori.nucleo

import kaori.nucleo.filtros.Adulto
import kaori.nucleo.filtros.ClaseFuente
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The user's source classes (Explorar) and series marks over Kaori's own +18 guess. */
class ClasesFuenteTest {
    private val adultos = listOf("Adulto", "Smut")

    @Test
    fun clasesPorDefecto() {
        for (n in listOf("EternalMangas", "Ikigai Mangas", "Olympus Scanlation", "Ragna Scans", "RavenManga", "Webtoons.com"))
            assertEquals(ClaseFuente.GENERAL, Adulto.clasePorDefecto(n), n)
        for (n in listOf("3Hentai", "NHentai.to", "Manhwa18.cc", "ManhwaClub.net", "WebtoonScan"))
            assertEquals(ClaseFuente.ADULTA, Adulto.clasePorDefecto(n), n)
        for (n in listOf("ZonaTMO.org (unoriginal)", "LeerManhwas", "ManhwaWeb", "DragonTranslation.org", "AKAYA", "Aedex"))
            assertEquals(ClaseFuente.MIXTA, Adulto.clasePorDefecto(n), n)
    }

    @Test
    fun laFuenteDecideAntesQueLosGeneros() {
        val a = Adulto(null)
        // A general source's series stay general even with an adult-looking genre; an adult-only one's are adult
        assertFalse(a.esAdulto("Una serie", adultos, "Ikigai Mangas"))
        assertTrue(a.esAdulto("Otra serie", listOf("Romance"), "3Hentai"))
        // Mixed: one by one
        assertTrue(a.esAdulto("Serie madura", adultos, "LeerManhwas"))
        assertFalse(a.esAdulto("Serie tranquila", listOf("Acción"), "LeerManhwas"))
    }

    @Test
    fun laEleccionDelUsuarioCambiaLaClase() {
        val a = Adulto(null)
        val elegidas = mutableMapOf<String, ClaseFuente>()
        a.claseElegida = { elegidas[it] }
        elegidas[Adulto.claveFuente("LeerManhwas")] = ClaseFuente.GENERAL
        assertFalse(a.esAdulto("Serie madura", adultos, "LeerManhwas"))
        elegidas[Adulto.claveFuente("Ikigai Mangas")] = ClaseFuente.ADULTA
        assertTrue(a.esAdulto("Una serie", listOf("Acción"), "Ikigai Mangas"))
    }

    @Test
    fun laMarcaDeLaSerieGanaATodo() {
        val a = Adulto(null)
        val marcas = mutableMapOf<String, Boolean>()
        a.marcaDe = { marcas[it] }
        // Seen +18 once in a mixed source: remembered by title...
        assertTrue(a.esAdulto("¡Pequeña Acosadora!", adultos, "ZonaTMO.org (unoriginal)"))
        assertTrue(a.esAdulto("Pequeña acosadora", null, "ManhwaWeb"))
        // ...until the user marks it general (by title: every source, accents and case aside)
        marcas[Adulto.normalizar("Pequeña Acosadora")] = false
        assertFalse(a.esAdulto("¡Pequeña Acosadora!", adultos, "ZonaTMO.org (unoriginal)"))
        assertFalse(a.esAdulto("pequeña acosadora", null, "3Hentai"))
        // And a general source's series marked +18 is +18
        marcas[Adulto.normalizar("Serie de Ikigai")] = true
        assertTrue(a.esAdulto("Serie de Ikigai", listOf("Acción"), "Ikigai Mangas"))
    }

    @Test
    fun elTituloRecordadoSoloCuentaSinGeneros() {
        val a = Adulto(null)
        assertTrue(a.esAdulto("Conquistando la Academia", adultos, "DragonTranslation.org"))  // seen +18 once
        assertTrue(a.esAdulto("Conquistando la Academia", null, "ManhwaWeb"))                  // listed without genres
        assertFalse(a.esAdulto("Conquistando la Academia", listOf("Acción", "Artes Marciales"), "DragonTranslation.org"))
    }
}
