package com.example.core.protocol

import kotlinx.coroutines.flow.Flow

/** One visible UI control from Android's accessibility tree. */
data class ScreenElement(
    val index: Int,
    val kind: String,
    val label: String,
    val identifier: String,
    val x: Double,
    val y: Double,
    val width: Double,
    val height: Double,
    val isClickable: Boolean = false,
    val isEditable: Boolean = false,
    val isCheckable: Boolean = false,
    val isKey: Boolean = false,
    val isFocused: Boolean = false,
    val packageName: String = "",
) {
    val centerX: Double get() = x + width / 2.0
    val centerY: Double get() = y + height / 2.0

    val isTextInput: Boolean
        get() = isEditable || kind in setOf("TextField", "TextView", "SearchField", "EditText")

    val isToggle: Boolean
        get() = isCheckable || kind in setOf("Switch", "Toggle", "CheckBox")

    val isKeypadOrKeyboard: Boolean
        get() = isKey || kind == "Key" || packageName.contains("inputmethod", ignoreCase = true)

    fun contains(px: Double, py: Double): Boolean =
        px >= x && px <= x + width && py >= y && py <= y + height
}

/** Snapshot of the screen taken by Android AccessibilityService. */
data class Observation(
    val jpegBytes: ByteArray?,
    val width: Double,
    val height: Double,
    val elements: List<ScreenElement>,
    val appPackage: String = "",
    val keyboardVisible: Boolean = false,
    val capturedAtMs: Long = System.currentTimeMillis(),
) {
    fun element(index: Int): ScreenElement? = elements.firstOrNull { it.index == index }

    fun elementsAt(x: Double, y: Double): List<ScreenElement> =
        elements.filter { it.contains(x, y) }

    fun pointOf(action: Action): Pair<Double, Double>? = when (action) {
        is Action.Tap -> element(action.element)?.let { it.centerX to it.centerY }
        is Action.TapPoint -> action.x to action.y
        else -> null
    }

    fun targetOf(action: Action): ScreenElement? = when (action) {
        is Action.Tap -> element(action.element)
        is Action.TapPoint -> elementsAt(action.x, action.y).minByOrNull { it.width * it.height }
        else -> null
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Observation) return false
        return width == other.width &&
            height == other.height &&
            elements == other.elements &&
            appPackage == other.appPackage &&
            keyboardVisible == other.keyboardVisible &&
            capturedAtMs == other.capturedAtMs &&
            (jpegBytes?.contentEquals(other.jpegBytes) ?: (other.jpegBytes == null))
    }

    override fun hashCode(): Int {
        var result = jpegBytes?.contentHashCode() ?: 0
        result = 31 * result + width.hashCode()
        result = 31 * result + height.hashCode()
        result = 31 * result + elements.hashCode()
        result = 31 * result + appPackage.hashCode()
        result = 31 * result + keyboardVisible.hashCode()
        result = 31 * result + capturedAtMs.hashCode()
        return result
    }
}

enum class SwipeDirection(val wire: String) {
    UP("up"),
    DOWN("down"),
    LEFT("left"),
    RIGHT("right");

    companion object {
        fun parse(raw: String): SwipeDirection? =
            entries.firstOrNull { it.wire.equals(raw.trim(), ignoreCase = true) }
    }
}

/** One step decided by a vision action model. */
sealed interface Action {
    data class Tap(val element: Int) : Action
    data class TapPoint(val x: Double, val y: Double) : Action
    data class Type(val text: String) : Action
    data object Enter : Action
    data class Swipe(val direction: SwipeDirection) : Action
    data object Home : Action
    data object Back : Action
    data class Open(val app: String) : Action
    data class Wait(val seconds: Double) : Action
    data class Confirm(val what: String) : Action
    data class Say(val text: String) : Action
    data class Done(val summary: String) : Action

    val touchesPhone: Boolean
        get() = this !is Confirm && this !is Say && this !is Done

    val isTap: Boolean
        get() = this is Tap || this is TapPoint

    val statusLabel: String
        get() = when (this) {
            is Tap, is TapPoint -> "Tapping"
            is Type -> "Typing"
            Enter -> "Entering"
            is Swipe -> "Scrolling"
            Home -> "Going Home"
            Back -> "Going Back"
            is Open -> "Opening $app"
            is Wait -> "Waiting"
            is Confirm -> "Confirming"
            is Say -> "Answering"
            is Done -> "Done"
        }
}

data class CompletedStep(
    val action: Action,
    val target: String = "",
    val outcome: String = "ok",
)

data class ModelRequest(
    val instruction: String,
    val observation: Observation,
    val history: List<CompletedStep> = emptyList(),
    val sentenceUnfinished: Boolean = false,
)

data class ModelTiming(
    val firstTokenMs: Double,
    val firstActionMs: Double,
    val totalMs: Double,
    val promptTokens: Int = 0,
    val completionTokens: Int = 0,
)

sealed interface ModelEvent {
    data class ActionEmitted(val action: Action) : ModelEvent
    data class Finished(val timing: ModelTiming) : ModelEvent
}

interface ActionModel {
    val name: String
    fun actions(request: ModelRequest): Flow<ModelEvent>
}

interface PhoneControl {
    suspend fun observe(includeImage: Boolean): Observation
    suspend fun perform(action: Action, decidedFrom: Observation)
    suspend fun performTaps(taps: List<Action>, decidedFrom: Observation) {
        for (tap in taps) {
            perform(tap, decidedFrom)
        }
    }
}

sealed interface SpeechEvent {
    data class Partial(val text: String) : SpeechEvent
    data class Utterance(val text: String) : SpeechEvent
    data class Failed(val message: String) : SpeechEvent
}

interface SpeechRecognizing {
    val events: Flow<SpeechEvent>
    suspend fun start(sampleRate: Int = 16_000)
    fun append(pcm16: ByteArray)
    suspend fun stop()
}

enum class AgentPhase {
    LISTENING,
    THINKING,
    ACTING,
    CONFIRMING,
    DONE,
    ERROR,
}

data class AgentStatus(
    val phase: AgentPhase,
    val label: String,
    val detail: String = "",
    val countdown: Int? = null,
) {
    companion object {
        val Listening = AgentStatus(AgentPhase.LISTENING, "Listening")
        fun thinking(heard: String) = AgentStatus(AgentPhase.THINKING, "Thinking", heard)
        fun acting(action: Action, detail: String) = AgentStatus(AgentPhase.ACTING, action.statusLabel, detail)
        fun confirming(what: String, secondsLeft: Int) =
            AgentStatus(AgentPhase.CONFIRMING, "Confirming", what, secondsLeft)
        fun done(detail: String) = AgentStatus(AgentPhase.DONE, "Done", detail)
        fun halted(label: String, detail: String) = AgentStatus(AgentPhase.DONE, label, detail)
        fun failed(label: String, detail: String) = AgentStatus(AgentPhase.ERROR, label, detail)
    }
}
