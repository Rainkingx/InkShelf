package eu.kanade.tachiyomi.network

import android.content.Context
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.network.interceptor.CloudflareInterceptor
import eu.kanade.tachiyomi.network.interceptor.UncaughtExceptionInterceptor
import eu.kanade.tachiyomi.network.interceptor.UserAgentInterceptor
import okhttp3.Cache
import okhttp3.CacheControl
import java.io.IOException
import okhttp3.OkHttpClient
import uy.kohesive.injekt.injectLazy
import java.io.File
import java.util.concurrent.TimeUnit

class NetworkHelper(
    val context: Context,
) {
    private val preferences: PreferencesHelper by injectLazy()

    private val cacheDir = File(context.cacheDir, "network_cache")

    private val cacheSize = 5L * 1024 * 1024 // 5 MiB

    val cookieJar = AndroidCookieJar()

    private val userAgentInterceptor by lazy { UserAgentInterceptor(::defaultUserAgent) }
    private val cloudflareInterceptor by lazy {
        CloudflareInterceptor(context, cookieJar, ::defaultUserAgent)
    }

    private val baseClientBuilder: OkHttpClient.Builder
        get() {
            val builder =
                OkHttpClient
                    .Builder()
                    .cookieJar(cookieJar)
                    .connectTimeout(30, TimeUnit.SECONDS)
                    .readTimeout(30, TimeUnit.SECONDS)
                    .callTimeout(2, TimeUnit.MINUTES)
                    .addInterceptor(UncaughtExceptionInterceptor())
                    .addInterceptor(userAgentInterceptor)
                    .apply {
//                    if (BuildConfig.DEBUG) {
//                        addInterceptor(
//                            ChuckerInterceptor.Builder(context)
//                                .collector(ChuckerCollector(context))
//                                .maxContentLength(250000L)
//                                .redactHeaders(emptySet())
//                                .alwaysReadResponseBody(false)
//                                .build(),
//                        )
//                    }

                        when (preferences.dohProvider()) {
                            PREF_DOH_CLOUDFLARE -> dohCloudflare()
                            PREF_DOH_GOOGLE -> dohGoogle()
                            PREF_DOH_ADGUARD -> dohAdGuard()
                            PREF_DOH_QUAD9 -> dohQuad9()
                        }
                    }

            return builder
        }

    val client by lazy {
        baseClientBuilder
            .cache(Cache(cacheDir, cacheSize))
            .addInterceptor { chain ->
                val request = chain.request()
                val host = request.url.host
                if ((host == "metron.cloud" || host.endsWith(".metron.cloud")) && !ArcMetronGate.enabled(context)) {
                    ArcMetronDiagnostics.record("Metron image/cache-only requests")
                    chain.proceed(request.newBuilder().cacheControl(CacheControl.FORCE_CACHE).build())
                } else chain.proceed(request)
            }
            .addNetworkInterceptor { chain ->
                val host = chain.request().url.host
                if (host == "metron.cloud" || host.endsWith(".metron.cloud")) {
                    if (!ArcMetronGate.enabled(context)) {
                        ArcMetronDiagnostics.record("Blocked Metron network downloads")
                        throw IOException("Metron network access is off")
                    }
                    if (chain.request().url.encodedPath.startsWith("/api/")) {
                        ArcMetronDiagnostics.record("Blocked Metron API outside gate")
                        throw IOException("Metron API must use the safety gate")
                    }
                }
                chain.proceed(chain.request())
            }
            .addInterceptor(cloudflareInterceptor)
            .apply {
                if (eu.kanade.tachiyomi.BuildConfig.DEBUG) addNetworkInterceptor { chain ->
                    val request = chain.request()
                    if (request.url.host == "metron.cloud" && request.url.encodedPath.startsWith("/api/")) {
                        ArcMetronDiagnostics.record("Metron API outside gate (network attempts)")
                    }
                    val response = chain.proceed(request)
                    if (response.isSuccessful && response.header("Content-Type").orEmpty().startsWith("image/", ignoreCase = true)) {
                        ArcMetronDiagnostics.imageResponse(request.url.host)
                    }
                    response
                }
            }
            .build()
    }

    /**
     * @deprecated The regular client handles Cloudflare by default since extensions-lib 1.5
     */
    @Deprecated("The regular client handles Cloudflare by default")
    @Suppress("UNUSED")
    val cloudflareClient: OkHttpClient
        get() = client

    val defaultUserAgent
        get() =
            preferences
                .defaultUserAgent()
                .get()
                .replace("\n", " ")
                .trim()

    companion object {
        const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/149.0.0.0 Mobile Safari/537.36"
    }
}
