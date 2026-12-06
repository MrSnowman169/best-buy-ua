package ua.pricefinder.bestbuy.data.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import android.util.Log
import okhttp3.Call
import ua.pricefinder.bestbuy.BuildConfig
import okhttp3.Callback
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

const val USER_AGENT =
    "Mozilla/5.0 (Linux; Android 14; Pixel 7 Pro) AppleWebKit/537.36 (KHTML, like Gecko) " +
        "Chrome/131.0.0.0 Mobile Safari/537.36"

class HttpException(val code: Int, url: String) : IOException("HTTP $code for $url")

/** Waits for the site's rate-limit slot before every request (redirects included). */
private class RateLimitInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val wait = RateLimiter.reserve(chain.request().url.host)
        if (wait > 0) {
            try {
                Thread.sleep(wait)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                throw IOException("interrupted", e)
            }
        }
        // Debug builds log every outgoing request so the 1 request/second rule can be audited from logcat.
        if (BuildConfig.DEBUG) Log.d("BestBuyNet", RateLimiter.siteKey(chain.request().url.host) + " " + chain.request().url.host)
        return chain.proceed(chain.request())
    }
}

/** Session-only cookies: some shops set a cookie on a redirect and expect it back. */
private class MemoryCookieJar : CookieJar {
    private val store = ConcurrentHashMap<String, List<Cookie>>()
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val key = RateLimiter.siteKey(url.host)
        val merged = (store[key].orEmpty().filter { old -> cookies.none { it.name == old.name } } + cookies)
        store[key] = merged.takeLast(40)
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> =
        store[RateLimiter.siteKey(url.host)].orEmpty().filter { it.matches(url) }
}

class Http {
    /** Used for shop pages and product images — every request is rate limited per site. */
    val shopClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(40, TimeUnit.SECONDS)
        .cookieJar(MemoryCookieJar())
        // Network interceptor: also runs for every redirect hop.
        .addNetworkInterceptor(RateLimitInterceptor())
        .build()

    /** Used only for the assistant APIs (Gemini, OpenRouter). */
    val apiClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        // Some services keep a slow answer alive with padding bytes, which defeats the read timeout.
        .callTimeout(75, TimeUnit.SECONDS)
        .build()

    /** GET a shop page as text. Throws [HttpException] on a non-2xx answer. */
    suspend fun get(url: String, accept: String = "text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.8"): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", accept)
            .header("Accept-Language", "uk-UA,uk;q=0.9,ru;q=0.8,en;q=0.7")
            .build()
        return withContext(Dispatchers.IO) {
            shopClient.newCall(request).await().use { response ->
                if (!response.isSuccessful) throw HttpException(response.code, url)
                response.body?.string().orEmpty()
            }
        }
    }
}

suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (cont.isActive) cont.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            if (cont.isActive) cont.resume(response) else response.close()
        }
    })
}
