package kaori.motor

/**
 * A chapter's number read from its name when the source doesn't give it (as Mihon's ChapterRecognition does, in
 * short): the series' title and the volume taken out, the number after «capítulo / ch. / ep. / #», or else the
 * first one. -1 when there's none.
 */
internal object NumeroCapitulo {
    private val volumen = Regex("""\b(?:vol(?:umen|ume)?|tomo|temporada|season)\.? *[0-9]+(?:\.[0-9]+)?\b""")
    private val tras = Regex("""(?:\b(?:cap[ií]tulo|cap|chapter|chap|ch|episodio|episode|ep)\.? *|#)([0-9]+(?:[.,][0-9]+)?)""")
    private val numero = Regex("""[0-9]+(?:[.,][0-9]+)?""")

    fun de(nombre: String, titulo: String): Double {
        val n = volumen.replace(nombre.lowercase().replace(titulo.lowercase(), " "), " ")
        val texto = tras.find(n)?.groupValues?.get(1) ?: numero.find(n)?.value ?: return -1.0
        return texto.replace(',', '.').toDoubleOrNull() ?: -1.0
    }
}
