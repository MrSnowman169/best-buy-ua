package ua.pricefinder.bestbuy

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import ua.pricefinder.bestbuy.data.Ai
import ua.pricefinder.bestbuy.data.Gemini
import ua.pricefinder.bestbuy.data.OpenRouter
import ua.pricefinder.bestbuy.data.Prefs
import ua.pricefinder.bestbuy.data.SearchEngine
import ua.pricefinder.bestbuy.data.net.Http
import ua.pricefinder.bestbuy.data.net.WebScraper
import ua.pricefinder.bestbuy.data.sources.SourceEnv

class App : Application(), SingletonImageLoader.Factory {
    val http by lazy { Http() }
    val web by lazy { WebScraper(this) }
    val prefs by lazy { Prefs(this) }
    val ai by lazy { Ai(Gemini(http.apiClient), OpenRouter(http.apiClient)) }
    val env by lazy { SourceEnv(http, web) }
    val engine by lazy { SearchEngine(env) }

    /** Product thumbnails go through the same rate-limited client as the pages themselves. */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { http.shopClient })) }
            .crossfade(true)
            .build()
}
