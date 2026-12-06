package ua.pricefinder.bestbuy.data.net

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.view.View
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import ua.pricefinder.bestbuy.BuildConfig
import kotlin.coroutines.resume

/**
 * Loads a page in an off-screen WebView and reads the rendered result.
 *
 * Some shops build their search results with JavaScript, so the plain HTML has
 * no products in it. For those we open the page exactly like a browser would and
 * then run a small read-only script that collects the product tiles.
 */
class WebScraper(private val appContext: Context) {

    // WebViews are heavy; never run more than two at once.
    private val slots = Semaphore(2)

    /**
     * Opens [url], then repeatedly evaluates [script] until it returns a non-empty
     * JSON array (or [timeoutMs] passes). Returns the script's JSON text, "[]" if
     * nothing was found.
     */
    suspend fun load(url: String, script: String, timeoutMs: Long = 18_000): String = slots.withPermit {
        val host = Uri.parse(url).host.orEmpty()
        delay(RateLimiter.reserve(host))
        withContext(Dispatchers.Main) {
            val webView = create()
            try {
                webView.loadUrl(url)
                poll(webView, script, timeoutMs)
            } finally {
                webView.stopLoading()
                webView.destroy()
            }
        }
    }

    /** Debug helper: returns the fully rendered HTML of [url] after [waitMs]. */
    suspend fun renderedHtml(url: String, waitMs: Long, script: String? = null): String = slots.withPermit {
        delay(RateLimiter.reserve(Uri.parse(url).host.orEmpty()))
        withContext(Dispatchers.Main) {
            val webView = create()
            try {
                webView.loadUrl(url)
                if (script != null) {
                    delay(waitMs / 2)
                    webView.eval(script)
                    delay(waitMs / 2)
                } else {
                    delay(waitMs)
                }
                decode(webView.eval("document.documentElement.outerHTML")).orEmpty()
            } finally {
                webView.stopLoading()
                webView.destroy()
            }
        }
    }

    private suspend fun poll(webView: WebView, script: String, timeoutMs: Long): String {
        val started = System.currentTimeMillis()
        var last = ""
        var stableRounds = 0
        delay(1200)
        while (System.currentTimeMillis() - started < timeoutMs) {
            val result = decode(webView.eval(script)).orEmpty()
            val hasItems = result.length > 2 && result.startsWith("[")
            if (hasItems) {
                // Wait until the list stops growing so lazily rendered tiles are included.
                if (result.length == last.length) stableRounds++ else stableRounds = 0
                last = result
                if (stableRounds >= 1) return result
            }
            delay(700)
        }
        return last.ifEmpty { "[]" }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun create(): WebView {
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        return WebView(appContext).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.userAgentString = USER_AGENT
            // We only need text: skipping images keeps traffic to the shop minimal.
            settings.blockNetworkImage = true
            settings.loadsImagesAutomatically = false
            settings.mediaPlaybackRequiresUserGesture = true
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    // Stay in the WebView; never hand links off to other apps.
                    val scheme = request.url.scheme
                    return scheme != "http" && scheme != "https"
                }

                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                    // Drop fonts/media/trackers we have no use for.
                    val path = request.url.path.orEmpty().lowercase()
                    val blocked = BLOCKED_EXT.any { path.endsWith(it) } ||
                        BLOCKED_HOSTS.any { request.url.host.orEmpty().contains(it) }
                    return if (blocked) WebResourceResponse("text/plain", "utf-8", null) else null
                }
            }
            // Give the page a real viewport so lazy lists render their items.
            measure(
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(6000, View.MeasureSpec.EXACTLY),
            )
            layout(0, 0, 1080, 6000)
        }
    }

    private suspend fun WebView.eval(script: String): String? = suspendCancellableCoroutine { cont ->
        evaluateJavascript(script) { value -> if (cont.isActive) cont.resume(value) }
    }

    /** evaluateJavascript hands back a JSON-encoded value; unwrap string results. */
    private fun decode(raw: String?): String? {
        if (raw == null || raw == "null") return null
        return runCatching { Json.decodeFromString<String>(raw) }.getOrNull()
    }

    private companion object {
        val BLOCKED_EXT = listOf(".woff", ".woff2", ".ttf", ".otf", ".mp4", ".webm", ".mp3", ".png", ".jpg", ".jpeg", ".gif", ".webp", ".avif")
        val BLOCKED_HOSTS = listOf(
            "google-analytics", "googletagmanager", "doubleclick", "facebook.net", "facebook.com", "hotjar",
            "clarity.ms", "criteo", "tiktok", "esputnik",
        )
    }
}
