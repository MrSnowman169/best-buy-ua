package ua.pricefinder.bestbuy.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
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

/** One product of a comparison. [facts] is what could be read about it; [catalogName] is the catalogue entry a sheet came from. */
data class CompareInput(
    val title: String,
    val price: Double,
    val store: String,
    val condition: Condition,
    val facts: String?,
    val catalogName: String? = null,
)

/** [differs]: at least two products state different values. */
data class CompareRow(val name: String, val values: List<String>, val differs: Boolean = false)

/** What the assistant concludes from a table. Indices in [important] point into the table's rows. */
data class Verdict(val important: List<Int>, val pros: List<List<String>>, val cons: List<List<String>>, val summary: String)

data class Comparison(
    val rows: List<CompareRow>,
    val summary: String,
    /** Rows to show before the "all characteristics" expander, most important first. Empty = show all. */
    val important: List<Int> = emptyList(),
    /** The catalogue entry each product's values were read from, in product order. */
    val entries: List<String> = emptyList(),
    /** Per product, in product order. */
    val pros: List<List<String>> = emptyList(),
    val cons: List<List<String>> = emptyList(),
    /** The site every value in [rows] was read from; null when the assistant filled the table. */
    val sheetSource: String? = null,
)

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

    // ---------- comparison ----------

    private fun productList(items: List<CompareInput>) = items.withIndex().joinToString("\n") { (i, p) ->
        buildString {
            append("${i + 1}. ${p.title.take(200)} — ${p.price.toLong()} UAH at ${p.store}")
            if (p.condition != Condition.NEW) append(if (p.condition == Condition.USED) " (used)" else " (refurbished)")
            if (p.catalogName != null) append(" [catalogue entry: ${p.catalogName.take(120)}]")
        }
    }

    /** The reasoning rules shared by both kinds of comparison. */
    private fun judgingRules(lang: Lang) = """
        How to judge:
        - Go through every differing row and decide which product is better there for a typical buyer, or
          that it is a matter of taste. Bigger is not always better: weigh what matters for this kind of product.
        - "pros": for each product 2 to 5 real advantages over the others, each one naming the values it rests on
          (like "battery 6510 mAh against 5360 mAh"). "cons": 1 to 4 real weaknesses, written the same way.
          Every product gets both, unless the rows truly show none (then an empty list).
        - Never say one product is better in everything unless every differing row supports that.
          The more expensive or higher-tier model (Pro, Ultra, a newer generation) usually is better somewhere:
          find where before concluding. If the cheaper product looks better in every row, re-read the rows.
        - A missing value ("—") is unknown. Never treat it as absent, worse or zero, and never fill it in.
        - "summary": 2 to 4 sentences — who should pick which product and why, stating the price difference
          in UAH and whether it is worth paying. Only conclusions that follow from the rows and the prices.
        - Everything you write must be in ${language(lang)}, whatever language the data is in.
    """.trimIndent()

    internal fun verdictPrompt(lang: Lang, items: List<CompareInput>, rows: List<CompareRow>, source: String): String {
        val table = rows.withIndex().joinToString("\n") { (i, r) ->
            "$i${if (r.differs) " ≠" else ""} | ${r.name.take(70)} | " + r.values.joinToString(" | ") { it.take(220) }
        }
        val intro = """
            You help a shopper choose between ${items.size} products. Write in ${language(lang)}.

            Below is the full specification table of these products from one catalogue site ($source): the same
            fields for every product, values in product order. It is your only source of facts. Do not use your
            memory of these products and do not add specifications that are not in the table.
            Rows marked "≠" differ between the products. A catalogue entry may be another colour or memory
            version of the same model: take colour and memory size from the product's own title.
            When the products sit in different sections of the catalogue, the same characteristic can stand in
            two rows under different names (each filled for one product only): compare such rows with each other.
        """.trimIndent()
        val format = """
            - "important": the indices of the 8 to 12 rows that matter most for this choice, most important first.
              Prefer differing rows.

            Answer with JSON only:
            {"important":[<row indices>],"pros":[[<product 1>],[<product 2>]],"cons":[[<product 1>],[<product 2>]],"summary":"<text>"}
        """.trimIndent()
        val header = "ROWS (index | characteristic | " + items.indices.joinToString(" | ") { "product ${it + 1}" } + ")"
        return listOf(intro, judgingRules(lang) + "\n" + format, "PRODUCTS\n" + productList(items), header + "\n" + table).joinToString("\n\n")
    }

    private fun texts(element: JsonElement?, products: Int): List<List<String>> {
        val lists = (element as? JsonArray).orEmpty().map { one ->
            (one as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.take(160)?.takeIf(String::isNotEmpty) }.take(5)
        }
        return if (lists.size == products && lists.any { it.isNotEmpty() }) lists else emptyList()
    }

    internal fun parseVerdict(text: String, rowCount: Int, products: Int): Verdict? {
        val root = parseObject(text) ?: return null
        val important = (root["important"] as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonPrimitive)?.intOrNull }.filter { it in 0 until rowCount }.distinct().take(14)
        val summary = (root["summary"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        val verdict = Verdict(important, texts(root["pros"], products), texts(root["cons"], products), summary)
        return if (summary.isEmpty() && verdict.pros.isEmpty() && verdict.cons.isEmpty()) null else verdict
    }

    /**
     * The conclusion for a table the app built itself from one site's specification sheets:
     * strengths and weaknesses per product, the rows that matter, and who should pick which.
     */
    suspend fun verdict(keys: AiKeys, lang: Lang, items: List<CompareInput>, rows: List<CompareRow>, source: String): AiAnswer<Verdict>? {
        val answer = complete(keys, null, listOf(ChatMessage(true, verdictPrompt(lang, items, rows, source))), json = true, temperature = 0.1, timeoutMs = 70_000)
        return parseVerdict(answer.value, rows.size, items.size)?.let { AiAnswer(it, answer.provider) }
    }

    internal fun comparePrompt(lang: Lang, items: List<CompareInput>): String {
        val intro = """
            You help a shopper choose between ${items.size} products. Write in ${language(lang)}.
            No single site lists all of them, so you build the table yourself from the FACTS below, which come
            from different pages and name the same thing differently.

            Honesty rules — they matter more than a full table:
            - Take values from FACTS first, and bring them to one form (same units, same wording) across products.
            - You may add a specification from your own knowledge only if the title names the exact model and
              you are confident of the value. If the title leaves the configuration open, or you are not sure, write "—".
            - Never guess, never round a guess into a number, never invent features.

            Table:
            - 10 to 16 rows: the characteristics that matter most when choosing this kind of product.
            - The same characteristic for every product in one row; values in product order.
            - Values are short (at most 40 characters) and carry units.
            - No row for price, shop or condition: the app shows those itself.
        """.trimIndent()
        val format = """
            Answer with JSON only:
            {"rows":[{"name":"<characteristic>","values":["<product 1>","<product 2>"]}],"pros":[[<product 1>],[<product 2>]],"cons":[[<product 1>],[<product 2>]],"summary":"<text>"}
        """.trimIndent()
        val facts = items.withIndex().joinToString("\n\n") { (i, p) -> "FACTS for product ${i + 1}:\n" + (p.facts ?: "(nothing could be read)") }
        return listOf(intro, judgingRules(lang), format, "PRODUCTS\n" + productList(items), facts).joinToString("\n\n")
    }

    /** Debug hook: answers that could not be read. */
    var trace: ((String) -> Unit)? = null

    internal fun parseComparison(text: String, products: Int): Comparison? {
        val root = parseObject(text) ?: return null
        val rows = (root["rows"] as? JsonArray).orEmpty().mapNotNull { r ->
            val name = ((r as? JsonObject)?.get("name") as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val values = (r["values"] as? JsonArray).orEmpty().map { (it as? JsonPrimitive)?.contentOrNull?.trim().orEmpty().ifEmpty { "—" } }
            if (values.size != products || values.all { it == "—" }) null
            else CompareRow(name.take(50), values.map { it.take(80) }, differs = values.filter { it != "—" }.map { it.lowercase() }.distinct().size > 1)
        }.take(18)
        val summary = (root["summary"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        return if (rows.isEmpty() && summary.isEmpty()) null
        else Comparison(rows, summary, pros = texts(root["pros"], products), cons = texts(root["cons"], products))
    }

    /**
     * Comparison for products without a common specification source: the assistant fills the table
     * itself from whatever was read about each product. The app labels such a table as unverified.
     */
    suspend fun compare(keys: AiKeys, lang: Lang, items: List<CompareInput>): AiAnswer<Comparison>? {
        val answer = complete(keys, null, listOf(ChatMessage(true, comparePrompt(lang, items))), json = true, temperature = 0.1, timeoutMs = 70_000)
        val parsed = parseComparison(answer.value, items.size)
        if (parsed == null) trace?.invoke("compare answer from ${answer.provider} not understood: ${answer.value.take(1500)}")
        return parsed?.let { AiAnswer(it, answer.provider) }
    }

    /** Models sometimes wrap JSON in prose or a code fence; take the outermost object. */
    private fun parseObject(text: String): JsonObject? = runCatching {
        json.parseToJsonElement(text.substring(text.indexOf('{'), text.lastIndexOf('}') + 1)).jsonObject
    }.getOrNull()

    private fun language(lang: Lang) = if (lang == Lang.RU) "Russian" else "Ukrainian"
}
