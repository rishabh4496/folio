package com.folio.core.network

import android.app.Activity
import android.app.Application
import android.app.Dialog
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import okhttp3.Cookie
import okhttp3.HttpUrl
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

@Singleton
class AndroidWebViewChallengeSolver @Inject constructor(
    application: Application,
    private val cookieJar: PersistentCookieJar,
) : WebViewChallengeSolver {
    private val activityProvider = CurrentActivityProvider(application)

    override suspend fun solve(url: HttpUrl): List<Cookie> {
        val passiveResult = withContext(Dispatchers.Main.immediate) {
            val webView = createWebView(applicationContext(), url)
            try {
                webView.loadUrl(url.toString())
                withTimeoutOrNull(PASSIVE_TIMEOUT_MS) { awaitCookieOrInteraction(webView, url) } ?: PassiveResult.FAILED
            } finally {
                webView.destroy()
            }
        }
        if (passiveResult != PassiveResult.SOLVED) {
            if (passiveResult != PassiveResult.NEEDS_INTERACTION) return emptyList()
            val activity = activityProvider.current.get()?.takeUnless { it.isFinishing || it.isDestroyed } ?: return emptyList()
            withContext(Dispatchers.Main.immediate) {
                val dialog = Dialog(activity)
                val webView = createWebView(activity, url)
                dialog.setContentView(webView, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                dialog.show()
                try {
                    webView.loadUrl(url.toString())
                    withTimeoutOrNull(INTERACTIVE_TIMEOUT_MS) {
                        awaitCookieOrInteraction(webView, url, interactionOnly = true) { dialog.isShowing }
                    }
                } finally {
                    dialog.dismiss()
                    webView.destroy()
                }
            } ?: return emptyList()
        }
        CookieManager.getInstance().flush()
        cookieJar.saveWebViewCookies(url)
        return cookieJar.loadForRequest(url).filter { it.name == "cf_clearance" }
    }

    private fun applicationContext(): Context = activityProvider.application

    private fun createWebView(context: Context, url: HttpUrl): WebView = WebView(context).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                request.url.host != url.host
        }
    }

    private suspend fun awaitCookieOrInteraction(
        webView: WebView,
        url: HttpUrl,
        interactionOnly: Boolean = false,
        shouldContinue: () -> Boolean = { true },
    ): PassiveResult? = suspendCancellableCoroutine { continuation ->
        val handler = Handler(Looper.getMainLooper())
        val poll = object : Runnable {
            override fun run() {
                if (!shouldContinue()) {
                    if (continuation.isActive) continuation.resume(PassiveResult.FAILED)
                    return
                }
                val cookie = CookieManager.getInstance().getCookie(url.toString()).orEmpty()
                if (cookie.split(';').any { it.trim().startsWith("cf_clearance=") }) {
                    if (continuation.isActive) continuation.resume(PassiveResult.SOLVED)
                    return
                }
                webView.evaluateJavascript(
                    "document.documentElement && document.documentElement.outerHTML.toLowerCase()",
                ) { text ->
                    val body = text.orEmpty().lowercase()
                    val needsInteraction = "turnstile" in body || "cf-chl-widget" in body || "verify you are human" in body
                    if (needsInteraction && !interactionOnly) {
                        if (continuation.isActive) continuation.resume(PassiveResult.NEEDS_INTERACTION)
                    } else if (continuation.isActive) {
                        handler.postDelayed(this, POLL_INTERVAL_MS)
                    }
                }
            }
        }
        handler.post(poll)
        continuation.invokeOnCancellation { handler.removeCallbacks(poll) }
    }

    private enum class PassiveResult { SOLVED, NEEDS_INTERACTION, FAILED }

    private companion object {
        const val PASSIVE_TIMEOUT_MS = 15_000L
        const val INTERACTIVE_TIMEOUT_MS = 120_000L
        const val POLL_INTERVAL_MS = 500L
    }
}

private class CurrentActivityProvider(val application: Application) : Application.ActivityLifecycleCallbacks {
    val current = AtomicReference<Activity?>()

    init {
        application.registerActivityLifecycleCallbacks(this)
    }

    override fun onActivityResumed(activity: Activity) {
        current.set(activity)
    }

    override fun onActivityPaused(activity: Activity) {
        current.compareAndSet(activity, null)
    }

    override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivityDestroyed(activity: Activity) {
        current.compareAndSet(activity, null)
    }
}
