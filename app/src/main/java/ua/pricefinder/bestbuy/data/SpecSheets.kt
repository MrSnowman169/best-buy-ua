package ua.pricefinder.bestbuy.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import ua.pricefinder.bestbuy.data.net.Http
import java.net.URLEncoder

/** The full specification list of one product, as one catalogue site states it. */
data class SpecSheet(
    /** Display name of the site the list was read from. */
    val source: String,
    /** The product as the site names it — shows which catalogue entry was matched. */
    val productName: String,
    val url: String,
    /** Characteristic name -> value, in the site's own order. */
    val specs: List<Pair<String, String>>,
) {
    /** "name: value" lines for a language model. */
    fun asText(maxChars: Int = 6000): String = specs.joinToString("\n") { (n, v) -> "$n: $v" }.take(maxChars)
}

/**
 * Finds a product in a price catalogue by its title and reads the catalogue's specification table.
 *
 * A comparison needs the same fields, named the same way, for every product. Shop pages cannot give
 * that (each shop names and fills its fields differently), a catalogue can: all its phones share one
 * template. Costs two page requests per product — the search and the product page — and a third
 * only when the first search finds nothing.
 */
object SpecSheets {
    const val MAX_ROWS = 120

    internal class Hit(val title: String, val url: String)

    internal class Site(
        val name: String,
        val searchUrl: (String) -> String,
        val parseSearch: (Document) -> List<Hit>,
        val parseSpecs: (Document) -> List<Pair<String, String>>,
    )

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    /** Full static tables, grouped ("Дисплей", "Основна камера", …). The main source. */
    internal val PRICE_NAVIGATOR = Site("Прайс Навігатор", { "https://pn.com.ua/search/?fn=${enc(it)}" }, ::parsePnSearch, ::parsePnSpecs)

    /** Only the short summary list is in the page itself (the full table is loaded by script). The spare source. */
    internal val HOTLINE = Site("Hotline", { "https://hotline.ua/ua/sr/?q=${enc(it)}" }, ::parseHotlineSearch, ::parseHotlineSpecs)

    /**
     * One sheet per title, or null where the product was not found. All sheets come from the same
     * site whenever that is possible: the main site first, then the spare one for everything, and
     * only as a last resort a mix.
     */
    /** Test hook: what each search returned. */
    internal var trace: ((String) -> Unit)? = null

    suspend fun fetchAll(titles: List<String>, http: Http): List<SpecSheet?> {
        // One catalogue only. Hotline's pages carry a short summary line (4-10 fields) and cost
        // two or three more requests per product, so it is not asked.
        return fetchFrom(PRICE_NAVIGATOR, titles, http)
    }

    private suspend fun fetchFrom(site: Site, titles: List<String>, http: Http): List<SpecSheet?> =
        coroutineScope { titles.map { async { fetch(it, http, site) } }.awaitAll() }

    internal suspend fun fetch(title: String, http: Http, site: Site): SpecSheet? {
        val queries = searchQueries(title)
        for (query in queries) {
            val url = site.searchUrl(query)
            val search = page(http, url) ?: return null
            // A very specific query can land on the product itself.
            val direct = site.parseSpecs(search)
            val hits = site.parseSearch(search)
            if (hits.isEmpty() && direct.size >= 3) {
                val name = search.selectFirst("h1")?.text().orEmpty()
                if (pick(title, listOf(Hit(name, url))) != null) return SpecSheet(site.name, name, search.location().ifEmpty { url }, direct)
            }
            trace?.invoke("${site.name} '$query' -> ${hits.size} hits: " + hits.take(12).joinToString(" ; ") { it.title })
            val hit = pick(title, hits) ?: continue
            val product = page(http, hit.url) ?: return null
            val specs = site.parseSpecs(product)
            return if (specs.size < 3) null else SpecSheet(site.name, hit.title, hit.url, withTitleMemory(title, hit.title, specs))
        }
        return null
    }

    /**
     * The catalogue entry may be another memory version of the same model ("16/512" for a "12/256" offer).
     * The offer's own title is right about what is being sold, so its RAM and storage replace the entry's.
     */
    internal fun withTitleMemory(title: String, entry: String, specs: List<Pair<String, String>>): List<Pair<String, String>> {
        val wanted = memoryOf(title)?.split('/')?.takeIf { it.size == 2 } ?: return specs
        if (memoryOf(entry) == wanted.joinToString("/")) return specs
        fun size(n: String) = if ((n.toIntOrNull() ?: 0) <= 4) "$n Тб" else "$n Гб"
        return specs.map { (name, value) ->
            val n = Ranking.normalize(name)
            // Keep what follows the size, e.g. "(UFS 4.1)".
            val tail = value.substringAfter('(', "").let { if (it.isEmpty()) "" else " ($it" }
            when {
                n.startsWith("вбудована пам") || n.startsWith("встроенная пам") -> name to size(wanted[1]) + tail
                n.startsWith("оперативна пам") || n.startsWith("оперативная пам") -> name to "${wanted[0]} Гб" + tail
                else -> name to value
            }
        }
    }

    private suspend fun page(http: Http, url: String): Document? = try {
        Jsoup.parse(http.get(url), url)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    // ---------- from a shop's title to a model ----------

    private val MEMORY = Regex("""\b\d{1,4}\s*[/+]\s*\d{1,4}\s*(?:gb|гб|tb|тб|g)?(?![\p{L}\p{N}])|\b\d{1,4}\s*(?:gb|гб|tb|тб)(?![\p{L}\p{N}])""", RegexOption.IGNORE_CASE)
    private val DECIMAL = Regex("""\d+[.,]\d+""")
    private val GLUED_PLUS = Regex("""(?<=[\p{L}\p{N}])\+(?![\p{L}\p{N}])""")
    private val GLUED_UNIT = Regex("""(?<=\d)(?:mm|cm|мм|см)(?![\p{L}\p{N}])""", RegexOption.IGNORE_CASE)
    private val BRACKETS = Regex("""\([^)]*\)|\[[^\]]*]""")

    /** "S24+" -> "S24 plus", "18-135mm" -> "18-135". */
    private fun unglue(title: String) = title.replace(GLUED_PLUS, " plus ").replace(GLUED_UNIT, " ")

    private val COLOURS = setOf(
        "black", "white", "blue", "red", "green", "grey", "gray", "silver", "gold", "golden", "pink", "purple", "violet", "yellow", "orange",
        "brown", "beige", "cream", "graphite", "titanium", "natural", "midnight", "starlight", "phantom", "halo", "mist", "dune", "summit",
        "cool", "space", "navy", "mint", "lavender", "lime", "coral", "cyan", "teal", "bronze", "copper", "ivory", "onyx", "obsidian",
        "cosmic", "desert", "ocean", "sky", "ice", "icy", "jet", "deep", "dark", "light", "awesome", "marble", "sand", "rose", "colorfull", "colorful",
        "черни", "черная", "черное", "чорни", "чорна", "чорне", "бели", "белая", "била", "били", "сини", "синя", "синии", "красни", "красная",
        "червони", "червона", "зелени", "зелена", "зеленая", "сери", "серая", "сири", "сира", "серебристи", "срибляcти", "срибни", "золотои",
        "золоти", "золотии", "розови", "рожеви", "рожева", "фиолетови", "фиолетова", "желти", "жовти", "оранжеви", "помаранчеви", "коричневи",
        "бежеви", "графитови", "голубои", "блакитни", "блакитна",
    )

    /** Words that say nothing about which model it is. */
    private val NOISE = setOf(
        "global", "europe", "european", "china", "chinese", "eu", "ua", "ucrf", "version", "international", "body", "dual", "sim", "esim",
        "nfc", "lte", "5g", "4g", "wifi", "wi", "fi", "new", "original", "official", "gb", "tb", "гб", "тб", "см", "мм", "шт", "г", "кг", "л", "мл", "вт",
        "глобальная", "глобальна", "версия", "официальни", "официальная", "официини", "гарантия",
    )

    /** A title with one of these is a different model than the same title without it. */
    private val VARIANTS = setOf(
        "pro", "ultra", "max", "plus", "mini", "lite", "fe", "se", "fold", "flip", "note", "air", "neo", "turbo", "ti", "super", "xl",
        "edge", "zoom", "slim", "active", "classic", "prime", "power", "play", "go", "ii", "iii", "iv", "kit", "s", "x",
    )

    private fun String.hasDigit() = any(Char::isDigit)
    private fun String.isLatin() = all { it in 'a'..'z' || it.isDigit() }

    /** A manufacturer's article number ("b5570623", "sm-s928b" glued): optional in a title. */
    private fun isArticle(token: String) = token.hasDigit() && token.any(Char::isLetter) && token.count(Char::isDigit) >= 5 && token.length >= 8

    private val TAIL = Regex("""\s[—–-]\s|[,|;!]|\s/\s""")

    /**
     * The part of a listing's title that names the product: sellers put the model first and the
     * sales talk after a dash or a comma ("Vivo X300 Pro — флагман 2025, 16/512 ГБ, 200 Мп").
     */
    internal fun nameOf(title: String): String {
        val head = TAIL.split(title.trim(), 2).first().trim()
        return if (Ranking.tokens(head).count { it.all { c -> c in 'a'..'z' || c.isDigit() } } >= 2) head else title
    }

    /** Title words that identify the model: no memory size, colour, market or connectivity words. */
    internal fun modelTokens(title: String): List<String> {
        val cleaned = unglue(title.replace(MEMORY, " ").replace(DECIMAL, " "))
        return Ranking.tokens(cleaned).filter { it !in COLOURS && it !in NOISE }
    }

    /** "16/512" style memory of a phone or laptop, when the title states it. */
    internal fun memoryOf(title: String): String? =
        MEMORY.find(title)?.value?.let { m -> Regex("""\d+""").findAll(m).joinToString("/") { it.value } }

    /**
     * What to type into the catalogue's search: brand and model, e.g. "vivo x300 pro" for
     * "Смартфон vivo X300 Pro 16/512GB Phantom Black (Global)". The second entry is a shorter
     * retry for when the first finds nothing.
     */
    internal fun searchQueries(title: String): List<String> {
        // What a shop adds in brackets is a market, a colour or an article number: not for the search box.
        val name = nameOf(title)
        val tokens = modelTokens(name.replace(BRACKETS, " ")).ifEmpty { modelTokens(name) }
        val latin = tokens.filter { it.isLatin() }
        // Shops put the product type in Cyrillic before the brand; the catalogue does not need it.
        val named = if (latin.count { !it.hasDigit() } >= 1 && latin.size >= 2) {
            val start = tokens.indexOfFirst { it.isLatin() && !it.hasDigit() }
            tokens.drop(start).filter { it.isLatin() }
        } else tokens
        val model = named.filterNot(::isArticle).ifEmpty { named }
        // A lone trailing letter is a colour code ("27GS60F-B").
        val trimmed = model.dropLastWhile { it.length == 1 && it[0].isLetter() }.ifEmpty { model }
        val full = trimmed.take(5).joinToString(" ")
        val short = trimmed.take(3).joinToString(" ")
        val names = trimmed.filter { !it.hasDigit() }.take(3).joinToString(" ")
        // Some catalogues write "WGG 244ZKUA" for "WGG244ZKUA".
        val split = trimmed.take(5).joinToString(" ") { t -> Regex("""^(\p{L}{2,4})(\d\w+)$""").replace(t, "$1 $2") }
        return listOf(full, split, short, names).filter { it.isNotBlank() }.distinct()
    }

    /** "6700" in one title and "a6700" in another are the same model when the letter abbreviates a word ("Alpha"). */
    private fun sameModelToken(a: String, b: String, words: Set<String>): Boolean {
        if (a == b) return true
        val (long, short) = if (a.length > b.length) a to b else b to a
        return long.length == short.length + 1 && long.endsWith(short) && long[0].isLetter() && short[0].isDigit() &&
            words.any { it.length > 1 && it[0] == long[0] }
    }

    /** "s25" and "s24" have the same shape, "1000xm5" and "1000xm4" too: same line, different model. */
    private fun shape(token: String) = token.replace(Regex("""\d+"""), "0").replace(Regex("""\p{L}+"""), "a")

    /**
     * The search hit that is the same model as [title], or null. A sheet of the wrong model
     * ("X300 Pro" for "X300", "XM4" for "XM5", a 51 mm watch for a 47 mm one) is worse than no
     * sheet, so anything that contradicts the title is refused; what a hit merely adds
     * (a colour, a band, an article number) only lowers its score.
     */
    internal fun pick(title: String, hits: List<Hit>): Hit? {
        val name = nameOf(title)
        val wanted = modelTokens(name.replace(BRACKETS, " ")).ifEmpty { modelTokens(name) }.filter { it.isLatin() }
        if (wanted.isEmpty()) return null
        val wantedAll = Ranking.tokens(unglue(title)).toSet()
        val wantedVariants = wanted.toSet() intersect VARIANTS
        val wantedWords = wanted.filter { !it.hasDigit() }
        val wantedCodes = wanted.filter { it.hasDigit() && it.any(Char::isLetter) && !isArticle(it) }
        val wantedNumbers = wanted.filter { it.all(Char::isDigit) }
        val wantedArticles = Ranking.tokens(title).filter(::isArticle).toSet()
        val wantedMemory = memoryOf(title)
        val brand = wantedWords.firstOrNull()

        var best: Hit? = null
        var bestScore = 0f
        for (hit in hits) {
            val tokens = modelTokens(hit.title.replace(BRACKETS, " ")).filter { it.isLatin() }
            if (tokens.isEmpty()) continue
            val set = tokens.toSet()
            if (brand != null && brand !in set) continue
            if ((set intersect VARIANTS) != wantedVariants) continue
            val words = set.filter { !it.hasDigit() }.toSet() + wantedWords
            // "UX3405" is "UX3405CA"; a catalogue may also write "WGG 244ZKUA" for "WGG244ZKUA".
            fun same(a: String, b: String): Boolean {
                if (sameModelToken(a, b, words)) return true
                if (!a.hasDigit() || !b.hasDigit() || !a.any(Char::isLetter) || !b.any(Char::isLetter)) return false
                val (long, short) = if (a.length >= b.length) a to b else b to a
                return short.length >= 5 && long.startsWith(short) && long.drop(short.length).all(Char::isLetter)
            }
            val joined = tokens.joinToString("")
            val wantedJoined = wanted.joinToString("")

            var penalty = 0f
            var refused = false
            // Model codes the hit carries: a different code of the same line is another product.
            for (code in tokens.filter { it.hasDigit() && it.any(Char::isLetter) && !isArticle(it) }) {
                if (wantedAll.any { same(code, it) } || (code.length >= 5 && code in wantedJoined)) continue
                if (wantedCodes.any { shape(it) == shape(code) }) refused = true else penalty += 0.15f
            }
            // Model codes the title carries: they have to be there, short ones ("M4") may be left out.
            for (code in wantedCodes) {
                if (set.any { same(code, it) } || (code.length >= 5 && code in joined)) continue
                if (code.length >= 3) refused = true else penalty += 0.25f
            }
            // Plain numbers next to the name: "Fenix 8" is not "Fenix 7", 47 mm is not 51 mm.
            for (n in tokens.take(4).filter { it.all(Char::isDigit) }) {
                if (wantedAll.any { same(n, it) }) continue
                if (wantedNumbers.isNotEmpty()) refused = true else penalty += 0.15f
            }
            for (n in wantedNumbers.take(2)) if (set.none { same(n, it) }) penalty += 0.3f
            if (refused) continue
            // Names: "UltraFine" is not "UltraGear", "Halo" is not "Unlimited".
            val head = tokens.take(5).filter { !it.hasDigit() }
            val unknown = head.count { it !in wantedAll } + wantedWords.count { it !in set }
            if (unknown > 2) continue
            penalty += unknown * 0.2f

            val found = wanted.count { w -> set.any { same(w, it) } }
            var score = found.toFloat() / wanted.size - penalty
            val articles = Ranking.tokens(hit.title).filter(::isArticle).toSet()
            val hitJoined = Ranking.tokens(hit.title).joinToString("")
            if (wantedArticles.isNotEmpty()) score += when {
                wantedArticles.any { it in hitJoined } || articles.any { a -> wantedArticles.any { a in it } } -> 0.5f
                else -> -0.4f // the title names an exact article and this entry is not it
            }
            val memory = memoryOf(hit.title)
            if (wantedMemory != null && memory != null) score += if (memory == wantedMemory) 0.2f else -0.1f
            if (score >= 0.5f && score > bestScore) {
                best = hit
                bestScore = score
            }
        }
        return best
    }

    // ---------- pages ----------

    private fun clean(s: String?) = s.orEmpty().replace(' ', ' ').trim().trimEnd(':', ';').trim()

    internal fun parsePnSearch(doc: Document): List<Hit> {
        val detailed = doc.select("li.catalog__block a.catalog__block-head").map { Hit(it.text(), it.absUrl("href")) }
        val compact = doc.select("a.product__products-block").mapNotNull { a ->
            Hit(a.selectFirst("span.span")?.text() ?: return@mapNotNull null, a.absUrl("href"))
        }
        return (detailed + compact).filter { it.title.isNotBlank() && it.url.contains("/md/") }
    }

    /**
     * The grouped table of a product page. The same field name can stand in two groups
     * ("Запис відео" of the main and of the front camera): the later one gets its group as a prefix.
     */
    internal fun parsePnSpecs(doc: Document): List<Pair<String, String>> {
        val rows = ArrayList<Triple<String, String, String>>()
        // Group titles and their tables are siblings inside one wrapper.
        var group = ""
        for (part in doc.select(".product__th-title, .product__th-table")) {
            if (part.hasClass("product__th-title")) {
                group = clean(part.text())
                continue
            }
            for (tr in part.select("tr")) {
                val cells = tr.select("> td")
                if (cells.size != 2) continue
                val name = clean(cells[0].text())
                val value = clean(cells[1].text())
                if (name.isNotEmpty() && value.isNotEmpty()) rows += Triple(group, name, value)
            }
        }
        // The first field of a name keeps it plain, so it still lines up with a product whose page has it once.
        val seen = HashSet<String>()
        return rows.map { (group, name, value) -> (if (seen.add(name) || group.isEmpty()) name else "$group: $name") to value }
            .distinctBy { it.first }.take(MAX_ROWS)
    }

    internal fun parseHotlineSearch(doc: Document): List<Hit> =
        doc.select("div.list-item a.item-title").map { Hit(it.text(), it.absUrl("href")) }.filter { it.title.isNotBlank() && it.url.isNotEmpty() }

    /**
     * The summary line under a product's title: "Екран: 6,31"; LTPO AMOLED; 2640x1216; 120 Гц • Пам'ять: 256 ГБ …".
     * A part without a label continues the labelled one before it.
     */
    internal fun parseHotlineSpecs(doc: Document): List<Pair<String, String>> {
        val out = LinkedHashMap<String, String>()
        var current: String? = null
        var open = false
        for (item in doc.select(".specifications-list").firstOrNull()?.select(".specifications-list__item").orEmpty()) {
            val labelText = item.selectFirst(".text-gray")?.text().orEmpty()
            val raw = item.text().trim()
            val label = clean(labelText)
            val value = clean(raw.removePrefix(labelText))
            if (value.isEmpty() || value == "...") continue
            if (label.isNotEmpty()) {
                current = label
                out[label] = value
            } else {
                // The first part is the product type; a part after a closed field is a stand-alone feature.
                val key = if (open && current != null) current else if (out.isEmpty()) "Тип" else "Особливості"
                out[key] = out[key]?.let { "$it, $value" } ?: value
                current = key
            }
            open = raw.endsWith(";")
        }
        return out.map { it.key to it.value }.take(MAX_ROWS)
    }
}
