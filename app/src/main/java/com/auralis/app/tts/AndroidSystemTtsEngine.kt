package com.auralis.app.tts

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.auralis.app.model.TtsEngineType
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.util.Locale
import java.util.UUID

/**
 * Zero-configuration, 100% offline TTS engine powered by Android's built-in TextToSpeech.
 * Synthesizes passages straight to WAV files so ExoPlayer handles speed (0.5x-3.0x),
 * seeking, Bluetooth controls, and sleep timer fade-out uniformly across all engines.
 */
class AndroidSystemTtsEngine(
    private val context: Context
) : TtsEngine {

    override val engineType: TtsEngineType = TtsEngineType.ANDROID_SYSTEM_TTS

    private val mutex = Mutex()
    private var tts: TextToSpeech? = null
    private var initialized = false

    override fun isConfigured(apiKey: String): Boolean = true

    private suspend fun ensureInitialized(): TextToSpeech? = mutex.withLock {
        if (initialized && tts != null) return tts

        val ready = CompletableDeferred<Boolean>()
        val instance = TextToSpeech(context.applicationContext) { status ->
            ready.complete(status == TextToSpeech.SUCCESS)
        }
        val ok = runCatching { withTimeout(8_000L) { ready.await() } }.getOrDefault(false)
        if (ok) {
            instance.language = Locale.getDefault()
            tts = instance
            initialized = true
            instance
        } else {
            runCatching { instance.shutdown() }
            null
        }
    }

    override suspend fun synthesizeToFile(
        request: SynthesisRequest,
        destinationFile: File
    ): SynthesisResult = withContext(Dispatchers.IO) {
        val engine = ensureInitialized()
            ?: return@withContext SynthesisResult.Error(
                message = "Android offline speech engine is unavailable on this device.",
                recoverableWithOfflineFallback = false
            )

        mutex.withLock {
            try {
                destinationFile.parentFile?.mkdirs()
                val utteranceId = "auralis_${UUID.randomUUID()}"
                val completion = CompletableDeferred<Boolean>()

                engine.setPitch(request.pitch.coerceIn(0.6f, 1.5f))
                engine.setSpeechRate(1.0f) // Playback speed is adjusted cleanly by ExoPlayer!

                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) = Unit
                    override fun onDone(id: String?) {
                        if (id == utteranceId) completion.complete(true)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(id: String?) {
                        if (id == utteranceId) completion.complete(false)
                    }

                    override fun onError(id: String?, errorCode: Int) {
                        if (id == utteranceId) completion.complete(false)
                    }
                })

                val params = Bundle()
                val status = engine.synthesizeToFile(request.text, params, destinationFile, utteranceId)
                if (status != TextToSpeech.SUCCESS) {
                    return@withLock SynthesisResult.Error(
                        message = "Offline TTS failed to queue passage synthesis.",
                        recoverableWithOfflineFallback = false
                    )
                }

                val finished = withTimeout(60_000L) { completion.await() }
                if (finished && destinationFile.exists() && destinationFile.length() > 44L) {
                    SynthesisResult.AudioFileReady(
                        file = destinationFile,
                        fromCache = false,
                        engineUsed = engineType,
                        mimeType = "audio/wav"
                    )
                } else {
                    SynthesisResult.Error(
                        message = "Offline TTS did not produce audio output.",
                        recoverableWithOfflineFallback = false
                    )
                }
            } catch (e: Exception) {
                SynthesisResult.Error(
                    message = "Offline TTS error: ${e.localizedMessage ?: "Unknown error"}",
                    recoverableWithOfflineFallback = false
                )
            }
        }
    }

    fun shutdown() {
        runCatching { tts?.shutdown() }
        tts = null
        initialized = false
    }
}
