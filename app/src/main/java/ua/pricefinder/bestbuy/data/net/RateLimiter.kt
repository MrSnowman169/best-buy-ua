package ua.pricefinder.bestbuy.data.net

/**
 * Keeps the app polite: at most one request per second to any single site.
 *
 * Requests are grouped by registrable domain, so `search.example.com.ua` and
 * `api.example.com.ua` share one budget. Different sites are independent, which
 * lets a search query many shops at once without hammering any of them.
 */
object RateLimiter {
    /** A little over a second, so clock jitter can never produce two requests within 1 s. */
    const val MIN_INTERVAL_MS = 1100L

    private val nextSlot = HashMap<String, Long>()
    private val multiPartSuffixes = setOf(
        "com.ua", "co.ua", "in.ua", "kiev.ua", "kyiv.ua", "net.ua", "org.ua", "biz.ua", "lviv.ua", "od.ua", "dp.ua", "kh.ua",
    )

    /** Registrable domain of [host], e.g. `i.allo.ua` -> `allo.ua`, `a.b.com.ua` -> `b.com.ua`. */
    fun siteKey(host: String): String {
        val parts = host.lowercase().trimEnd('.').split('.')
        if (parts.size <= 2) return parts.joinToString(".")
        val lastTwo = parts.takeLast(2).joinToString(".")
        val take = if (lastTwo in multiPartSuffixes) 3 else 2
        return parts.takeLast(take).joinToString(".")
    }

    /**
     * Books the next free slot for [host] and returns how long the caller must wait
     * (in ms) before sending its request. [nowMs] is injectable for tests.
     */
    fun reserve(host: String, nowMs: Long = System.nanoTime() / 1_000_000): Long {
        val key = siteKey(host)
        synchronized(nextSlot) {
            val at = maxOf(nowMs, nextSlot[key] ?: Long.MIN_VALUE)
            nextSlot[key] = at + MIN_INTERVAL_MS
            return at - nowMs
        }
    }

    fun resetForTests() = synchronized(nextSlot) { nextSlot.clear() }
}
