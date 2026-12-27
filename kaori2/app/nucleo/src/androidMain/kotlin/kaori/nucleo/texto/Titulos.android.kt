package kaori.nucleo.texto

import java.text.Normalizer

actual fun descomponer(texto: String): String = Normalizer.normalize(texto, Normalizer.Form.NFD)
