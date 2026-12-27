package kaori.nucleo.texto

/**
 * Python's difflib.SequenceMatcher(None, a, b).ratio(), ported line by line: Kaori 1 tuned every title
 * threshold (0.6, 0.8…) against these exact numbers, so Kaori 2 must give the same ones.
 * Works on Unicode code points, like Python's str.
 */
class Comparador(private val a: IntArray, private val b: IntArray) {
    private val b2j: Map<Int, IntArray>

    init {
        val posiciones = HashMap<Int, MutableList<Int>>()
        b.forEachIndexed { i, c -> posiciones.getOrPut(c) { mutableListOf() }.add(i) }
        // autojunk: in sequences of 200+ items, the very common ones don't seed matches
        if (b.size >= 200) {
            val limite = b.size / 100 + 1
            posiciones.entries.removeAll { it.value.size > limite }
        }
        b2j = posiciones.mapValues { it.value.toIntArray() }
    }

    private data class Bloque(val i: Int, val j: Int, val tamano: Int)

    private fun masLargo(alo: Int, ahi: Int, blo: Int, bhi: Int): Bloque {
        var mejorI = alo
        var mejorJ = blo
        var mejorTam = 0
        var j2len = HashMap<Int, Int>()
        for (i in alo until ahi) {
            val nuevo = HashMap<Int, Int>()
            val indices = b2j[a[i]]
            if (indices != null) {
                for (j in indices) {
                    if (j < blo) continue
                    if (j >= bhi) break
                    val k = (j2len[j - 1] ?: 0) + 1
                    nuevo[j] = k
                    if (k > mejorTam) {
                        mejorI = i - k + 1
                        mejorJ = j - k + 1
                        mejorTam = k
                    }
                }
            }
            j2len = nuevo
        }
        // No junk test (isjunk is None): the popular items left out of b2j still extend a match
        while (mejorI > alo && mejorJ > blo && a[mejorI - 1] == b[mejorJ - 1]) {
            mejorI--; mejorJ--; mejorTam++
        }
        while (mejorI + mejorTam < ahi && mejorJ + mejorTam < bhi && a[mejorI + mejorTam] == b[mejorJ + mejorTam]) {
            mejorTam++
        }
        return Bloque(mejorI, mejorJ, mejorTam)
    }

    /** Characters in common blocks (difflib's get_matching_blocks, summed). */
    fun coincidencias(): Int {
        var total = 0
        val pendientes = ArrayDeque<IntArray>()
        pendientes.addLast(intArrayOf(0, a.size, 0, b.size))
        while (pendientes.isNotEmpty()) {
            val (alo, ahi, blo, bhi) = pendientes.removeLast()
            val x = masLargo(alo, ahi, blo, bhi)
            if (x.tamano > 0) {
                total += x.tamano
                if (alo < x.i && blo < x.j) pendientes.addLast(intArrayOf(alo, x.i, blo, x.j))
                if (x.i + x.tamano < ahi && x.j + x.tamano < bhi) {
                    pendientes.addLast(intArrayOf(x.i + x.tamano, ahi, x.j + x.tamano, bhi))
                }
            }
        }
        return total
    }

    fun ratio(): Double {
        val total = a.size + b.size
        return if (total == 0) 1.0 else 2.0 * coincidencias() / total
    }

    companion object {
        fun ratio(a: String, b: String) = Comparador(puntosDeCodigo(a), puntosDeCodigo(b)).ratio()
    }
}

fun puntosDeCodigo(texto: String): IntArray {
    val salida = IntArray(texto.length)
    var n = 0
    var i = 0
    while (i < texto.length) {
        val c = texto[i]
        if (c.isHighSurrogate() && i + 1 < texto.length && texto[i + 1].isLowSurrogate()) {
            salida[n++] = ((c.code - 0xD800) shl 10) + (texto[i + 1].code - 0xDC00) + 0x10000
            i += 2
        } else {
            salida[n++] = c.code
            i++
        }
    }
    return salida.copyOf(n)
}
