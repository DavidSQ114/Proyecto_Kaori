package eu.kanade.tachiyomi.network

import android.content.Context
import eu.kanade.tachiyomi.network.interceptor.CloudflareInterceptor
import eu.kanade.tachiyomi.network.interceptor.UncaughtExceptionInterceptor
import eu.kanade.tachiyomi.network.interceptor.UserAgentInterceptor
import okhttp3.Cache
import okhttp3.OkHttpClient
import java.io.File
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * The network every extension shares (what they get from Injekt), as in Mihon (Apache 2.0) without its settings
 * (DoH, logging): cookies shared with Android's WebView, a small HTTP cache, a browser User-Agent and Cloudflare's
 * challenge passed in a WebView, like FlareSolverr does on the PC.
 */
class NetworkHelper(private val context: Context, private val userAgent: () -> String) {

    val cookieJar = AndroidCookieJar()

    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .cookieJar(cookieJar)
            .connectTimeout(30.seconds)
            .readTimeout(30.seconds)
            .callTimeout(2.minutes)
            .cache(Cache(directory = File(context.cacheDir, "network_cache"), maxSize = 5L * 1024 * 1024))
            .addInterceptor(UncaughtExceptionInterceptor())
            .addInterceptor(UserAgentInterceptor(userAgent))
            .addInterceptor(CloudflareInterceptor(context, cookieJar, userAgent))
            .build()
    }

    /** @deprecated Since extension-lib 1.5: the regular client handles Cloudflare */
    @Deprecated("The regular client handles Cloudflare by default")
    @Suppress("UNUSED")
    val cloudflareClient: OkHttpClient get() = client

    fun defaultUserAgentProvider() = userAgent().trim()
}
