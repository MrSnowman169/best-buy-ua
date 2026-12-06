package ua.pricefinder.bestbuy

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ua.pricefinder.bestbuy.data.ChatMessage
import ua.pricefinder.bestbuy.data.Filters
import ua.pricefinder.bestbuy.data.GeminiException
import ua.pricefinder.bestbuy.data.HistoryEntry
import ua.pricefinder.bestbuy.data.Lang
import ua.pricefinder.bestbuy.data.Offer
import ua.pricefinder.bestbuy.data.Ranking
import ua.pricefinder.bestbuy.data.Settings
import ua.pricefinder.bestbuy.data.SourceStatus
import ua.pricefinder.bestbuy.data.ThemeMode

enum class Phase { IDLE, SEARCHING, DONE }
enum class AiFilter { OFF, RUNNING, APPLIED, FAILED }

data class SearchUi(
    val text: String = "",
    val used: Boolean = false,
    val phase: Phase = Phase.IDLE,
    /** The query the current results belong to (the text field may have changed since). */
    val query: String = "",
    val statuses: List<SourceStatus> = emptyList(),
    val offers: List<Offer> = emptyList(),
    val annotated: List<Offer> = emptyList(),
    val top: List<Offer> = emptyList(),
    val ai: AiFilter = AiFilter.OFF,
)

data class ChatUi(
    val messages: List<ChatMessage> = emptyList(),
    val sending: Boolean = false,
    val error: GeminiException.Kind? = null,
)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val di = app as App

    val settings: StateFlow<Settings?> = di.prefs.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _search = MutableStateFlow(SearchUi())
    val search: StateFlow<SearchUi> = _search.asStateFlow()

    private val _chat = MutableStateFlow(ChatUi())
    val chat: StateFlow<ChatUi> = _chat.asStateFlow()

    private var searchJob: Job? = null
    private var aiVerdict: Map<String, Boolean> = emptyMap()
    private val filters: Filters get() = settings.value?.filters ?: Filters()

    init {
        if (BuildConfig.DEBUG) {
            di.engine.onSourceResult = { source, result ->
                Log.d(TAG, "source ${source.id}: " + (result.exceptionOrNull()?.toString() ?: "${result.getOrNull()?.size} offers"))
                result.getOrNull()?.take(3)?.forEach { o ->
                    Log.d(TAG, "   ${source.id} | ${o.price} old=${o.oldPrice} stock=${o.inStock} used=${o.used} r=${o.rating}/${o.reviews} seller=${o.seller} | ${o.title.take(60)} | ${o.url.take(70)} | img=${o.image?.take(60)}")
                }
            }
        }
    }

    // ---------- onboarding & settings ----------

    fun setLang(lang: Lang) = viewModelScope.launch { di.prefs.setLang(lang) }
    fun setTheme(mode: ThemeMode) = viewModelScope.launch { di.prefs.setTheme(mode) }
    fun finishOnboarding() = viewModelScope.launch { di.prefs.setOnboarded() }
    fun clearApiKey() = viewModelScope.launch { di.prefs.setApiKey("") }

    /** Verifies the key with Google before saving it. Returns null on success or what went wrong. */
    suspend fun saveApiKey(key: String): GeminiException.Kind? = try {
        di.gemini.validate(key.trim())
        di.prefs.setApiKey(key)
        null
    } catch (e: GeminiException) {
        e.kind
    }

    // ---------- search ----------

    fun setText(text: String) = _search.update { it.copy(text = text) }

    fun setUsed(used: Boolean) {
        val before = _search.value
        _search.update { it.copy(used = used) }
        // Switching new/used changes which sites are asked, so redo a finished search.
        if (before.used != used && before.phase != Phase.IDLE && before.query.isNotBlank()) startSearch(before.query, used)
    }

    fun submit() {
        val q = _search.value.text.trim()
        if (q.length >= 2) startSearch(q, _search.value.used)
    }

    fun repeat(entry: HistoryEntry) {
        _search.update { it.copy(text = entry.query, used = entry.used) }
        startSearch(entry.query, entry.used)
    }

    /** Back to the start screen (history). */
    fun reset() {
        searchJob?.cancel()
        aiVerdict = emptyMap()
        _search.update { SearchUi(used = it.used) }
    }

    fun setFilters(f: Filters) {
        viewModelScope.launch { di.prefs.setFilters(f) }
        _search.update { it.copy(top = Ranking.top(it.annotated, f)) }
    }

    fun removeHistory(entry: HistoryEntry) = viewModelScope.launch { di.prefs.removeHistory(entry) }
    fun clearHistory() = viewModelScope.launch { di.prefs.clearHistory() }

    private fun startSearch(query: String, used: Boolean) {
        searchJob?.cancel()
        aiVerdict = emptyMap()
        _search.update { it.copy(phase = Phase.SEARCHING, query = query, used = used, statuses = emptyList(), offers = emptyList(), annotated = emptyList(), top = emptyList(), ai = AiFilter.OFF) }
        searchJob = viewModelScope.launch {
            di.prefs.addHistory(query, used)
            di.engine.search(query, used).collect { progress ->
                val annotated = Ranking.annotate(query, progress.offers)
                _search.update {
                    it.copy(statuses = progress.statuses, offers = progress.offers, annotated = annotated, top = Ranking.top(annotated, filters))
                }
            }
            _search.update { it.copy(phase = Phase.DONE) }
            logTop()
            refineWithAi(query)
        }
    }

    /** Lets Gemini double-check which hits are the real product; silently skipped without a key. */
    private suspend fun refineWithAi(query: String) {
        val key = settings.value?.apiKey.orEmpty()
        if (key.isEmpty()) return
        val candidates = _search.value.annotated
            .filter { it.relevance >= Ranking.MIN_RELEVANCE }
            .sortedBy { it.price }
            .take(AI_CANDIDATES)
        if (candidates.size < 2) return
        _search.update { it.copy(ai = AiFilter.RUNNING) }
        val keep = try {
            di.gemini.classify(key, query, candidates.map { it.title })
        } catch (e: GeminiException) {
            null
        }
        if (keep == null) {
            _search.update { it.copy(ai = AiFilter.FAILED) }
            return
        }
        aiVerdict = candidates.withIndex().associate { (i, o) -> o.url to (i in keep) }
        _search.update {
            val annotated = Ranking.annotate(query, it.offers, aiVerdict)
            it.copy(annotated = annotated, top = Ranking.top(annotated, filters), ai = AiFilter.APPLIED)
        }
        logTop()
    }

    private fun logTop() {
        if (!BuildConfig.DEBUG) return
        val s = _search.value
        Log.d(TAG, "TOP for '${s.query}' used=${s.used} ai=${s.ai} total=${s.offers.size} relevant=${s.annotated.count { it.relevance >= Ranking.MIN_RELEVANCE }} accessories=${s.annotated.count { it.accessory }}")
        s.top.forEachIndexed { i, o -> Log.d(TAG, "  ${i + 1}. ${o.price.toLong()} [${o.sourceId}] stock=${o.inStock} ${o.title.take(70)}") }
    }

    // ---------- assistant ----------

    fun sendChat(text: String, lang: Lang) {
        val key = settings.value?.apiKey.orEmpty()
        val message = text.trim()
        if (message.isEmpty() || key.isEmpty() || _chat.value.sending) return
        val history = _chat.value.messages + ChatMessage(fromUser = true, text = message)
        _chat.update { ChatUi(messages = history, sending = true) }
        viewModelScope.launch {
            try {
                val answer = di.gemini.chat(key, systemPrompt(lang), history.takeLast(MAX_CHAT_CONTEXT))
                _chat.update { ChatUi(messages = history + ChatMessage(fromUser = false, text = answer)) }
            } catch (e: GeminiException) {
                _chat.update { ChatUi(messages = history, error = e.kind) }
            }
        }
    }

    fun clearChat() = _chat.update { ChatUi() }

    private fun systemPrompt(lang: Lang): String {
        val s = _search.value
        val language = if (lang == Lang.RU) "Russian" else "Ukrainian"
        val context = if (s.top.isEmpty()) "The user has not searched for anything yet." else buildString {
            append("The user's latest search: \"${s.query}\"" + (if (s.used) " (used goods)" else "") + ".\n")
            append("Current top offers found by the app (price in UAH, store):\n")
            s.top.forEachIndexed { i, o ->
                append("${i + 1}. ${o.title.take(110)} — ${o.price.toLong()} UAH — ${o.sourceName}")
                o.seller?.let { append(" (seller: $it)") }
                o.rating?.let { append(", rating ${"%.1f".format(it)}") }
                if (!o.inStock) append(", out of stock")
                append('\n')
            }
        }
        return """
            You are the shopping assistant inside "Best Buy", an Android app that compares prices across Ukrainian online stores.
            Help the user choose products, explain differences between models, point out what to check before buying
            (warranty, seller reputation, suspiciously low prices, used-goods risks) and suggest better search queries.
            Always answer in $language. Be concise and practical: short paragraphs or brief lists, no long introductions.
            Only quote prices that appear in the context below; never invent prices, stock or links.

        """.trimIndent() + "\n" + context
    }

    private companion object {
        const val TAG = "BestBuy"
        const val AI_CANDIDATES = 60
        const val MAX_CHAT_CONTEXT = 20
    }
}
