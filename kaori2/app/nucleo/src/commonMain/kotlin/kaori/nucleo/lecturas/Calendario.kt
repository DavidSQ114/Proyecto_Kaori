package kaori.nucleo.lecturas

import kaori.nucleo.modelos.CapituloCalendario
import kaori.nucleo.texto.redondear2
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.round

/** Seconds to add to UTC for this computer's time zone at that moment (DST included). */
expect fun desfaseLocalSegundos(epochSegundos: Long): Int

/** Today's date here, as days since 1970-01-01. */
fun hoyLocal(epochMs: Long): Int = diaLocal(epochMs / 1000)

private fun Long.divPiso(d: Long) = this.floorDiv(d)
private fun Long.modPiso(d: Long) = this.mod(d)

/** The local day of a moment (days since 1970-01-01). */
fun diaLocal(epochSegundos: Long): Int = (epochSegundos + desfaseLocalSegundos(epochSegundos)).divPiso(86400).toInt()

/** Monday = 0 … Sunday = 6 (Python's weekday()). 1970-01-01 was a Thursday. */
fun diaSemana(dia: Int): Int = (dia + 3).mod(7)

/** What the Calendario says about one series (Kaori 1's schedule.analyze). */
data class Horario(
    /** a_tiempo / retrasada / en_pausa / sin_dia_fijo / finalizada / sin_datos */
    val estado: String = "sin_datos",
    val etiqueta: String = "Sin datos suficientes",
    /** semanal / quincenal / mensual */
    val cadencia: String? = null,
    /** Its weekday (Monday = 0). */
    val dia: Int? = null,
    /** A neighbouring day it also comes out on ("a veces"). */
    val tambien: Int? = null,
    /** The next expected release (days since 1970). */
    val siguiente: Int? = null,
    val diasRetraso: Int = 0,
    val diasDesde: Int? = null,
    val intervalo: Double? = null,
    /** The last release (days since 1970). */
    val ultimo: Int? = null,
    val lanzamientos: Int = 0,
    val confianza: Double = 0.0,
)

/**
 * When each series comes out, learned from its own chapter dates (Kaori 1's schedule.py). No service lists
 * the weekday each Spanish scan publishes on, so: release dates are the chapters' upload dates when the source
 * gives them, else when Kaori first saw them (except the ones already there on the first fetch); chapters on
 * the same day are one release; the weekday is the one most recent releases fell on, the newest weighing more,
 * with a neighbouring day kept as "a veces"; then the state today.
 */
object Calendario {
    const val TOLERANCIA_OBTENCION = 5  // s between the fetch and a date the server stamped (no real date)
    const val VENTANA_PRIMERA = 3600  // s: chapters fetched this close to the first fetch were already there
    const val LANZAMIENTOS_RECIENTES = 8
    const val EDAD_MAXIMA = 240  // days: older releases say nothing about today's schedule
    const val RECENCIA = 0.75  // weight of each release relative to the next newer one
    const val MINIMO = 3
    const val PARTE_SEGUNDO_DIA = 0.25
    const val PARTE_MINIMA_DIA = 0.5
    const val PARTE_DIA_HABITUAL = 0.75
    const val TARDE_DESPUES = 1
    const val FALLOS_PAUSA = 3
    const val DIAS_MINIMOS_PAUSA = 21

    val DIAS = listOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo")
    val TERMINADAS = mapOf("COMPLETED" to "Finalizada", "PUBLISHING_FINISHED" to "Finalizada", "CANCELLED" to "Cancelada")
    private val CADENCIAS = listOf(Triple("semanal", 5.0, 9.0), Triple("quincenal", 12.0, 16.0), Triple("mensual", 26.0, 35.0))

    private fun soloDigitos(s: String) = s.isNotEmpty() && s.all { it in '0'..'9' }

    /** The day the source says. Many give only a date, which arrives as midnight UTC (shown here, in America,
     *  as 19:00 the day before): keep that date as is. */
    fun diaDelSitio(subidaMs: Long): Int {
        val segundos = subidaMs.divPiso(1000)
        return if (segundos.modPiso(86400) == 0L) segundos.divPiso(86400).toInt() else diaLocal(segundos)
    }

    /** [(day, chapter numbers)] oldest first. */
    fun lanzamientos(capitulos: List<CapituloCalendario>): List<Pair<Int, List<Double>>> {
        val obtenidos = capitulos.mapNotNull { c -> c.obtenidoEn.takeIf(::soloDigitos)?.toLong() }
        val primera = obtenidos.minOrNull() ?: 0L
        val dias = LinkedHashMap<Int, MutableList<Double>>()
        for (c in capitulos) {
            val subida = c.fechaSubida
            val visto = c.obtenidoEn
            val dia: Int? = when {
                soloDigitos(subida) && subida.toLong() > 0 && !(soloDigitos(visto) &&
                    abs(subida.toLong() / 1000.0 - visto.toLong()) < TOLERANCIA_OBTENCION) -> diaDelSitio(subida.toLong())
                soloDigitos(visto) && visto.toLong() > primera + VENTANA_PRIMERA -> diaLocal(visto.toLong())
                else -> null
            }
            if (dia != null) dias.getOrPut(dia) { mutableListOf() } += c.numero
        }
        return dias.entries.sortedBy { it.key }.map { it.key to it.value.toList() }
    }

    fun cadenciaDe(intervalo: Double): String? = CADENCIAS.firstOrNull { (_, bajo, alto) -> intervalo in bajo..alto }?.first

    /** Python's statistics.median. */
    private fun mediana(valores: List<Int>): Double {
        val s = valores.sorted()
        val n = s.size
        return if (n % 2 == 1) s[n / 2].toDouble() else (s[n / 2 - 1] + s[n / 2]) / 2.0
    }

    private fun mayuscula(s: String) = s.replaceFirstChar { it.uppercase() }

    fun analizar(capitulos: List<CapituloCalendario>, estadoSerie: String = "", hoy: Int): Horario {
        val todos = lanzamientos(capitulos)
        val recientes = todos.filter { (dia, _) -> hoy - dia <= EDAD_MAXIMA }.takeLast(LANZAMIENTOS_RECIENTES)
        val ultimo = todos.lastOrNull()?.first
        var r = Horario(diasDesde = ultimo?.let { hoy - it }, ultimo = ultimo, lanzamientos = recientes.size)

        TERMINADAS[estadoSerie]?.let { return r.copy(estado = "finalizada", etiqueta = it) }
        if (recientes.size < MINIMO) {
            if (ultimo != null && hoy - ultimo > 60) {
                r = r.copy(estado = "en_pausa", etiqueta = "Sin capítulos desde hace ${hoy - ultimo} días")
            }
            return r
        }

        val dias = recientes.map { it.first }
        val intervalos = dias.zipWithNext { a, b -> b - a }
        val intervalo = mediana(intervalos)
        val estable = intervalos.count { abs(it - intervalo) <= 2 }.toDouble() / intervalos.size
        val cadencia = if (estable >= 0.5) cadenciaDe(intervalo) else null
        r = r.copy(intervalo = intervalo, cadencia = cadencia)

        // Which weekday: the newest releases weigh more
        val pesos = DoubleArray(7)
        dias.reversed().forEachIndexed { edad, dia -> pesos[diaSemana(dia)] += RECENCIA.pow(edad) }
        val total = pesos.sum()
        val principal = (0 until 7).maxBy { pesos[it] }
        var tambien: Int? = listOf((principal - 1).mod(7), (principal + 1) % 7).maxBy { pesos[it] }
        if (pesos[tambien!!] / total < PARTE_SEGUNDO_DIA) tambien = null
        val confianza = (pesos[principal] + (tambien?.let { pesos[it] } ?: 0.0)) / total
        r = r.copy(confianza = redondear2(confianza))

        val desde = hoy - dias.last()
        val pausaTras = maxOf(FALLOS_PAUSA * intervalo, DIAS_MINIMOS_PAUSA.toDouble())
        if (desde >= pausaTras) return r.copy(estado = "en_pausa", etiqueta = "En pausa · sin capítulos desde hace $desde días")

        val redondeado = round(intervalo).toInt()  // Python's round(): ties to even, like kotlin.math.round
        if (cadencia != null && confianza >= PARTE_MINIMA_DIA) {
            // Next time it falls on its day, about one interval after the last release
            var esperado = dias.last() + maxOf(1, redondeado - 2)
            while (diaSemana(esperado) != principal) esperado++
            val etiquetaDia = mayuscula(DIAS[principal]) + (tambien?.let { " (a veces ${DIAS[it]})" } ?: "")
            val margen = TARDE_DESPUES + if (tambien == (principal + 1) % 7) 1 else 0  // it often runs a day late
            val tarde = hoy - esperado
            r = r.copy(dia = principal, tambien = tambien, siguiente = esperado)
            return if (tarde > margen) r.copy(estado = "retrasada", diasRetraso = tarde, etiqueta = "$etiquetaDia, $cadencia · retrasada $tarde días")
            else r.copy(estado = "a_tiempo", etiqueta = "$etiquetaDia, $cadencia")
        }

        // It publishes, but not regularly or not on a fixed day: only an estimate of the next one
        var esperado = dias.last() + redondeado
        val cada = if (intervalo >= 1) "cada ~$redondeado días" else "varias veces por semana"
        if (confianza >= PARTE_DIA_HABITUAL) {
            // Irregular, but always on the same day when it does come out ("Secret Class": Tuesdays)
            while (diaSemana(esperado) != principal) esperado++
            return r.copy(estado = "sin_dia_fijo", siguiente = esperado, dia = principal,
                etiqueta = "Suele salir ${DIAS[principal]} · $cada, irregular")
        }
        return r.copy(estado = "sin_dia_fijo", siguiente = esperado, etiqueta = "Sin día fijo · $cada")
    }
}
