package com.example.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

enum class KeyProvider(
    val displayName: String,
    val account: SecretStore.Name,
    val dashboardUrl: String,
    val subtitle: String,
) {
    OPEN_ROUTER(
        displayName = "OpenRouter",
        account = SecretStore.Name.OPENROUTER,
        dashboardUrl = "https://openrouter.ai/settings/keys",
        subtitle = "Actions and voice input",
    ),
    SONIOX(
        displayName = "Soniox",
        account = SecretStore.Name.SONIOX,
        dashboardUrl = "https://console.soniox.com/",
        subtitle = "Optional live transcription",
    );

    enum class Check(val message: String, val ok: Boolean) {
        ACCEPTED("Connection successful. Key accepted.", true),
        REJECTED("Access denied. Check the key and its permissions.", false),
        LIMITED("Too many requests. Try again later.", false),
        UNAVAILABLE("Couldn’t verify this key. Try again later.", false),
        OFFLINE("Couldn’t connect. Check your internet connection.", false),
    }

    suspend fun check(key: String): Check = withContext(Dispatchers.IO) {
        val endpoint = when (this@KeyProvider) {
            OPEN_ROUTER -> "https://openrouter.ai/api/v1/key"
            SONIOX -> "https://api.soniox.com/v1/models"
        }
        val req = Request.Builder()
            .url(endpoint)
            .header("Authorization", "Bearer $key")
            .header("Cache-Control", "no-store")
            .get()
            .build()

        try {
            client.newCall(req).execute().use { resp ->
                when (resp.code) {
                    401, 403 -> Check.REJECTED
                    429 -> Check.LIMITED
                    200 -> {
                        val body = resp.body?.string().orEmpty()
                        val json = runCatching { JSONObject(body) }.getOrNull() ?: return@withContext Check.UNAVAILABLE
                        val valid = when (this@KeyProvider) {
                            OPEN_ROUTER -> json.optJSONObject("data") != null
                            SONIOX -> json.optJSONArray("models") != null
                        }
                        if (valid) Check.ACCEPTED else Check.UNAVAILABLE
                    }
                    else -> Check.UNAVAILABLE
                }
            }
        } catch (_: Exception) {
            Check.OFFLINE
        }
    }

    companion object {
        private val client = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()

        fun cleaned(input: String): String? {
            val value = input.trim()
            if (value.isEmpty()) return null
            return if (value.all { it.code in 33..126 }) value else null
        }
    }
}
