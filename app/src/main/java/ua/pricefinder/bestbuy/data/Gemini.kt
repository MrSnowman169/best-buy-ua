package ua.pricefinder.bestbuy.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import ua.pricefinder.bestbuy.data.net.await
import java.io.IOException

class GeminiException(val kind: Kind, message: String) : IOException(message) {
    enum class Kind { BAD_KEY, QUOTA, NETWORK, OTHER }
}

data class ChatMessage(val fromUser: Boolean, val text: String)

/** Minimal client for the Google Gemini API (the user's own key from AI Studio). */
class Gemini(private val client: OkHttpClient) {

    private val json = Json { ignoreUnknownKeys = true }

    /** Resolved once per process; the alias keeps working as Google ships new models. */
    @Volatile
    private var model: String = DEFAULT_MODEL

    /** Checks that [apiKey] is accepted. Throws [GeminiException] otherwise. */
    suspend fun validate(apiKey: String) {
        pickModel(apiKey)
    }

    /** Free-form answer for the assistant chat. */
    suspend fun chat(apiKey: String, system: String, history: List<ChatMessage>): String {
        val body = buildJsonObject {
            putJsonObject("systemInstruction") { putJsonArray("parts") { add(buildJsonObject { put("text", system) }) } }
            putJsonArray("contents") {
                for (m in history) add(buildJsonObject {
                    put("role", if (m.fromUser) "user" else "model")
                    putJsonArray("parts") { add(buildJsonObject { put("text", m.text) }) }
                })
            }
            putJsonObject("generationConfig") { put("temperature", 0.6) }
        }
        return generate(apiKey, body)
    }

    /**
     * Asks the model which of [titles] are the product the user searched for (as opposed
     * to accessories, spare parts or other models). Returns the indices judged genuine,
     * or null if the answer could not be understood.
     */
    suspend fun classify(apiKey: String, query: String, titles: List<String>): Set<Int>? {
        val list = titles.withIndex().joinToString("\n") { (i, t) -> "$i. ${t.take(140)}" }
        val prompt = """
            A shopper searched Ukrainian online stores for: "$query"
            Below are product titles returned by the stores (Ukrainian/Russian/English).
            Decide which titles are the ACTUAL product the shopper wants.
            Exclude: accessories, cases, covers, protective glass, cables, chargers, batteries, mounts,
            spare parts, kits made *for* the product, and different models or product types.
            If the search itself is for an accessory or part, then that accessory is the actual product.
            Answer with JSON only: {"keep":[<indices of actual products>]}

            Titles:
        """.trimIndent() + "\n" + list
        val body = buildJsonObject {
            putJsonArray("contents") {
                add(buildJsonObject {
                    put("role", "user")
                    putJsonArray("parts") { add(buildJsonObject { put("text", prompt) }) }
                })
            }
            putJsonObject("generationConfig") {
                put("temperature", 0.0)
                put("responseMimeType", "application/json")
            }
        }
        val answer = generate(apiKey, body)
        return runCatching {
            val start = answer.indexOf('{')
            val end = answer.lastIndexOf('}')
            json.parseToJsonElement(answer.substring(start, end + 1)).jsonObject["keep"]!!.jsonArray
                .mapNotNull { it.jsonPrimitive.intOrNull }
                .filter { it in titles.indices }
                .toSet()
        }.getOrNull()
    }

    private suspend fun generate(apiKey: String, body: JsonObject): String {
        var response = post(apiKey, "$BASE/models/$model:generateContent", body)
        if (response.code == 404 || (response.code == 400 && response.text.contains("model", ignoreCase = true) && response.text.contains("not found", ignoreCase = true))) {
            // The default alias is gone: ask the API which models this key can use.
            model = pickModel(apiKey, forceList = true)
            response = post(apiKey, "$BASE/models/$model:generateContent", body)
        }
        if (response.code !in 200..299) throw error(response)
        val root = json.parseToJsonElement(response.text).jsonObject
        val text = root["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
            ?.get("content")?.jsonObject?.get("parts")?.jsonArray
            ?.mapNotNull { (it as? JsonObject)?.get("text")?.jsonPrimitive?.contentOrNull }
            ?.joinToString("")
        if (text.isNullOrBlank()) throw GeminiException(GeminiException.Kind.OTHER, "empty answer")
        return text.trim()
    }

    /** Lists models (which also proves the key works) and picks the newest general "flash" model. */
    private suspend fun pickModel(apiKey: String, forceList: Boolean = false): String {
        val response = get(apiKey, "$BASE/models?pageSize=200")
        if (response.code !in 200..299) throw error(response)
        val names = json.parseToJsonElement(response.text).jsonObject["models"]?.jsonArray.orEmpty()
            .filter { m ->
                (m.jsonObject["supportedGenerationMethods"] as? JsonArray).orEmpty()
                    .any { (it as? JsonPrimitive)?.contentOrNull == "generateContent" }
            }
            .mapNotNull { it.jsonObject["name"]?.jsonPrimitive?.contentOrNull?.removePrefix("models/") }
        if (!forceList && DEFAULT_MODEL in names) return DEFAULT_MODEL.also { model = it }
        val flash = names.filter { n -> n.startsWith("gemini") && "flash" in n && EXCLUDED.none { it in n } }
        val best = flash.maxByOrNull { n -> VERSION.find(n)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0 }
            ?: names.firstOrNull { it.startsWith("gemini") && EXCLUDED.none { x -> x in it } }
            ?: names.firstOrNull()
            ?: throw GeminiException(GeminiException.Kind.OTHER, "no usable model")
        model = best
        return best
    }

    private class Reply(val code: Int, val text: String)

    private suspend fun post(apiKey: String, url: String, body: JsonElement): Reply = call(
        Request.Builder().url(url).header("x-goog-api-key", apiKey)
            .post(body.toString().toRequestBody("application/json".toMediaType())).build(),
    )

    private suspend fun get(apiKey: String, url: String): Reply =
        call(Request.Builder().url(url).header("x-goog-api-key", apiKey).build())

    private suspend fun call(request: Request): Reply = withContext(Dispatchers.IO) {
        try {
            client.newCall(request).await().use { Reply(it.code, it.body?.string().orEmpty()) }
        } catch (e: IOException) {
            throw GeminiException(GeminiException.Kind.NETWORK, e.message ?: "network")
        }
    }

    private fun error(r: Reply): GeminiException {
        val message = runCatching {
            json.parseToJsonElement(r.text).jsonObject["error"]!!.jsonObject["message"]!!.jsonPrimitive.content
        }.getOrDefault("HTTP ${r.code}")
        val kind = when {
            r.code == 429 -> GeminiException.Kind.QUOTA
            r.code == 401 || r.code == 403 -> GeminiException.Kind.BAD_KEY
            r.code == 400 && message.contains("API key", ignoreCase = true) -> GeminiException.Kind.BAD_KEY
            else -> GeminiException.Kind.OTHER
        }
        return GeminiException(kind, message)
    }

    companion object {
        const val KEY_PAGE = "https://aistudio.google.com/apikey"
        private const val BASE = "https://generativelanguage.googleapis.com/v1beta"
        private const val DEFAULT_MODEL = "gemini-flash-latest"
        private val VERSION = Regex("""gemini-(\d+(?:\.\d+)?)""")
        private val EXCLUDED = listOf("lite", "image", "tts", "live", "audio", "embedding", "exp", "preview", "8b", "learnlm", "robotics", "computer", "latest")
    }
}
