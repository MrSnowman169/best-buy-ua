package ua.pricefinder.bestbuy.data.sources

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import ua.pricefinder.bestbuy.data.Condition
import ua.pricefinder.bestbuy.data.Offer
import ua.pricefinder.bestbuy.data.SourceKind
import ua.pricefinder.bestbuy.data.net.Http
import ua.pricefinder.bestbuy.data.net.WebScraper
import java.net.URLEncoder

/** A site we can search. Implementations must be stateless. */
interface Source {
    val id: String
    val name: String
    val kind: SourceKind

    /** Whether this site is queried in the normal (new goods) mode. */
    val handlesNew: Boolean get() = true

    /** Whether this site is queried when the "used" switch is on. */
    val handlesUsed: Boolean get() = false

    /** Part of the "verified shops" short list the user can limit the search to. */
    val verified: Boolean get() = false

    /**
     * [used] asks for non-new goods. [refurbished] narrows that to refurbished ones only, which
     * matters for sites that find such goods by wording rather than by a section of the catalogue.
     */
    suspend fun search(query: String, used: Boolean, env: SourceEnv, refurbished: Boolean = false): List<Offer>
}

class SourceEnv(val http: Http, val web: WebScraper)

internal val lenientJson = Json { ignoreUnknownKeys = true; isLenient = true }

internal fun enc(q: String): String = URLEncoder.encode(q, "UTF-8").replace("+", "%20")

private val SPACES = Regex("""[\s   ]""")
private val NUMBER = Regex("""\d[\d\s   .,]*""")

/**
 * Reads the first price in [text]: "34 999 ₴", "34999.00", "33 298 – 47 000 ₴", "33 975 ... 47 559 грн".
 * Returns null when there is no positive number.
 */
fun parsePrice(text: String?): Double? {
    if (text.isNullOrBlank()) return null
    // For ranges keep only the lower bound.
    val head = text.split("...", "…", "–", "—", " - ").first()
    val match = NUMBER.find(head) ?: return null
    var s = SPACES.replace(match.value, "").trimEnd('.', ',')
    val lastSep = maxOf(s.lastIndexOf('.'), s.lastIndexOf(','))
    if (lastSep >= 0) {
        val decimals = s.length - lastSep - 1
        val whole = s.substring(0, lastSep).replace(".", "").replace(",", "")
        s = if (decimals in 1..2) whole + "." + s.substring(lastSep + 1) else whole + s.substring(lastSep + 1)
    }
    return s.toDoubleOrNull()?.takeIf { it > 0 }
}

private val PRICE_WITH_CURRENCY = Regex("""(\d[\d\s   ]*(?:[.,]\d{1,2})?)\s*(?:₴|грн)""")

/** All "<number> ₴/грн" amounts found in [text], in order of appearance. */
fun pricesIn(text: String): List<Double> =
    PRICE_WITH_CURRENCY.findAll(text).mapNotNull { parsePrice(it.groupValues[1]) }.toList()

private val INT_IN_PARENS = Regex("""\((\d+)\)""")
fun intInParens(text: String?): Int? = text?.let { INT_IN_PARENS.find(it)?.groupValues?.get(1)?.toIntOrNull() }

/**
 * Cuts one balanced `{...}` JSON object out of [text] starting at the first `{`
 * at or after [from]. Lets us read state objects embedded in inline scripts.
 */
fun extractJsonObject(text: String, from: Int): String? {
    val start = text.indexOf('{', from)
    if (start < 0) return null
    var depth = 0
    var inString = false
    var escaped = false
    for (i in start until text.length) {
        val c = text[i]
        if (inString) {
            when {
                escaped -> escaped = false
                c == '\\' -> escaped = true
                c == '"' -> inString = false
            }
        } else when (c) {
            '"' -> inString = true
            '{' -> depth++
            '}' -> {
                depth--
                if (depth == 0) return text.substring(start, i + 1)
            }
        }
    }
    return null
}

// ---- tiny helpers for walking JSON trees without declaring models ----

internal operator fun JsonElement?.get(key: String): JsonElement? = (this as? JsonObject)?.get(key)?.takeUnless { it is JsonNull }
internal val JsonElement?.arr: List<JsonElement> get() = (this as? JsonArray).orEmpty()
internal val JsonElement?.str: String? get() = (this as? JsonPrimitive)?.takeUnless { it is JsonNull }?.content
internal val JsonElement?.dbl: Double? get() = (this as? JsonPrimitive)?.let { it.doubleOrNull ?: it.content.toDoubleOrNull() }
internal val JsonElement?.bool: Boolean? get() = (this as? JsonPrimitive)?.booleanOrNull

internal fun offer(
    source: Source,
    title: String,
    url: String,
    price: Double,
    oldPrice: Double? = null,
    priceIsFrom: Boolean = false,
    image: String? = null,
    inStock: Boolean = true,
    used: Boolean = false,
    seller: String? = null,
    rating: Float? = null,
    reviews: Int? = null,
    offersCount: Int? = null,
) = Offer(
    sourceId = source.id,
    sourceName = source.name,
    title = title.replace(SPACES_RUN, " ").trim(),
    // Fragments carry tracking tokens on some sites and are never needed to open the page.
    url = url.substringBefore('#'),
    price = price,
    oldPrice = oldPrice?.takeIf { it > price },
    priceIsFrom = priceIsFrom,
    image = image?.takeIf { it.startsWith("http") },
    inStock = inStock,
    condition = when {
        REFURB_MARK.containsMatchIn(title) -> Condition.REFURBISHED
        used || USED_MARK.containsMatchIn(title) -> Condition.USED
        else -> Condition.NEW
    },
    seller = seller?.trim()?.takeIf { it.isNotEmpty() },
    rating = rating?.takeIf { it > 0f }?.coerceAtMost(5f),
    reviews = reviews?.takeIf { it > 0 },
    offersCount = offersCount,
)

private val SPACES_RUN = Regex("""\s+""")

/** Title wording that marks an item as second-hand. */
private val USED_MARK = Regex(
    """(?<![\p{L}\p{N}])(б/у|б/в|б\.у\.?|б\.в\.?|бу|вживан\p{L}*|used|pre-owned|підтриман\p{L}*|подержан\p{L}*)(?![\p{L}\p{N}])""",
    RegexOption.IGNORE_CASE,
)

/** Title wording for refurbished, shop-soiled, ex-display or open-box goods. */
private val REFURB_MARK = Regex(
    """(?<![\p{L}\p{N}])(відновлен(?:ий|а|е|і|ого|ому|им|их|ими|ої|у)|восстановленн\p{L}*|refurbished|renewed|ref|cpo|open box|""" +
        """уцінк\p{L}*|уцінен\p{L}*|уценк\p{L}*|уценен\p{L}*|як нов\p{L}*|как нов\p{L}*|вітринн\p{L}*|витринн\p{L}*)(?![\p{L}\p{N}])""",
    RegexOption.IGNORE_CASE,
)
