package kaori.movil

import android.net.Uri
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import kaori.Android
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.remember
import coil3.ImageLoader
import coil3.compose.setSingletonImageLoaderFactory
import coil3.network.ktor3.KtorNetworkFetcherFactory
import coil3.request.crossfade
import kaori.app.EstadoServidor
import kaori.app.Navegacion
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kaori.app.Seccion
import kaori.ui.Raiz

class MainActivity : ComponentActivity() {
    private var alElegir: ((List<Uri>) -> Unit)? = null
    private val unArchivo = registerForActivityResult(ActivityResultContracts.OpenDocument()) { u -> devolver(listOfNotNull(u)) }
    private val variosArchivos = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { us -> devolver(us) }

    private fun devolver(uris: List<Uri>) {
        val f = alElegir
        alElegir = null
        f?.invoke(uris)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Android.abrirWeb = { url ->
            startActivity(android.content.Intent(this, NavegadorActivity::class.java)
                .putExtra(NavegadorActivity.URL, url).putExtra(NavegadorActivity.AGENTE, (application as KaoriApp).motor.agenteWeb))
        }
        Android.elegirArchivos = { tipos, varios, alTerminar ->
            alElegir = alTerminar
            runCatching { if (varios) variosArchivos.launch(tipos) else unArchivo.launch(tipos) }
                .onFailure { println("[archivos] sin selector: $it"); devolver(emptyList()) }
        }
        val kaori = (application as KaoriApp).kaori
        if (intent.getBooleanExtra("prueba", false) && PruebaMotor.disponible(this)) {
            val solo = intent.getStringExtra("fuentes")?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
            lifecycleScope.launch {
                kaori.estadoServidor.first { it is EstadoServidor.Listo }
                runCatching { PruebaMotor.correr(this@MainActivity, kaori.servidor, solo) }.onFailure { println("[prueba] se paró: $it") }
            }
        }
        setContent {
            setSingletonImageLoaderFactory { contexto ->
                ImageLoader.Builder(contexto).components { add(KtorNetworkFetcherFactory()) }.crossfade(true).build()
            }
            val navegacion = remember { Navegacion(Seccion.INICIO) }
            // Android's back: out of the reader, then back through the section's screens, then to Inicio; only from there it leaves the app
            BackHandler(navegacion.lectura != null || navegacion.pila().isNotEmpty() || navegacion.seccion != Seccion.INICIO) {
                when {
                    navegacion.lectura != null -> navegacion.cerrarLector()
                    navegacion.volver() -> Unit
                    else -> navegacion.ir(Seccion.INICIO)
                }
            }
            Raiz(kaori, null, navegacion)
        }
    }

    // Out of sight (another app, the screen off): the music goes quiet meanwhile, as when Kaori is minimized on the PC
    override fun onStart() { super.onStart(); (application as KaoriApp).kaori.musica?.ventanaOculta(false) }
    override fun onStop() { super.onStop(); (application as KaoriApp).kaori.musica?.ventanaOculta(true) }

    override fun onDestroy() {
        super.onDestroy()
        if (Android.elegirArchivos != null && isFinishing) Android.elegirArchivos = null
        if (isFinishing) Android.abrirWeb = null
    }
}
