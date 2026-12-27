package kaori.nucleo.busqueda

import kaori.nucleo.almacen.Almacen
import kaori.nucleo.modelos.Fuente
import kaori.nucleo.modelos.TipoListado
import kaori.nucleo.red.Reloj
import kaori.nucleo.red.RelojSistema
import kaori.nucleo.servidor.Servidor
import kaori.nucleo.texto.errorFuente
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlin.math.roundToLong
import kotlin.time.TimeSource

/** How well a source works, as Kaori measured it (Kaori 1's source-health.json, same keys). */
@Serializable
data class SaludFuente(
    val ok: Boolean = false,
    val error: String = "",
    /** Seconds the popular page took. */
    @SerialName("seconds") val segundos: Double = 0.0,
    /** How deep the popular list goes: 1, 5 or 20 pages… */
    @SerialName("catalog") val catalogo: Int = 0,
    @SerialName("catalog_more") val catalogoMas: Boolean = false,
    @SerialName("width") val ancho: Int = 0,
    @SerialName("quality") val calidad: String = "?",
    /** Seconds since 1970 of the newest chapter seen. */
    @SerialName("updated") val actualizado: Double = 0.0,
    @SerialName("measured") val medida: Double = 0.0,
    @SerialName("score") val puntaje: Int = 0,
)

/**
 * The sources' ranking (Kaori 1's integrations/health.py): Kaori's own numbers, since no extension repository
 * publishes ratings. Works (required) + speed 20 + catalogue 25 + image quality 30 + activity 25. Kept a day.
 */
class Salud(private val servidor: Servidor, private val cache: Almacen?, private val reloj: Reloj = RelojSistema) {
    private val serializador = MapSerializer(String.serializer(), SaludFuente.serializer())
    private fun ahora() = reloj.epochMs() / 1000.0

    private fun todas(): Map<String, SaludFuente> = cache?.leer(ARCHIVO, serializador).orEmpty()

    /** The last measurement if it's less than a day old. */
    fun guardada(fuenteId: String): SaludFuente? = todas()[fuenteId]?.takeIf { ahora() - it.medida < TTL }

    /** Popular page speed, rough catalogue size, image quality and activity of the newest update. */
    suspend fun medir(fuente: Fuente): SaludFuente {
        var r = SaludFuente(medida = ahora())
        val inicio = TimeSource.Monotonic.markNow()
        val populares = try {
            servidor.paginaFuente(fuente.id, TipoListado.POPULAR, 1)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return terminar(fuente, r.copy(error = errorFuente(e.message, e::class.simpleName.orEmpty().contains("Timeout"))))
        }
        r = r.copy(segundos = (inicio.elapsedNow().inWholeMilliseconds / 100.0).roundToLong() / 10.0, ok = populares.mangas.isNotEmpty())
        if (!r.ok) return terminar(fuente, r.copy(error = "La fuente no devolvió ningún manga"))

        // Catalogue size: how deep the popular list goes (stops at the first probe that comes back empty)
        r = r.copy(catalogo = 1, catalogoMas = populares.hayMas)
        for (pagina in SONDAS) {
            if (!r.catalogoMas) break
            val p = try {
                servidor.paginaFuente(fuente.id, TipoListado.POPULAR, pagina)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                break
            }
            if (p.mangas.isEmpty()) {
                r = r.copy(catalogoMas = false)
                break
            }
            r = r.copy(catalogo = pagina, catalogoMas = p.hayMas)
        }

        // Quality and activity from two series: the most recently updated and the most popular one. Each series
        // has its own scan, so one sample alone is too noisy; the best of the two counts
        val recientes = try {
            servidor.paginaFuente(fuente.id, TipoListado.LATEST, 1).mangas
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
        val muestras = (recientes.take(1) + populares.mangas.take(1)).distinctBy { it.id }
        for (m in muestras) {
            val a = try {
                Comparar.analizar(servidor, m.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                continue
            }
            if (a.ancho > r.ancho) r = r.copy(ancho = a.ancho, calidad = a.calidad)
            r = r.copy(actualizado = maxOf(r.actualizado, a.actualizado))
        }
        return terminar(fuente, r)
    }

    private fun terminar(fuente: Fuente, r: SaludFuente): SaludFuente {
        val final = r.copy(puntaje = puntaje(r, ahora()))
        cache?.escribir(ARCHIVO, serializador, todas() + (fuente.id to final))
        return final
    }

    companion object {
        const val ARCHIVO = "source-health.json"
        const val TTL = 24 * 3600.0
        val SONDAS = listOf(5, 20)  // pages probed to estimate the catalogue size

        /** 0-100: works (required) + speed 20 + catalogue 25 + image quality 30 + activity 25. [ahora]: seconds. */
        fun puntaje(r: SaludFuente, ahora: Double): Int {
            if (!r.ok) return 0
            val s = r.segundos
            val velocidad = if (s < 2) 20 else if (s < 4) 14 else if (s < 8) 8 else 3
            val catalogo = when {
                r.catalogo >= 20 && r.catalogoMas -> 25
                r.catalogo >= 20 -> 20
                r.catalogo >= 5 -> 12
                else -> 5
            }
            val calidad = mapOf("Alta" to 30, "Media" to 20, "Baja" to 10)[r.calidad] ?: 5
            val actividad = if (r.actualizado != 0.0) {
                val dias = (ahora - r.actualizado) / 86400
                if (dias <= 7) 25 else if (dias <= 30) 18 else if (dias <= 180) 10 else 3
            } else 3
            return velocidad + catalogo + calidad + actividad
        }

        fun describirCatalogo(r: SaludFuente): String = when {
            r.catalogo >= 20 -> if (r.catalogoMas) "catálogo grande (+20 páginas)" else "catálogo grande (~20 páginas)"
            r.catalogo >= 5 -> "catálogo mediano (5–20 páginas)"
            else -> "catálogo pequeño (menos de 5 páginas)"
        }
    }
}
