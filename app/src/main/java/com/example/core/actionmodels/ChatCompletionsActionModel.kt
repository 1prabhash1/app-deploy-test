package com.example.core.actionmodels

import android.util.Base64
import com.example.core.protocol.ActionModel
import com.example.core.protocol.ModelEvent
import com.example.core.protocol.ModelRequest
import com.example.core.protocol.ModelTiming
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

class ChatCompletionsActionModel(
    private val modelId: String,
    override val name: String,
    private val apiKey: String,
    private val endpoint: String = "https://openrouter.ai/api/v1/chat/completions",
    private val coordinates: ModelCoordinates = ModelCoordinates.POINTS,
    private val extraBody: Map<String, Any> = emptyMap(),
    private val timeoutSeconds: Long = 15,
    private val httpClient: OkHttpClient = defaultClient,
) : ActionModel {

    override fun actions(request: ModelRequest): Flow<ModelEvent> = flow {
        val startedNs = System.nanoTime()
        var firstTokenMs: Double? = null
        var firstActionMs: Double? = null
        var promptTokens = 0
        var completionTokens = 0

        val bodyJson = buildBody(request)
        val httpRequest = Request.Builder()
            .url(endpoint)
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
            .header("Accept", "text/event-stream")
            .header("HTTP-Referer", "https://github.com/DanielOu1208/stardive")
            .header("X-Title", "Stardive Android")
            .post(bodyJson.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val client = httpClient.newBuilder()
            .readTimeout(timeoutSeconds, TimeUnit.SECONDS)
            .callTimeout(timeoutSeconds + 5, TimeUnit.SECONDS)
            .build()

        val parser = ActionLineParser()
        val call = client.newCall(httpRequest)
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    val errBody = response.body?.string().orEmpty().take(240)
                    val msg = when (response.code) {
                        401, 403 -> "OpenRouter rejected your API key (HTTP ${response.code})."
                        402 -> "OpenRouter credits exhausted (HTTP 402)."
                        429 -> "Rate limited by OpenRouter (HTTP 429)."
                        else -> "OpenRouter error HTTP ${response.code}${if (errBody.isNotBlank()) ": $errBody" else ""}"
                    }
                    throw IOException(msg)
                }

                val source = response.body?.source() ?: throw IOException("Empty response from model.")
                while (!source.exhausted()) {
                    val line = source.readUtf8Line() ?: break
                    if (!line.startsWith("data:")) continue
                    val data = line.removePrefix("data:").trim()
                    if (data.isEmpty() || data == "[DONE]") continue

                    val chunk = runCatching { JSONObject(data) }.getOrNull() ?: continue
                    chunk.optJSONObject("error")?.let { err ->
                        throw IOException(err.optString("message", "Model stream error"))
                    }
                    chunk.optJSONObject("usage")?.let { usage ->
                        promptTokens = usage.optInt("prompt_tokens", promptTokens)
                        completionTokens = usage.optInt("completion_tokens", completionTokens)
                    }

                    val choices = chunk.optJSONArray("choices") ?: continue
                    if (choices.length() == 0) continue
                    val delta = choices.getJSONObject(0).optJSONObject("delta") ?: continue
                    val content = delta.optString("content", "")
                    if (content.isEmpty()) continue

                    if (firstTokenMs == null) firstTokenMs = elapsedMs(startedNs)
                    for (action in parser.feed(content)) {
                        if (firstActionMs == null) firstActionMs = elapsedMs(startedNs)
                        val mapped = coordinates.toScreen(action, request.observation.width, request.observation.height)
                        emit(ModelEvent.ActionEmitted(mapped))
                    }
                }
            }
            for (action in parser.finish()) {
                if (firstActionMs == null) firstActionMs = elapsedMs(startedNs)
                val mapped = coordinates.toScreen(action, request.observation.width, request.observation.height)
                emit(ModelEvent.ActionEmitted(mapped))
            }
            val totalMs = elapsedMs(startedNs)
            emit(
                ModelEvent.Finished(
                    ModelTiming(
                        firstTokenMs = firstTokenMs ?: totalMs,
                        firstActionMs = firstActionMs ?: totalMs,
                        totalMs = totalMs,
                        promptTokens = promptTokens,
                        completionTokens = completionTokens,
                    )
                )
            )
        } catch (ce: CancellationException) {
            call.cancel()
            throw ce
        }
    }.flowOn(Dispatchers.IO)

    private fun buildBody(request: ModelRequest): JSONObject {
        val userContent = JSONArray().apply {
            put(
                JSONObject()
                    .put("type", "text")
                    .put("text", ActionPrompt.userText(request, coordinates))
            )
            request.observation.jpegBytes?.let { jpeg ->
                val b64 = Base64.encodeToString(jpeg, Base64.NO_WRAP)
                put(
                    JSONObject()
                        .put("type", "image_url")
                        .put(
                            "image_url",
                            JSONObject().put("url", "data:image/jpeg;base64,$b64")
                        )
                )
            }
        }

        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content", ActionPrompt.system(coordinates)))
            .put(JSONObject().put("role", "user").put("content", userContent))

        return JSONObject().apply {
            put("model", modelId)
            put("stream", true)
            put("messages", messages)
            put("max_tokens", 2000)
            put("usage", JSONObject().put("include", true))
            for ((k, v) in extraBody) {
                put(k, v)
            }
        }
    }

    private fun elapsedMs(startedNs: Long): Double = (System.nanoTime() - startedNs) / 1_000_000.0

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        val defaultClient: OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()

        fun openRouterModel(
            id: String,
            apiKey: String,
            routing: OpenRouterRouting? = null,
            effort: String? = null,
            providerTag: String? = null,
        ): ChatCompletionsActionModel {
            val preset = ActionPreset.fromId(id)
            var name = id.substringAfter("/")
            var timeout = 15L
            var coordinates = ModelCoordinates.POINTS
            val extra = mutableMapOf<String, Any>()

            when (preset) {
                ActionPreset.DEEP_SEEK -> {
                    name = "deepseek-v4.1-flash"
                    timeout = 8L
                    extra["provider"] = JSONObject()
                        .put("order", JSONArray(listOf("modal/fast", "fireworks/ultrafast", "particle-ai/us/fast")))
                        .put("allow_fallbacks", false)
                }
                ActionPreset.TERRA -> {
                    name = "gpt-6.1-terra"
                    timeout = 15L
                    extra["provider"] = JSONObject()
                        .put("order", JSONArray(listOf("openai/fast", "openai")))
                        .put("allow_fallbacks", false)
                }
                ActionPreset.GEMINI -> {
                    name = "gemini-3.5-flash"
                    timeout = 15L
                    coordinates = ModelCoordinates.NORMALIZED_1000
                }
                ActionPreset.OPUS -> {
                    name = "claude-opus-5.5"
                }
                null -> {
                    if (id.startsWith("google/gemini-")) coordinates = ModelCoordinates.NORMALIZED_1000
                }
            }

            if (providerTag != null) {
                extra["provider"] = JSONObject()
                    .put("order", JSONArray(listOf(providerTag)))
                    .put("allow_fallbacks", false)
            } else if (routing != null && (routing != OpenRouterRouting.RECOMMENDED || !extra.containsKey("provider"))) {
                val sort = when (routing) {
                    OpenRouterRouting.ULTRAFAST -> {
                        extra["service_tier"] = "ultrafast"
                        "latency"
                    }
                    OpenRouterRouting.RECOMMENDED, OpenRouterRouting.LATENCY -> "latency"
                    OpenRouterRouting.THROUGHPUT, OpenRouterRouting.PRICE -> routing.wire
                }
                extra["provider"] = JSONObject()
                    .put("sort", sort)
                    .put("allow_fallbacks", true)
            }

            if (effort != null) {
                extra["reasoning"] = JSONObject().put("effort", effort)
            }

            return ChatCompletionsActionModel(
                modelId = id,
                name = name,
                apiKey = apiKey,
                coordinates = coordinates,
                extraBody = extra,
                timeoutSeconds = timeout,
            )
        }
    }
}

/** Tries primary model first; falls back to secondary only if primary fails before emitting an action. */
class FallbackActionModel(
    private val primary: ActionModel,
    private val fallback: ActionModel,
) : ActionModel {
    override val name: String = "${primary.name} → ${fallback.name}"

    override fun actions(request: ModelRequest): Flow<ModelEvent> = flow {
        var emittedAny = false
        var primaryFailed: Throwable? = null
        primary.actions(request)
            .catch { err ->
                if (!emittedAny && err !is CancellationException) {
                    primaryFailed = err
                } else {
                    throw err
                }
            }
            .collect { event ->
                if (event is ModelEvent.ActionEmitted) emittedAny = true
                emit(event)
            }

        if (primaryFailed != null && !emittedAny) {
            fallback.actions(request).collect { emit(it) }
        }
    }
}
