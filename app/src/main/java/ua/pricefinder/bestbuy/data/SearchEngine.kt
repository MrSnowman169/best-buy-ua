package ua.pricefinder.bestbuy.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import ua.pricefinder.bestbuy.data.sources.Source
import ua.pricefinder.bestbuy.data.sources.SourceEnv
import ua.pricefinder.bestbuy.data.sources.Sources

/** Snapshot of a running search; emitted every time one more site answers. */
data class SearchProgress(
    val statuses: List<SourceStatus>,
    val offers: List<Offer>,
    val finished: Boolean,
)

/**
 * Queries all sites for one search. Sites are independent, so they run side by
 * side; the per-site rate limit lives in the network layer.
 */
class SearchEngine(private val env: SourceEnv) {

    /**
     * [conditions] is what the user wants to see: new goods, used, refurbished, or used and
     * refurbished together. New goods are never mixed with the other two.
     */
    fun search(
        query: String,
        conditions: Set<Condition>,
        verifiedOnly: Boolean = false,
        noOlx: Boolean = false,
        sources: List<Source> = Sources.forMode(Condition.NEW !in conditions, verifiedOnly, noOlx),
    ): Flow<SearchProgress> = channelFlow {
        val used = Condition.NEW !in conditions
        val refurbishedOnly = conditions == setOf(Condition.REFURBISHED)
        val statuses = LinkedHashMap<String, SourceStatus>()
        sources.forEach { statuses[it.id] = SourceStatus(it.id, it.name, SourceState.LOADING) }
        val offers = ArrayList<Offer>()
        val lock = Mutex()
        send(SearchProgress(statuses.values.toList(), emptyList(), finished = false))

        coroutineScope {
            for (source in sources) launch {
                val result = try {
                    Result.success(withTimeout(SOURCE_TIMEOUT_MS) { source.search(query, used, env, refurbishedOnly) })
                } catch (e: Throwable) {
                    // A cancelled search must stop quietly; a slow or broken site must not break the rest.
                    if (e is CancellationException) currentCoroutineContext().ensureActive()
                    Result.failure(e)
                }
                lock.withLock {
                    // Some sites mix new and used goods in one listing: keep only what was asked for.
                    val found = result.getOrNull().orEmpty().filter { it.condition in conditions }
                    offers += found
                    statuses[source.id] = SourceStatus(
                        source.id, source.name,
                        when {
                            result.isFailure -> SourceState.FAILED
                            found.isEmpty() -> SourceState.EMPTY
                            else -> SourceState.DONE
                        },
                        found.size,
                    )
                    onSourceResult?.invoke(source, result)
                    send(SearchProgress(statuses.values.toList(), offers.toList(), finished = false))
                }
            }
        }
        send(SearchProgress(statuses.values.toList(), offers.toList(), finished = true))
    }

    /** Debug hook: lets debug builds log what each site returned. */
    var onSourceResult: ((Source, Result<List<Offer>>) -> Unit)? = null

    private companion object {
        const val SOURCE_TIMEOUT_MS = 40_000L
    }
}
