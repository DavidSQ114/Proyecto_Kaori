package kaori.nucleo.lecturas

import kaori.nucleo.modelos.Manga
import kotlin.random.Random

/** One series of Descubrir's carousel and why it is there («3 capítulos nuevos», «La tienes pendiente»…). */
data class ElegidaPasarela(val manga: Manga, val motivo: String, val tipo: TipoPasarela)

enum class TipoPasarela { SEGUIR, RETOMAR, DESCUBRIR }

/**
 * Descubrir's carousel (Kaori 2): a mix that changes each time Kaori opens instead of the library's first six.
 *  - 3 to go on with: series you're reading with chapters to read, the ones with the newest chapter first;
 *  - 2 to pick up again: library series never opened, or not opened for [DIAS_OLVIDADA] days, at random;
 *  - 1 to discover: a popular series of your most read sources that isn't in your library.
 * What the last session showed ([anteriores]) goes last, so it rarely repeats. The same [semilla] gives the same
 * choice (it doesn't jump while you browse). A short group is filled from the rest of the library.
 * What the user doesn't want to see (+18 hidden, BL/GL, series hidden by hand) is left out before calling this.
 */
object Pasarela {
    const val TOTAL = 6
    const val SEGUIR = 3
    const val RETOMAR = 2
    const val DIAS_OLVIDADA = 30
    /** To go on with: picked at random among the series with the newest chapters, not always the very first ones. */
    private const val POZO_SEGUIR = 12
    private const val POZO_DESCUBRIR = 24

    /** [nuevas]: candidates to discover, each with why it's there («Popular en LeerManhwas», «Novedad en ZonaTMO»). */
    fun elegir(
        biblioteca: List<Manga>,
        historial: List<EntradaHistorial>,
        nuevas: List<Pair<Manga, String>>,
        anteriores: Set<Int>,
        ahoraS: Double,
        semilla: Long,
    ): List<ElegidaPasarela> {
        val azar = Random(semilla)
        val leidas = historial.associateBy { it.mangaId }
        val usadas = HashSet<Int>()
        fun barajar(lista: List<Manga>): List<Manga> {
            val (vistas, sinVer) = lista.partition { it.id in anteriores }
            return sinVer.shuffled(azar) + vistas.shuffled(azar)
        }

        // To go on with
        val pozoSeguir = biblioteca.filter { it.sinLeer > 0 && it.id in leidas }.sortedByDescending { it.ultimaNovedad }
        val seguir = barajar(pozoSeguir.take(POZO_SEGUIR)).take(SEGUIR).sortedByDescending { it.ultimaNovedad }
            .map { ElegidaPasarela(it, motivoSeguir(it, leidas[it.id]), TipoPasarela.SEGUIR) }
        seguir.forEach { usadas += it.manga.id }

        // To pick up again
        val limite = ahoraS - DIAS_OLVIDADA * 86400.0
        val pozoRetomar = biblioteca.filter { it.id !in usadas && (leidas[it.id]?.leidoEn ?: 0.0) < limite }
        val retomar = barajar(pozoRetomar).take(RETOMAR).map { ElegidaPasarela(it, motivoRetomar(leidas[it.id], ahoraS), TipoPasarela.RETOMAR) }
        retomar.forEach { usadas += it.manga.id }

        // To discover: not in the library (nor the same title under another id); [nuevas] takes from each source in turn
        val enBiblioteca = biblioteca.map { it.id }.toSet()
        val titulos = biblioteca.map { it.titulo.trim().lowercase() }.toSet()
        val pozoNuevas = nuevas.filter { (m, _) -> m.id !in enBiblioteca && m.titulo.trim().lowercase() !in titulos }.take(POZO_DESCUBRIR)
        val (nuevasSinVer, nuevasVistas) = pozoNuevas.partition { it.first.id !in anteriores }
        val descubrir = (nuevasSinVer.shuffled(azar) + nuevasVistas.shuffled(azar)).firstOrNull()
            ?.let { (m, motivo) -> ElegidaPasarela(m, motivo, TipoPasarela.DESCUBRIR) }
        descubrir?.let { usadas += it.manga.id }

        // Short groups: the rest of the library, newest chapter first
        val faltan = TOTAL - seguir.size - retomar.size - (if (descubrir != null) 1 else 0)
        val relleno = biblioteca.filter { it.id !in usadas }.sortedByDescending { it.ultimaNovedad }
            .let { barajar(it.take(POZO_SEGUIR)) + it.drop(POZO_SEGUIR) }.take(faltan.coerceAtLeast(0))
            .map { m ->
                val e = leidas[m.id]
                if (e != null && m.sinLeer > 0) ElegidaPasarela(m, motivoSeguir(m, e), TipoPasarela.SEGUIR)
                else ElegidaPasarela(m, motivoRetomar(e, ahoraS), TipoPasarela.RETOMAR)
            }

        // Mixed, not in blocks: go on, pick up, go on, discover, go on, pick up
        val colaSeguir = ArrayDeque(seguir + relleno.filter { it.tipo == TipoPasarela.SEGUIR })
        val colaRetomar = ArrayDeque(retomar + relleno.filter { it.tipo == TipoPasarela.RETOMAR })
        val salida = mutableListOf<ElegidaPasarela>()
        val orden = listOf(TipoPasarela.SEGUIR, TipoPasarela.RETOMAR, TipoPasarela.SEGUIR, TipoPasarela.DESCUBRIR, TipoPasarela.SEGUIR, TipoPasarela.RETOMAR)
        var descubrirPuesta = false
        while (salida.size < TOTAL) {
            val antes = salida.size
            for (t in orden) {
                if (salida.size >= TOTAL) break
                when (t) {
                    TipoPasarela.SEGUIR -> colaSeguir.removeFirstOrNull()?.let { salida += it }
                    TipoPasarela.RETOMAR -> colaRetomar.removeFirstOrNull()?.let { salida += it }
                    TipoPasarela.DESCUBRIR -> if (!descubrirPuesta && descubrir != null) { salida += descubrir; descubrirPuesta = true }
                }
            }
            if (salida.size == antes) break  // nothing left
        }
        return salida
    }

    fun motivoSeguir(m: Manga, e: EntradaHistorial?): String {
        val nuevos = e?.capitulosNuevos ?: 0
        return when {
            nuevos == 1 -> "1 capítulo nuevo"
            nuevos > 1 -> "$nuevos capítulos nuevos"
            m.sinLeer == 1 -> "1 capítulo por leer"
            else -> "${m.sinLeer} capítulos por leer"
        }
    }

    fun motivoRetomar(e: EntradaHistorial?, ahoraS: Double): String {
        if (e == null || e.leidoEn <= 0.0) return "La tienes pendiente"
        val dias = ((ahoraS - e.leidoEn) / 86400).toInt()
        return when {
            dias >= 60 -> "No la abres desde hace ${dias / 30} meses"
            dias >= 30 -> "No la abres desde hace un mes"
            dias >= 2 -> "No la abres desde hace $dias días"
            else -> "Para retomarla"
        }
    }
}
