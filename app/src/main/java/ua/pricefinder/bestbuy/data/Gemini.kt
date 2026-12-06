package ua.pricefinder.bestbuy.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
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

/** Google Gemini API with the user's own key from AI Studio. */
class Gemini(private val client: OkHttpClient) : AiBackend {

    override val provider = AiProvider.GEMINI

    private val json = Json { ignoreUnknownKeys = true }

    /** Resolved once per process; the alias keeps working as Google ships new models. */
    @Volatile
    private var model: String = DEFAULT_MODEL

    override suspend fun validate(apiKey: String) {
        pickModel(apiKey)
    }

    override suspend fun complete(apiKey: String, system: String?, messages: List<ChatMessage>, json: Boolean, temperature: Double): String {
        val body = buildJsonObject {
            if (system != null) putJsonObject("systemInstruction") { putJsonArray("parts") { add(buildJsonObject { put("text", system) }) } }
            putJsonArray("contents") {
                for (m in messages) add(buildJsonObject {
                    put("role", if (m.fromUser) "user" else "model")
                    putJsonArray("parts") { add(buildJsonObject { put("text", m.text) }) }
                })
            }
            putJsonObject("generationConfig") {
                put("temperature", temperature)
                if (json) put("responseMimeType", "application/json")
            }
        }
        return generate(apiKey, body)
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
        if (text.isNullOrBlank()) throw AiException(AiException.Kind.OTHER, "empty answer")
        return text.trim()
    }

    /** Lists models (which also proves the key works) and picks a fast general-purpose one. */
    private suspend fun pickModel(apiKey: String, forceList: Boolean = false): String {
        val response = get(apiKey, "$BASE/models?pageSize=200")
        if (response.code !in 200..299) throw error(response)
        val names = json.parseToJsonElement(response.text).jsonObject["models"]?.jsonArray.orEmpty()
            .filter { m ->
                (m.jsonObject["supportedGenerationMethods"] as? JsonArray).orEmpty()
                    .any { (it as? JsonPrimitive)?.contentOrNull == "generateContent" }
            }
            .mapNotNull { it.jsonObject["name"]?.jsonPrimitive?.contentOrNull?.removePrefix("models/") }
        if (!forceList) PREFERRED.firstOrNull { it in names }?.let { model = it; return it }
        val flash = names.filter { n -> n.startsWith("gemini") && "flash" in n && EXCLUDED.none { it in n } }
        val best = flash.maxByOrNull { n -> VERSION.find(n)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0 }
            ?: names.firstOrNull { it.startsWith("gemini") && EXCLUDED.none { x -> x in it } }
            ?: names.firstOrNull()
            ?: throw AiException(AiException.Kind.OTHER, "no usable model")
        model = best
        return best
    }

    private suspend fun post(apiKey: String, url: String, body: JsonElement): HttpReply = client.call(
        Request.Builder().url(url).header("x-goog-api-key", apiKey)
            .post(body.toString().toRequestBody("application/json".toMediaType())).build(),
    )

    private suspend fun get(apiKey: String, url: String): HttpReply =
        client.call(Request.Builder().url(url).header("x-goog-api-key", apiKey).build())

    private fun error(r: HttpReply): AiException {
        val message = runCatching {
            json.parseToJsonElement(r.text).jsonObject["error"]!!.jsonObject["message"]!!.jsonPrimitive.content
        }.getOrDefault("HTTP ${r.code}")
        val kind = when {
            r.code == 429 -> AiException.Kind.QUOTA
            r.code == 401 || r.code == 403 -> AiException.Kind.BAD_KEY
            r.code == 400 && message.contains("API key", ignoreCase = true) -> AiException.Kind.BAD_KEY
            else -> AiException.Kind.OTHER
        }
        return AiException(kind, message)
    }

    companion object {
        const val KEY_PAGE = "https://aistudio.google.com/apikey"
        private const val BASE = "https://generativelanguage.googleapis.com/v1beta"

        /**
         * The "lite" alias answers in a second or two on free keys, where the full model can take
         * a minute; for sorting titles and short shopping advice that trade is worth it.
         */
        private const val DEFAULT_MODEL = "gemini-flash-lite-latest"
        private val PREFERRED = listOf(DEFAULT_MODEL, "gemini-flash-latest")
        private val VERSION = Regex("""gemini-(\d+(?:\.\d+)?)""")
        private val EXCLUDED = listOf("image", "tts", "live", "audio", "embedding", "exp", "preview", "8b", "learnlm", "robotics", "computer", "latest", "omni")
    }
}
