package kaori.nucleo.red

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlin.time.TimeSource

/** Milliseconds since 1970 (for cache ages and "checked" dates). */
expect fun epochMs(): Long

/** The time, replaceable in tests (virtual time). */
interface Reloj {
    /** For measuring gaps: only differences matter. */
    fun monotonicoMs(): Long
    fun epochMs(): Long
}

object RelojSistema : Reloj {
    private val inicio = TimeSource.Monotonic.markNow()
    override fun monotonicoMs() = inicio.elapsedNow().inWholeMilliseconds
    override fun epochMs() = kaori.nucleo.red.epochMs()
}

/** An HTTP answer, already read. */
data class Respuesta(val estado: Int, val texto: String, val reintentarTras: String?) {
    val ok get() = estado in 200..299
    fun json(): JsonElement = Json.parseToJsonElement(texto)
}

class ErrorHttp(val estado: Int, mensaje: String) : Exception(mensaje)

/** An HTTP client for an outside service (AniList, MangaUpdates, MangaDex, MyMemory). */
fun clienteServicio(base: HttpClient?, segundos: Int, agente: String? = null): HttpClient =
    (base ?: HttpClient()).config {
        install(HttpTimeout) { requestTimeoutMillis = segundos * 1000L }
        defaultRequest {
            header(HttpHeaders.Accept, "application/json")
            agente?.let { header(HttpHeaders.UserAgent, it) }
        }
    }

/**
 * AniList allows a limited number of requests per minute and answers 429 beyond that: every request in
 * Kaori (rankings, recommendations, recognising series, HD covers, BL/GL titles) goes through this one
 * paced queue, as in Kaori 1 (anilist.throttled_post).
 */
class ColaAniList(
    http: HttpClient? = null,
    private val reloj: Reloj = RelojSistema,
    private val url: String = "https://graphql.anilist.co",
) {
    private val http = clienteServicio(http, 20)
    private val cerrojo = Mutex()
    private var ultimo: Long? = null

    suspend fun post(cuerpo: JsonObject): Respuesta {
        var respuesta: Respuesta? = null
        for (intento in 0..MAX_REINTENTOS) {
            val reintentar = cerrojo.withLock {
                ultimo?.let { val espera = it + PAUSA_MS - reloj.monotonicoMs(); if (espera > 0) delay(espera) }
                val r = try {
                    val h = http.post(url) {
                        contentType(ContentType.Application.Json)
                        setBody(cuerpo.toString())
                    }
                    Respuesta(h.status.value, h.bodyAsText(), h.headers[HttpHeaders.RetryAfter])
                } finally {
                    ultimo = reloj.monotonicoMs()
                }
                respuesta = r
                if (r.estado == 429 && intento < MAX_REINTENTOS) {
                    // Told to slow down: wait what it asks (holding the queue) and try again
                    val segundos = r.reintentarTras?.toDoubleOrNull()?.takeIf { it > 0 } ?: 10.0
                    delay((minOf(segundos, 60.0) * 1000).toLong())
                    true
                } else {
                    false
                }
            }
            if (!reintentar) break
        }
        return respuesta!!
    }

    companion object {
        const val PAUSA_MS = 800L
        const val MAX_REINTENTOS = 3
    }
}
