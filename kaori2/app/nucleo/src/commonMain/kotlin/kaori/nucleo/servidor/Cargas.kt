package kaori.nucleo.servidor

import kaori.nucleo.modelos.Manga
import kaori.nucleo.texto.pliegue
import kotlinx.coroutines.delay

/** Why a site failed, in words, and how to load a series robustly (Kaori 1's widgets/manga/page.py). */
object Cargas {
    val ESTADOS = mapOf(
        "ONGOING" to "En emisión", "COMPLETED" to "Finalizada", "PUBLISHING_FINISHED" to "Publicación terminada",
        "CANCELLED" to "Cancelada", "ON_HIATUS" to "En pausa", "LICENSED" to "Licenciada",
    )
    val REINTENTOS = listOf(3_000L, 8_000L)
    // A site that answers too slowly (Nexus right after opening, while Inicio asks it for everything) usually
    // answers a minute later: wait longer for it
    val REINTENTOS_LENTO = listOf(5_000L, 15_000L, 30_000L)

    /** The server can't get past the site's Cloudflare check: retrying right away won't help. */
    fun bloqueoCloudflare(error: String) = pliegue(error).let {
        "cloudflare bypass currently disabled" in it || "cloudflarebypassexception" in it || "resolvewithflaresolver" in it
    }

    fun esTiempoAgotado(error: String) = pliegue(error).let { "timed out" in it || "timeout" in it }

    fun explicar(error: String): String {
        if (bloqueoCloudflare(error)) {
            return "Este sitio está pidiendo una verificación anti-bots (Cloudflare) que Kaori no puede pasar ahora mismo. " +
                "A veces la quita al cabo de un rato: pulsa Reintentar más tarde o usa «Buscar en otras fuentes» para leerla en otro sitio."
        }
        if ("cloudflare" in pliegue(error)) {
            return "El sitio está pidiendo una verificación anti-bots (Cloudflare) y no dejó cargar los capítulos. " +
                "Suele pasarse en unos minutos: pulsa Reintentar o prueba «Buscar en otras fuentes»."
        }
        for (codigo in listOf("429", "500", "502", "503", "520", "521", "522", "523", "524")) {
            if ("HTTP error $codigo" in error || " $codigo" in error) {
                return "El sitio no responde ahora mismo (error $codigo). Pulsa Reintentar en un rato o prueba «Buscar en otras fuentes»."
            }
        }
        if (esTiempoAgotado(error)) return "El sitio tardó demasiado en responder. Pulsa Reintentar o prueba «Buscar en otras fuentes»."
        return "No se pudieron cargar los capítulos (${error.take(160)}). Pulsa Reintentar o prueba «Buscar en otras fuentes»."
    }

    /**
     * Why a chapter's pages didn't load, in words. Kaori 1 showed the server's raw error here (with its Java
     * trace); Kaori 2 says what happened and what can be done.
     */
    fun explicarCapitulo(nombre: String, error: String, descargado: Boolean): String {
        val texto = pliegue(error)
        return when {
            "127.0.0.1:4567" in texto || "localhost:4567" in texto ->
                "El servidor de Kaori no responde. Espera unos segundos y pulsa Reintentar."
            !descargado && ("unknownhost" in texto || "unable to resolve host" in texto || "failed to connect" in texto || "connectexception" in texto) ->
                "«$nombre» no está descargado y el sitio no responde. Sin internet solo se pueden leer los capítulos descargados (Descargas › Descargados)."
            "http error 404" in texto || "http error 410" in texto ->
                "El sitio ya no tiene «$nombre» en esa dirección (error 404); suele pasar cuando reorganiza sus capítulos. " +
                    "Abre la serie para recargar la lista, o prueba «Buscar en otras fuentes»."
            bloqueoCloudflare(error) || "cloudflare" in texto || esTiempoAgotado(error) ||
                listOf("429", "500", "502", "503", "520", "521", "522", "523", "524").any { "http error $it" in texto } ->
                "No se pudo cargar «$nombre». " + explicar(error)
            else -> "No se pudo cargar «$nombre» (${primeraLinea(error).take(160)}). Pulsa Reintentar o prueba «Buscar en otras fuentes»."
        }
    }

    /** The extension answered with no pages at all: the site changed, or put a check in front that only a browser passes. */
    fun capituloSinPaginas(nombre: String): String =
        "El sitio no entregó ninguna página de «$nombre». Suele pasar cuando la web cambia o pone una verificación " +
            "anti-bots que la extensión aún no supera. Hasta que salga una versión nueva de la extensión (Explorar › Extensiones), " +
            "prueba «Buscar en otras fuentes» en la ficha de la serie."

    /** A page not requested because the site just answered with its bot check: Kaori leaves it alone a moment. */
    fun sitioEnPausa(segundos: Long): String =
        "El sitio está frenando las descargas (su verificación anti-bots). Para no empeorarlo, Kaori deja de pedirle páginas " +
            "durante $segundos s; luego pulsa Reintentar. Si se repite, lee esta serie en otra fuente un rato."

    /** The server's message without its "Exception while fetching data (…) :" wrapper or its Java trace. */
    private fun primeraLinea(error: String): String =
        error.substringAfter(") : ", error).lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().trim()

    /** What happened loading a series. */
    sealed interface Resultado {
        /** [deMemoria]: the server's saved copy, given at once without asking the site (it may lack the newest chapters). */
        data class Lista(val manga: Manga, val guardada: Boolean = false, val aviso: String? = null, val deMemoria: Boolean = false) : Resultado
        data class Fallo(val explicacion: String) : Resultado
    }

    /**
     * A series with its chapters: what the server has when it's complete; else asked to its site, retrying
     * like Kaori 1 (3 and 8 s; 5, 15 and 30 s for a slow site; never for Cloudflare). If the site can't be
     * reached, the chapters the server saved (downloaded ones still read without internet).
     * [estado] tells the screen what is happening ("El sitio va lento, reintentando (1 de 3)…").
     */
    suspend fun serie(servidor: Suwayomi, id: Int, forzarSitio: Boolean = false, estado: (String) -> Unit = {}): Resultado {
        val guardada = runCatching { servidor.mangaBD(id) }.getOrNull()
        if (!forzarSitio && guardada != null && guardada.inicializada && guardada.capitulos.isNotEmpty()) return Resultado.Lista(guardada, deMemoria = true)
        var intento = 0
        var esperas = REINTENTOS
        while (true) {
            try {
                return Resultado.Lista(servidor.manga(id))
            } catch (e: Exception) {
                val texto = e.message.orEmpty()
                println("[capítulos] $id: ${texto.take(300)}")
                if (intento == 0 && guardada != null && guardada.capitulos.isNotEmpty()) {
                    return Resultado.Lista(guardada, guardada = true,
                        aviso = "No se pudo contactar con el sitio: se muestran los capítulos guardados")
                }
                if (intento == 0 && esTiempoAgotado(texto)) esperas = REINTENTOS_LENTO
                if (intento >= esperas.size || bloqueoCloudflare(texto)) return Resultado.Fallo(explicar(texto))
                estado("${if (esTiempoAgotado(texto)) "El sitio va lento" else "El sitio no respondió"}, reintentando (${intento + 1} de ${esperas.size})…")
                delay(esperas[intento])
                intento++
            }
        }
    }
}
