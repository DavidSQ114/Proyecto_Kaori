package eu.kanade.tachiyomi.network.interceptor

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import android.webkit.WebViewClient
import eu.kanade.tachiyomi.network.AndroidCookieJar
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * A site behind Cloudflare's browser check ("cf-mitigated: challenge"): the page is opened in an invisible WebView
 * with the same User-Agent and cookies, which runs the check as any browser would; once Cloudflare gives its
 * cf_clearance cookie the request is sent again. What FlareSolverr does on the PC. If the check needs a person
 * (a captcha), it fails after 30 s and the source says so. Requests to the same site wait for one WebView.
 */
class CloudflareInterceptor(
    private val context: Context,
    private val cookies: AndroidCookieJar,
    private val userAgent: () -> String,
) : Interceptor {

    private val cerrojos = ConcurrentHashMap<String, Any>()
    private val principal = Handler(Looper.getMainLooper())

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val response = chain.proceed(request)
        if (!esReto(response)) return response
        val previa = clearance(request.url)
        response.close()
        synchronized(cerrojos.computeIfAbsent(request.url.host) { Any() }) {
            // Another request may have passed it meanwhile
            if (!superado(request.url, previa)) resolver(request, previa)
        }
        return chain.proceed(request)
    }

    private fun esReto(r: Response) = r.header("cf-mitigated") == "challenge" && r.header("Server") in SERVIDORES

    private fun clearance(url: HttpUrl) = cookies.get(url).firstOrNull { it.name == "cf_clearance" }?.value

    private fun superado(url: HttpUrl, previa: String?) = clearance(url).let { !it.isNullOrBlank() && it != previa }

    @SuppressLint("SetJavaScriptEnabled")
    private fun resolver(request: Request, previa: String?) {
        cookies.remove(request.url, listOf("cf_clearance"), 0)
        val hecho = CountDownLatch(1)
        var vista: WebView? = null
        val cabeceras = request.headers.toMultimap().mapValues { it.value.joinToString(",") }
            .filterKeys { !it.equals("user-agent", true) }
        principal.post {
            vista = WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.userAgentString = request.header("User-Agent") ?: userAgent()
                android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String) {
                        if (superado(request.url, previa)) hecho.countDown()
                    }
                }
                loadUrl(request.url.toString(), cabeceras)
            }
        }
        // The check can finish without a new page: look at the cookie twice a second
        val limite = System.currentTimeMillis() + 30_000
        while (System.currentTimeMillis() < limite && !hecho.await(500, TimeUnit.MILLISECONDS)) {
            if (superado(request.url, previa)) break
        }
        principal.post { vista?.run { stopLoading(); destroy() } }
        if (!superado(request.url, previa)) {
            throw IOException("La comprobación de Cloudflare de ${request.url.host} no se pudo pasar (prueba a abrir la web)")
        }
    }

    private companion object {
        val SERVIDORES = arrayOf("cloudflare-nginx", "cloudflare")
    }
}
