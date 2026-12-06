package ua.pricefinder.bestbuy.data

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import ua.pricefinder.bestbuy.data.net.Http

/**
 * Reads the specification list from a shop's product page, so a comparison can rest on what the
 * shop states rather than on a language model's memory. One page request per product.
 */
object ProductFacts {
    private const val MAX_PAIRS = 45
    private const val MAX_CHARS = 2600
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** "name: value" lines, or null when the page has no readable specifications. */
    suspend fun fetch(url: String, http: Http): String? = try {
        extract(Jsoup.parse(http.get(url), url))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    internal fun extract(doc: Document): String? {
        val pairs = LinkedHashMap<String, String>()
        fun add(name: String?, value: String?) {
            val n = name?.trim()?.trimEnd(':')?.trim().orEmpty()
            val v = value?.trim().orEmpty()
            if (n.length in 2..60 && v.length in 1..140 && n != v && pairs.size < MAX_PAIRS) pairs.putIfAbsent(n, v)
        }

        // Structured data first: it is the least likely to pick up delivery or payment tables.
        for (script in doc.select("script[type=application/ld+json]")) {
            val root = runCatching { json.parseToJsonElement(script.data()) }.getOrNull() ?: continue
            for (node in flatten(root)) {
                if ((node["@type"] as? JsonPrimitive)?.contentOrNull != "Product") continue
                for (p in node["additionalProperty"] as? JsonArray ?: continue) {
                    val o = p as? JsonObject ?: continue
                    add((o["name"] as? JsonPrimitive)?.contentOrNull, (o["value"] as? JsonPrimitive)?.contentOrNull)
                }
            }
        }
        for (row in doc.select("tr")) {
            val cells = row.children().filter { it.tagName() == "td" || it.tagName() == "th" }
            if (cells.size == 2) add(cells[0].text(), cells[1].text())
        }
        for (dt in doc.select("dl > dt")) add(dt.text(), dt.nextElementSibling()?.takeIf { it.tagName() == "dd" }?.text())
        for (item in doc.select(SPEC_BLOCKS)) {
            val kids = item.children()
            if (kids.size == 2 && kids.none { it.children().size > 3 }) add(kids[0].text(), kids[1].text())
        }

        if (pairs.size >= 3) return pairs.entries.joinToString("\n") { "${it.key}: ${it.value}" }.take(MAX_CHARS)

        // No specification table in the static page: the shop's own short description is still a fact.
        val description = doc.selectFirst("meta[property=og:description]")?.attr("content")
            ?: doc.selectFirst("meta[name=description]")?.attr("content")
        return description?.trim()?.takeIf { it.length >= 40 }?.take(700)
    }

    private fun flatten(e: JsonElement): List<JsonObject> = when (e) {
        is JsonObject -> listOf(e) + ((e["@graph"] as? JsonArray)?.flatMap(::flatten) ?: emptyList())
        is JsonArray -> e.flatMap(::flatten)
        else -> emptyList()
    }

    private const val SPEC_BLOCKS =
        "[class*=characteristic] li, [class*=specification] li, [class*=feature] li, [class*=property] li, [class*=attribute] li, " +
            "[class*=characteristic] > div, [class*=specification] > div, [class*=params] > div, [class*=property] > div"
}
