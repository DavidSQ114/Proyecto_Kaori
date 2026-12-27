package kaori.movil

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.window.OnBackInvokedDispatcher
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Kaori's own browser (Mihon's «WebView»): a site's page for the user to use themselves when it wants a click or a
 * check before it gives pages. Same cookies and same User-Agent as the extensions, so once the user is through,
 * «Reintentar» in Kaori works. Kaori never clicks or solves anything here: the user does.
 */
class NavegadorActivity : Activity() {
    private lateinit var web: WebView

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val url = intent.getStringExtra(URL) ?: return finish()
        val agente = intent.getStringExtra(AGENTE)
        val fondo = Color.parseColor("#121016")

        val titulo = TextView(this).apply {
            text = "Cargando…"; setTextColor(Color.WHITE); textSize = 15f; maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        val ayuda = TextView(this).apply {
            text = "Haz en la página lo que pida (pulsa «Continuar» o pasa la verificación) y luego toca «Listo» y «Reintentar»."
            setTextColor(Color.parseColor("#B8B0C8")); textSize = 12f
        }
        val listo = Button(this).apply { text = "Listo"; setOnClickListener { finish() } }
        val cabecera = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setBackgroundColor(fondo)
            setPadding(36, 18, 18, 6)
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(titulo); addView(ayuda)
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(listo, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        }
        val progreso = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.loadWithOverviewMode = true
            settings.useWideViewPort = true
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            if (agente != null) settings.userAgentString = agente
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) { titulo.text = view.title?.ifBlank { null } ?: url }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView, n: Int) { progreso.progress = n; progreso.alpha = if (n >= 100) 0f else 1f }
            }
        }
        val raiz = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(fondo)
            addView(cabecera, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(progreso, LinearLayout.LayoutParams(MATCH_PARENT, 8))
            addView(web, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        }
        // Clear of the status and navigation bars
        ViewCompat.setOnApplyWindowInsetsListener(raiz) { v, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(b.left, b.top, b.right, b.bottom); insets
        }
        setContentView(raiz)
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT) { atras() }
        }
        web.loadUrl(url)
    }

    @Deprecated("Android < 13")
    override fun onBackPressed() = atras()

    private fun atras() { if (web.canGoBack()) web.goBack() else finish() }

    override fun onPause() {
        super.onPause()
        CookieManager.getInstance().flush()  // what the site set is there for the extensions now
    }

    override fun onDestroy() {
        web.destroy()
        super.onDestroy()
    }

    companion object {
        const val URL = "url"
        const val AGENTE = "agente"
    }
}
