package ua.pricefinder.bestbuy.data

/** What kind of site an offer came from; shown as a hint next to the price. */
enum class SourceKind { SHOP, MARKETPLACE, AGGREGATOR, CLASSIFIEDS }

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
    val used: Boolean = false,
    /** Seller name on marketplaces; null for single-seller shops. */
    val seller: String? = null,
    /** Seller rating (marketplaces) or product rating (shops), 0..5. */
    val rating: Float? = null,
    val reviews: Int? = null,
    /** Number of shops offering this model (aggregators only). */
    val offersCount: Int? = null,
    // ---- filled in by Ranking ----
    val relevance: Float = 0f,
    val accessory: Boolean = false,
)

enum class SortMode { PRICE, SELLER_REVIEWS }

data class Filters(
    val sort: SortMode = SortMode.PRICE,
    val hideAccessories: Boolean = true,
    val hideOutOfStock: Boolean = true,
)

enum class SourceState { WAITING, LOADING, DONE, EMPTY, FAILED }

data class SourceStatus(
    val id: String,
    val name: String,
    val state: SourceState,
    val found: Int = 0,
)
