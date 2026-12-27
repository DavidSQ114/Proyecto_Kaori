package kaori

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper

/** What the Android side of the screens needs from the app (:movil sets it on start). */
object Android {
    lateinit var contexto: Context

    /**
     * The open activity's file picker (Android's own, the Storage Access Framework): the MIME types, several or one,
     * and what to do with the chosen files (an empty list if cancelled). Null while no activity is open.
     */
    var elegirArchivos: ((tipos: Array<String>, varios: Boolean, alElegir: (List<Uri>) -> Unit) -> Unit)? = null

    /** Opens a site's page in Kaori's own browser (same cookies as the extensions). Null while no activity is open. */
    var abrirWeb: ((url: String) -> Unit)? = null

    private val principal by lazy { Handler(Looper.getMainLooper()) }
    fun enPrincipal(bloque: () -> Unit) { principal.post(bloque) }
}
