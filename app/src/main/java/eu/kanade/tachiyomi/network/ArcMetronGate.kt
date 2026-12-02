package eu.kanade.tachiyomi.network

import android.content.Context
import eu.kanade.tachiyomi.BuildConfig
import eu.kanade.tachiyomi.ui.inkshelf.shell.InkShelf2MetronTokenStore
import eu.kanade.tachiyomi.ui.manga.InkShelfMetronCredentials
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.TimeUnit

/**
 * Per-install safety policy. Metron's account-wide allowance is authoritative.
 * Never reset a cooldown on token change, navigation, restart, or manual refresh.
 * The two ARC packages cannot share private Android preferences; each has
 * a conservative rolling daily budget. Release defaults to enabled for connected
 * accounts, while Dev stays opt-in. Explicit user choices are preserved.
 */
internal object ArcMetronPolicy {
    const val MINUTE = 60_000L
    const val HOUR = 60 * MINUTE
    const val DAY = 24 * HOUR
    private const val CUSHION = 2_000L

    fun blockUntil(now: Long, code: Int, header: (String) -> String?): Long {
        fun reset(scope: String): Long? =
            header("X-RateLimit-$scope-Reset")?.trim()?.toLongOrNull()
                ?.takeIf { it in 1..(Long.MAX_VALUE - CUSHION) / 1000 }
                ?.times(1000)?.takeIf { it > now }
        var until = 0L
        for (scope in listOf("Burst", "Sustained")) {
            val remaining = header("X-RateLimit-$scope-Remaining")?.trim()?.toLongOrNull()
            if (remaining != null && remaining <= 2) {
                val fallback = if (scope == "Sustained") DAY else MINUTE
                until = maxOf(until, reset(scope) ?: (now + fallback))
            }
        }
        if (code == 429) {
            val retry = header("Retry-After")?.trim()?.toLongOrNull()
                ?.takeIf { it in 0..(Long.MAX_VALUE - now - CUSHION) / 1000 }
                ?.let { now + it * 1000 }
            // On an actual throttle take a longer safety break. No automatic retry.
            val known = maxOf(until, retry ?: 0L)
            until = maxOf(now + HOUR, if (known > now) known else now + DAY)
        } else if (code == 401 || code == 403) {
            until = maxOf(until, now + HOUR)
        } else if (code >= 500) {
            until = maxOf(until, now + 5 * MINUTE)
        }
        return if (until > now) until + CUSHION else 0L
    }

    fun recent(stamps: List<Long>, now: Long): List<Long> =
        stamps.filter { it > now - DAY }.sorted()
}

internal class ArcMetronException(val status: Int, message: String) : IOException(message)

/**
 * Sole transport for authenticated Metron metadata. A single coroutine mutex
 * serialises ALL features and records every response before permitting another.
 * No redirects or automatic transport retries. No credential stored here.
 * Network work is deliberately completed under the lock (bounded timeout);
 * cancelling a screen must not discard a received 429 or allow another request
 * to pass before the response headers are recorded.
 */
internal object ArcMetronGate {
    private const val PREFS = "arc_metron_safety_v1"
    private val mutex = Mutex()
    private const val interval = 4_000L
    private const val budget = 500
    @Volatile private var volatileBlock = 0L
    private val foregroundState = MutableStateFlow(false)
    val foreground = foregroundState.asStateFlow()
    @Volatile private var foregroundEpoch = 0L

    // Called on the main thread by the shell lifecycle. A reader or background worker
    // cannot acquire metadata merely because its token is configured.
    fun setForeground(value: Boolean) {
        if (foregroundState.value != value) {
            foregroundEpoch++
            foregroundState.value = value
        }
    }
    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .build()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun enabled(context: Context): Boolean {
        val settings = prefs(context)
        if (settings.contains("enabled")) return settings.getBoolean("enabled", false)
        // Restore existing connected Release accounts affected by the old default.
        // Do not override an explicit pause or alter persisted cooldowns or history.
        return !BuildConfig.DEBUG && (
            InkShelf2MetronTokenStore(context).hasToken() ||
                InkShelfMetronCredentials.isConfigured(context)
            )
    }

    fun setEnabled(context: Context, value: Boolean) {
        // This does not clear the budget or a server-requested pause.
        prefs(context).edit().putBoolean("enabled", value).apply()
    }

    private fun history(context: Context, now: Long): List<Long> = ArcMetronPolicy.recent(
        prefs(context).getString("requests", "").orEmpty().split(',').mapNotNull { it.toLongOrNull() },
        now,
    )

    private fun blockedUntil(context: Context): Long =
        maxOf(volatileBlock, prefs(context).getLong("blocked_until", 0L))

    fun canRequest(context: Context): Boolean {
        val now = System.currentTimeMillis()
        val allowed = foregroundState.value && enabled(context) && blockedUntil(context) <= now && history(context, now).size < budget
        if (!allowed) ArcMetronDiagnostics.record("Suppressed eligibility checks")
        return allowed
    }

    fun dailyUsage(context: Context): Pair<Int, Int> = history(context, System.currentTimeMillis()).size to budget

    fun statusText(context: Context): String {
        val now = System.currentTimeMillis()
        val until = blockedUntil(context)
        val count = history(context, now).size
        val usage = "$count / $budget requests in the last 24 hours on this installation."
        return when {
            until > now -> "Metron paused until " + DateFormat.getDateTimeInstance().format(Date(until)) + ". " + usage
            !enabled(context) -> "Metron network access is off. Cached information remains available."
            count >= budget -> "Local safety budget reached. Requests resume as the 24-hour window clears. " + usage
            else -> usage
        }
    }

    private fun check(context: Context, now: Long, epoch: Long) {
        val failure = when {
            !foregroundState.value || epoch != foregroundEpoch -> ArcMetronException(0, "Metron requests paused outside the active ARC screen.")
            !enabled(context) -> ArcMetronException(0, "Metron network access is off.")
            blockedUntil(context) > now -> ArcMetronException(429, "Metron is paused until its rate limit resets.")
            history(context, now).size >= budget -> ArcMetronException(429, "ARC's local Metron safety budget is exhausted.")
            else -> null
        }
        if (failure != null) {
            ArcMetronDiagnostics.record("Blocked API calls")
            throw failure
        }
    }

    private fun pause(context: Context, until: Long) {
        if (until <= 0) return
        val next = maxOf(blockedUntil(context), until)
        volatileBlock = next
        prefs(context).edit().putLong("blocked_until", next).commit()
    }

    suspend fun get(context: Context, rawUrl: String, token: String, maxBytes: Int = 1_500_000, feature: String = "Other metadata"): String =
        withContext(Dispatchers.IO) {
            val epoch = foregroundEpoch
            val app = context.applicationContext
            val url = rawUrl.toHttpUrl()
            require(url.isHttps && url.host == "metron.cloud" && url.port == 443 &&
                url.username.isEmpty() && url.password.isEmpty() && url.encodedPath.startsWith("/api/"))
            mutex.withLock {
                var now = System.currentTimeMillis()
                check(app, now, epoch)
                val stamps = history(app, now)
                val last = stamps.lastOrNull() ?: 0L
                // Handle clock changes conservatively, without queuing a multi-hour delay.
                if (last > now + interval) {
                    pause(app, last + interval)
                    throw ArcMetronException(429, "Metron safety pause after clock change.")
                }
                val wait = last + interval - now
                if (wait > 0) delay(wait)
                currentCoroutineContext().ensureActive()
                now = System.currentTimeMillis()
                check(app, now, epoch)
                val current = history(app, now)
                // Persist reservation BEFORE sending. A crash cannot reset the budget.
                if (!prefs(app).edit().putString("requests", (current + now).joinToString(",")).commit()) {
                    throw ArcMetronException(0, "Unable to save Metron safety state.")
                }
                val request = Request.Builder().url(url).get()
                    .header("Authorization", "Bearer " + token.trim())
                    .header("Accept", "application/json")
                    .header("User-Agent", "ARC/2 (comic metadata; rate-limited)")
                    .build()
                currentCoroutineContext().ensureActive()
                check(app, System.currentTimeMillis(), epoch)
                try {
                    ArcMetronDiagnostics.apiAttempt(feature)
                    client.newCall(request).execute().use { response ->
                        ArcMetronDiagnostics.record("API HTTP " + response.code)
                        pause(app, ArcMetronPolicy.blockUntil(System.currentTimeMillis(), response.code) { response.header(it) })
                        if (!response.isSuccessful) throw ArcMetronException(response.code, "Metron returned HTTP " + response.code)
                        val stream = response.body?.byteStream() ?: throw IOException("Empty Metron response")
                        val output = ByteArrayOutputStream()
                        stream.use {
                            val buffer = ByteArray(8192)
                            while (true) {
                                val size = it.read(buffer)
                                if (size < 0) break
                                if (output.size() + size > maxBytes) throw IOException("Oversized Metron response")
                                output.write(buffer, 0, size)
                            }
                        }
                        output.toString("UTF-8")
                    }
                } catch (e: ArcMetronException) {
                    throw e
                } catch (e: IOException) {
                    // Transport errors must not create retry storms across features.
                    pause(app, System.currentTimeMillis() + 5 * ArcMetronPolicy.MINUTE)
                    throw e
                }
            }
        }
}
