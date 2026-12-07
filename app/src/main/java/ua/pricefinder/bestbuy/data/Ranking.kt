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
    private val HYPHEN_MODEL = Regex("""(?<![\p{L}\p{N}])(\p{L}{1,3})-(\d[\p{L}\p{N}]*)""")
    private val DIMENSION = Regex("""\d[xх]\d""")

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
        /** "wh-1000xm5" is one model name: "WF-1000XM5" must not pass as two thirds of a match. */
        val all: List<String> = tokens(HYPHEN_MODEL.replace(normalize(raw), "$1$2")).filter { it !in STOP_WORDS }
        /** Every digit run in the query: these are model numbers / sizes and must match exactly. */
        val numbers: List<String> = all.flatMap { t -> DIGITS.findAll(t).map { it.value }.toList() }
        /** Numbers typed on their own ("15" in "iphone 15"), as opposed to inside a model like "a6400". */
        val bareNumbers: List<String> = all.filter { t -> t.all(Char::isDigit) }
        /** A bare number with the query word right before it: ("legion", "5"). */
        val anchored: List<Pair<String, String>> = all.zipWithNext().filter { (w, n) -> n.all(Char::isDigit) && w.none(Char::isDigit) && w.length >= 3 }
        /** Letter-only words of 2+ chars. */
        val words: List<String> = all.filter { t -> t.none(Char::isDigit) && t.length >= 2 }
        /** Tokens mixing letters and digits, e.g. "a6400", "s24". */
        val models: List<String> = all.filter { t -> t.any(Char::isDigit) && t.any(Char::isLetter) }
        val wantsAccessory: Boolean = all.any { isAccessoryWord(it) }
        /** The product type the query names in words ("сковорода tefal" -> frying pans), if any. */
        val asked: Category? = Categories.detect(raw)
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
        if (q.anchored.any { (word, n) -> !numberFollows(word, n, titleTokens) }) return 0f

        var score = 0f
        var parts = 0
        val titleWords = titleTokens.flatMap { t -> LETTERS.findAll(t).map { it.value }.toList() }.toSet()
        // "x300 pro" asks for the Pro: the plain X300 is another phone.
        if (q.words.any { w -> w in SIBLING_WORDS && w !in titleWords && titleTokens.none { it.endsWith(w) && it.any(Char::isDigit) } }) return 0f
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

    /**
     * "legion 5", "fenix 8", "iphone 15": the number belongs to the word before it. A title without
     * that word, or — for a one-digit generation number — with the number somewhere else
     * ("Legion Tab Gen 5", "IdeaPad Slim 5"), is another product.
     */
    private fun numberFollows(word: String, number: String, t: List<String>): Boolean {
        val alts = alternatives(word)
        var seen = false
        for ((i, tok) in t.withIndex()) {
            val letters = tok.takeWhile(Char::isLetter)
            if (alts.none { sameWord(it, letters) || it == letters }) continue
            seen = true
            if (number.length > 1) return true
            if (tok.drop(letters.length).takeWhile(Char::isDigit) == number) return true
            if ((1..2).any { d -> t.getOrNull(i + d)?.takeWhile(Char::isDigit) == number }) return true
        }
        return false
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
        // "15t" or "3a" is not just "15" or "3": with a letter after the number the whole code has to be there.
        if (m.length > prefix.length + number.length) return 0f
        for ((i, tok) in t.withIndex()) {
            if (tok.startsWith(m)) continue // longer model name that merely begins the same way
            for (run in DIGITS.findAll(tok)) {
                if (run.value != number) continue
                val before = tok.substring(0, run.range.first).takeLastWhile(Char::isLetter)
                // A size such as "670x300" is not the model "x300".
                if (DIMENSION.containsMatchIn(tok)) continue
                // A different short prefix means a different model line (A24 vs S24).
                // A short number in the middle of an article ("MDHH4UA") is not the model "M4".
                val buried = number.length <= 2 && run.range.last + 1 < tok.length
                if (prefix.isNotEmpty() && buried && before != prefix) continue // "4K" is not "C4"
                val previous = t.getOrNull(i - 1)?.takeIf { before.isEmpty() && it.length <= 3 && it.all(Char::isLetter) }
                val contradicts = prefix.isNotEmpty() && (
                    (before.isNotEmpty() && before != prefix && (before.length <= 2 || buried)) ||
                        (previous != null && previous != prefix && run.range.first == 0)
                    )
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
        "скин", "протектор", "амбушюр", "амбушур", "насадк", "мешок", "мешки", "мишок", "щетк", "щитк",
        "пулт", "запчаст", "пидсвитк", "подсветк", "шлеиф", "дисплеи", "екран", "тачскрин", "матриц", "динамик",
        "кнопк", "рамк", "лоток", "брелок", "ремкомплект", "уплотнител", "ущилнювач", "шланг", "колпачок",
        "обложк", "обкладинк", "салфетк", "серветк", "чистящ",
        // spare parts
        "редуктор", "статор", "ротор", "якор", "шестерн", "подшипник", "пидшипник", "салник", "манжет", "помпа", "клапан",
        "амортизатор", "крестовин", "хрестовин", "филтр",
        "case", "cover", "glass", "protector", "charger", "cable", "battery", "strap", "holder", "mount",
        "tripod", "cage", "adapter", "film", "skin", "sleeve", "hydrogel", "popsocket", "attachment", "nozzle",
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

    /** "Акумуляторний шуруповерт", "моторна олива": the adjective describes the product, it is not a part. */
    private val NOT_ACCESSORY_STEMS = listOf("аккумуляторн", "акумуляторн", "моторн", "корпусн", "екранн", "кабелн")

    private fun isAccessoryWord(token: String): Boolean = NOT_ACCESSORY_STEMS.none(token::startsWith) && ACCESSORY_STEMS.any { stem ->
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

    /** True when the word at [at] is something thrown in with the product: "... + чохол", "чохол у подарунок". */
    private fun isGift(t: List<String>, title: String, at: Int): Boolean {
        if (t.any { tok -> GIFT_STEMS.any(tok::startsWith) }) return true
        val plus = title.indexOf('+')
        return plus >= 0 && at >= tokens(title.substring(0, plus)).size
    }

    private fun accessoryRightAfterProduct(q: Query, t: List<String>, title: String): Boolean {
        val anchorAt = anchorIndex(q, t)
        if (anchorAt >= t.size) return false
        var i = anchorAt + 1
        var skipped = 0
        while (i < t.size) {
            val tok = t[i]
            if (isStrongAccessoryWord(tok)) return !isGift(t, title, i)
            if (tok in WITH_WORDS) return false
            val variant = tok in VARIANT_WORDS || matchesQuery(q, tok)
            if (!variant && (tok.any(Char::isDigit) || ++skipped > 1)) return false
            i++
        }
        return false
    }

    /** "Сковорода з кришкою": what comes after these is included with the product, not the product. */
    private val WITH_WORDS = setOf("з", "с", "из", "зи", "со", "with", "и", "та")

    private val NO_HIT = Categories.Hit(Category("", null, "", ""), -1)
    private val hitCache = java.util.concurrent.ConcurrentHashMap<String, Categories.Hit>()

    /** Product type named in a shop title and where; remembered because the same titles are ranked on every update. */
    private fun typeOf(title: String): Categories.Hit? =
        hitCache.getOrPut(title) { Categories.locate(title) ?: NO_HIT }.takeIf { it !== NO_HIT }

    private fun rootId(c: Category): String = c.parentId ?: c.id
    private fun isKind(c: Category, kind: Category): Boolean = c.id == kind.id || c.parentId == kind.id

    /** "<something> для <kind>": index of the for-word whose next words name [kind], or -1. */
    private fun madeForAt(t: List<String>, kind: Category): Int {
        for (i in 1 until t.size - 1) {
            if (t[i] !in FOR_WORDS) continue
            val hit = Categories.locate(t.subList(i + 1, minOf(t.size, i + 4)).joinToString(" ")) ?: continue
            if (hit.at <= 1 && isKind(hit.category, kind)) return i
        }
        return -1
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
        val hit = typeOf(title)
        // Where the title itself names the kind of product the query asks for ("Сковорода ..." for
        // "сковорода tefal 28"): whatever follows describes that product.
        val asked = q.asked
        val typeAt = if (hit != null && asked != null && rootId(hit.category) == rootId(asked) && !isAccessoryWord(t[hit.at])) hit.at else t.size

        // 1. An accessory noun comes before the product name:
        //    "Чохол для iPhone 15", "Захисне скло Samsung S24", "Sony battery NP-FW50 A6400".
        //    ("iPhone 15 + чохол у подарунок" names the phone first, so it is not flagged,
        //    and neither is "Сковорода з кришкою Tefal 28".)
        for (i in 0 until anchorAt) {
            if (i > typeAt || !isAccessoryWord(t[i])) continue
            if (i > 0 && t[i - 1] in WITH_WORDS) continue
            return true
        }

        // 1b. ... or right after it, with nothing but the model variant in between:
        //     "Vivo X300 Pro чехол", "vivo x300 захисне скло на екран".
        if (accessoryRightAfterProduct(q, t, title)) return true

        // 1c. ... or later, when that noun is the only product type the title names:
        //     "Samsung S24 Ultra/S25 Ultra A56 Військовий UAG чохол".
        if (hit != null && hit.at > anchorAt && isStrongAccessoryWord(t[hit.at]) && t[hit.at - 1] !in WITH_WORDS && !isGift(t, title, hit.at)) return true

        // 2. "<something> для <product>": the title describes a thing made for the product.
        //    "Пилосос для дому" stays a vacuum cleaner because the product precedes "для".
        for (i in 1 until t.size) {
            if (t[i] !in FOR_WORDS || typeAt < i) continue
            val reach = if (t[i] in SHORT_REACH_FOR_WORDS) 2 else 5
            val after = t.subList(i + 1, minOf(t.size, i + 1 + reach))
            if (after.any { matchesQuery(q, it) } && t.subList(0, i).none { isAnchor(q, it) }) return true
        }
        //    The same when the brand comes first: "Bosch клапан для пральної машини".
        if (asked != null && madeForAt(t, asked).let { it >= 0 && typeAt > it }) return true

        // 3. Compatibility lists: "... Sony A6000 A6300 A6400 A6500" is not a camera.
        for (m in q.models) {
            val shape = modelShape(m)
            if (t.filter { modelShape(it) == shape }.toSet().size >= 3) return true
        }
        // 4. One listing for every size or model at once ("Телевизор 22 24 32 43 50 55 дюймов"):
        //    the price shown belongs to the smallest one, not to what was searched for.
        //    The numbers have to stand in a row: "5 ... 8 ГБ ... до 4.3 ГГц" is a specification.
        for (n in q.numbers) {
            val at = t.indexOf(n)
            if (at < 0) continue
            var from = at
            var to = at
            while (from > 0 && t[from - 1].all(Char::isDigit)) from--
            while (to < t.size - 1 && t[to + 1].all(Char::isDigit)) to++
            if (t.subList(from, to + 1).filter { it != n }.toSet().size >= 3) return true
        }
        return false
    }

    /** "a6400" -> "a9999", "3a" -> "9a": models of one line look alike. */
    private fun modelShape(tok: String): String = buildString { for (ch in tok) append(if (ch.isDigit()) '9' else ch) }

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
            // ... except where the wording leaves no doubt: a case is a case even if no phone was found.
            return scored.map { if (aiVerdict[it.url] == false) it else it.copy(accessory = it.accessory && isObviousAccessory(q, it.title)) }
        }
        return priceFloor(siblings(q, dominantType(q, scored, aiVerdict), aiVerdict), aiVerdict)
    }

    /** Words that make a neighbouring model out of the one asked for: "S25" -> "S25 Ultra", "X300" -> "X300 FE". */
    private val SIBLING_WORDS = setOf("pro", "ultra", "max", "plus", "fe", "lite", "mini", "edge", "fold", "flip", "note", "про", "ультра", "макс", "плюс", "лайт", "мини")
    private val SIBLING_SUFFIXES = SIBLING_WORDS + setOf("s", "e", "t", "x")
    private const val SIBLING_MIN_EXACT = 3

    /** True when the title is a sibling ("X300 FE", "X300s", "S25 Ultra") of a model the query names without that word. */
    private fun isSibling(q: Query, title: String): Boolean {
        val keys = q.models + q.bareNumbers
        if (keys.isEmpty()) return false
        val t = tokens(title)
        for ((i, tok) in t.withIndex()) {
            for (m in keys) {
                if (tok == m) {
                    if ((1..2).any { d -> t.getOrNull(i + d)?.let { it in SIBLING_WORDS && it !in q.all } == true }) return true
                } else if (tok.startsWith(m) && tok.drop(m.length) in SIBLING_SUFFIXES) return true
            }
        }
        return false
    }

    /**
     * "samsung s25" means the S25, not the S25 Ultra or S25 FE: when the model itself is on sale
     * in several places, its siblings are left out. When it is not, they stay — better than nothing.
     */
    private fun siblings(q: Query, scored: List<Offer>, aiVerdict: Map<String, Boolean>): List<Offer> {
        val live = scored.filter { it.relevance >= MIN_RELEVANCE && !it.accessory }
        val sibling = live.filter { aiVerdict[it.url] != true && isSibling(q, it.title) }.map { it.sourceId + "|" + it.url }.toSet()
        if (sibling.isEmpty() || live.size - sibling.size < SIBLING_MIN_EXACT) return scored
        return scored.map { if (it.sourceId + "|" + it.url in sibling) it.copy(relevance = 0f) else it }
    }

    private const val DOMINANT_MIN_TITLES = 4
    private const val DOMINANT_SHARE = 0.6
    /** Another type is treated as a stray only while it is this rare; "Годинник Garmin" next to "Смарт-годинник Garmin" is not. */
    private const val STRAY_SHARE = 0.1

    /**
     * When the relevant offers are clearly one kind of thing (most "vivo x300" hits are smartphones),
     * an offer of another kind that merely carries the same model code is not what was searched for:
     *  - another catalogue section named before the model ("Драбина ... X300") -> not relevant at all,
     *    as long as such offers are rare strays and not a second reading of the query;
     *  - a neighbouring category of the same section ("Навушники Vivo ...") -> accessory;
     *  - a title of unknown kind that also lacks part of the query -> accessory.
     * A type word after the product name ("... топовий процесор") is a description and is left alone.
     * Nothing happens when the query itself names a different kind of product.
     */
    private fun dominantType(q: Query, scored: List<Offer>, aiVerdict: Map<String, Boolean>): List<Offer> {
        val hits = scored.filter { it.relevance >= MIN_RELEVANCE && !it.accessory }.mapNotNull { typeOf(it.title)?.category }
        if (hits.size < DOMINANT_MIN_TITLES) return scored
        val need = maxOf(DOMINANT_MIN_TITLES.toDouble(), hits.size * DOMINANT_SHARE)
        val (root, rootCount) = hits.groupingBy(::rootId).eachCount().maxByOrNull { it.value } ?: return scored
        if (rootCount < need) return scored
        val leafId = hits.filter { it.parentId != null }.groupingBy { it.id }.eachCount().maxByOrNull { it.value }
            ?.takeIf { it.value >= need }?.key
        val leaf = Categories.byId(leafId)
        val asked = q.asked
        if (asked != null && (rootId(asked) != root || (leaf != null && asked.parentId != null && asked.id != leaf.id))) return scored

        val byRoot = hits.groupingBy(::rootId).eachCount()
        val byLeaf = hits.groupingBy { it.id }.eachCount()
        val strayMax = maxOf(1.0, hits.size * STRAY_SHARE)
        fun stray(count: Int?): Boolean = (count ?: 0) <= strayMax

        return scored.map { o ->
            // What the wording already marked as an accessory stays one: it is still shown when accessories are.
            if (o.relevance < MIN_RELEVANCE || o.accessory || aiVerdict[o.url] == true) return@map o
            val t = tokens(o.title)
            val hit = typeOf(o.title)
            val anchorAt = anchorIndex(q, t)
            // Brand lines ("redmi", "galaxy") only hint at a type; a word like "драбина" names it.
            val named = hit != null && hit.at < anchorAt && t[hit.at].none { it in 'a'..'z' }
            when {
                named && rootId(hit!!.category) != root ->
                    if (stray(byRoot[rootId(hit.category)])) o.copy(relevance = 0f, accessory = true) else o
                named && leaf != null && hit!!.category.parentId != null && hit.category.id != leaf.id ->
                    if (stray(byLeaf[hit.category.id])) o.copy(accessory = true) else o
                leaf != null && madeForAt(t, leaf).let { it >= 0 && (hit == null || hit.at > it || !isKind(hit.category, leaf)) } -> o.copy(accessory = true)
                hit == null && o.relevance <= MIN_RELEVANCE && q.models.isNotEmpty() -> o.copy(accessory = true)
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

    /** A seller counts as well reviewed from this smoothed score: 4.5 from 20 reviews passes, 5.0 from 3 does not. */
    const val GOOD_REVIEW_SCORE = 4.0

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

        val byPrice = compareBy<Offer> { !it.inStock }.thenBy { it.price }
        val byReviews = compareBy<Offer> { !it.inStock }.thenByDescending { reviewScore(it) }.thenBy { it.price }
        // Both at once: the cheapest among sellers people rate well. Without any such seller
        // the best-rated come first, which is the closest thing to it.
        val trusted = if (filters.sort == SortMode.PRICE_AND_REVIEWS) pool.filter { reviewScore(it) >= GOOD_REVIEW_SCORE } else emptyList()
        if (trusted.isNotEmpty()) pool = trusted
        val comparator: Comparator<Offer> = when (filters.sort) {
            SortMode.PRICE -> byPrice
            SortMode.SELLER_REVIEWS -> byReviews
            SortMode.PRICE_AND_REVIEWS -> if (trusted.isNotEmpty()) byPrice else byReviews
        }
        val size = options.size.coerceIn(TOP_SIZE, MAX_TOP_SIZE)
        // Few sites publish seller ratings, so the per-site cap would leave only a handful of offers.
        val limit = if (trusted.isNotEmpty()) size else perSourceLimit(size)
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
