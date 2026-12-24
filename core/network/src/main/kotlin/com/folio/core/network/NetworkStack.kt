package com.folio.core.network

import android.content.Context
import android.util.Log
import android.webkit.CookieManager
import dagger.hilt.android.qualifiers.ApplicationContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.brotli.Brotli
import okhttp3.zstd.Zstd
import okhttp3.CompressionInterceptor
import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Singleton
class PersistentCookieJar @Inject constructor(@ApplicationContext context: Context) : CookieJar {
    private val preferences = context.getSharedPreferences("folio_http_cookies", Context.MODE_PRIVATE)
    private val cookies = ConcurrentHashMap<String, String>().apply {
        preferences.all.forEach { (key, raw) ->
            if (raw is String) put(key, raw)
        }
    }

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        cookies.forEach { cookie ->
            val key = cookieKey(cookie)
            CookieManager.getInstance().setCookie(url.toString(), cookie.toString())
            if (cookie.persistent && cookie.expiresAt <= System.currentTimeMillis()) {
                this.cookies.remove(key)
                preferences.edit().remove(key).apply()
            } else {
                val value = cookie.toString()
                this.cookies[key] = value
                preferences.edit().putString(key, value).apply()
            }
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        val stored = cookies.mapNotNull { (key, raw) ->
            val meta = parseCookieKey(key) ?: return@mapNotNull null
            val rawWithDomain = if (meta.hostOnly || "domain=" in raw.lowercase()) raw else "$raw; domain=${meta.domain}"
            Cookie.parse(url, rawWithDomain)
                ?.takeIf { it.expiresAt > now && it.matches(url) }
        }
        val webViewCookies = CookieManager.getInstance().getCookie(url.toString())
            ?.split(';')
            ?.mapNotNull { Cookie.parse(url, it.trim())?.takeIf { cookie -> cookie.matches(url) } }
            .orEmpty()
        // Prefer fresh WebView cookies over persisted copies when both share name/domain/path.
        return (webViewCookies + stored).distinctBy { Triple(it.name, it.domain, it.path) }
    }

    fun saveWebViewCookies(url: HttpUrl) {
        CookieManager.getInstance().getCookie(url.toString())?.split(';')?.forEach { raw ->
            Cookie.parse(url, raw.trim())?.let { cookie ->
                val persistent = cookie.asWebViewCookie(url)
                val key = cookieKey(persistent)
                val value = persistent.toString()
                cookies[key] = value
                preferences.edit().putString(key, value).apply()
            }
        }
    }

    private data class CookieKeyMeta(val domain: String, val path: String, val hostOnly: Boolean)

    private fun cookieKey(cookie: Cookie): String {
        val scope = if (cookie.hostOnly) "host" else "domain"
        return "${cookie.name}\u0000${cookie.domain}\u0000${cookie.path}\u0000$scope"
    }

    private fun parseCookieKey(key: String): CookieKeyMeta? {
        if ('\u0000' in key) {
            val parts = key.split('\u0000')
            if (parts.size != 4) return null
            return CookieKeyMeta(domain = parts[1], path = parts[2], hostOnly = parts[3] == "host")
        }
        // Legacy fallback for keys persisted before NUL-delimited format.
        val hostOnly = key.endsWith("|host")
        val withoutScope = key.removeSuffix("|host").removeSuffix("|domain")
        val sep = withoutScope.lastIndexOf('@')
        if (sep < 0) return null
        return CookieKeyMeta(domain = withoutScope.substring(sep + 1), path = "/", hostOnly = hostOnly)
    }

    private fun Cookie.asWebViewCookie(url: HttpUrl): Cookie {
        if (name != "cf_clearance") return this
        return Cookie.Builder()
            .name(name)
            .value(value)
            .path(path)
            .secure()
            .apply {
                if (hostOnly) hostOnlyDomain(url.host) else domain(domain)
                if (persistent) expiresAt(expiresAt)
                if (httpOnly) httpOnly()
            }
            .build()
    }
}

@Singleton
class FolioNetworkConfig @Inject constructor() {
    @Volatile
    var userAgent: String = "Folio/1.0"
}

class UserAgentInterceptor(private val config: FolioNetworkConfig) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val request = if (original.header("User-Agent") == null) original.newBuilder().header("User-Agent", config.userAgent).build() else original
        return chain.proceed(request)
    }
}

class RateLimitInterceptor(
    private val requestsPerSecond: Double = 2.0,
    private val burst: Int = 2,
) : Interceptor {
    private data class Bucket(var tokens: Double, var lastRefillNanos: Long)
    private val buckets = ConcurrentHashMap<String, Bucket>()

    init {
        require(requestsPerSecond > 0.0 && burst > 0)
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val host = chain.request().url.host
        while (true) {
            val waitNanos = synchronized(buckets.computeIfAbsent(host) { Bucket(burst.toDouble(), System.nanoTime()) }) {
                val bucket = buckets.getValue(host)
                val now = System.nanoTime()
                bucket.tokens = (bucket.tokens + (now - bucket.lastRefillNanos) / 1_000_000_000.0 * requestsPerSecond).coerceAtMost(burst.toDouble())
                bucket.lastRefillNanos = now
                if (bucket.tokens >= 1.0) {
                    bucket.tokens -= 1.0
                    0L
                } else {
                    ((1.0 - bucket.tokens) / requestsPerSecond * 1_000_000_000.0).toLong()
                }
            }
            if (waitNanos == 0L) break
            try {
                TimeUnit.NANOSECONDS.sleep(waitNanos)
            } catch (interrupted: InterruptedException) {
                Thread.currentThread().interrupt()
                throw IOException("Rate-limit wait interrupted", interrupted)
            }
        }
        return chain.proceed(chain.request())
    }
}

class SensitiveHeaderRedactingLogger(
    private val enabled: Boolean = true,
    private val sink: (String) -> Unit = { Log.d("FolioHttp", it) },
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        if (!enabled) return chain.proceed(chain.request())
        val request = chain.request()
        sink("--> ${request.method} ${request.url}")
        request.headers.forEach { (name, value) ->
            sink("${name}: ${if (name.lowercase() in SENSITIVE_HEADERS) REDACTED else value}")
        }
        val response = chain.proceed(request)
        sink("<-- ${response.code} ${request.url}")
        response.headers.forEach { (name, value) ->
            sink("${name}: ${if (name.lowercase() in SENSITIVE_HEADERS) REDACTED else value}")
        }
        return response
    }

    private companion object {
        const val REDACTED = "██"
        val SENSITIVE_HEADERS =
            setOf("authorization", "cookie", "set-cookie", "proxy-authorization", "x-api-key", "x-auth-token", "x-access-token")
    }
}

fun interface WebViewChallengeSolver {
    suspend fun solve(url: HttpUrl): List<Cookie>
}

class CloudflareBypassInterceptor(
    private val cookieJar: CookieJar,
    private val solver: WebViewChallengeSolver,
    private val timeoutSeconds: Long = 120,
) : Interceptor {
    private val locks = ConcurrentHashMap<String, Mutex>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.proceed(chain.request())
        if (!original.isCloudflareChallenge()) return original
        val url = original.request.url
        val lock = locks.computeIfAbsent(url.host) { Mutex() }
        if (!awaitSolve(url, lock)) return original
        original.close()
        return chain.proceed(chain.request())
    }

    private fun awaitSolve(url: HttpUrl, lock: Mutex): Boolean {
        val result = CompletableFuture<Boolean>()
        val job = scope.launch {
            try {
                result.complete(lock.withLock {
                    if (cookieJar.loadForRequest(url).any { it.name == "cf_clearance" }) true
                    else {
                        val cookies = solver.solve(url)
                        cookieJar.saveFromResponse(url, cookies)
                        cookieJar.loadForRequest(url).any { it.name == "cf_clearance" }
                    }
                })
            } catch (error: Exception) {
                result.completeExceptionally(error)
            }
        }
        return try {
            result.get(timeoutSeconds, TimeUnit.SECONDS)
        } catch (interrupted: InterruptedException) {
            job.cancel()
            Thread.currentThread().interrupt()
            false
        } catch (_: Exception) {
            job.cancel()
            false
        }
    }

    private fun Response.isCloudflareChallenge(): Boolean {
        if (code != 403 && code != 503) return false
        if (header("cf-mitigated").equals("challenge", ignoreCase = true)) return true
        val body = peekBody(MAX_CHALLENGE_BODY_BYTES).string().lowercase()
        return "cf-turnstile" in body || "cf-chl-" in body || "cloudflare" in body && "challenge" in body
    }

    private companion object {
        const val MAX_CHALLENGE_BODY_BYTES = 64L * 1024
    }
}
