package com.example.ui

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.actionmodels.ActionChoice
import com.example.core.actionmodels.ActionPreset
import com.example.core.actionmodels.ChatCompletionsActionModel
import com.example.core.actionmodels.FallbackActionModel
import com.example.core.actionmodels.OpenRouterRouting
import com.example.core.actionmodels.VoiceChoice
import com.example.core.agentloop.AgentLoop
import com.example.core.agentloop.AgentLoopConfig
import com.example.core.protocol.ActionModel
import com.example.core.protocol.AgentPhase
import com.example.core.protocol.AgentStatus
import com.example.core.protocol.SpeechEvent
import com.example.core.protocol.SpeechRecognizing
import com.example.data.ActionCatalog
import com.example.data.KeyProvider
import com.example.data.SecretStore
import com.example.service.StardiveAccessibilityService
import com.example.service.StardiveSessionService
import com.example.speech.AndroidSpeechRecognizer
import com.example.speech.MicCapture
import com.example.speech.OpenRouterSpeechRecognizer
import com.example.speech.SonioxSpeechRecognizer
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class SessionLifecycle { IDLE, STARTING, RUNNING, STOPPING }

data class SessionUiState(
    val lifecycle: SessionLifecycle = SessionLifecycle.IDLE,
    val status: AgentStatus = AgentStatus.Listening,
    val level: Float = 0f,
    val heard: String = "",
    val utterances: List<String> = emptyList(),
    val problem: String = "",
    val actionChoice: ActionChoice = ActionChoice.Automatic,
    val voiceChoice: VoiceChoice = VoiceChoice.Automatic,
    val skipActionCountdowns: Boolean = false,
    val recentTaps: List<String> = emptyList(),
    val openRouterSaved: Boolean = false,
    val sonioxSaved: Boolean = false,
    val accessibilityConnected: Boolean = false,
    val micPermissionGranted: Boolean = false,
    val overlayPermissionGranted: Boolean = false,
) {
    val isRunning: Boolean get() = lifecycle == SessionLifecycle.RUNNING
    val isStarting: Boolean get() = lifecycle == SessionLifecycle.STARTING
    val isStopping: Boolean get() = lifecycle == SessionLifecycle.STOPPING
    val canConfigure: Boolean get() = lifecycle == SessionLifecycle.IDLE
}

class SessionController(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val secretStore = SecretStore(appContext)
    val catalog = ActionCatalog(appContext)

    private val _uiState = MutableStateFlow(
        SessionUiState(
            actionChoice = ActionChoice.fromRaw(prefs.getString(KEY_ACTION_CHOICE, null)),
            voiceChoice = VoiceChoice.fromRaw(prefs.getString(KEY_VOICE_CHOICE, null)),
            skipActionCountdowns = prefs.getBoolean(KEY_SKIP_COUNTDOWNS, false),
            openRouterSaved = secretStore.hasKey(SecretStore.Name.OPENROUTER),
            sonioxSaved = secretStore.hasKey(SecretStore.Name.SONIOX),
            accessibilityConnected = StardiveAccessibilityService.instance.value != null,
            micPermissionGranted = hasMicPermission(),
            overlayPermissionGranted = Settings.canDrawOverlays(appContext),
        )
    )
    val uiState: StateFlow<SessionUiState> = _uiState.asStateFlow()

    private var activeLoop: AgentLoop? = null
    private var activeRecognizer: SpeechRecognizing? = null
    private var speechEventsJob: Job? = null
    private var micCapture: MicCapture? = null

    init {
        StardiveSessionService.onStopRequested = {
            viewModelScope.launch { stopSession() }
        }
        viewModelScope.launch {
            StardiveAccessibilityService.instance.collect { service ->
                _uiState.update { it.copy(accessibilityConnected = service != null) }
            }
        }
    }

    fun refreshEnvironmentState() {
        _uiState.update {
            it.copy(
                openRouterSaved = secretStore.hasKey(SecretStore.Name.OPENROUTER),
                sonioxSaved = secretStore.hasKey(SecretStore.Name.SONIOX),
                accessibilityConnected = StardiveAccessibilityService.instance.value != null,
                micPermissionGranted = hasMicPermission(),
                overlayPermissionGranted = Settings.canDrawOverlays(appContext),
            )
        }
    }

    fun setActionChoice(choice: ActionChoice) {
        if (!_uiState.value.canConfigure) return
        prefs.edit().putString(KEY_ACTION_CHOICE, choice.rawValue).apply()
        _uiState.update { it.copy(actionChoice = choice, problem = "") }
    }

    fun setVoiceChoice(choice: VoiceChoice) {
        if (!_uiState.value.canConfigure) return
        prefs.edit().putString(KEY_VOICE_CHOICE, choice.rawValue).apply()
        _uiState.update { it.copy(voiceChoice = choice, problem = "") }
    }

    fun setSkipActionCountdowns(skip: Boolean) {
        prefs.edit().putBoolean(KEY_SKIP_COUNTDOWNS, skip).apply()
        _uiState.update { it.copy(skipActionCountdowns = skip) }
    }

    fun clearTaps() {
        _uiState.update { it.copy(recentTaps = emptyList()) }
    }

    fun saveApiKey(provider: KeyProvider, key: String): Boolean {
        val ok = secretStore.set(key, provider.account)
        if (ok) refreshEnvironmentState()
        return ok
    }

    fun removeApiKey(provider: KeyProvider): Boolean {
        val ok = secretStore.remove(provider.account)
        if (ok) refreshEnvironmentState()
        return ok
    }

    fun clearProblem() {
        _uiState.update { it.copy(problem = "") }
    }

    fun cancelActiveAction() {
        activeLoop?.cancel("Cancelled")
    }

    fun toggleSession() {
        val current = _uiState.value
        if (current.isRunning || current.isStarting) {
            viewModelScope.launch { stopSession() }
        } else if (current.canConfigure) {
            viewModelScope.launch { startSession() }
        }
    }

    private suspend fun startSession() {
        refreshEnvironmentState()
        val state = _uiState.value

        val openRouterKey = secretStore.get(SecretStore.Name.OPENROUTER)
        if (openRouterKey.isNullOrBlank()) {
            _uiState.update { it.copy(problem = "Add an OpenRouter API key in Settings before tapping Talk.") }
            return
        }
        if (!hasMicPermission()) {
            _uiState.update { it.copy(problem = "Grant Microphone permission to listen for commands.") }
            return
        }
        val accessibility = StardiveAccessibilityService.instance.value
        if (accessibility == null) {
            _uiState.update { it.copy(problem = "Enable Stardive Voice Control in Android Accessibility Settings.") }
            return
        }

        _uiState.update {
            it.copy(
                lifecycle = SessionLifecycle.STARTING,
                problem = "",
                heard = "",
                status = AgentStatus(AgentPhase.LISTENING, "Starting…"),
            )
        }

        val actionModel = buildActionModel(state.actionChoice, openRouterKey)
        val recognizer = buildSpeechRecognizer(state.voiceChoice, openRouterKey)
        if (recognizer == null) {
            _uiState.update {
                it.copy(
                    lifecycle = SessionLifecycle.IDLE,
                    problem = "Add a Soniox API key in Settings or switch Voice input to Automatic.",
                )
            }
            return
        }

        val loop = AgentLoop(
            phone = accessibility,
            model = actionModel,
            scope = viewModelScope,
            config = AgentLoopConfig(
                confirmationSeconds = if (state.skipActionCountdowns) 0 else 3,
            ),
            onStatus = { status ->
                _uiState.update { it.copy(status = status) }
                StardiveSessionService.updateStatus(appContext, status)
            },
            onTapRecorded = { entry ->
                _uiState.update { s ->
                    s.copy(recentTaps = (listOf(entry) + s.recentTaps).take(20))
                }
            },
            onUtterance = { text ->
                _uiState.update { s ->
                    s.copy(utterances = (s.utterances + text).takeLast(40))
                }
            },
            onPartial = { partial ->
                _uiState.update { it.copy(heard = partial) }
            },
        )
        activeLoop = loop
        activeRecognizer = recognizer

        StardiveSessionService.start(appContext)
        speechEventsJob = viewModelScope.launch {
            recognizer.events.collect { event ->
                when (event) {
                    is SpeechEvent.Partial -> loop.handlePartial(event.text)
                    is SpeechEvent.Utterance -> loop.handleUtterance(event.text)
                    is SpeechEvent.Failed -> {
                        _uiState.update { it.copy(problem = event.message) }
                        stopSession()
                    }
                }
            }
        }

        try {
            recognizer.start(16_000)
            if (recognizer !is AndroidSpeechRecognizer) {
                val mic = MicCapture(
                    sampleRate = 16_000,
                    onPcm = { bytes -> recognizer.append(bytes) },
                    onLevel = { lvl -> _uiState.update { it.copy(level = lvl) } },
                )
                if (!mic.start(viewModelScope)) {
                    throw IllegalStateException("Couldn't open microphone for audio capture.")
                }
                micCapture = mic
            }

            val listening = AgentStatus.Listening
            _uiState.update {
                it.copy(lifecycle = SessionLifecycle.RUNNING, status = listening)
            }
            StardiveSessionService.updateStatus(appContext, listening)
        } catch (e: Exception) {
            _uiState.update {
                it.copy(problem = e.localizedMessage ?: "Couldn't start voice session.")
            }
            stopSession()
        }
    }

    suspend fun stopSession() {
        if (_uiState.value.lifecycle == SessionLifecycle.IDLE || _uiState.value.isStopping) return
        _uiState.update { it.copy(lifecycle = SessionLifecycle.STOPPING) }
        activeLoop?.cancel("Stopped")
        activeLoop = null
        micCapture?.stop()
        micCapture = null
        speechEventsJob?.cancel()
        speechEventsJob = null
        activeRecognizer?.stop()
        activeRecognizer = null
        StardiveSessionService.stop(appContext)
        _uiState.update {
            it.copy(
                lifecycle = SessionLifecycle.IDLE,
                status = AgentStatus.Listening,
                level = 0f,
                heard = "",
            )
        }
    }

    private fun buildActionModel(choice: ActionChoice, apiKey: String): ActionModel {
        return when (choice) {
            ActionChoice.Automatic -> {
                val primary = ChatCompletionsActionModel.openRouterModel(
                    id = ActionPreset.DEEP_SEEK.id,
                    apiKey = apiKey,
                )
                val fallback = ChatCompletionsActionModel.openRouterModel(
                    id = ActionPreset.TERRA.id,
                    apiKey = apiKey,
                )
                FallbackActionModel(primary, fallback)
            }
            is ActionChoice.Model -> {
                ChatCompletionsActionModel.openRouterModel(
                    id = choice.id,
                    apiKey = apiKey,
                    routing = catalog.routing.value,
                    effort = catalog.effort(choice),
                    providerTag = catalog.provider(choice),
                )
            }
        }
    }

    private fun buildSpeechRecognizer(choice: VoiceChoice, openRouterKey: String): SpeechRecognizing? {
        val sonioxKey = secretStore.get(SecretStore.Name.SONIOX)
        return when (choice) {
            VoiceChoice.Automatic -> {
                if (!sonioxKey.isNullOrBlank()) {
                    SonioxSpeechRecognizer(sonioxKey)
                } else {
                    AndroidSpeechRecognizer(appContext) { lvl -> _uiState.update { it.copy(level = lvl) } }
                }
            }
            VoiceChoice.Soniox -> sonioxKey?.takeIf { it.isNotBlank() }?.let { SonioxSpeechRecognizer(it) }
            VoiceChoice.AndroidSpeech ->
                AndroidSpeechRecognizer(appContext) { lvl -> _uiState.update { it.copy(level = lvl) } }
            is VoiceChoice.OpenRouter -> OpenRouterSpeechRecognizer(openRouterKey, choice.model, viewModelScope)
        }
    }

    private fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    override fun onCleared() {
        StardiveSessionService.onStopRequested = null
        micCapture?.stop()
        StardiveSessionService.stop(appContext)
        super.onCleared()
    }

    companion object {
        private const val PREFS_NAME = "stardive_prefs"
        private const val KEY_ACTION_CHOICE = "action_choice"
        private const val KEY_VOICE_CHOICE = "voice_choice"
        private const val KEY_SKIP_COUNTDOWNS = "skip_countdowns"
    }
}
