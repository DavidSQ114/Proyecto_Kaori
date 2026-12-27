package kaori.movil

import android.app.Application
import kaori.Android
import kaori.app.Kaori
import kaori.motor.MotorAndroid
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path.Companion.toOkioPath

/** Kaori 2 on Android: one [Kaori] for the whole app (its data in the app's own folder), over the phone's engine. */
class KaoriApp : Application() {
    lateinit var kaori: Kaori
        private set
    lateinit var motor: MotorAndroid
        private set

    override fun onCreate() {
        super.onCreate()
        Android.contexto = this
        val motor = MotorAndroid(this).also { motor = it }
        val alcance = MainScope()
        kaori = Kaori(
            sistema = FileSystem.SYSTEM,
            carpetaDatos = filesDir.resolve("datos").apply { mkdirs() }.toOkioPath(),
            urlServidor = "",
            alcance = alcance,
            motor = motor,
            musica = ReproductorAndroid(this, filesDir.resolve("datos/usuario/musica")),
            actualizaciones = ActualizadorAndroid(this),
        )
        alcance.launch {
            // First start: the extensions the PC's installer brings, from the same repository
            val fallos = runCatching { motor.instalarDeInicio(EXTENSIONES_DE_INICIO) }.getOrElse { listOf(it.message ?: it.toString()) }
            fallos.forEach { println("[motor] extensión de inicio: $it") }
            kaori.arrancar()
            // Once a day, off the interface thread (after starting: on a first start the user's folder exists by then)
            withContext(Dispatchers.IO) {
                runCatching { Copias.hacerSiToca(filesDir.resolve("datos"), motor) }.onFailure { println("[copia] no se pudo hacer: $it") }
            }
        }
    }

    private companion object {
        /** The 19 of the PC's installer (instalador\plantilla\suwayomi\extensions). */
        val EXTENSIONES_DE_INICIO = listOf(
            "all.hentai3", "all.manhwaclubnet", "all.nhentaito", "all.webtoons", "en.webtoonscan",
            "es.akaya", "es.dragontranslationorg", "es.eternalmangas", "es.ikigaimangas", "es.leermanhwas",
            "es.manhwaweb", "es.nexusscanlation", "es.olympusscanlation", "es.ragnascans", "es.ravenmanga",
            "es.submanhwa", "es.templescanesp", "es.yupmanga", "es.zonatmoorgunoriginal",
        ).map { "eu.kanade.tachiyomi.extension.$it" }
    }
}
