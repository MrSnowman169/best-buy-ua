package ua.pricefinder.bestbuy.data

import kotlinx.serialization.json.Json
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
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * OpenRouter (the user's own key): the fallback assistant for when Gemini is out of quota or
 * unavailable. Uses free models only, so no credits are needed.
 */
class OpenRouter(private val client: OkHttpClient) : AiBackend {

    override val provider = AiProvider.OPENROUTER

    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    private var model: String = DEFAULT_MODEL

    override suspend fun validate(apiKey: String) {
        val reply = client.call(Request.Builder().url("$BASE/key").header("Authorization", "Bearer $apiKey").build())
        if (reply.code !in 200..299) throw error(reply.code, reply.text)
    }

    override suspend fun complete(apiKey: String, system: String?, messages: List<ChatMessage>, json: Boolean, temperature: Double): String {
        // The free router picks a different model each time, and some of them occasionally return
        // nothing but their reasoning. One more try usually lands on a model that answers.
        var last: AiException? = null
        repeat(ATTEMPTS) {
            try {
                return completeOnce(apiKey, system, messages, temperature)
            } catch (e: AiException) {
                if (e.kind != AiException.Kind.OTHER) throw e
                last = e
            }
        }
        throw last ?: AiException(AiException.Kind.OTHER, "empty answer")
    }

    private suspend fun completeOnce(apiKey: String, system: String?, messages: List<ChatMessage>, temperature: Double): String {
        var reply = post(apiKey, body(model, system, messages, temperature))
        if (reply.code == 404 || (reply.code == 400 && reply.text.contains("model", ignoreCase = true))) {
            // The router id changed: fall back to any model the catalogue marks as free.
            model = if (model == DEFAULT_MODEL) ROUTER else firstFreeModel() ?: throw error(reply.code, reply.text)
            reply = post(apiKey, body(model, system, messages, temperature))
        }
        if (reply.code !in 200..299) throw error(reply.code, reply.text)
        val root = runCatching { this.json.parseToJsonElement(reply.text).jsonObject }.getOrNull()
            ?: throw AiException(AiException.Kind.OTHER, "unreadable answer")
        // Upstream failures can arrive inside a 200 answer.
        (root["error"] as? JsonObject)?.let { e ->
            throw error(e["code"]?.jsonPrimitive?.intOrNull ?: 500, reply.text)
        }
        val text = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject
            ?.get("message")?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull
        if (text.isNullOrBlank()) throw AiException(AiException.Kind.OTHER, "empty answer")
        return text.trim()
    }

    private fun body(model: String, system: String?, messages: List<ChatMessage>, temperature: Double): JsonElement = buildJsonObject {
        // A fixed model answers consistently; the others take over only when it is busy or withdrawn.
        if (model == DEFAULT_MODEL) putJsonArray("models") { MODELS.forEach { add(JsonPrimitive(it)) } } else put("model", model)
        put("temperature", temperature)
        putJsonArray("messages") {
            if (system != null) add(buildJsonObject { put("role", "system"); put("content", system) })
            for (m in messages) add(buildJsonObject {
                put("role", if (m.fromUser) "user" else "assistant")
                put("content", m.text)
            })
        }
    }

    private suspend fun post(apiKey: String, body: JsonElement): HttpReply = client.call(
        Request.Builder().url("$BASE/chat/completions")
            .header("Authorization", "Bearer $apiKey")
            .header("X-Title", "Best Buy price finder")
            .post(body.toString().toRequestBody("application/json".toMediaType())).build(),
    )

    private suspend fun firstFreeModel(): String? {
        val reply = client.call(Request.Builder().url("$BASE/models").build())
        if (reply.code !in 200..299) return null
        return runCatching {
            json.parseToJsonElement(reply.text).jsonObject["data"]!!.jsonArray
                .mapNotNull { it.jsonObject["id"]?.jsonPrimitive?.contentOrNull }
                .firstOrNull { it.endsWith(":free") }
        }.getOrNull()
    }

    private fun error(code: Int, text: String): AiException {
        val message = runCatching {
            json.parseToJsonElement(text).jsonObject["error"]!!.jsonObject["message"]!!.jsonPrimitive.content
        }.getOrDefault("HTTP $code")
        val kind = when (code) {
            401, 403 -> AiException.Kind.BAD_KEY
            402, 429 -> AiException.Kind.QUOTA
            else -> AiException.Kind.OTHER
        }
        return AiException(kind, message)
    }

    companion object {
        const val KEY_PAGE = "https://openrouter.ai/settings/keys"
        private const val BASE = "https://openrouter.ai/api/v1"
        private const val ROUTER = "openrouter/free"

        /** Free models, best first: a general multilingual model, a larger one, then OpenRouter's own pick. */
        private val MODELS = listOf("google/gemma-4-31b-it:free", "nvidia/nemotron-3-ultra-550b-a55b:free", ROUTER)
        private val DEFAULT_MODEL = MODELS.first()
        private const val ATTEMPTS = 3
    }
}
