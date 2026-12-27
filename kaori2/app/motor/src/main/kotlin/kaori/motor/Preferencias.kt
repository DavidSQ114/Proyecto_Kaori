package kaori.motor

import android.content.Context
import androidx.preference.CheckBoxPreference
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.MultiSelectListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceGroup
import androidx.preference.PreferenceManager
import androidx.preference.SwitchPreferenceCompat
import androidx.preference.TwoStatePreference
import eu.kanade.tachiyomi.source.ConfigurableSource
import eu.kanade.tachiyomi.source.preferenceKey
import kaori.nucleo.modelos.PreferenciaFuente
import kaori.nucleo.servidor.ErrorServidor
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * A source's own settings: the extension fills an androidx PreferenceScreen as it does in Mihon, kept in the
 * source's SharedPreferences ("source_<id>", what the extension itself reads). Created on the main thread (an
 * extension may show a Toast when one changes).
 */
internal class Preferencias(private val contexto: Context) {

    @Suppress("RestrictedApi")
    fun de(fuente: ConfigurableSource): List<Preference> {
        val gestor = PreferenceManager(contexto).apply { sharedPreferencesName = fuente.preferenceKey() }
        val pantalla = gestor.createPreferenceScreen(contexto)
        fuente.setupPreferenceScreen(pantalla)
        return buildList { aplanar(pantalla, this) }.filter { tipo(it) != null }
    }

    private fun aplanar(g: PreferenceGroup, salida: MutableList<Preference>) {
        for (i in 0 until g.preferenceCount) {
            val p = g.getPreference(i)
            if (p is PreferenceGroup) aplanar(p, salida) else salida += p
        }
    }

    fun tipo(p: Preference): String? = when (p) {
        is SwitchPreferenceCompat -> "SwitchPreference"
        is CheckBoxPreference -> "CheckBoxPreference"
        is TwoStatePreference -> "SwitchPreference"
        is ListPreference -> "ListPreference"
        is EditTextPreference -> "EditTextPreference"
        is MultiSelectListPreference -> "MultiSelectListPreference"
        else -> null
    }

    fun aKaori(lista: List<Preference>): List<PreferenciaFuente> = lista.mapIndexed { i, p ->
        val valor: JsonElement? = when (p) {
            is TwoStatePreference -> JsonPrimitive(p.isChecked)
            is ListPreference -> p.value?.let(::JsonPrimitive)
            is EditTextPreference -> p.text?.let(::JsonPrimitive)
            is MultiSelectListPreference -> JsonArray(p.values.orEmpty().map(::JsonPrimitive))
            else -> null
        }
        PreferenciaFuente(
            tipo = tipo(p)!!, posicion = i, clave = p.key, titulo = p.title?.toString().orEmpty(),
            resumen = runCatching { p.summary?.toString() }.getOrNull().orEmpty(), valor = valor,
            entradas = when (p) {
                is ListPreference -> p.entries.orEmpty().map { it.toString() }
                is MultiSelectListPreference -> p.entries.orEmpty().map { it.toString() }
                else -> emptyList()
            },
            valoresEntradas = when (p) {
                is ListPreference -> p.entryValues.orEmpty().map { it.toString() }
                is MultiSelectListPreference -> p.entryValues.orEmpty().map { it.toString() }
                else -> emptyList()
            },
            visible = p.isVisible,
        )
    }

    /** Sets one, as the settings screen would: the extension's listener first (it may refuse), then saved. */
    fun cambiar(p: Preference, valor: JsonElement) {
        when (p) {
            is TwoStatePreference -> {
                val v = valor.jsonPrimitive.booleanOrNull ?: throw ErrorServidor("Valor no válido")
                if (p.callChangeListener(v)) p.isChecked = v
            }
            is ListPreference -> {
                val v = valor.jsonPrimitive.contentOrNull ?: throw ErrorServidor("Valor no válido")
                if (p.callChangeListener(v)) p.value = v
            }
            is EditTextPreference -> {
                val v = valor.jsonPrimitive.contentOrNull.orEmpty()
                if (p.callChangeListener(v)) p.text = v
            }
            is MultiSelectListPreference -> {
                val v = (valor as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull }?.toSet() ?: throw ErrorServidor("Valor no válido")
                if (p.callChangeListener(v)) p.values = v
            }
            else -> throw ErrorServidor("Ajuste no admitido")
        }
    }
}
