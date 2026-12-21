package com.example.data

import android.content.Context
import com.example.core.actionmodels.ActionChoice
import com.example.core.actionmodels.ActionPreset
import com.example.core.actionmodels.OpenRouterRouting
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.text.DecimalFormat
import java.util.concurrent.TimeUnit

data class CatalogModel(
    val id: String,
    val name: String,
    val provider: String,
    val inputPrice: String,
    val outputPrice: String,
    val efforts: List<String> = emptyList(),
    val defaultEffort: String? = null,
) {
    fun matches(query: String): Boolean {
        val tokens = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return true
        val haystack = "$provider $name $id".lowercase()
        return tokens.all { haystack.contains(it.lowercase()) }
    }

    companion object {
        fun formatPrice(raw: String?): String {
            val value = raw?.toDoubleOrNull() ?: return "—"
            if (!value.isFinite()) return "—"
            if (value < 0) return "Varies"
            val perMillion = value * 1_000_000.0
            if (perMillion > 0 && perMillion < 0.0001) return "<\$0.0001"
            val df = DecimalFormat("#,##0.####")
            return "\$${df.format(perMillion)}"
        }

        fun fromPreset(preset: ActionPreset): CatalogModel {
            val author = preset.id.substringBefore("/").replaceFirstChar { it.uppercase() }
            return CatalogModel(
                id = preset.id,
                name = preset.title,
                provider = author,
                inputPrice = "—",
                outputPrice = "—",
            )
        }
    }
}

data class ProviderEndpoint(
    val id: String,
    val name: String,
    val tier: String,
    val rates: String,
)

class ActionCatalog(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val _models = MutableStateFlow(loadCachedModels())
    val models: StateFlow<List<CatalogModel>> = _models.asStateFlow()

    private val _favorites = MutableStateFlow(prefs.getStringSet(KEY_FAVORITES, emptySet()).orEmpty().toSet())
    val favorites: StateFlow<Set<String>> = _favorites.asStateFlow()

    private val _routing = MutableStateFlow(OpenRouterRouting.fromWire(prefs.getString(KEY_ROUTING, null)))
    val routing: StateFlow<OpenRouterRouting> = _routing.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _providerOverrides = MutableStateFlow(loadMap(KEY_PROVIDERS))
    val providerOverrides: StateFlow<Map<String, String>> = _providerOverrides.asStateFlow()

    private val _effortOverrides = MutableStateFlow(loadMap(KEY_EFFORTS))
    val effortOverrides: StateFlow<Map<String, String>> = _effortOverrides.asStateFlow()

    fun model(id: String): CatalogModel {
        _models.value.firstOrNull { it.id == id }?.let { return it }
        ActionPreset.fromId(id)?.let { return CatalogModel.fromPreset(it) }
        val author = id.substringBefore("/", "OpenRouter").replaceFirstChar { it.uppercase() }
        val slug = id.substringAfter("/", id)
        return CatalogModel(id = id, name = slug, provider = author, inputPrice = "—", outputPrice = "—")
    }

    fun recommendedModels(): List<CatalogModel> = ActionPreset.entries.map { model(it.id) }

    fun toggleFavorite(id: String) {
        val next = _favorites.value.toMutableSet().apply {
            if (!add(id)) remove(id)
        }
        _favorites.value = next
        prefs.edit().putStringSet(KEY_FAVORITES, next).apply()
    }

    fun setRouting(routing: OpenRouterRouting) {
        _routing.value = routing
        prefs.edit().putString(KEY_ROUTING, routing.wire).apply()
    }

    fun provider(forChoice: ActionChoice): String? = _providerOverrides.value[forChoice.primaryId]

    fun setProvider(tag: String?, forChoice: ActionChoice) {
        val next = _providerOverrides.value.toMutableMap()
        if (tag.isNullOrBlank()) next.remove(forChoice.primaryId) else next[forChoice.primaryId] = tag
        _providerOverrides.value = next
        saveMap(KEY_PROVIDERS, next)
    }

    fun effort(forChoice: ActionChoice): String? = _effortOverrides.value[forChoice.primaryId]

    fun setEffort(effort: String?, forChoice: ActionChoice) {
        val next = _effortOverrides.value.toMutableMap()
        if (effort.isNullOrBlank()) next.remove(forChoice.primaryId) else next[forChoice.primaryId] = effort
        _effortOverrides.value = next
        saveMap(KEY_EFFORTS, next)
    }

    suspend fun refresh() {
        if (_loading.value) return
        _loading.value = true
        try {
            val fetched = withContext(Dispatchers.IO) { fetchModels() }
            if (fetched.isNotEmpty()) {
                _models.value = fetched
                cacheModels(fetched)
            }
        } catch (_: Exception) {
            // Keep cached/default list when offline.
        } finally {
            _loading.value = false
        }
    }

    suspend fun fetchEndpoints(modelId: String): List<ProviderEndpoint> = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("https://openrouter.ai/api/v1/models/$modelId/endpoints")
            .get()
            .build()
        runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val json = JSONObject(resp.body?.string().orEmpty())
                val rows = json.optJSONObject("data")?.optJSONArray("endpoints") ?: return@use emptyList()
                val seen = mutableSetOf<String>()
                val list = mutableListOf<ProviderEndpoint>()
                for (i in 0 until rows.length()) {
                    val row = rows.optJSONObject(i) ?: continue
                    val tag = row.optString("tag").takeIf { it.isNotEmpty() && seen.add(it) } ?: continue
                    val name = row.optString("provider_name").takeIf { it.isNotEmpty() } ?: continue
                    val pricing = row.optJSONObject("pricing")
                    val input = CatalogModel.formatPrice(pricing?.optString("prompt"))
                    val output = CatalogModel.formatPrice(pricing?.optString("completion"))
                    val tier = row.optString("service_tier").ifEmpty { "default" }
                    list += ProviderEndpoint(tag, name, tier, "$input in  /  $output out")
                }
                list.sortedBy { it.id }
            }
        }.getOrDefault(emptyList())
    }

    private fun fetchModels(): List<CatalogModel> {
        val req = Request.Builder().url("https://openrouter.ai/api/v1/models").get().build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val root = JSONObject(resp.body?.string().orEmpty())
            val data = root.optJSONArray("data") ?: return emptyList()
            val seen = mutableSetOf<String>()
            val result = mutableListOf<CatalogModel>()
            val levels = listOf("none", "minimal", "low", "medium", "high", "xhigh", "max")

            for (i in 0 until data.length()) {
                val row = data.optJSONObject(i) ?: continue
                val id = row.optString("id")
                if (!id.contains("/") || id.endsWith(":batch")) continue
                val arch = row.optJSONObject("architecture") ?: continue
                val inputs = jsonStringList(arch.optJSONArray("input_modalities"))
                val outputs = jsonStringList(arch.optJSONArray("output_modalities"))
                if ("image" !in inputs || "text" !in inputs || "text" !in outputs) continue
                val endpoints = arch.optJSONArray("endpoints") ?: row.optJSONArray("endpoints")
                if (endpoints != null) {
                    val eps = jsonStringList(endpoints)
                    if (eps.isNotEmpty() && "/api/v1/chat/completions" !in eps) continue
                }
                if (!seen.add(id)) continue

                val label = row.optString("name").takeIf { it.isNotEmpty() }
                val parts = label?.split(": ") ?: emptyList()
                val author = id.substringBefore("/").replaceFirstChar { it.uppercase() }
                val provider = if (parts.size > 1) parts[0] else author
                val title = if (parts.size > 1) parts.drop(1).joinToString(": ") else label
                val name = ActionPreset.fromId(id)?.title ?: title ?: id.substringAfter("/")
                val pricing = row.optJSONObject("pricing")
                val reasoning = row.optJSONObject("reasoning")
                val mandatory = reasoning?.optBoolean("mandatory", false) == true
                val supportedEfforts = when {
                    reasoning == null || !reasoning.has("supported_efforts") -> emptyList()
                    reasoning.isNull("supported_efforts") -> levels
                    else -> jsonStringList(reasoning.optJSONArray("supported_efforts"))
                }
                val filteredEfforts = levels.filter { it in supportedEfforts && (it != "none" || !mandatory) }
                val defaultEffort = reasoning?.optString("default_effort")?.takeIf { it.isNotEmpty() }

                result += CatalogModel(
                    id = id,
                    name = name,
                    provider = provider,
                    inputPrice = CatalogModel.formatPrice(pricing?.optString("prompt")),
                    outputPrice = CatalogModel.formatPrice(pricing?.optString("completion")),
                    efforts = filteredEfforts,
                    defaultEffort = defaultEffort,
                )
            }
            return result.sortedWith(compareBy({ it.provider.lowercase() }, { it.name.lowercase() }))
        }
    }

    private fun jsonStringList(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        return List(array.length()) { array.optString(it) }
    }

    private fun loadCachedModels(): List<CatalogModel> {
        val raw = prefs.getString(KEY_MODELS_CACHE, null)
            ?: return ActionPreset.entries.map { CatalogModel.fromPreset(it) }
        return runCatching {
            val arr = JSONArray(raw)
            val list = List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                CatalogModel(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    provider = o.getString("provider"),
                    inputPrice = o.getString("in"),
                    outputPrice = o.getString("out"),
                    efforts = jsonStringList(o.optJSONArray("efforts")),
                    defaultEffort = o.optString("defaultEffort").takeIf { it.isNotEmpty() },
                )
            }
            if (list.isEmpty()) ActionPreset.entries.map { CatalogModel.fromPreset(it) } else list
        }.getOrElse { ActionPreset.entries.map { CatalogModel.fromPreset(it) } }
    }

    private fun cacheModels(list: List<CatalogModel>) {
        val arr = JSONArray()
        for (m in list.take(400)) {
            arr.put(
                JSONObject()
                    .put("id", m.id)
                    .put("name", m.name)
                    .put("provider", m.provider)
                    .put("in", m.inputPrice)
                    .put("out", m.outputPrice)
                    .put("efforts", JSONArray(m.efforts))
                    .put("defaultEffort", m.defaultEffort.orEmpty())
            )
        }
        prefs.edit().putString(KEY_MODELS_CACHE, arr.toString()).apply()
    }

    private fun loadMap(key: String): Map<String, String> {
        val raw = prefs.getString(key, null) ?: return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            val out = mutableMapOf<String, String>()
            obj.keys().forEach { k -> out[k] = obj.optString(k) }
            out
        }.getOrDefault(emptyMap())
    }

    private fun saveMap(key: String, map: Map<String, String>) {
        val obj = JSONObject()
        map.forEach { (k, v) -> obj.put(k, v) }
        prefs.edit().putString(key, obj.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "stardive_catalog"
        private const val KEY_MODELS_CACHE = "models_cache"
        private const val KEY_FAVORITES = "favorites"
        private const val KEY_ROUTING = "routing"
        private const val KEY_PROVIDERS = "providers"
        private const val KEY_EFFORTS = "efforts"
    }
}
