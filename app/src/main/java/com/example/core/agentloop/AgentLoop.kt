package com.example.core.agentloop

import com.example.core.protocol.Action
import com.example.core.protocol.ActionModel
import com.example.core.protocol.AgentStatus
import com.example.core.protocol.CompletedStep
import com.example.core.protocol.ModelEvent
import com.example.core.protocol.ModelRequest
import com.example.core.protocol.Observation
import com.example.core.protocol.PhoneControl
import com.example.core.protocol.SwipeDirection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

data class AgentLoopConfig(
    val maxActions: Int = 25,
    val maxModelCalls: Int = 12,
    val confirmationSeconds: Int = 3,
    val outcomePauseMs: Long = 1200L,
    val correctionWindowMs: Long = 5000L,
    val staleScreenMs: Long = 2000L,
    val startsWhileSpeaking: Boolean = true,
    val maxEarlyModelCalls: Int = 2,
)

class AgentLoop(
    private val phone: PhoneControl,
    private val model: ActionModel,
    private val scope: CoroutineScope,
    private val config: AgentLoopConfig = AgentLoopConfig(),
    private val onStatus: (AgentStatus) -> Unit,
    private val onTapRecorded: (String) -> Unit,
    private val onUtterance: (String) -> Unit,
    private val onPartial: (String) -> Unit,
) {
    private var currentTask: Job? = null
    private var lastInstruction: String? = null
    private var lastTaskEndedMs: Long = 0L
    private var lastPartialRequested: String = ""
    private var earlyCallsMade: Int = 0
    private var lastCoordinateTap: Triple<Double, Double, Int>? = null
    private var repeatedNoChangeCount: Int = 0

    fun handlePartial(text: String) {
        val trimmed = text.trim()
        onPartial(trimmed)
        if (!config.startsWhileSpeaking || currentTask?.isActive == true) return
        if (earlyCallsMade >= config.maxEarlyModelCalls) return
        val words = trimmed.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.size < 2 || trimmed.equals(lastPartialRequested, ignoreCase = true)) return
        if (LocalCommand.parse(trimmed) != null) return

        lastPartialRequested = trimmed
        earlyCallsMade++
        startTask(trimmed, unfinished = true)
    }

    fun handleUtterance(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        onUtterance(trimmed)
        onPartial("")
        earlyCallsMade = 0
        lastPartialRequested = ""

        when (LocalCommand.parse(trimmed)) {
            LocalCommand.STOP -> {
                cancelTask(haltedLabel = "Stopped", detail = trimmed)
                return
            }
            LocalCommand.HOME -> {
                cancelCurrentQuietly()
                scope.launch {
                    runLocalAction(Action.Home, trimmed)
                }
                return
            }
            LocalCommand.BACK -> {
                cancelCurrentQuietly()
                scope.launch {
                    runLocalAction(Action.Back, trimmed)
                }
                return
            }
            LocalCommand.SCROLL_DOWN -> {
                cancelCurrentQuietly()
                scope.launch {
                    runLocalAction(Action.Swipe(SwipeDirection.UP), trimmed)
                }
                return
            }
            LocalCommand.SCROLL_UP -> {
                cancelCurrentQuietly()
                scope.launch {
                    runLocalAction(Action.Swipe(SwipeDirection.DOWN), trimmed)
                }
                return
            }
            null -> Unit
        }

        val now = System.currentTimeMillis()
        val instruction = if (lastInstruction != null && (now - lastTaskEndedMs) <= config.correctionWindowMs) {
            "${lastInstruction}\n$trimmed"
        } else {
            trimmed
        }

        cancelCurrentQuietly()
        startTask(instruction, unfinished = false)
    }

    fun cancel(label: String = "Cancelled") {
        cancelTask(haltedLabel = label, detail = "")
    }

    private fun cancelCurrentQuietly() {
        currentTask?.cancel()
        currentTask = null
    }

    private fun cancelTask(haltedLabel: String, detail: String) {
        currentTask?.cancel()
        currentTask = null
        onStatus(AgentStatus.halted(haltedLabel, detail))
        scope.launch {
            delay(config.outcomePauseMs)
            if (currentTask?.isActive != true) {
                onStatus(AgentStatus.Listening)
            }
        }
    }

    private suspend fun runLocalAction(action: Action, detail: String) {
        onStatus(AgentStatus.acting(action, detail))
        try {
            val obs = phone.observe(includeImage = false)
            phone.perform(action, obs)
            onStatus(AgentStatus.done(action.statusLabel))
            delay(config.outcomePauseMs)
            if (currentTask?.isActive != true) onStatus(AgentStatus.Listening)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            onStatus(AgentStatus.failed("Phone Error", describeError(e)))
            delay(config.outcomePauseMs)
            if (currentTask?.isActive != true) onStatus(AgentStatus.Listening)
        }
    }

    private fun startTask(instruction: String, unfinished: Boolean) {
        lastInstruction = if (unfinished) lastInstruction else instruction
        repeatedNoChangeCount = 0
        lastCoordinateTap = null

        currentTask = scope.launch {
            val history = mutableListOf<CompletedStep>()
            var actionsTaken = 0
            var modelCalls = 0
            var pendingConfirm: String? = null

            try {
                while (modelCalls < config.maxModelCalls && actionsTaken < config.maxActions) {
                    onStatus(AgentStatus.thinking(instruction))
                    val observation = phone.observe(includeImage = true)
                    modelCalls++

                    val planned = mutableListOf<Action>()
                    model.actions(
                        ModelRequest(
                            instruction = instruction,
                            observation = observation,
                            history = history.toList(),
                            sentenceUnfinished = unfinished,
                        )
                    ).collect { event ->
                        if (event is ModelEvent.ActionEmitted) {
                            planned += event.action
                        }
                    }

                    if (planned.isEmpty()) {
                        onStatus(AgentStatus.done("Nothing to do"))
                        break
                    }

                    var finished = false
                    var i = 0
                    while (i < planned.size) {
                        val action = planned[i]

                        if (action is Action.Confirm) {
                            pendingConfirm = action.what.ifEmpty { "Perform risky action" }
                            i++
                            continue
                        }
                        if (action is Action.Say) {
                            onStatus(AgentStatus.acting(action, action.text))
                            delay(900L)
                            i++
                            continue
                        }
                        if (action is Action.Done) {
                            onStatus(AgentStatus.done(action.summary.ifEmpty { instruction }))
                            finished = true
                            break
                        }

                        // During unfinished early-start, execute only safe non-typing steps.
                        if (unfinished && (action is Action.Type || action is Action.Enter ||
                                RiskGate.risk(action, observation) != null || pendingConfirm != null)
                        ) {
                            finished = true
                            break
                        }

                        val riskReason = pendingConfirm ?: RiskGate.risk(action, observation)
                        pendingConfirm = null
                        if (riskReason != null) {
                            if (config.confirmationSeconds > 0) {
                                for (sec in config.confirmationSeconds downTo 1) {
                                    onStatus(AgentStatus.confirming(riskReason, sec))
                                    delay(1000L)
                                }
                            }
                        }

                        // Recheck screen age before tapping stale snapshots.
                        var obsForAction = observation
                        if (action.isTap && (System.currentTimeMillis() - observation.capturedAtMs) >= config.staleScreenMs) {
                            obsForAction = phone.observe(includeImage = false)
                        }

                        // Group consecutive safe taps (e.g. keypad digits) into one dispatch.
                        if (action.isTap && riskReason == null) {
                            val tapGroup = mutableListOf(action)
                            var j = i + 1
                            while (j < planned.size && tapGroup.size < 8) {
                                val next = planned[j]
                                if (next.isTap && RiskGate.risk(next, obsForAction) == null) {
                                    tapGroup += next
                                    j++
                                } else {
                                    break
                                }
                            }

                            if (tapGroup.size > 1) {
                                onStatus(AgentStatus.acting(action, instruction))
                                phone.performTaps(tapGroup, obsForAction)
                                tapGroup.forEach { tap ->
                                    recordTap(tap, obsForAction)
                                    history += CompletedStep(
                                        action = tap,
                                        target = describeTarget(tap, obsForAction),
                                        outcome = "ok",
                                    )
                                    actionsTaken++
                                }
                                i = j
                                continue
                            }
                        }

                        // Guard against repeating the same coordinate tap with no UI change.
                        if (action is Action.TapPoint) {
                            val prev = lastCoordinateTap
                            val sig = obsForAction.elements.hashCode()
                            val isKeyboard = obsForAction.targetOf(action)?.isKeypadOrKeyboard == true
                            if (!isKeyboard && prev != null &&
                                abs(prev.first - action.x) < 24 &&
                                abs(prev.second - action.y) < 24 &&
                                prev.third == sig
                            ) {
                                repeatedNoChangeCount++
                                if (repeatedNoChangeCount >= 2) {
                                    onStatus(AgentStatus.failed("Stopped", "Screen didn't change after repeated taps."))
                                    finished = true
                                    break
                                }
                            } else {
                                repeatedNoChangeCount = 0
                            }
                            lastCoordinateTap = Triple(action.x, action.y, sig)
                        } else {
                            repeatedNoChangeCount = 0
                        }

                        onStatus(AgentStatus.acting(action, instruction))
                        if (action is Action.Wait) {
                            delay((action.seconds * 1000.0).toLong().coerceIn(0L, 5000L))
                        } else {
                            phone.perform(action, obsForAction)
                        }

                        if (action.isTap) recordTap(action, obsForAction)
                        history += CompletedStep(
                            action = action,
                            target = describeTarget(action, obsForAction),
                            outcome = "ok",
                        )
                        actionsTaken++
                        i++

                        // After navigation actions, observe fresh screen before continuing.
                        if (action is Action.Open || action is Action.Home || action is Action.Back || action is Action.Swipe) {
                            delay(350L)
                            break
                        }
                    }

                    if (finished) break
                    delay(280L)
                }

                if (actionsTaken >= config.maxActions || modelCalls >= config.maxModelCalls) {
                    onStatus(AgentStatus.failed("Step Limit", "Reached max steps for this command."))
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                onStatus(AgentStatus.failed("Error", describeError(e)))
            } finally {
                lastTaskEndedMs = System.currentTimeMillis()
                scope.launch {
                    delay(config.outcomePauseMs)
                    if (currentTask?.isActive != true) {
                        onStatus(AgentStatus.Listening)
                    }
                }
            }
        }
    }

    private fun recordTap(action: Action, obs: Observation) {
        val (x, y) = obs.pointOf(action) ?: (0.0 to 0.0)
        val ageMs = (System.currentTimeMillis() - obs.capturedAtMs).coerceAtLeast(0L)
        val target = describeTarget(action, obs).ifEmpty { "point" }
        val entry = "$target  (${x.roundToInt()}, ${y.roundToInt()})  ·  ${"%.1f".format(ageMs / 1000.0)}s"
        onTapRecorded(entry)
    }

    private fun describeTarget(action: Action, obs: Observation): String {
        val el = obs.targetOf(action) ?: return ""
        return el.label.ifEmpty { el.identifier }.take(40)
    }

    private fun describeError(error: Throwable): String {
        val text = error.localizedMessage ?: error::class.simpleName ?: "Unknown error"
        val line = text.lineSequence().firstOrNull().orEmpty().ifEmpty { "Unknown error" }
        return if (line.length > 120) line.take(119) + "…" else line
    }
}
