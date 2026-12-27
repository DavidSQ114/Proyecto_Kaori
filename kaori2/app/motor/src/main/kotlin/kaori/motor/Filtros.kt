package kaori.motor

import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import kaori.nucleo.modelos.Filtro
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** A source's filters as the screens know them (Suwayomi's names: CheckBoxFilter, SelectFilter…). */
internal fun aFiltros(lista: FilterList): List<Filtro> = lista.map(::aFiltro)

private val TRIESTADOS = listOf("IGNORE", "INCLUDE", "EXCLUDE")

private fun aFiltro(f: Filter<*>): Filtro = when (f) {
    is Filter.Header -> Filtro("HeaderFilter", f.name, null, emptyList(), emptyList())
    is Filter.Separator -> Filtro("SeparatorFilter", f.name, null, emptyList(), emptyList())
    is Filter.CheckBox -> Filtro("CheckBoxFilter", f.name, JsonPrimitive(f.state), emptyList(), emptyList())
    is Filter.TriState -> Filtro("TriStateFilter", f.name, JsonPrimitive(TRIESTADOS.getOrElse(f.state) { "IGNORE" }), emptyList(), emptyList())
    is Filter.Text -> Filtro("TextFilter", f.name, JsonPrimitive(f.state), emptyList(), emptyList())
    is Filter.Select<*> -> Filtro("SelectFilter", f.name, JsonPrimitive(f.state), f.values.map { it.toString() }, emptyList())
    is Filter.Sort -> Filtro(
        "SortFilter", f.name,
        f.state?.let { s -> buildJsonObject { put("index", s.index); put("ascending", s.ascending) } },
        f.values.toList(), emptyList(),
    )
    is Filter.Group<*> -> Filtro("GroupFilter", f.name, null, emptyList(), f.state.filterIsInstance<Filter<*>>().map(::aFiltro))
}

/** Applies the screens' changes (Suwayomi's FilterChangeInput: {position, checkBoxState | selectState | triState |
 *  textState | sortState | groupChange}) to [lista]. */
internal fun aplicarFiltros(lista: List<Filter<*>>, cambios: JsonArray) {
    for (c in cambios) {
        val o = c as? JsonObject ?: continue
        val f = o["position"]?.jsonPrimitive?.intOrNull?.let(lista::getOrNull) ?: continue
        aplicar(f, o)
    }
}

@Suppress("UNCHECKED_CAST")
private fun aplicar(f: Filter<*>, o: JsonObject) {
    fun valor(campo: String): JsonElement? = o[campo]
    when (f) {
        is Filter.CheckBox -> valor("checkBoxState")?.jsonPrimitive?.booleanOrNull?.let { f.state = it }
        is Filter.TriState -> valor("triState")?.jsonPrimitive?.let { p ->
            (p.intOrNull ?: TRIESTADOS.indexOf(p.contentOrNull).takeIf { it >= 0 })?.let { f.state = it }
        }
        is Filter.Text -> valor("textState")?.jsonPrimitive?.contentOrNull?.let { f.state = it }
        is Filter.Select<*> -> valor("selectState")?.jsonPrimitive?.intOrNull?.let { f.state = it }
        is Filter.Sort -> (valor("sortState") as? JsonObject)?.let { s ->
            f.state = Filter.Sort.Selection(s["index"]?.jsonPrimitive?.intOrNull ?: 0, s["ascending"]?.jsonPrimitive?.booleanOrNull ?: false)
        }
        is Filter.Group<*> -> (valor("groupChange") as? JsonObject)?.let { g ->
            val hijos = (f.state as List<Any?>).filterIsInstance<Filter<*>>()
            g["position"]?.jsonPrimitive?.intOrNull?.let(hijos::getOrNull)?.let { aplicar(it, g) }
        }
        else -> {}
    }
}
