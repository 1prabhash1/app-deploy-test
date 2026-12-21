package com.example.core.actionmodels

import com.example.core.protocol.Action
import kotlin.math.roundToInt

enum class OpenRouterRouting(val wire: String, val title: String) {
    RECOMMENDED("recommended", "Recommended"),
    ULTRAFAST("ultrafast", "Ultra Fast"),
    LATENCY("latency", "Fastest response"),
    THROUGHPUT("throughput", "Fastest generation"),
    PRICE("price", "Cheapest");

    companion object {
        fun fromWire(value: String?): OpenRouterRouting =
            entries.firstOrNull { it.wire == value } ?: RECOMMENDED
    }
}

enum class ActionPreset(val id: String, val title: String) {
    DEEP_SEEK("deepseek/deepseek-v4.1-flash-1214", "DeepSeek V4.1 Flash"),
    TERRA("openai/gpt-6.1-terra", "GPT-6.1 Terra"),
    GEMINI("google/gemini-3.5-flash", "Gemini 3.5 Flash"),
    OPUS("anthropic/claude-opus-5.5", "Claude Opus 5.5");

    companion object {
        fun fromId(id: String): ActionPreset? = entries.firstOrNull { it.id == id }
    }
}

enum class ModelCoordinates {
    POINTS,
    NORMALIZED_1000;

    fun fromScreen(x: Double, y: Double, width: Double, height: Double): Pair<Double, Double> =
        when (this) {
            POINTS -> x to y
            NORMALIZED_1000 -> (if (width > 0) x * 1000.0 / width else 0.0) to
                (if (height > 0) y * 1000.0 / height else 0.0)
        }

    fun toScreen(action: Action, width: Double, height: Double): Action {
        if (action !is Action.TapPoint || this != NORMALIZED_1000) return action
        fun scale(value: Double, extent: Double): Double {
            val scaled = value * extent / 1000.0
            return if (value in 0.0..1000.0) scaled.roundToInt().toDouble() else scaled
        }
        return Action.TapPoint(scale(action.x, width), scale(action.y, height))
    }

    fun fromScreen(action: Action, width: Double, height: Double): Action {
        if (action !is Action.TapPoint || this != NORMALIZED_1000) return action
        val (sx, sy) = fromScreen(action.x, action.y, width, height)
        return Action.TapPoint(sx.roundToInt().toDouble(), sy.roundToInt().toDouble())
    }
}

sealed class ActionChoice(val rawValue: String) {
    data object Automatic : ActionChoice("automatic")
    data class Model(val id: String) : ActionChoice(id)

    val primaryId: String
        get() = when (this) {
            Automatic -> ActionPreset.DEEP_SEEK.id
            is Model -> id
        }

    companion object {
        fun fromRaw(raw: String?): ActionChoice = when (raw) {
            null, "", "automatic" -> Automatic
            "deepSeek" -> Model(ActionPreset.DEEP_SEEK.id)
            "terra" -> Model(ActionPreset.TERRA.id)
            "gemini" -> Model(ActionPreset.GEMINI.id)
            "opus" -> Model(ActionPreset.OPUS.id)
            else -> if (raw.contains("/")) Model(raw) else Automatic
        }
    }
}

enum class OpenRouterSpeechModel(val id: String, val title: String, val isLive: Boolean) {
    SCRIBE_LIVE("elevenlabs/scribe-v3-live", "Scribe v3 Live", true),
    SCRIBE_REALTIME("elevenlabs/scribe-v2-realtime", "Scribe v2 Realtime", true),
    WHISPER_TURBO("openai/whisper-large-v3-turbo", "Whisper v3 Turbo", false),
    TRANSCRIBE_MINI("openai/gpt-4o-mini-transcribe", "GPT-4o Mini Transcribe", false),
    NOVA("deepgram/nova-3", "Nova-3", false),
    SCRIBE("elevenlabs/scribe-v2", "Scribe v2", false);

    companion object {
        fun fromId(id: String): OpenRouterSpeechModel? = entries.firstOrNull { it.id == id }
    }
}

sealed class VoiceChoice(val rawValue: String, val title: String) {
    data object Automatic : VoiceChoice("automatic", "Automatic")
    data object Soniox : VoiceChoice("soniox", "Soniox Realtime")
    data object AndroidSpeech : VoiceChoice("android", "Android Speech")
    data class OpenRouter(val model: OpenRouterSpeechModel) : VoiceChoice(model.id, model.title)

    companion object {
        fun fromRaw(raw: String?): VoiceChoice = when (raw) {
            null, "", "automatic" -> Automatic
            "soniox" -> Soniox
            "android", "apple" -> AndroidSpeech
            else -> OpenRouterSpeechModel.fromId(raw)?.let { OpenRouter(it) } ?: Automatic
        }
    }
}
