package kaori.app

import kotlinx.coroutines.flow.StateFlow

/** What a screen wants to hear (Apariencia › Ambiente). */
sealed interface PedidoMusica {
    /** The user's list, in order or shuffled. */
    data object Lista : PedidoMusica
    /** The list at 30 % (the reader, by default). */
    data object Baja : PedidoMusica
    /** One track, again and again. */
    data class Pista(val nombre: String) : PedidoMusica
    data object Silencio : PedidoMusica
}

/** What the player is doing: the track (its file name) and whether it sounds. */
data class EstadoMusica(val pista: String? = null, val sonando: Boolean = false, val pausada: Boolean = false, val error: String? = null)

/**
 * The background music (PC): the user's own files in datos\usuario\musica (Kaori brings none). Every change of
 * volume, track or screen fades in or out.
 */
interface Musica {
    val estado: StateFlow<EstadoMusica>
    /** The folder, to open it. */
    val carpeta: String
    /** The tracks there that Kaori can play (file names), by name. */
    fun pistas(): List<String>
    /** Why a track can't play (what it really is, whatever its name says); null if it can. */
    fun problema(nombre: String): String?
    /** Apariencia › Música: on or off, volume 0-1, shuffled. */
    fun configurar(activa: Boolean, volumen: Double, aleatoria: Boolean)
    /** The current screen's wish. */
    fun pedir(pedido: PedidoMusica)
    fun siguiente()
    fun anterior()
    /** The user's pause (mini player, key M); a paused player stays paused across screens. */
    fun alternarPausa()
    /** Play this track now (Galería › Música). */
    fun tocar(nombre: String)
    /** Asks the user for music files and copies them to the folder; then says how many were added. */
    fun elegirYAnadir(alTerminar: (Int) -> Unit)
    /** Deletes a track from the folder. */
    fun quitar(nombre: String)
    /** The window minimized: silent meanwhile. */
    fun ventanaOculta(si: Boolean)
    fun cerrar()
}

/** Which mood a screen takes (its key in [PANTALLAS_AMBIENTE]). */
fun pedidoDe(a: Ambiente): PedidoMusica = when (a.musica) {
    "pista" -> a.pista?.let { PedidoMusica.Pista(it) } ?: PedidoMusica.Lista
    "baja" -> PedidoMusica.Baja
    "silencio" -> PedidoMusica.Silencio
    else -> PedidoMusica.Lista
}
