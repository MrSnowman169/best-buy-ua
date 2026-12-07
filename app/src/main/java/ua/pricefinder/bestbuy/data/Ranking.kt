package ua.pricefinder.bestbuy.data

/**
 * Turns raw hits from many sites into one honest "top 10".
 *
 * Three jobs:
 *  1. relevance — does the title really match what was typed (model numbers must match exactly);
 *  2. accessory detection — "camera" must not return a camera case;
 *  3. selection — filter, sort and pick the best offers with no single site dominating.
 */
object Ranking {

    const val TOP_SIZE = 10
    const val MAX_TOP_SIZE = 50
    const val PER_SOURCE_LIMIT = 3

    // ---------- text normalisation ----------

    /** Lowercases and folds Russian/Ukrainian spelling differences so both match each other. */
    fun normalize(s: String): String {
        val sb = StringBuilder(s.length)
        for (ch in s.lowercase()) {
            when (ch) {
                'ё', 'є', 'э' -> sb.append('е')
                'і', 'ї', 'ы', 'й' -> sb.append('и')
                'ґ' -> sb.append('г')
                'ъ', 'ь', '\'', '’', 'ʼ', '`' -> {}
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private val SPLIT = Regex("""[^\p{L}\p{N}]+""")
    private val DIGITS = Regex("""\d+""")
    private val LETTERS = Regex("""\p{L}+""")

    fun tokens(s: String): List<String> = normalize(s).split(SPLIT).filter { it.isNotEmpty() }

    private val STOP_WORDS = setOf(
        "для", "и", "та", "з", "с", "в", "на", "до", "к", "от", "или", "або", "the", "for", "and", "with",
        "бу", "б", "у", "вживании", "вживана", "вживани", "new", "нови", "новии", "новая", "нова", "купить", "купити", "цена", "цина",
    )

    /** Cyrillic spellings of brands -> the Latin name shops actually use. */
    private val BRAND_ALIASES = mapOf(
        "аифон" to "iphone", "аипад" to "ipad", "аипод" to "ipod", "макбук" to "macbook", "епл" to "apple", "аирподс" to "airpods",
        "еирподс" to "airpods", "самсунг" to "samsung", "сяоми" to "xiaomi", "ксиоми" to "xiaomi", "ксяоми" to "xiaomi",
        "редми" to "redmi", "поко" to "poco", "хуавеи" to "huawei", "хонор" to "honor", "сони" to "sony", "леново" to "lenovo",
        "асус" to "asus", "еисер" to "acer", "нокиа" to "nokia", "моторола" to "motorola", "реалми" to "realme",
        "плеистеишн" to "playstation", "иксбокс" to "xbox", "нинтендо" to "nintendo", "бош" to "bosch", "филипс" to "philips",
        "даисон" to "dyson", "никон" to "nikon", "кенон" to "canon", "гопро" to "gopro", "гармин" to "garmin",
        "логитек" to "logitech", "делл" to "dell", "тефал" to "tefal", "браун" to "braun", "макита" to "makita",
        "ноут" to "ноутбук", "телек" to "телевизор",
    )

    /** Words that are completely different in Russian and Ukrainian (already normalised). */
    private val SYNONYM_GROUPS = listOf(
        setOf("часи", "годинник"), setOf("утюг", "праска"), setOf("стиральная", "пральна"), setOf("духи", "парфуми"),
        setOf("обув", "взуття"), setOf("плате", "сукня"), setOf("рубашка", "сорочка"), setOf("брюки", "штани"),
        setOf("кошелек", "гаманец"), setOf("очки", "окуляри"), setOf("зеркало", "дзеркало"), setOf("стол", "стил"),
        setOf("стул", "стилец"), setOf("кресло", "крисло"), setOf("кроват", "лижко"), setOf("игрушка", "играшка"),
        setOf("коляска", "визок"), setOf("краска", "фарба"), setOf("мишка", "миша", "миш"), setOf("кофеварка", "кавоварка"),
        setOf("кофемашина", "кавомашина"), setOf("кофемолка", "кавомолка"), setOf("микроволновка", "микрохвиловка", "микрохвилова"),
        setOf("посудомоечная", "посудомийна"), setOf("обогревател", "обигривач"), setOf("веси", "ваги"),
        setOf("фонар", "лихтар"), setOf("палатка", "намет"), setOf("удочка", "вудка"), setOf("пилесос", "пилосос", "порохотяг"),
        setOf("наушники", "навушники"), setOf("фотоаппарат", "фотоапарат", "камера", "фотокамера"), setOf("телефон", "смартфон"),
        setOf("бритва", "електробритва"), setOf("кроссовки", "кросивки"), setOf("перчатки", "рукавички"),
        setOf("зонт", "парасолка"), setOf("матрас", "матрац"), setOf("одеяло", "ковдра"), setOf("полотенце", "рушник"),
        setOf("духовка", "духова"), setOf("дрел", "дрил"), setOf("болгарка", "шлифмашина"),
        setOf("колонка", "акустика"), setOf("приставка", "консол"),
    )

    private fun alternatives(token: String): Set<String> {
        val base = BRAND_ALIASES[token] ?: token
        val group = SYNONYM_GROUPS.firstOrNull { base in it }
        return if (group != null) group + base else setOf(base)
    }

    private fun levenshtein(a: String, b: String, max: Int): Int {
        if (kotlin.math.abs(a.length - b.length) > max) return max + 1
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            var rowMin = cur[0]
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
                if (cur[j] < rowMin) rowMin = cur[j]
            }
            if (rowMin > max) return max + 1
            val t = prev; prev = cur; cur = t
        }
        return prev[b.length]
    }

    /** True when title word [w] is the same word as query word [q] (inflection / small typo tolerant). */
    private fun sameWord(q: String, w: String): Boolean {
        if (q == w) return true
        if (q.length < 4 || w.length < 4) return false
        val need = maxOf(4, q.length - 2)
        var common = 0
        while (common < q.length && common < w.length && q[common] == w[common]) common++
        if (common >= need) return true
        // Typos/spelling variants are only tolerated for Cyrillic words: Latin brand and
        // model names must match as written ("ipad" is not "ipod").
        if (q.none { it in 'а'..'я' }) return false
        val maxEdits = if (q.length >= 7) 2 else 1
        return levenshtein(q, w, maxEdits) <= maxEdits
    }

    // ---------- relevance ----------

    private class Query(raw: String) {
        val all: List<String> = tokens(raw).filter { it !in STOP_WORDS }
        /** Every digit run in the query: these are model numbers / sizes and must match exactly. */
        val numbers: List<String> = all.flatMap { t -> DIGITS.findAll(t).map { it.value }.toList() }
        /** Numbers typed on their own ("15" in "iphone 15"), as opposed to inside a model like "a6400". */
        val bareNumbers: List<String> = all.filter { t -> t.all(Char::isDigit) }
        /** Letter-only words of 2+ chars. */
        val words: List<String> = all.filter { t -> t.none(Char::isDigit) && t.length >= 2 }
        /** Tokens mixing letters and digits, e.g. "a6400", "s24". */
        val models: List<String> = all.filter { t -> t.any(Char::isDigit) && t.any(Char::isLetter) }
        val wantsAccessory: Boolean = all.any { isAccessoryWord(it) }
    }

    /**
     * 0 = unrelated, 1 = every query term found. A title missing any number from the
     * query (wrong model) always scores 0.
     */
    fun relevance(query: String, title: String): Float = relevance(Query(query), title)

    private fun relevance(q: Query, title: String): Float {
        if (q.all.isEmpty()) return 1f
        val normTitle = normalize(title)
        val titleTokens = normTitle.split(SPLIT).filter { it.isNotEmpty() }
        val titleNumbers = DIGITS.findAll(normTitle).map { it.value }.toSet()
        if (q.numbers.any { it !in titleNumbers }) return 0f
        // "iphone 15" must not match a clone called "I15": the number has to stand alone
        // or be glued to a word from the query ("iphone15", "rtx4070").
        val allowedPrefixes = q.words.flatMap(::alternatives).toSet()
        if (q.bareNumbers.any { n -> !bareNumberPresent(n, titleTokens, allowedPrefixes) }) return 0f

        var score = 0f
        var parts = 0
        val titleWords = titleTokens.flatMap { t -> LETTERS.findAll(t).map { it.value }.toList() }.toSet()
        for (w in q.words) {
            parts++
            if (alternatives(w).any { alt -> titleWords.any { sameWord(alt, it) } }) score += 1f
        }
        for (m in q.models) {
            parts++
            val match = modelMatch(m, titleTokens)
            if (match == 0f) return 0f
            score += match
        }
        // Pure numbers already passed the hard check above.
        if (parts == 0) return 1f
        return score / parts
    }

    private fun bareNumberPresent(number: String, titleTokens: List<String>, allowedPrefixes: Set<String>): Boolean {
        for (tok in titleTokens) {
            for (m in DIGITS.findAll(tok)) {
                if (m.value != number) continue
                val before = tok.substring(0, m.range.first).takeLastWhile(Char::isLetter)
                // Free-standing, part of a long article code, or attached to a query word: fine.
                if (before.isEmpty() || before.length > 2 || before in allowedPrefixes) return true
            }
        }
        return false
    }

    /**
     * How well the title carries model [m] (e.g. "a6400", "s24"):
     *  1.0 — the model itself is there ("A6400", "S24", "S24FE", "iPhone 15" for "iphone15");
     *  0.6 — only its number, with nothing contradicting it ("Alpha 6400");
     *  0   — a different model: "A24" for "s24", or a longer one like the monitor "S24DG300EI".
     */
    private fun modelMatch(m: String, t: List<String>): Float {
        for (i in t.indices) {
            val tok = t[i]
            if (tok == m || (tok.startsWith(m) && tok.drop(m.length).none(Char::isDigit))) return 1f
            if (i + 1 < t.size && tok + t[i + 1] == m) return 1f
        }
        val prefix = m.takeWhile(Char::isLetter)
        val number = m.drop(prefix.length).takeWhile(Char::isDigit)
        if (number.isEmpty()) return 0f
        for (tok in t) {
            if (tok.startsWith(m)) continue // longer model name that merely begins the same way
            for (run in DIGITS.findAll(tok)) {
                if (run.value != number) continue
                val before = tok.substring(0, run.range.first).takeLastWhile(Char::isLetter)
                // A different short prefix means a different model line (A24 vs S24).
                val contradicts = prefix.isNotEmpty() && before.isNotEmpty() && before.length <= 2 && before != prefix
                if (!contradicts) return 0.6f
            }
        }
        return 0f
    }

    const val MIN_RELEVANCE = 0.5f

    // ---------- accessories ----------

    /** Word stems (normalised) naming things you buy *for* a product rather than the product itself. */
    private val ACCESSORY_STEMS = listOf(
        "чехол", "чехл", "чохол", "чохл", "корпус", "двигун", "двигател", "мотор", "плата", "шлейф", "накладк", "бампер", "скло", "стекл", "скла", "скелц", "пленк", "пливк", "бронепленк", "бронепливк", "гидрогел", "антишпи", "кабел", "шнур",
        "зарядн", "зарядк", "заряджа", "адаптер", "переходник", "перехидник", "аккумулятор", "акумулятор",
        "ремешок", "ремешк", "реминец", "реминц", "держател", "тримач", "креплен", "криплен", "подставк", "пидставк",
        "кеис", "бленд", "кришк", "заглушк", "клетк", "клитк", "штатив", "стилус", "защитн", "захисн", "наклеик",
        "скин", "протектор", "амбушюр", "насадк", "мешок", "мешки", "мишок", "щетк", "щитк",
        "пулт", "запчаст", "шлеиф", "дисплеи", "екран", "тачскрин", "матриц", "динамик",
        "кнопк", "рамк", "лоток", "брелок", "ремкомплект", "уплотнител", "ущилнювач", "шланг", "колпачок",
        "обложк", "обкладинк", "салфетк", "серветк", "чистящ",
        "case", "cover", "glass", "protector", "charger", "cable", "battery", "strap", "holder", "mount",
        "tripod", "cage", "adapter", "film", "skin", "sleeve", "hydrogel", "popsocket",
    )

    /**
     * Accessory nouns that are unmistakable even when they follow the product name
     * ("Vivo X300 Pro чехол") and that an AI verdict may not overrule.
     */
    private val STRONG_ACCESSORY_STEMS = listOf(
        "чехол", "чехл", "чохол", "чохл", "бампер", "накладк", "скло", "скла", "стекл", "пленк", "пливк", "бронепленк", "бронепливк",
        "гидрогел", "антишпи", "защитн", "захисн", "ремешок", "ремешк", "реминец", "реминц", "case", "cover", "glass", "film", "hydrogel", "protector",
    )

    private fun isStrongAccessoryWord(token: String): Boolean = isAccessoryWord(token) && STRONG_ACCESSORY_STEMS.any(token::startsWith)

    /** Model-variant words that may stand between the model and an accessory noun. */
    private val VARIANT_WORDS = setOf("pro", "ultra", "max", "plus", "mini", "lite", "fe", "se", "5g", "4g", "про", "ултра", "макс", "плюс", "мини")

    /** "iPhone 15 + чохол у подарунок" is still the phone. */
    private val GIFT_STEMS = listOf("подар", "бонус", "gift", "bundle")

    /** Short stems that must match a whole word, otherwise they hit too much ("case" in "showcase"). */
    private val WHOLE_WORD_STEMS = setOf("skin", "film", "case", "скло", "скин", "екран", "рамк", "кришк", "кнопк", "стекл")

    private fun isAccessoryWord(token: String): Boolean = ACCESSORY_STEMS.any { stem ->
        if (stem in WHOLE_WORD_STEMS) token == stem || (stem.length >= 4 && token.length <= stem.length + 2 && token.startsWith(stem)) else token.startsWith(stem)
    }

    /** Listings that are not a working original item: fakes, mock-ups, broken or locked devices. */
    private val JUNK_STEMS = listOf(
        "подделк", "пидробк", "копия", "копию", "реплик", "replica", "муляж", "макет", "dummy", "запчаст",
        "неисправн", "несправн", "нерабоч", "неробоч", "разбит", "розбит", "битии", "заблокирован", "заблокован",
        "icloud", "аиклауд", "донор",
    )

    private val FOR_WORDS = setOf("для", "for", "под", "пид", "до", "к", "на")
    /** These also mean other things ("на 256 ГБ", "до 30 м"), so the product must follow at once. */
    private val SHORT_REACH_FOR_WORDS = setOf("до", "к", "на")

    /**
     * Heuristic: is [title] an accessory/spare part for the thing in [query]?
     * Always false when the query itself asks for an accessory ("чехол iphone 15").
     */
    fun isAccessory(query: String, title: String): Boolean = isAccessory(Query(query), title)

    private fun matchesWord(q: Query, tok: String): Boolean = q.words.any { w -> alternatives(w).any { sameWord(it, tok) } }
    private fun matchesModel(q: Query, tok: String): Boolean =
        q.models.any { tok.startsWith(it) } || DIGITS.findAll(tok).any { it.value in q.numbers }
    private fun matchesQuery(q: Query, tok: String): Boolean = matchesWord(q, tok) || matchesModel(q, tok)

    // The model number pins the product down better than the brand, so prefer it as the anchor:
    // in "Sony battery for A6400" the brand comes first but the item is still a battery.
    private fun isAnchor(q: Query, tok: String): Boolean = if (q.numbers.isNotEmpty()) matchesModel(q, tok) else matchesQuery(q, tok)

    /** Index of the token that names the searched product, or the title length when there is none. */
    private fun anchorIndex(q: Query, t: List<String>): Int = t.indexOfFirst { isAnchor(q, it) }.let { if (it < 0) t.size else it }

    private fun accessoryRightAfterProduct(q: Query, t: List<String>, title: String): Boolean {
        val anchorAt = anchorIndex(q, t)
        if (anchorAt >= t.size) return false
        if ('+' in title || t.any { tok -> GIFT_STEMS.any(tok::startsWith) }) return false
        var i = anchorAt + 1
        var skipped = 0
        while (i < t.size) {
            val tok = t[i]
            if (isStrongAccessoryWord(tok)) return true
            val variant = tok in VARIANT_WORDS || matchesQuery(q, tok)
            if (!variant && (tok.any(Char::isDigit) || ++skipped > 1)) return false
            i++
        }
        return false
    }

    /** True for titles like "Плівка для Vivo X300": so plainly an accessory that an AI "it is the product" does not count. */
    private fun isObviousAccessory(q: Query, title: String): Boolean {
        if (q.wantsAccessory || q.all.isEmpty()) return false
        val t = tokens(title)
        return t.take(anchorIndex(q, t)).any(::isStrongAccessoryWord) || accessoryRightAfterProduct(q, t, title)
    }

    private fun isAccessory(q: Query, title: String): Boolean {
        if (q.wantsAccessory || q.all.isEmpty()) return false
        val t = tokens(title)
        if (t.isEmpty()) return false

        // 0. Fakes, mock-ups and broken or locked devices are never "the product".
        if (t.any { tok -> JUNK_STEMS.any(tok::startsWith) } && q.all.none { w -> JUNK_STEMS.any(w::startsWith) }) return true

        val anchorAt = anchorIndex(q, t)

        // 1. An accessory noun comes before the product name:
        //    "Чохол для iPhone 15", "Захисне скло Samsung S24", "Sony battery NP-FW50 A6400".
        //    ("iPhone 15 + чохол у подарунок" names the phone first, so it is not flagged.)
        if (t.take(anchorAt).any(::isAccessoryWord)) return true

        // 1b. ... or right after it, with nothing but the model variant in between:
        //     "Vivo X300 Pro чехол", "vivo x300 захисне скло на екран".
        if (accessoryRightAfterProduct(q, t, title)) return true

        // 2. "<something> для <product>": the title describes a thing made for the product.
        //    "Пилосос для дому" stays a vacuum cleaner because the product precedes "для".
        for (i in 1 until t.size) {
            if (t[i] !in FOR_WORDS) continue
            val reach = if (t[i] in SHORT_REACH_FOR_WORDS) 2 else 5
            val after = t.subList(i + 1, minOf(t.size, i + 1 + reach))
            if (after.any { matchesQuery(q, it) } && t.subList(0, i).none { isAnchor(q, it) }) return true
        }

        // 3. Compatibility lists: "... Sony A6000 A6300 A6400 A6500" is not a camera.
        for (m in q.models) {
            val prefix = m.takeWhile(Char::isLetter)
            val digits = m.length - prefix.length
            val siblings = t.filter { tok ->
                tok.length == m.length && tok.startsWith(prefix) && tok.drop(prefix.length).let { d -> d.length == digits && d.all(Char::isDigit) }
            }.toSet()
            if (siblings.size >= 3) return true
        }
        // 4. One listing for every size or model at once ("Телевизор 22 24 32 43 50 55 дюймов"):
        //    the price shown belongs to the smallest one, not to what was searched for.
        for (n in q.numbers) {
            val others = t.filter { it != n && it.length == n.length && it.all(Char::isDigit) }.toSet()
            if (n in t && others.size >= 3) return true
        }
        return false
    }

    // ---------- pipeline ----------

    /**
     * Scores every offer and flags accessories. [aiVerdict] (offer url -> "is the real product")
     * overrides the heuristics where the AI assistant has classified an offer.
     */
    fun annotate(query: String, offers: List<Offer>, aiVerdict: Map<String, Boolean> = emptyMap()): List<Offer> {
        val q = Query(query)
        val scored = offers.distinctBy { it.sourceId + "|" + it.url }.map { o ->
            when (aiVerdict[o.url]) {
                true -> o.copy(relevance = 1f, accessory = isObviousAccessory(q, o.title))
                false -> o.copy(relevance = relevance(q, o.title), accessory = true)
                null -> o.copy(relevance = relevance(q, o.title), accessory = isAccessory(q, o.title))
            }
        }
        if (q.wantsAccessory) return scored

        // Safety net: if nearly everything relevant got flagged, the "accessory" word is really
        // the product itself (e.g. "hp 106a" is a cartridge) — drop the flags instead of hiding all.
        val relevant = scored.filter { it.relevance >= MIN_RELEVANCE }
        val real = relevant.count { !it.accessory }
        if (relevant.isNotEmpty() && real < 3 && real < relevant.size * 0.15) {
            return scored.map { if (aiVerdict[it.url] == false) it else it.copy(accessory = false) }
        }
        return priceFloor(dominantType(q, query, scored, aiVerdict), aiVerdict)
    }

    private const val DOMINANT_MIN_TITLES = 4
    private const val DOMINANT_SHARE = 0.6

    private fun rootId(c: Category): String = c.parentId ?: c.id

    /**
     * When the relevant offers are clearly one kind of thing (most "vivo x300" hits are smartphones),
     * an offer of another kind that merely carries the same model code is not what was searched for:
     *  - another catalogue section named before the model ("Драбина ... X300") -> not relevant at all;
     *  - a neighbouring category of the same section ("Навушники Vivo ...") -> accessory;
     *  - a title of unknown kind that also lacks part of the query -> accessory.
     * A type word after the product name ("... топовий процесор") is a description and is left alone.
     * Nothing happens when the query itself names a different kind of product.
     */
    private fun dominantType(q: Query, query: String, scored: List<Offer>, aiVerdict: Map<String, Boolean>): List<Offer> {
        val hits = scored.filter { it.relevance >= MIN_RELEVANCE && !it.accessory }.mapNotNull { Categories.locate(it.title)?.category }
        if (hits.size < DOMINANT_MIN_TITLES) return scored
        val need = maxOf(DOMINANT_MIN_TITLES.toDouble(), hits.size * DOMINANT_SHARE)
        val (root, rootCount) = hits.groupingBy(::rootId).eachCount().maxByOrNull { it.value } ?: return scored
        if (rootCount < need) return scored
        val leaf = hits.filter { it.parentId != null }.groupingBy { it.id }.eachCount().maxByOrNull { it.value }
            ?.takeIf { it.value >= need }?.key
        val asked = Categories.detect(query)
        if (asked != null && (rootId(asked) != root || (leaf != null && asked.parentId != null && asked.id != leaf))) return scored

        return scored.map { o ->
            if (o.relevance < MIN_RELEVANCE || aiVerdict[o.url] == true) return@map o
            val hit = Categories.locate(o.title)
            when {
                hit == null -> if (!o.accessory && o.relevance < 0.75f && q.models.isNotEmpty()) o.copy(accessory = true) else o
                hit.at >= anchorIndex(q, tokens(o.title)) -> o
                rootId(hit.category) != root -> o.copy(relevance = 0f, accessory = true)
                leaf != null && hit.category.parentId != null && hit.category.id != leaf -> o.copy(accessory = true)
                else -> o
            }
        }
    }

    private fun priceFloor(scored: List<Offer>, aiVerdict: Map<String, Boolean>): List<Offer> {

        // Price sanity check: something 7x cheaper than the typical real offer is a part or an accessory.
        val clean = scored.filter { it.relevance >= MIN_RELEVANCE && !it.accessory && it.inStock }.map { it.price }.sorted()
        if (clean.size < 5) return scored
        val median = clean[clean.size / 2]
        val floor = median * 0.15
        return scored.map { o ->
            if (!o.accessory && aiVerdict[o.url] != true && o.price < floor) o.copy(accessory = true) else o
        }
    }

    /** Bayesian-smoothed rating so that "5.0 from 1 review" does not beat "4.8 from 900". */
    fun reviewScore(o: Offer): Double {
        val rating = o.rating?.toDouble() ?: return if ((o.reviews ?: 0) > 0) 3.0 else -1.0
        val n = (o.reviews ?: 1).toDouble()
        return (rating * n + 3.5 * 10) / (n + 10)
    }

    /** Category of a shop title, remembered because the same titles are ranked again on every update. */
    private val categoryCache = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** Under a category filter a title of unknown kind is shown only when it matches the query this well. */
    private const val UNKNOWN_KIND_MIN_RELEVANCE = 0.75f

    private fun categoryOf(title: String): Category? =
        Categories.byId(categoryCache.getOrPut(title) { Categories.classify(title)?.id ?: "" }.ifEmpty { null })

    /** True when [title] is the kind of product [selected] stands for; titles of unknown kind stay visible. */
    fun inCategory(selected: Category, title: String): Boolean {
        val c = categoryOf(title) ?: return true
        return c.id == selected.id || c.parentId == selected.id
    }

    /** Per-site share of the top list: three of ten, growing with the list. */
    fun perSourceLimit(size: Int): Int = maxOf(PER_SOURCE_LIMIT, size * PER_SOURCE_LIMIT / TOP_SIZE)

    /** Applies [filters] and [options] and returns the top list: cheapest (or best reviewed) first. */
    fun top(annotated: List<Offer>, filters: Filters, options: TopOptions = TopOptions()): List<Offer> {
        var pool = annotated.filter { it.relevance >= MIN_RELEVANCE }
        // If our matching rejected everything, trust the shops' own search rather than show nothing.
        val matched = pool.isNotEmpty()
        if (!matched) pool = annotated
        val category = options.category
        if (category != null) pool = pool.filter { o ->
            val c = categoryOf(o.title)
            // A title that names no product type passes only when nothing else speaks against it.
            if (c == null) !o.accessory && (!matched || o.relevance >= UNKNOWN_KIND_MIN_RELEVANCE)
            else c.id == category.id || c.parentId == category.id
        }
        if (filters.hideAccessories) pool = pool.filter { o ->
            // A category picked by hand says what the product is, even if it looks like an accessory for the query.
            !o.accessory || (category != null && options.categoryPicked && categoryOf(o.title)?.let { it.id == category.id || it.parentId == category.id } == true)
        }
        if (filters.hideOutOfStock) pool = pool.filter { it.inStock }

        val comparator: Comparator<Offer> = when (filters.sort) {
            SortMode.PRICE -> compareBy<Offer> { !it.inStock }.thenBy { it.price }
            SortMode.SELLER_REVIEWS -> compareBy<Offer> { !it.inStock }.thenByDescending { reviewScore(it) }.thenBy { it.price }
        }
        val size = options.size.coerceIn(TOP_SIZE, MAX_TOP_SIZE)
        val limit = perSourceLimit(size)
        val perSource = HashMap<String, Int>()
        val result = ArrayList<Offer>(size)
        for (o in pool.sortedWith(comparator)) {
            val taken = perSource[o.sourceId] ?: 0
            if (taken >= limit) continue
            perSource[o.sourceId] = taken + 1
            result += o
            if (result.size == size) break
        }
        return result
    }
}
