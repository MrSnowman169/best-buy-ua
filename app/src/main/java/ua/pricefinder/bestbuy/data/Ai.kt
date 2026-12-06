package ua.pricefinder.bestbuy.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import ua.pricefinder.bestbuy.data.net.await
import java.io.IOException

enum class AiProvider(val label: String) { GEMINI("Gemini"), OPENROUTER("OpenRouter") }

class AiException(val kind: Kind, message: String) : IOException(message) {
    enum class Kind { BAD_KEY, QUOTA, NETWORK, OTHER }
}

data class ChatMessage(val fromUser: Boolean, val text: String, val provider: AiProvider? = null)

/** The user's own keys; "" when not set. Gemini is the main assistant, OpenRouter the spare one. */
data class AiKeys(val gemini: String = "", val openRouter: String = "") {
    val any: Boolean get() = gemini.isNotEmpty() || openRouter.isNotEmpty()
}

data class AiAnswer<T>(val value: T, val provider: AiProvider)

/** One chat-style language model service. */
interface AiBackend {
    val provider: AiProvider

    /** Checks that [apiKey] is accepted. Throws [AiException] otherwise. */
    suspend fun validate(apiKey: String)

    /** One answer for [messages]. With [json] the answer must be a JSON object. */
    suspend fun complete(apiKey: String, system: String?, messages: List<ChatMessage>, json: Boolean, temperature: Double): String
}

internal class HttpReply(val code: Int, val text: String)

internal suspend fun OkHttpClient.call(request: Request): HttpReply = withContext(Dispatchers.IO) {
    try {
        newCall(request).await().use { HttpReply(it.code, it.body?.string().orEmpty()) }
    } catch (e: IOException) {
        throw AiException(AiException.Kind.NETWORK, e.message ?: "network")
    }
}

data class CompareInput(val title: String, val price: Double, val store: String, val condition: Condition, val facts: String?)
data class CompareRow(val name: String, val values: List<String>)
data class Comparison(val rows: List<CompareRow>, val summary: String)

/**
 * Everything the app asks a language model. Each request goes to Gemini first and, if that
 * fails for any reason (quota, bad key, timeout), to OpenRouter when a spare key is set.
 */
class Ai(private val gemini: AiBackend, private val openRouter: AiBackend) {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun validate(provider: AiProvider, key: String) = backend(provider).validate(key)

    private fun backend(provider: AiProvider) = if (provider == AiProvider.GEMINI) gemini else openRouter

    private suspend fun complete(
        keys: AiKeys, system: String?, messages: List<ChatMessage>, json: Boolean, temperature: Double, timeoutMs: Long,
    ): AiAnswer<String> {
        var failure: AiException? = null
        for ((backend, key) in listOf(gemini to keys.gemini, openRouter to keys.openRouter)) {
            if (key.isEmpty()) continue
            try {
                val text = withTimeout(timeoutMs) { backend.complete(key, system, messages, json, temperature) }
                return AiAnswer(text, backend.provider)
            } catch (e: AiException) {
                if (failure == null) failure = e
            } catch (e: TimeoutCancellationException) {
                if (failure == null) failure = AiException(AiException.Kind.NETWORK, "timeout")
            }
        }
        throw failure ?: AiException(AiException.Kind.BAD_KEY, "no key")
    }

    /** Free-form answer for the assistant chat. */
    suspend fun chat(keys: AiKeys, system: String, history: List<ChatMessage>): AiAnswer<String> =
        complete(keys, system, history, json = false, temperature = 0.4, timeoutMs = 60_000)

    /**
     * Which of [titles] are the product the user searched for (as opposed to accessories, spare
     * parts or other models)? Returns the indices judged genuine, or null if the answer was unusable.
     */
    suspend fun classify(keys: AiKeys, query: String, titles: List<String>, category: String?): AiAnswer<Set<Int>>? {
        val list = titles.withIndex().joinToString("\n") { (i, t) -> "$i. ${t.take(140)}" }
        val prompt = """
            A shopper searched Ukrainian online stores for: "$query"
            ${if (category != null) "They are looking in the product category: \"$category\"." else ""}
            Below are product titles returned by the stores (Ukrainian/Russian/English).
            Decide which titles are the ACTUAL product the shopper wants.
            Exclude: accessories, cases, covers, protective glass, cables, chargers, batteries, mounts,
            spare parts, kits made *for* the product, fakes and mock-ups, and different models or product types.
            If the search itself is for an accessory or part, then that accessory is the actual product.
            When unsure about a title, keep it.
            Answer with JSON only: {"keep":[<indices of actual products>]}

            Titles:
        """.trimIndent() + "\n" + list
        val answer = complete(keys, null, listOf(ChatMessage(true, prompt)), json = true, temperature = 0.0, timeoutMs = 75_000)
        val keep = parseObject(answer.value)?.get("keep") as? JsonArray ?: return null
        return AiAnswer(keep.mapNotNull { (it as? JsonPrimitive)?.intOrNull }.filter { it in titles.indices }.toSet(), answer.provider)
    }

    /**
     * Sorts saved products into folders by product type. Returns title index -> folder name
     * (an existing folder is reused when it fits), or null if the answer was unusable.
     */
    suspend fun group(keys: AiKeys, titles: List<String>, lang: Lang, folders: List<String>): AiAnswer<Map<Int, String>>? {
        val list = titles.withIndex().joinToString("\n") { (i, t) -> "$i. ${t.take(140)}" }
        val prompt = """
            Sort a shopper's saved products into folders by product type. Folder names must be in ${language(lang)}.
            Existing folders: ${if (folders.isEmpty()) "none" else folders.joinToString(", ") { "\"$it\"" }}.
            Reuse an existing folder when it clearly is that product type. Otherwise name the folder with a short
            plural product type (1-3 words), for example "Смартфони", "Телевізори", "Сковорідки", "Фени".
            An accessory goes to a folder for that kind of accessory, not to the folder of the device it is for.
            Put every product into exactly one folder.
            Answer with JSON only: {"folders":[{"name":"<folder>","items":[<indices>]}]}

            Products:
        """.trimIndent() + "\n" + list
        val answer = complete(keys, null, listOf(ChatMessage(true, prompt)), json = true, temperature = 0.0, timeoutMs = 75_000)
        val out = HashMap<Int, String>()
        for (f in parseObject(answer.value)?.get("folders") as? JsonArray ?: return null) {
            val name = ((f as? JsonObject)?.get("name") as? JsonPrimitive)?.contentOrNull?.trim()?.take(40)?.takeIf { it.isNotEmpty() } ?: continue
            for (i in f["items"] as? JsonArray ?: continue) {
                val index = (i as? JsonPrimitive)?.intOrNull ?: continue
                if (index in titles.indices) out.putIfAbsent(index, name)
            }
        }
        return if (out.isEmpty()) null else AiAnswer(out, answer.provider)
    }

    /** Short side-by-side comparison of two or three products. */
    suspend fun compare(keys: AiKeys, lang: Lang, items: List<CompareInput>): AiAnswer<Comparison>? {
        val products = items.withIndex().joinToString("\n\n") { (i, p) ->
            buildString {
                append("PRODUCT ${i + 1}\nTitle: ${p.title.take(200)}\nShop: ${p.store}\nPrice: ${p.price.toLong()} UAH")
                if (p.condition != Condition.NEW) append("\nCondition: " + if (p.condition == Condition.USED) "used" else "refurbished")
                append("\nFACTS from the shop page:\n" + (p.facts ?: "(the page could not be read)"))
            }
        }
        val prompt = """
            Compare ${items.size} products for a shopper. Write in ${language(lang)}.

            Honesty rules — they matter more than a full table:
            - Take values from FACTS first.
            - You may add a specification from your own knowledge only if the title names the exact model and
              you are confident of the value. If the title leaves the configuration open, or you are not sure, write "—".
            - Never guess, never round a guess into a number, never invent features.

            Format:
            - 6 to 10 rows: the characteristics that matter most when choosing this kind of product.
            - The same characteristic for every product in one row; values in product order.
            - Values are short (at most 28 characters) and carry units.
            - No row for price, shop or condition: the app shows those itself.
            - "summary": two or three short sentences — whom each product suits and which is the better buy at
              these prices. Only conclusions that follow from the table and the prices.
            Every row name, every value and the summary must be written in ${language(lang)}, whatever language the shop pages use.
            Answer with JSON only: {"rows":[{"name":"<characteristic>","values":["<product 1>","<product 2>"]}],"summary":"<text>"}
        """.trimIndent() + "\n\n" + products
        val answer = complete(keys, null, listOf(ChatMessage(true, prompt)), json = true, temperature = 0.1, timeoutMs = 70_000)
        val root = parseObject(answer.value) ?: return null
        val rows = (root["rows"] as? JsonArray).orEmpty().mapNotNull { r ->
            val name = ((r as? JsonObject)?.get("name") as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val values = (r["values"] as? JsonArray).orEmpty().map { (it as? JsonPrimitive)?.contentOrNull?.trim().orEmpty().ifEmpty { "—" } }
            if (values.size != items.size || values.all { it == "—" }) null else CompareRow(name.take(40), values.map { it.take(60) })
        }
        val summary = (root["summary"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        return if (rows.isEmpty() && summary.isEmpty()) null else AiAnswer(Comparison(rows.take(12), summary), answer.provider)
    }

    /** Models sometimes wrap JSON in prose or a code fence; take the outermost object. */
    private fun parseObject(text: String): JsonObject? = runCatching {
        json.parseToJsonElement(text.substring(text.indexOf('{'), text.lastIndexOf('}') + 1)).jsonObject
    }.getOrNull()

    private fun language(lang: Lang) = if (lang == Lang.RU) "Russian" else "Ukrainian"
}
