package ua.pricefinder.bestbuy.data.sources

import kotlinx.coroutines.CancellationException
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.net.URI

/** One shop selling a product that a price-comparison site lists. */
data class ShopOffer(val shop: String, val price: Double, val url: String, val inStock: Boolean = true)

/**
 * Price-comparison sites answer a search with "from 27 489 ₴ in 31 shops". This reads the product page
 * behind such a result and returns the shops themselves, so the cheapest ones can be shown right away.
 *
 * Costs exactly one page request per call (rate limited like every other request to that site).
 */
object AggregatorOffers {
    private val HOSTS = mapOf("hotline" to "hotline.ua", "pn" to "pn.com.ua")

    fun supports(sourceId: String): Boolean = sourceId in HOSTS

    /** Shops selling the product behind [productUrl] (an Offer.url from that source), cheapest first. Empty if none/unparseable. */
    suspend fun fetch(sourceId: String, productUrl: String, env: SourceEnv): List<ShopOffer> {
        val domain = HOSTS[sourceId] ?: return emptyList()
        val url = productUrl.substringBefore('#')
        if (!isOn(url, domain)) return emptyList()
        return try {
            val html = env.http.get(url)
            when (sourceId) {
                "hotline" -> parseHotlineOffers(html, url)
                "pn" -> parsePnOffers(Jsoup.parse(html, url))
                else -> emptyList()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun isOn(url: String, domain: String): Boolean {
        val host = try {
            URI(url).host
        } catch (e: Exception) {
            null
        } ?: return false
        return host == domain || host.endsWith(".$domain")
    }
}

/** Cheapest first, one line per shop (a shop may list the same product several times). */
private fun List<ShopOffer>.cheapestPerShop(): List<ShopOffer> =
    sortedBy { it.price }.distinctBy { it.shop.lowercase() }

// ---------------------------------------------------------------------------------------------
// Hotline
// ---------------------------------------------------------------------------------------------

private val HOTLINE_OFFERS = Regex(""""?offers"?:\{"?edges"?:\[""")
private val NEW_CONDITION = Regex("""нов|new""", RegexOption.IGNORE_CASE)

/**
 * Hotline renders shop rows without prices; the prices sit in the page state the server embeds
 * (`window.__NUXT__ = (function(a, b, ...) { return {...} }(value, value, ...))`), under
 * `offers.edges[].node`. Repeated values are replaced there by the function's parameters,
 * so a price can read `price:27489` as well as `price:f`.
 *
 * Offers that are not new (marked-down, used) are left out.
 */
internal fun parseHotlineOffers(html: String, pageUrl: String = "https://hotline.ua/"): List<ShopOffer> {
    val stateAt = html.indexOf("__NUXT__")
    if (stateAt < 0) return emptyList()
    val vars = stateVariables(html, stateAt)
    val list = HOTLINE_OFFERS.find(html, stateAt) ?: return emptyList()
    val open = list.range.last
    val end = closingIndex(html, open)
    if (end < 0) return emptyList()

    fun value(token: String?): String? = token?.trim()?.let { vars[it] ?: it }
    fun text(token: String?): String? = value(token)?.takeIf { it.startsWith('"') }?.let {
        try {
            lenientJson.parseToJsonElement(it).str
        } catch (e: Exception) {
            null
        }
    }?.trim()?.takeIf { it.isNotEmpty() }
    fun number(token: String?): Double? = value(token)?.trim('"')?.toDoubleOrNull()

    return splitTopLevel(html, open + 1, end - 1).mapNotNull { edge ->
        val node = objectFields(objectFields(edge)["node"] ?: edge)
        val price = number(node["price"])?.takeIf { it > 0 } ?: return@mapNotNull null
        val link = text(node["conversionUrl"]) ?: return@mapNotNull null
        val shop = text(node["firmTitle"])
            ?: text(objectFields(node["firmExtraInfo"].orEmpty())["website"])
            ?: return@mapNotNull null
        if (value(node["visible"]) == "false") return@mapNotNull null
        val condition = text(node["condition"])
        val isNew = when {
            condition != null -> NEW_CONDITION.containsMatchIn(condition)
            else -> (number(node["conditionId"]) ?: 0.0) == 0.0
        }
        if (!isNew) return@mapNotNull null
        ShopOffer(shop, price, absoluteUrl(pageUrl, link))
    }.cheapestPerShop()
}

/** Parameter name -> literal source text for a state written as `(function(a,b){...}(1,"x"))`. */
internal fun stateVariables(html: String, from: Int): Map<String, String> {
    val head = "(function("
    val fn = html.indexOf(head, from)
    // A plain `__NUXT__={...}` state has no parameters to resolve.
    if (fn < 0 || fn - from > 40) return emptyMap()
    val namesEnd = html.indexOf(')', fn + head.length)
    if (namesEnd < 0) return emptyMap()
    val names = html.substring(fn + head.length, namesEnd).split(',').map { it.trim() }
    val bodyOpen = html.indexOf('{', namesEnd)
    if (bodyOpen < 0) return emptyMap()
    var argsOpen = closingIndex(html, bodyOpen)
    if (argsOpen < 0) return emptyMap()
    while (argsOpen < html.length && (html[argsOpen] == ')' || html[argsOpen].isWhitespace())) argsOpen++
    if (argsOpen >= html.length || html[argsOpen] != '(') return emptyMap()
    val argsEnd = closingIndex(html, argsOpen)
    if (argsEnd < 0) return emptyMap()
    val values = splitTopLevel(html, argsOpen + 1, argsEnd - 1)
    return names.zip(values).toMap()
}

/**
 * Index right after the bracket closing the `{`, `[` or `(` at [open]; -1 if it never closes.
 * Brackets inside double-quoted strings are ignored.
 */
internal fun closingIndex(text: String, open: Int): Int {
    var depth = 0
    var i = open
    while (i < text.length) {
        when (text[i]) {
            '"' -> i = stringEnd(text, i)
            '{', '[', '(' -> depth++
            '}', ']', ')' -> if (--depth == 0) return i + 1
        }
        i++
    }
    return -1
}

/** Index of the quote closing the string that opens at [open] (or the last index of [text]). */
private fun stringEnd(text: String, open: Int): Int {
    var i = open + 1
    while (i < text.length && text[i] != '"') {
        if (text[i] == '\\') i++
        i++
    }
    return minOf(i, text.length - 1)
}

/** Splits `text[from, to)` at commas that are outside strings and nested brackets; pieces are trimmed. */
internal fun splitTopLevel(text: String, from: Int = 0, to: Int = text.length): List<String> {
    val out = ArrayList<String>()
    var depth = 0
    var last = from
    var i = from
    while (i < to) {
        when (text[i]) {
            '"' -> i = stringEnd(text, i)
            '{', '[', '(' -> depth++
            '}', ']', ')' -> depth--
            ',' -> if (depth == 0) {
                out += text.substring(last, i).trim()
                last = i + 1
            }
        }
        i++
    }
    if (last < to) text.substring(last, to).trim().takeIf { it.isNotEmpty() }?.let { out += it }
    return out
}

/** Top-level `key -> raw value` pairs of a JS/JSON object literal `{a:1,"b":{...}}`; empty for anything else. */
internal fun objectFields(obj: String): Map<String, String> {
    val s = obj.trim()
    if (s.length < 2 || s.first() != '{' || s.last() != '}') return emptyMap()
    val out = LinkedHashMap<String, String>()
    for (pair in splitTopLevel(s, 1, s.length - 1)) {
        val keyEnd = if (pair.startsWith('"')) stringEnd(pair, 0) + 1 else pair.indexOf(':')
        if (keyEnd <= 0 || keyEnd >= pair.length || pair[keyEnd] != ':') continue
        out[pair.substring(0, keyEnd).trim().trim('"')] = pair.substring(keyEnd + 1).trim()
    }
    return out
}

private fun absoluteUrl(pageUrl: String, link: String): String = try {
    URI(pageUrl).resolve(link).toString()
} catch (e: Exception) {
    link
}

// ---------------------------------------------------------------------------------------------
// Прайс Навігатор (pn.com.ua)
// ---------------------------------------------------------------------------------------------

private val PN_NOT_IN_STOCK = Regex(
    """немає|нема |нет в|відсутн|отсутств|закінчи|закончи|під замовлення|под заказ|очіку|ожида""",
    RegexOption.IGNORE_CASE,
)

/**
 * The product page lists its cheapest shops (five on the mobile layout) as static rows; each row links
 * to the site's own click-through address, which redirects to the shop's page for this product.
 *
 * The price is the shop's own one: where the site also shows "price with delivery", that is not used,
 * so the numbers stay comparable with other sources.
 */
internal fun parsePnOffers(doc: Document): List<ShopOffer> =
    doc.select("div.product__priceRow2-row").mapNotNull { row ->
        val link = row.selectFirst("a.price-link[href]") ?: row.selectFirst("a[href*=/click/price/]") ?: return@mapNotNull null
        val price = parsePrice(link.attr("data-price"))
            ?: parsePrice(row.selectFirst(".price-base")?.text())
            ?: parsePrice(link.selectFirst("strong")?.text())
            ?: pricesIn(link.text()).firstOrNull()
            ?: return@mapNotNull null
        val title = row.selectFirst(".product__priceRow2-title")
        val shop = title?.selectFirst("img[alt]")?.attr("alt")?.trim()?.takeIf { it.isNotEmpty() }
            ?: title?.text()?.trim()?.takeIf { it.isNotEmpty() }
            ?: return@mapNotNull null
        val url = link.absUrl("href").ifEmpty { link.attr("href") }
        ShopOffer(shop, price, url, inStock = !PN_NOT_IN_STOCK.containsMatchIn(pnAvailability(row)))
    }.cheapestPerShop()

/** Text after the "Наявність" label of a row ("є на складі"), or "" when the row has none. */
private fun pnAvailability(row: Element): String {
    val box = row.selectFirst(".product__priceRow2-availability") ?: return ""
    val label = box.select("span").firstOrNull { it.ownText().contains("аявн", ignoreCase = true) || it.ownText().contains("алич", ignoreCase = true) }
    return (label?.selectFirst("strong") ?: label?.nextElementSibling())?.text() ?: ""
}
