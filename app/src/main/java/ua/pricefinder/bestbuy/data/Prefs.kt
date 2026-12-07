package ua.pricefinder.bestbuy.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

enum class Lang(val code: String) { RU("ru"), UK("uk") }
enum class ThemeMode { SYSTEM, LIGHT, DARK }

@Serializable
data class HistoryEntry(val query: String, val used: Boolean = false, val time: Long = 0L, val refurbished: Boolean = false)

@Serializable
data class SavedFolder(val id: String, val name: String)

/** A product the user bookmarked. [folderId] null means "not in a folder yet". */
@Serializable
data class SavedItem(
    val url: String,
    val title: String,
    val price: Double,
    val sourceId: String,
    val sourceName: String,
    val image: String? = null,
    val condition: Condition = Condition.NEW,
    val folderId: String? = null,
    val savedAt: Long = 0L,
)

@Serializable
data class Saved(val folders: List<SavedFolder> = emptyList(), val items: List<SavedItem> = emptyList())

data class Settings(
    /** null until the user picks a language on first launch. */
    val lang: Lang? = null,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    /** Decrypted Gemini API key, or "" when not set. */
    val apiKey: String = "",
    /** Decrypted OpenRouter API key (the spare assistant), or "" when not set. */
    val openRouterKey: String = "",
    /** True once the first-run screens (language, API key) are finished. */
    val onboarded: Boolean = false,
    val history: List<HistoryEntry> = emptyList(),
    val filters: Filters = Filters(),
    /** How many offers the top list holds: 10..50. */
    val topSize: Int = Ranking.TOP_SIZE,
    /** Search only the short list of verified shops. */
    val verifiedOnly: Boolean = false,
    /** Skip OLX: private sellers are not checked by anyone. */
    val noOlx: Boolean = false,
    val saved: Saved = Saved(),
) {
    val aiKeys: AiKeys get() = AiKeys(apiKey, openRouterKey)
}

private val Context.dataStore by preferencesDataStore(name = "settings")

/** All persistent app state. Everything stays on the device. */
class Prefs(private val context: Context) {

    private object Keys {
        val lang = stringPreferencesKey("lang")
        val theme = stringPreferencesKey("theme")
        val apiKey = stringPreferencesKey("gemini_key_enc")
        val openRouterKey = stringPreferencesKey("openrouter_key_enc")
        val topSize = intPreferencesKey("top_size")
        val verifiedOnly = booleanPreferencesKey("verified_only")
        val noOlx = booleanPreferencesKey("no_olx")
        val saved = stringPreferencesKey("saved")
        val onboarded = booleanPreferencesKey("onboarded")
        val history = stringPreferencesKey("history")
        val sort = stringPreferencesKey("sort")
        val hideAccessories = booleanPreferencesKey("hide_accessories")
        val hideOutOfStock = booleanPreferencesKey("hide_out_of_stock")
    }

    private val json = Json { ignoreUnknownKeys = true }

    val settings: Flow<Settings> = context.dataStore.data.map { p ->
        Settings(
            lang = Lang.entries.firstOrNull { it.code == p[Keys.lang] },
            theme = ThemeMode.entries.firstOrNull { it.name == p[Keys.theme] } ?: ThemeMode.SYSTEM,
            apiKey = p[Keys.apiKey]?.let(KeyVault::decrypt).orEmpty(),
            openRouterKey = p[Keys.openRouterKey]?.let(KeyVault::decrypt).orEmpty(),
            topSize = (p[Keys.topSize] ?: Ranking.TOP_SIZE).coerceIn(Ranking.TOP_SIZE, Ranking.MAX_TOP_SIZE),
            verifiedOnly = p[Keys.verifiedOnly] ?: false,
            noOlx = p[Keys.noOlx] ?: false,
            saved = p[Keys.saved]?.let { runCatching { json.decodeFromString<Saved>(it) }.getOrNull() } ?: Saved(),
            onboarded = p[Keys.onboarded] ?: false,
            history = p[Keys.history]?.let { runCatching { json.decodeFromString<List<HistoryEntry>>(it) }.getOrNull() }.orEmpty(),
            filters = Filters(
                sort = SortMode.entries.firstOrNull { it.name == p[Keys.sort] } ?: SortMode.PRICE,
                hideAccessories = p[Keys.hideAccessories] ?: true,
                hideOutOfStock = p[Keys.hideOutOfStock] ?: true,
            ),
        )
    }

    suspend fun setLang(lang: Lang) = context.dataStore.edit { it[Keys.lang] = lang.code }
    suspend fun setTheme(mode: ThemeMode) = context.dataStore.edit { it[Keys.theme] = mode.name }
    suspend fun setOnboarded() = context.dataStore.edit { it[Keys.onboarded] = true }

    suspend fun setApiKey(provider: AiProvider, key: String) = context.dataStore.edit {
        val slot = if (provider == AiProvider.GEMINI) Keys.apiKey else Keys.openRouterKey
        val trimmed = key.trim()
        if (trimmed.isEmpty()) it.remove(slot) else it[slot] = KeyVault.encrypt(trimmed)
    }

    suspend fun setTopSize(size: Int) = context.dataStore.edit { it[Keys.topSize] = size }
    suspend fun setVerifiedOnly(on: Boolean) = context.dataStore.edit { it[Keys.verifiedOnly] = on }
    suspend fun setNoOlx(on: Boolean) = context.dataStore.edit { it[Keys.noOlx] = on }

    /** Atomically replaces the saved products with [change] applied to the current ones. */
    suspend fun updateSaved(change: (Saved) -> Saved) = context.dataStore.edit { p ->
        val old = p[Keys.saved]?.let { runCatching { json.decodeFromString<Saved>(it) }.getOrNull() } ?: Saved()
        p[Keys.saved] = json.encodeToString(change(old))
    }

    suspend fun setFilters(f: Filters) = context.dataStore.edit {
        it[Keys.sort] = f.sort.name
        it[Keys.hideAccessories] = f.hideAccessories
        it[Keys.hideOutOfStock] = f.hideOutOfStock
    }

    /** Puts [query] at the top of the history (no duplicates, newest first, capped). */
    suspend fun addHistory(query: String, used: Boolean, refurbished: Boolean) = context.dataStore.edit { p ->
        val old = p[Keys.history]?.let { runCatching { json.decodeFromString<List<HistoryEntry>>(it) }.getOrNull() }.orEmpty()
        val entry = HistoryEntry(query.trim(), used, System.currentTimeMillis(), refurbished)
        val merged = listOf(entry) + old.filterNot { it.query.equals(entry.query, ignoreCase = true) && it.used == used && it.refurbished == refurbished }
        p[Keys.history] = json.encodeToString(merged.take(MAX_HISTORY))
    }

    suspend fun removeHistory(entry: HistoryEntry) = context.dataStore.edit { p ->
        val old = p[Keys.history]?.let { runCatching { json.decodeFromString<List<HistoryEntry>>(it) }.getOrNull() }.orEmpty()
        p[Keys.history] = json.encodeToString(old.filterNot { it.query == entry.query && it.used == entry.used && it.refurbished == entry.refurbished })
    }

    suspend fun clearHistory() = context.dataStore.edit { it.remove(Keys.history) }

    private companion object {
        const val MAX_HISTORY = 50
    }
}

/**
 * Encrypts the API key with a key that lives in the Android Keystore, so the
 * stored value is useless if the app's files are ever copied off the device.
 */
private object KeyVault {
    private const val ALIAS = "bestbuy_api_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(spec) }.generateKey()
    }

    fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, secretKey()) }
        val data = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(cipher.iv + data, Base64.NO_WRAP)
    }

    fun decrypt(stored: String): String? = runCatching {
        val bytes = Base64.decode(stored, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, bytes, 0, 12))
        }
        String(cipher.doFinal(bytes, 12, bytes.size - 12), Charsets.UTF_8)
    }.getOrNull()
}
