package com.example.speech

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Base64
import com.example.core.actionmodels.OpenRouterSpeechModel
import com.example.core.protocol.SpeechEvent
import com.example.core.protocol.SpeechRecognizing
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString.Companion.toByteString
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.sqrt

/** Android built-in speech recognizer (replaces Apple Speech). */
class AndroidSpeechRecognizer(
    private val context: Context,
    private val onLevel: (Float) -> Unit,
) : SpeechRecognizing {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val _events = MutableSharedFlow<SpeechEvent>(extraBufferCapacity = 32, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val events: Flow<SpeechEvent> = _events.asSharedFlow()

    private var recognizer: SpeechRecognizer? = null
    @Volatile private var running = false

    override suspend fun start(sampleRate: Int) {
        running = true
        mainHandler.post { createAndStart() }
    }

    override fun append(pcm16: ByteArray) {
        // Android SpeechRecognizer uses the microphone directly.
    }

    override suspend fun stop() {
        running = false
        mainHandler.post {
            runCatching { recognizer?.stopListening() }
            runCatching { recognizer?.cancel() }
            runCatching { recognizer?.destroy() }
            recognizer = null
            onLevel(0f)
        }
    }

    private fun createAndStart() {
        if (!running) return
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            _events.tryEmit(SpeechEvent.Failed("Speech recognition is unavailable on this device."))
            running = false
            return
        }
        runCatching { recognizer?.destroy() }
        val sr = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = sr
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) {
                val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                onLevel(normalized)
            }
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() { onLevel(0f) }

            override fun onError(error: Int) {
                if (!running) return
                when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH,
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                        mainHandler.postDelayed({ if (running) startListening(sr) }, 220L)
                    }
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                        _events.tryEmit(SpeechEvent.Failed("Microphone permission is required."))
                        running = false
                    }
                    else -> {
                        mainHandler.postDelayed({ if (running) startListening(sr) }, 500L)
                    }
                }
            }

            override fun onResults(results: Bundle?) {
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()
                if (!text.isNullOrEmpty()) _events.tryEmit(SpeechEvent.Utterance(text))
                if (running) mainHandler.postDelayed({ startListening(sr) }, 120L)
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()
                if (!text.isNullOrEmpty()) _events.tryEmit(SpeechEvent.Partial(text))
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        startListening(sr)
    }

    private fun startListening(sr: SpeechRecognizer) {
        if (!running) return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 900L)
        }
        runCatching { sr.startListening(intent) }
    }
}

/** Streams 16kHz PCM16 audio to Soniox Realtime WebSocket API. */
class SonioxSpeechRecognizer(
    private val apiKey: String,
) : SpeechRecognizing {
    private val client = OkHttpClient.Builder().readTimeout(0, TimeUnit.MILLISECONDS).build()
    private val _events = MutableSharedFlow<SpeechEvent>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val events: Flow<SpeechEvent> = _events.asSharedFlow()

    private var socket: WebSocket? = null
    private val finalBuffer = StringBuilder()

    override suspend fun start(sampleRate: Int) {
        finalBuffer.clear()
        val request = Request.Builder()
            .url("wss://stt-rt.soniox.com/transcribe-websocket")
            .build()

        socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                val config = JSONObject()
                    .put("api_key", apiKey)
                    .put("model", "stt-rt-preview")
                    .put("audio_format", "pcm_s16le")
                    .put("sample_rate", sampleRate)
                    .put("num_channels", 1)
                    .put("enable_endpoint_detection", true)
                webSocket.send(config.toString())
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleServerMessage(text)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val code = response?.code
                val msg = if (code == 401 || code == 403) {
                    "Soniox rejected your API key (HTTP $code)."
                } else {
                    "Soniox disconnected: ${t.localizedMessage ?: "network error"}"
                }
                _events.tryEmit(SpeechEvent.Failed(msg))
            }
        })
    }

    override fun append(pcm16: ByteArray) {
        socket?.send(pcm16.toByteString(0, pcm16.size))
    }

    override suspend fun stop() {
        socket?.let {
            runCatching { it.send("") }
            runCatching { it.close(1000, "done") }
        }
        socket = null
    }

    private fun handleServerMessage(text: String) {
        val json = runCatching { JSONObject(text) }.getOrNull() ?: return
        if (json.has("error_code")) {
            val msg = json.optString("error_message", "Soniox error ${json.optInt("error_code")}")
            _events.tryEmit(SpeechEvent.Failed(msg))
            return
        }
        val tokens = json.optJSONArray("tokens") ?: return
        val nonFinal = StringBuilder()
        var sawEnd = false
        for (i in 0 until tokens.length()) {
            val tok = tokens.optJSONObject(i) ?: continue
            val piece = tok.optString("text", "")
            val isFinal = tok.optBoolean("is_final", false)
            if (piece == "<end>" || piece == "<fin>") {
                sawEnd = true
                continue
            }
            if (isFinal) finalBuffer.append(piece) else nonFinal.append(piece)
        }
        val combined = (finalBuffer.toString() + nonFinal.toString()).trim()
        if (sawEnd) {
            val utterance = finalBuffer.toString().trim().ifEmpty { combined }
            finalBuffer.clear()
            if (utterance.isNotEmpty()) _events.tryEmit(SpeechEvent.Utterance(utterance))
        } else if (combined.isNotEmpty()) {
            _events.tryEmit(SpeechEvent.Partial(combined))
        }
    }
}

/**
 * Supports both OpenRouter Live Realtime WebSocket STT and After-a-Pause WAV transcription.
 */
class OpenRouterSpeechRecognizer(
    private val apiKey: String,
    private val model: OpenRouterSpeechModel,
    private val scope: CoroutineScope,
) : SpeechRecognizing {
    private val client = OkHttpClient.Builder().readTimeout(15, TimeUnit.SECONDS).build()
    private val _events = MutableSharedFlow<SpeechEvent>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val events: Flow<SpeechEvent> = _events.asSharedFlow()

    private var socket: WebSocket? = null
    private val pcmBuffer = ByteArrayOutputStream()
    private var speechActive = false
    private var silenceChunks = 0
    private var totalSpeechMs = 0L
    private var transcribeJob: Job? = null

    override suspend fun start(sampleRate: Int) {
        pcmBuffer.reset()
        speechActive = false
        silenceChunks = 0
        totalSpeechMs = 0L

        if (model.isLive) {
            val url = "wss://openrouter.ai/api/alpha/realtime?model=${model.id}&audio_format=pcm_16000&commit_strategy=vad&vad_silence_threshold_secs=0.5"
            val req = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $apiKey")
                .build()
            socket = client.newWebSocket(req, object : WebSocketListener() {
                override fun onMessage(webSocket: WebSocket, text: String) {
                    val json = runCatching { JSONObject(text) }.getOrNull() ?: return
                    val type = json.optString("message_type")
                    val content = json.optString("text").trim()
                    if (type.endsWith("error") || json.optString("error").isNotEmpty()) {
                        _events.tryEmit(SpeechEvent.Failed("OpenRouter speech error: ${json.optString("error").ifEmpty { type }}"))
                        return
                    }
                    if (content.isNotEmpty()) {
                        when (type) {
                            "partial_transcript" -> _events.tryEmit(SpeechEvent.Partial(content))
                            "committed_transcript" -> _events.tryEmit(SpeechEvent.Utterance(content))
                        }
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    val code = response?.code
                    val msg = if (code == 403) {
                        "OpenRouter denied access. Live speech requires Realtime alpha access."
                    } else {
                        "OpenRouter speech disconnected${if (code != null) " (HTTP $code)" else ""}."
                    }
                    _events.tryEmit(SpeechEvent.Failed(msg))
                }
            })
        }
    }

    override fun append(pcm16: ByteArray) {
        if (model.isLive) {
            val payload = JSONObject()
                .put("message_type", "input_audio_chunk")
                .put("audio_base_64", Base64.encodeToString(pcm16, Base64.NO_WRAP))
                .put("sample_rate", 16000)
                .put("commit", false)
            socket?.send(payload.toString())
            return
        }

        // After-a-pause VAD accumulation (30s safety cap).
        val rms = rmsOf(pcm16)
        val chunkMs = (pcm16.size / 32L).coerceAtLeast(1L)
        if (rms > 0.025f) {
            speechActive = true
            silenceChunks = 0
            pcmBuffer.write(pcm16)
            totalSpeechMs += chunkMs
            if (totalSpeechMs > 30_000L) {
                pcmBuffer.reset()
                speechActive = false
                totalSpeechMs = 0L
                _events.tryEmit(SpeechEvent.Failed("No pause detected for 30 seconds. Try a shorter command."))
            }
        } else if (speechActive) {
            pcmBuffer.write(pcm16)
            silenceChunks++
            if (silenceChunks >= 8) { // ~0.8s pause
                val raw = pcmBuffer.toByteArray()
                pcmBuffer.reset()
                speechActive = false
                silenceChunks = 0
                totalSpeechMs = 0L
                transcribeJob = scope.launch(Dispatchers.IO) {
                    transcribeWav(buildWav(raw, 16_000))
                }
            }
        }
    }

    override suspend fun stop() {
        transcribeJob?.cancel()
        socket?.close(1000, "done")
        socket = null
        pcmBuffer.reset()
    }

    private fun transcribeWav(wav: ByteArray) {
        val body = JSONObject()
            .put("model", model.id)
            .put(
                "input_audio",
                JSONObject()
                    .put("format", "wav")
                    .put("data", Base64.encodeToString(wav, Base64.NO_WRAP))
            )
            .toString()
            .toRequestBody("application/json; charset=utf-8".toMediaType())

        val req = Request.Builder()
            .url("https://openrouter.ai/api/v1/audio/transcriptions")
            .header("Authorization", "Bearer $apiKey")
            .post(body)
            .build()

        runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    _events.tryEmit(SpeechEvent.Failed("OpenRouter transcription failed (HTTP ${resp.code})."))
                    return
                }
                val text = JSONObject(resp.body?.string().orEmpty()).optString("text").trim()
                if (text.isNotEmpty()) _events.tryEmit(SpeechEvent.Utterance(text))
            }
        }.onFailure {
            _events.tryEmit(SpeechEvent.Failed("Transcription failed: ${it.localizedMessage ?: "network error"}"))
        }
    }

    private fun rmsOf(pcm16: ByteArray): Float {
        if (pcm16.size < 2) return 0f
        val buf = ByteBuffer.wrap(pcm16).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        var sum = 0.0
        val count = buf.remaining()
        while (buf.hasRemaining()) {
            val s = buf.get() / 32768.0
            sum += s * s
        }
        return sqrt(sum / count.coerceAtLeast(1)).toFloat()
    }

    private fun buildWav(pcm: ByteArray, sampleRate: Int): ByteArray {
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        val byteRate = sampleRate * 2
        header.put("RIFF".toByteArray())
        header.putInt(36 + pcm.size)
        header.put("WAVE".toByteArray())
        header.put("fmt ".toByteArray())
        header.putInt(16)
        header.putShort(1) // PCM
        header.putShort(1) // mono
        header.putInt(sampleRate)
        header.putInt(byteRate)
        header.putShort(2)
        header.putShort(16)
        header.put("data".toByteArray())
        header.putInt(pcm.size)
        return header.array() + pcm
    }
}
