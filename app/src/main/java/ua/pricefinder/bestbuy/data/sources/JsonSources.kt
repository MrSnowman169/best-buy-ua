package ua.pricefinder.bestbuy.data.sources

import org.jsoup.Jsoup
import ua.pricefinder.bestbuy.data.Offer
import ua.pricefinder.bestbuy.data.SourceKind
import java.net.URLDecoder

/** Prom.ua embeds the search listing as JSON inside the page. Sells both new and used goods. */
object Prom : Source {
    override val id = "prom"
    override val verified = true
    override val name = "Prom"
    override val kind = SourceKind.MARKETPLACE
    override val handlesUsed = true

    override suspend fun search(query: String, used: Boolean, env: SourceEnv, refurbished: Boolean): List<Offer> {
        val term = when {
            refurbished -> "$query відновлений"
            used -> "$query б/у"
            else -> query
        }
        val html = env.http.get("https://prom.ua/ua/search?search_term=${enc(term)}")
        val marker = html.indexOf("window.ApolloCacheState")
        if (marker < 0) return emptyList()
        val json = extractJsonObject(html, marker) ?: return emptyList()
        val cache = lenientJson.parseToJsonElement(json)["_FAST_CACHE"] ?: return emptyList()
        val listing = (cache as? kotlinx.serialization.json.JsonObject)
            ?.entries?.firstOrNull { it.key.startsWith("SearchListingQuery") }?.value
            ?: return emptyList()
        return listing["result"]["listing"]["page"]["products"].arr.mapNotNull { item ->
            val p = item["product"] ?: return@mapNotNull null
            val pid = p["id"].str ?: return@mapNotNull null
            val title = p["name"].str ?: return@mapNotNull null
            val price = (p["discountedPrice"].dbl ?: p["price"].dbl)?.takeIf { it > 0 } ?: return@mapNotNull null
            val company = p["company"]
            val stats = company["opinionStats"]
            val presence = p["presence"]
            offer(
                this, title, "https://prom.ua/ua/p$pid-${p["urlText"].str.orEmpty()}.html", price,
                oldPrice = p["price"].dbl,
                image = p["image400x400"].str ?: p["image"].str,
                inStock = presence["isAvailable"].bool ?: (presence["presence"].str != "not_avail"),
                used = used,
                seller = company["name"].str,
                rating = stats["opinionPositivePercent"].dbl?.let { (it / 20.0).toFloat() },
                reviews = stats["opinionTotal"].dbl?.toInt(),
            )
        }
    }
}

/** Citrus is a Next.js site: products sit in the __NEXT_DATA__ script. */
object Citrus : Source {
    override val id = "citrus"
    override val name = "Citrus"
    override val kind = SourceKind.SHOP
    override val handlesUsed = true
    private const val BASE = "https://citrus.ua"

    override suspend fun search(query: String, used: Boolean, env: SourceEnv, refurbished: Boolean): List<Offer> {
        val url = "$BASE/search/?query=${enc(query)}"
        val data = Jsoup.parse(env.http.get(url), url).selectFirst("script#__NEXT_DATA__")?.data() ?: return emptyList()
        val props = lenientJson.parseToJsonElement(data)["props"]["pageProps"]
        // A query that names a whole category ("samsung s24") is redirected to the category page,
        // which keeps the same product list one level deeper.
        val products = props["products"].arr.ifEmpty { props["data"]["products"].arr }
        return products.mapNotNull { p ->
            val title = p["name"].str ?: return@mapNotNull null
            val path = p["url"].str ?: return@mapNotNull null
            val price = p["prices"]["price"].dbl?.takeIf { it > 0 } ?: return@mapNotNull null
            offer(
                this, title, if (path.startsWith("http")) path else BASE + path, price,
                oldPrice = p["prices"]["old"].dbl,
                image = p["image"].str?.let(::unwrapNextImage),
                inStock = p["status"]["type"].str != "OUT_OF_STOCK",
                rating = p["reviews"]["rating"].dbl?.toFloat(),
                reviews = p["reviews"]["commentsCount"].dbl?.toInt(),
            )
        }
    }

    /** "/_next/image/?url=https%3A%2F%2Fcdn...jpg&w=256" -> "https://cdn...jpg" */
    private fun unwrapNextImage(src: String): String {
        val raw = src.substringAfter("url=", "").substringBefore("&")
        return if (raw.isNotEmpty()) URLDecoder.decode(raw, "UTF-8") else if (src.startsWith("/")) BASE + src else src
    }
}

/** OLX classifieds: the main place for used goods. Public listing endpoint, one request. */
object Olx : Source {
    override val id = "olx"
    override val name = "OLX"
    override val kind = SourceKind.CLASSIFIEDS
    override val handlesUsed = true

    override suspend fun search(query: String, used: Boolean, env: SourceEnv, refurbished: Boolean): List<Offer> {
        // Refurbished goods are advertised under either state, so they are found by wording instead.
        val term = if (refurbished) "$query відновлений" else query
        val state = if (refurbished) "" else "&filter_enum_state%5B0%5D=" + (if (used) "used" else "new")
        val url = "https://www.olx.ua/api/v1/offers/?offset=0&limit=40&query=${enc(term)}&currency=UAH$state"
        val root = lenientJson.parseToJsonElement(env.http.get(url, accept = "application/json"))
        return root["data"].arr.mapNotNull { ad ->
            val title = ad["title"].str ?: return@mapNotNull null
            val link = ad["url"].str ?: return@mapNotNull null
            val params = ad["params"].arr
            val priceParam = params.firstOrNull { it["key"].str == "price" }?.get("value")
            // Skip "exchange"/"free" ads and prices in foreign currency we cannot compare.
            if (priceParam["currency"].str != "UAH") return@mapNotNull null
            val price = priceParam["value"].dbl?.takeIf { it > 0 } ?: return@mapNotNull null
            val adState = params.firstOrNull { it["key"].str == "state" }?.get("value")?.get("key").str
            offer(
                this, title, link, price,
                image = ad["photos"].arr.firstOrNull()?.get("link").str
                    ?.replace("{width}", "400")?.replace("{height}", "400"),
                used = adState == "used" || (adState == null && used),
                seller = ad["user"]["name"].str,
            )
        }
    }
}
