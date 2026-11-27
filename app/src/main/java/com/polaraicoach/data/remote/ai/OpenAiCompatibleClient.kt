package com.polaraicoach.data.remote.ai

import com.polaraicoach.domain.coach.ChatMessage
import com.polaraicoach.domain.coach.LlmClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Chat Completions client for either:
 *  - OpenAI directly (https://api.openai.com/v1/chat/completions) with a user-entered key (development only), or
 *  - the recommended backend proxy (see /backend), which holds the API key server-side.
 * Both speak the same request/response format.
 */
class OpenAiCompatibleClient(
    private val http: OkHttpClient,
    private val endpoint: String,
    private val bearer: String?,
    private val model: String,
    override val name: String,
) : LlmClient {

    override suspend fun complete(systemPrompt: String, history: List<ChatMessage>, userMessage: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val body = buildJsonObject {
                    put("model", model)
                    put("temperature", 0.2)
                    putJsonArray("messages") {
                        addJsonObject { put("role", "system"); put("content", systemPrompt) }
                        history.takeLast(8).forEach { m ->
                            addJsonObject {
                                put("role", if (m.role == ChatMessage.Role.USER) "user" else "assistant")
                                put("content", m.text)
                            }
                        }
                        addJsonObject { put("role", "user"); put("content", userMessage) }
                    }
                }
                val req = Request.Builder()
                    .url(endpoint)
                    .apply { bearer?.let { header("Authorization", "Bearer $it") } }
                    .post(body.toString().toRequestBody("application/json".toMediaType()))
                    .build()
                http.newBuilder().readTimeout(90, java.util.concurrent.TimeUnit.SECONDS).build()
                    .newCall(req).execute().use { resp ->
                        val text = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) {
                            error(
                                when (resp.code) {
                                    401 -> "AI: nieprawidłowy klucz API (HTTP 401)."
                                    429 -> "AI: limit zapytań lub brak środków (HTTP 429)."
                                    else -> "AI: HTTP ${resp.code}"
                                },
                            )
                        }
                        parse(text)
                    }
            }
        }

    companion object {
        const val OPENAI_URL = "https://api.openai.com/v1/chat/completions"

        fun parse(text: String): String {
            val root = Json.parseToJsonElement(text).jsonObject
            val choices = root["choices"] as? JsonArray ?: error("AI: brak 'choices' w odpowiedzi.")
            val msg = choices.firstOrNull()?.jsonObject?.get("message") as? JsonObject ?: error("AI: pusta odpowiedź.")
            return (msg["content"] as? JsonPrimitive)?.content?.trim() ?: error("AI: brak treści.")
        }
    }
}
