package kaori.nucleo.lecturas

import kaori.nucleo.modelos.Capitulo

/** Where a series goes on: a chapter and its 0-based page; [conProgreso] false when nothing was read yet («Empezar»). */
data class Seguir(val capitulo: Capitulo, val pagina: Int, val conProgreso: Boolean)

/**
 * Where to go on in a series: Kaori's own last read (Tus Lecturas, [entrada]) unless the server saw a newer read (the
 * server's web on a phone or tablet, see «Acceso desde tu red»): then the chapter read there last, at its page, or the
 * next one when it was finished. With neither, the server's first unread, else the first chapter.
 */
fun dondeSeguir(capitulos: List<Capitulo>, entrada: EntradaHistorial?, primerSinLeer: Capitulo?): Seguir? {
    val asc = capitulos.sortedWith(compareBy({ it.numero }, { it.orden }))
    val local = entrada?.let { e -> asc.firstOrNull { it.id == e.capituloId }?.let { Seguir(it, (e.pagina - 1).coerceAtLeast(0), true) } }
    val enServidor = asc.maxByOrNull { it.leidoEnServidor.toLongOrNull() ?: 0L }
        ?.takeIf { (it.leidoEnServidor.toLongOrNull() ?: 0L) > 0L }
    val segundosServidor = enServidor?.leidoEnServidor?.toLongOrNull() ?: 0L
    // A few seconds of margin: with «Progreso en el servidor» Kaori itself writes there as it reads
    if (enServidor != null && (local == null || entrada == null || segundosServidor > entrada.leidoEn + MARGEN_SEGUNDOS)) {
        val siguiente = asc.getOrNull(asc.indexOf(enServidor) + 1)
        val desdeServidor = when {
            !enServidor.leido -> Seguir(enServidor, enServidor.ultimaPaginaLeida.coerceAtLeast(0), true)
            siguiente != null -> Seguir(siguiente, 0, true)
            else -> null
        }
        if (desdeServidor != null) return desdeServidor
    }
    return local
        ?: primerSinLeer?.let { p -> asc.firstOrNull { it.id == p.id } }?.let { Seguir(it, 0, it.id != asc.firstOrNull()?.id) }
        ?: asc.firstOrNull()?.let { Seguir(it, 0, false) }
}

private const val MARGEN_SEGUNDOS = 5
