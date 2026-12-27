package kaori.nucleo.anilist

import kaori.nucleo.almacen.Almacen
import kaori.nucleo.red.ColaAniList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/**
 * AniList id -> its large cover's address, for sites whose covers are small and blurry (Kaori 1's
 * covers.AniListCovers). The covers asked for together (a whole row) go in one request of up to 50;
 * cached forever in hd_covers.json ("" = AniList has none).
 */
class PortadasAniList(
    private val cola: ColaAniList,
    private val cache: Almacen?,
    private val alcance: CoroutineScope,
    private val esperaLote: Long = 400,
) {
    private val serializador = MapSerializer(String.serializer(), String.serializer())
    private val conocidas: MutableMap<String, String> = cache?.leer(ARCHIVO, serializador)?.toMutableMap() ?: mutableMapOf()
    private val esperando = LinkedHashMap<Int, MutableList<CompletableDeferred<String?>>>()
    private val cerrojo = Mutex()
    private var envio: Job? = null

    suspend fun url(anilistId: Int): String? {
        val promesa = cerrojo.withLock {
            conocidas[anilistId.toString()]?.let { return it.ifEmpty { null } }
            val p = CompletableDeferred<String?>()
            esperando.getOrPut(anilistId) { mutableListOf() } += p
            if (envio?.isActive != true) envio = alcance.launch { enviar() }
            p
        }
        return promesa.await()
    }

    private suspend fun enviar() {
        delay(esperaLote)  // gather the covers a row or grid asks for at once
        while (true) {
            val ids = cerrojo.withLock { esperando.keys.take(50) }
            if (ids.isEmpty()) return
            val encontradas = HashMap<Int, String>()
            var guardar = false
            try {
                val r = cola.post(buildJsonObject {
                    put("query", CONSULTA_PORTADAS)
                    put("variables", buildJsonObject { put("ids", JsonArray(ids.map(::JsonPrimitive))) })
                })
                if (r.ok) {
                    for (m in r.json().jsonObject.getValue("data").jsonObject.getValue("Page").jsonObject.getValue("media").jsonArray) {
                        val media = m.jsonObject
                        val id = (media["id"] as? JsonPrimitive)?.intOrNull ?: continue
                        encontradas[id] = media.objeto("coverImage")?.texto("extraLarge").orEmpty()
                    }
                    guardar = true
                }
            } catch (e: Exception) {
                // not cached: tried again next time
            }
            cerrojo.withLock {
                if (guardar) {
                    for (id in ids) conocidas[id.toString()] = encontradas[id].orEmpty()
                    cache?.escribir(ARCHIVO, serializador, conocidas)
                }
                for (id in ids) esperando.remove(id)?.forEach { it.complete(encontradas[id]?.ifEmpty { null }) }
            }
        }
    }

    companion object {
        const val ARCHIVO = "hd_covers.json"
    }
}

