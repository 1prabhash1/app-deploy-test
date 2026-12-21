package com.example.speech

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

/** Captures 16 kHz mono PCM16 audio and emits normalized RMS levels (0..1). */
class MicCapture(
    private val sampleRate: Int = 16_000,
    private val onPcm: (ByteArray) -> Unit,
    private val onLevel: (Float) -> Unit,
) {
    private var recorder: AudioRecord? = null
    private var captureJob: Job? = null

    @SuppressLint("MissingPermission")
    fun start(scope: CoroutineScope): Boolean {
        if (captureJob?.isActive == true) return true
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuf <= 0) return false
        val bufferSize = maxOf(minBuf * 2, 4096)

        val audioRecord = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize,
            )
        }.getOrNull() ?: return false

        if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
            audioRecord.release()
            return false
        }

        recorder = audioRecord
        audioRecord.startRecording()

        captureJob = scope.launch(Dispatchers.IO) {
            val chunk = ByteArray(3200) // ~100ms at 16kHz PCM16
            while (isActive) {
                val read = audioRecord.read(chunk, 0, chunk.size)
                if (read > 0) {
                    val data = if (read == chunk.size) chunk.copyOf() else chunk.copyOf(read)
                    onLevel(computeRmsLevel(data))
                    onPcm(data)
                }
            }
        }
        return true
    }

    fun stop() {
        captureJob?.cancel()
        captureJob = null
        recorder?.let {
            runCatching { it.stop() }
            runCatching { it.release() }
        }
        recorder = null
        onLevel(0f)
    }

    private fun computeRmsLevel(pcm16: ByteArray): Float {
        if (pcm16.size < 2) return 0f
        val shorts = ByteBuffer.wrap(pcm16).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        var sumSq = 0.0
        val count = shorts.remaining()
        while (shorts.hasRemaining()) {
            val sample = shorts.get() / 32768.0
            sumSq += sample * sample
        }
        val rms = sqrt(sumSq / count.coerceAtLeast(1))
        return (rms * 4.5).toFloat().coerceIn(0f, 1f)
    }
}
