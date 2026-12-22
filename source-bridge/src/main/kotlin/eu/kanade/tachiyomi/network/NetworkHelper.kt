package eu.kanade.tachiyomi.network

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.OkHttpClient
import org.json.JSONTokener
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean

object ExtensionNetworkClient {
    @Volatile
    var client: OkHttpClient = OkHttpClient()
}

class NetworkHelper(val client: OkHttpClient = ExtensionNetworkClient.client)

class JavaScriptEngine(context: Context) {
    private val context = context.applicationContext

    @Suppress("UNCHECKED_CAST")
    suspend fun <T> evaluate(script: String): T = suspendCancellableCoroutine { continuation ->
        val main = Handler(Looper.getMainLooper())
        main.post {
            if (!continuation.isActive) return@post
            val webView = WebView(context)
            val finished = AtomicBoolean(false)
            val timeout = Runnable {
                if (finished.compareAndSet(false, true)) {
                    if (continuation.isActive) continuation.resumeWithException(TimeoutException("JavaScript evaluation timed out"))
                    webView.destroy()
                }
            }
            webView.settings.javaScriptEnabled = true
            webView.settings.allowFileAccess = false
            webView.settings.allowContentAccess = false
            webView.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) {
                    view.evaluateJavascript(script) { encoded ->
                        if (finished.compareAndSet(false, true) && continuation.isActive) {
                            val value = runCatching { JSONTokener(encoded).nextValue() }.getOrDefault(encoded)
                            continuation.resume(value as T)
                        }
                        main.removeCallbacks(timeout)
                        view.destroy()
                    }
                }
            }
            continuation.invokeOnCancellation {
                main.post { finished.set(true); main.removeCallbacks(timeout); webView.destroy() }
            }
            main.postDelayed(timeout, 15_000)
            webView.loadDataWithBaseURL("https://localhost/", "<html></html>", "text/html", "UTF-8", null)
        }
    }
}
