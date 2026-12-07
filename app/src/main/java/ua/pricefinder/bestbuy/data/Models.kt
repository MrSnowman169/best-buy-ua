package ua.pricefinder.bestbuy.data

import ua.pricefinder.bestbuy.data.sources.ShopOffer

/** What kind of site an offer came from; shown as a hint next to the price. */
enum class SourceKind { SHOP, MARKETPLACE, AGGREGATOR, CLASSIFIEDS }

/** State of the goods: brand new, second-hand, or refurbished/shop-soiled ("відновлений", "REF", "open box"). */
enum class Condition { NEW, USED, REFURBISHED }

/** One search hit from one site. */
data class Offer(
    val sourceId: String,
    val sourceName: String,
    val title: String,
    val url: String,
    /** Price in UAH. For aggregators this is the lowest price of the range. */
    val price: Double,
    val oldPrice: Double? = null,
    /** True when [price] is a "from" price (price-comparison sites list a range). */
    val priceIsFrom: Boolean = false,
    val image: String? = null,
    val inStock: Boolean = true,
    val condition: Condition = Condition.NEW,
    /** Seller name on marketplaces; null for single-seller shops. */
    val seller: String? = null,
    /** Seller rating (marketplaces) or product rating (shops), 0..5. */
    val rating: Float? = null,
    val reviews: Int? = null,
    /** Number of shops offering this model (aggregators only). */
    val offersCount: Int? = null,
    /**
     * Aggregators only: the cheapest shops selling this model, once their list has been read
     * from the product page (null = not read yet). [price] is then the cheapest shop's price.
     */
    val shops: List<ShopOffer>? = null,
    // ---- filled in by Ranking ----
    val relevance: Float = 0f,
    val accessory: Boolean = false,
) {
    val used: Boolean get() = condition != Condition.NEW
}

/** [PRICE_AND_REVIEWS]: only sellers with good reviews, cheapest first. */
enum class SortMode {
    PRICE, SELLER_REVIEWS, PRICE_AND_REVIEWS;

    val byPrice get() = this != SELLER_REVIEWS
    val byReviews get() = this != PRICE

    /** The two sort chips work as switches; one of them always stays on. */
    fun togglePrice() = when (this) { PRICE -> PRICE; SELLER_REVIEWS -> PRICE_AND_REVIEWS; PRICE_AND_REVIEWS -> SELLER_REVIEWS }
    fun toggleReviews() = when (this) { SELLER_REVIEWS -> SELLER_REVIEWS; PRICE -> PRICE_AND_REVIEWS; PRICE_AND_REVIEWS -> PRICE }
}

data class Filters(
    val sort: SortMode = SortMode.PRICE,
    val hideAccessories: Boolean = true,
    val hideOutOfStock: Boolean = true,
)

/** What the top list is built with besides [Filters]. */
data class TopOptions(
    val size: Int = Ranking.TOP_SIZE,
    val category: Category? = null,
    /** True when the user picked [category] by hand (not recognised from the query). */
    val categoryPicked: Boolean = false,
)

enum class SourceState { WAITING, LOADING, DONE, EMPTY, FAILED }

data class SourceStatus(
    val id: String,
    val name: String,
    val state: SourceState,
    val found: Int = 0,
)
