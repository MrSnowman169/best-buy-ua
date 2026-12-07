package ua.pricefinder.bestbuy.data.sources

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import ua.pricefinder.bestbuy.data.Offer
import ua.pricefinder.bestbuy.data.SourceKind

/**
 * Shops whose search page already contains the products in its HTML.
 * One request per search, parsed with CSS selectors.
 */
abstract class HtmlSource(
    final override val id: String,
    final override val name: String,
    final override val kind: SourceKind = SourceKind.SHOP,
) : Source {
    abstract fun url(query: String): String
    abstract fun parse(doc: Document): List<Offer>

    override suspend fun search(query: String, used: Boolean, env: SourceEnv, refurbished: Boolean): List<Offer> {
        val url = url(query)
        val html = env.http.get(url)
        val offers = parse(Jsoup.parse(html, url))
        // A page that asks to prove you are human is a refusal, not "nothing found": the site is
        // shown as unavailable and is left alone rather than retried.
        if (offers.isEmpty() && BOT_CHECK.containsMatchIn(html.take(4000))) throw java.io.IOException("$name asks for a bot check")
        return offers
    }
}

private val BOT_CHECK = Regex("перевірка проти небажаних ботів|checking against unwanted bots|captcha|Just a moment", RegexOption.IGNORE_CASE)

private fun Element.img(selector: String = "img"): String? {
    val el = selectFirst(selector) ?: return null
    for (attr in listOf("src", "data-src", "data-observe-src", "data-original")) {
        val v = el.absUrl(attr)
        if (v.startsWith("http") && !v.contains("loader") && !v.endsWith(".gif")) return v
    }
    return null
}

object Allo : HtmlSource("allo", "Allo", SourceKind.MARKETPLACE) {
    override val handlesUsed = true
    override fun url(query: String) = "https://allo.ua/ua/catalogsearch/result/?q=${enc(query)}"
    override fun parse(doc: Document) = doc.select("div.product-card").mapNotNull { c ->
        val a = c.selectFirst("a.product-card__title") ?: return@mapNotNull null
        val price = parsePrice(c.selectFirst(".v-pb__cur .sum")?.text()) ?: return@mapNotNull null
        offer(
            this, a.attr("title").ifBlank { a.text() }, a.absUrl("href"), price,
            oldPrice = parsePrice(c.selectFirst(".v-pb__old .sum")?.text()),
            image = c.img("img.gallery__img"),
            inStock = c.selectFirst(".v-btn--out-stock") == null,
            used = c.selectFirst(".round-labels__group--used li") != null,
            reviews = c.selectFirst(".product-rating__count")?.text()?.trim()?.toIntOrNull(),
        )
    }
}

object Hotline : HtmlSource("hotline", "Hotline", SourceKind.AGGREGATOR) {
    override fun url(query: String) = "https://hotline.ua/ua/sr/?q=${enc(query)}"
    override fun parse(doc: Document) = doc.select("div.list-item").mapNotNull { c ->
        val a = c.selectFirst("a.item-title") ?: return@mapNotNull null
        val priceText = c.selectFirst(".text-orange")?.text()
            ?: c.select("[class*=price]").firstOrNull { pricesIn(it.text()).isNotEmpty() }?.text()
        val price = parsePrice(priceText) ?: return@mapNotNull null
        offer(
            this, a.text(), a.absUrl("href"), price,
            priceIsFrom = priceText.orEmpty().contains('–'),
            image = c.img("a.list-item__img img"),
            reviews = intInParens(c.selectFirst("a[href*=tab=reviews]")?.text()),
            offersCount = intInParens(c.selectFirst("a.link--black")?.text()),
        )
    }
}

object Maudau : HtmlSource("maudau", "MAUDAU", SourceKind.MARKETPLACE) {
    override val handlesUsed = true
    override fun url(query: String) = "https://maudau.com.ua/search?text=${enc(query)}"
    override fun parse(doc: Document) = doc.select("[data-testid=productItem]").mapNotNull { c ->
        val a = c.selectFirst("[data-testid=productName]") ?: return@mapNotNull null
        val price = parsePrice(c.selectFirst("[data-testid=finalPrice]")?.text()) ?: return@mapNotNull null
        offer(
            this, a.attr("title").ifBlank { a.text() }, a.absUrl("href"), price,
            oldPrice = parsePrice(c.selectFirst("[data-testid=productFullPrice]")?.text()),
            image = c.img("[data-testid=productImage]"),
            inStock = c.selectFirst("[data-testid=addToCart]") != null,
        )
    }
}

object Foxtrot : HtmlSource("foxtrot", "Foxtrot") {
    override fun url(query: String) = "https://www.foxtrot.com.ua/uk/search?query=${enc(query)}"
    override fun parse(doc: Document) = doc.select("div.product-card[data-title][data-price]").mapNotNull { c ->
        val a = c.selectFirst("div.info a[href], a[href*=/shop/]") ?: return@mapNotNull null
        val price = parsePrice(c.attr("data-price")) ?: return@mapNotNull null
        offer(
            this, c.attr("data-title"), a.absUrl("href"), price,
            oldPrice = parsePrice(c.selectFirst(".price--old")?.text()),
            image = c.img("picture img"),
            inStock = c.attr("data-variant").equals("InStock", ignoreCase = true),
        )
    }
}

object Moyo : HtmlSource("moyo", "MOYO") {
    override fun url(query: String) = "https://www.moyo.ua/ua/search/new/?q=${enc(query)}"
    override fun parse(doc: Document) = doc.select("div.product-card.goods-item").mapNotNull { c ->
        val a = c.selectFirst("a.product-card_title") ?: return@mapNotNull null
        val price = parsePrice(c.attr("data-price"))
            ?: parsePrice(c.selectFirst(".product-card_price_current")?.text())
            ?: return@mapNotNull null
        offer(
            this, c.attr("data-name").ifBlank { a.selectFirst("span")?.text() ?: a.text() }, a.absUrl("href"), price,
            oldPrice = parsePrice(c.selectFirst(".product-card_price_oldprice")?.text()),
            image = moyoImage(c),
            inStock = c.selectFirst("button.buy-btn") != null,
        )
    }
}

/** Below-the-fold thumbnails are lazy: the real URL sits base64-encoded in an attribute. */
private fun moyoImage(card: Element): String? {
    val img = card.selectFirst("a.product-card_image img") ?: return null
    val hashed = img.attr("data-srcset-hash")
    if (hashed.isNotEmpty()) {
        runCatching { String(java.util.Base64.getDecoder().decode(hashed)) }.getOrNull()
            ?.takeIf { it.startsWith("http") }?.let { return it }
    }
    return card.img("a.product-card_image img")
}

object Epicentr : HtmlSource("epicentr", "Епіцентр", SourceKind.MARKETPLACE) {
    override fun url(query: String) = "https://epicentrk.ua/ua/search/?q=${enc(query)}"
    override fun parse(doc: Document) = doc.select("li[itemprop=itemListElement]").mapNotNull { c ->
        val link = c.selectFirst("a[itemprop=url]") ?: return@mapNotNull null
        val title = c.select("a[href]").map { it.text() }.firstOrNull { it.length > 3 } ?: return@mapNotNull null
        val price = parsePrice(c.selectFirst("[itemprop=price]")?.attr("content")) ?: return@mapNotNull null
        offer(
            this, title, link.absUrl("href"), price,
            image = c.img(),
            inStock = c.selectFirst("[itemprop=availability]")?.attr("content").orEmpty().contains("InStock"),
        )
    }
}

object Brain : HtmlSource("brain", "Brain") {
    override val verified = true
    override fun url(query: String) = "https://brain.com.ua/ukr/search/?Search=${enc(query)}"
    override fun parse(doc: Document) = doc.select("div.br-pp.goods-block__item[data-pid]").mapNotNull { c ->
        val a = c.select("a[href]").firstOrNull { it.text().length > 3 } ?: return@mapNotNull null
        val price = parsePrice(c.selectFirst(".br-pp-price span")?.text()) ?: return@mapNotNull null
        offer(
            this, a.text(), a.absUrl("href"), price,
            image = c.img(),
            inStock = c.selectFirst(".br-pp-net") == null,
            rating = c.selectFirst(".br-pp-r")?.select("span")?.lastOrNull()?.text()?.trim()?.toFloatOrNull(),
        )
    }
}

object Kasta : HtmlSource("kasta", "Kasta", SourceKind.MARKETPLACE) {
    override fun url(query: String) = "https://kasta.ua/uk/search/?q=${enc(query)}"
    override fun parse(doc: Document) = doc.select("article.p__item").mapNotNull { c ->
        val a = c.selectFirst("a[href*=/product/]") ?: return@mapNotNull null
        val title = c.selectFirst("header.p__info_short")?.text() ?: return@mapNotNull null
        val price = parsePrice(c.selectFirst("span.t-bold")?.text()) ?: return@mapNotNull null
        offer(
            this, title, a.absUrl("href"), price,
            oldPrice = parsePrice(c.selectFirst(".t-striked")?.text()),
            image = c.img("img[src*=cdn.kasta], img"),
        )
    }
}

object Stylus : HtmlSource("stylus", "Stylus") {
    override val handlesUsed = true
    override fun url(query: String) = "https://stls.store/uk/search/?q=${enc(query)}"
    override fun parse(doc: Document) = doc.select("div.product-list-item").mapNotNull { c ->
        val a = c.select("a[href\$=.html]").firstOrNull { it.text().length > 3 } ?: return@mapNotNull null
        // Class names are generated, so read the amounts themselves: lowest = current, highest = old.
        val prices = c.select("div, span").filter { it.childrenSize() == 0 }.flatMap { pricesIn(it.text()) }
        val price = prices.minOrNull() ?: return@mapNotNull null
        offer(
            this, a.text(), a.absUrl("href"), price,
            oldPrice = prices.maxOrNull(),
            image = c.img("img[src*=gallery], img"),
            inStock = !c.text().contains("Немає в наявності") && !c.text().contains("Нет в наличии"),
        )
    }
}

object PriceNavigator : HtmlSource("pn", "Прайс Навігатор", SourceKind.AGGREGATOR) {
    override fun url(query: String) = "https://pn.com.ua/search/?fn=${enc(query)}"
    override fun parse(doc: Document): List<Offer> {
        // The site answers with one of two layouts depending on how specific the query is.
        val detailed = doc.select("li.catalog__block").mapNotNull { c ->
            val a = c.selectFirst("a.catalog__block-head") ?: return@mapNotNull null
            val range = c.selectFirst(".price-range")?.text()
            val price = parsePrice(range) ?: parsePrice(c.selectFirst(".catalog__block-price")?.text()) ?: return@mapNotNull null
            offer(
                this, a.text(), a.absUrl("href"), price,
                priceIsFrom = range != null,
                image = c.img("a.catalog__block-img img"),
                offersCount = intInParens(c.selectFirst(".btn__compare-prices")?.text()),
            )
        }
        val compact = doc.select("a.product__products-block").mapNotNull { a ->
            val title = a.selectFirst("span.span")?.text() ?: return@mapNotNull null
            val range = a.selectFirst("b")?.text()
            val price = parsePrice(range) ?: return@mapNotNull null
            offer(
                this, title, a.absUrl("href"), price,
                priceIsFrom = range.orEmpty().contains("..."),
                image = a.img(),
                offersCount = Regex("""\d+""").find(a.select("span").last()?.text().orEmpty())?.value?.toIntOrNull(),
            )
        }
        return detailed + compact
    }
}

object Telemart : HtmlSource("telemart", "Telemart") {
    override fun url(query: String) = "https://telemart.ua/ua/search/${enc(query)}/"
    override fun parse(doc: Document) = doc.select("div.product-item__inner[data-prod-name]").mapNotNull { c ->
        val a = c.selectFirst(".product-item__title a") ?: c.selectFirst("a[href*=/products/]") ?: return@mapNotNull null
        // Sold-out items carry data-price="0" and are skipped: there is no price to compare.
        val price = parsePrice(c.attr("data-price")) ?: return@mapNotNull null
        offer(
            this, a.text().ifBlank { c.attr("data-prod-name") }, a.absUrl("href"), price,
            oldPrice = parsePrice(c.selectFirst(".product-cost_old")?.text()),
            image = c.img(),
            inStock = c.selectFirst(".product-item__ended") == null,
        )
    }
}

/** Apple reseller; its catalogue mixes new and used ("б/у") devices, marked per card. */
object Jabko : HtmlSource("jabko", "Ябко") {
    override val verified = true
    override val handlesUsed = true
    override fun url(query: String) = "https://jabko.ua/search/?q=${enc(query)}"
    override fun parse(doc: Document) = doc.select("div.catalog-product-item").mapNotNull { c ->
        val a = c.selectFirst("a.catalog-product-item--title") ?: return@mapNotNull null
        // A card lists the regular price and, when discounted, the final one: the lowest is what you pay.
        val amounts = c.select("span.current").mapNotNull { parsePrice(it.text()) }
        val price = amounts.minOrNull() ?: return@mapNotNull null
        offer(
            this, a.text(), a.absUrl("href"), price,
            oldPrice = amounts.maxOrNull(),
            image = c.img(),
            inStock = c.selectFirst("button.add-to-cart") != null,
            used = c.hasClass("b_u") || a.text().startsWith("б/у", ignoreCase = true),
            reviews = intInParens(c.selectFirst(".catalog-product-item--count")?.text()),
        )
    }
}
