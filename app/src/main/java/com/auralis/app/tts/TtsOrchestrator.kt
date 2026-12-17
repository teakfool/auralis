package com.auralis.app.tts

import com.auralis.app.model.NarrationChunk
import com.auralis.app.model.TtsEngineType
import com.auralis.app.model.UserPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Coordinates multi-engine narration routing, persistent WAV caching, automatic fallback to
 * offline TTS when cloud keys are absent or offline, and background N+1 chunk prefetching.
 */
class TtsOrchestrator(
    private val engines: Map<TtsEngineType, TtsEngine>,
    private val cache: AudioChunkCache,
    private val fallbackEngineType: TtsEngineType = TtsEngineType.ANDROID_SYSTEM_TTS
) {
    private var prefetchJob: Job? = null

    suspend fun getOrSynthesizeChunk(
        chunk: NarrationChunk,
        prefs: UserPreferences,
        overrideVoiceId: String? = null
    ): SynthesisResult {
        val voiceId = overrideVoiceId?.takeIf { it.isNotBlank() } ?: prefs.activeVoiceIdForEngine
        val requestedEngine = engines[prefs.engineType] ?: engines[fallbackEngineType]
            ?: return SynthesisResult.Error("No TTS engine registered.", false)

        val effectiveEngine = if (requestedEngine.isConfigured(prefs.geminiApiKey)) {
            requestedEngine
        } else {
            engines[fallbackEngineType] ?: requestedEngine
        }

        val stylePrompt = prefs.effectiveStylePrompt
        val cacheKey = cache.cacheKey(
            engineId = effectiveEngine.engineType.id,
            voiceId = voiceId,
            stylePrompt = stylePrompt,
            chunkId = chunk.id,
            text = chunk.text
        )

        cache.getIfValid(cacheKey)?.let { cachedFile ->
            return SynthesisResult.AudioFileReady(
                file = cachedFile,
                fromCache = true,
                engineUsed = effectiveEngine.engineType
            )
        }

        val request = SynthesisRequest(
            bookId = chunk.bookId,
            chunkId = chunk.id,
            text = chunk.text,
            voiceId = voiceId,
            stylePrompt = stylePrompt,
            speechRate = prefs.playbackSpeed,
            pitch = prefs.voicePitch,
            apiKey = prefs.geminiApiKey
        )

        val destFile = cache.resolveFile(cacheKey)
        val result = effectiveEngine.synthesizeToFile(request, destFile)

        if (result is SynthesisResult.AudioFileReady) {
            cache.enforceLimit(prefs.maxAudioCacheMb.toLong() * 1024L * 1024L)
            return result
        }

        // Seamless resilience: if a cloud engine fails (e.g. airplane mode / quota),
        // fall back cleanly to offline TTS so the listener's story isn't interrupted.
        if (result is SynthesisResult.Error &&
            result.recoverableWithOfflineFallback &&
            effectiveEngine.engineType != fallbackEngineType
        ) {
            val fallback = engines[fallbackEngineType]
            if (fallback != null) {
                val fbKey = cache.cacheKey(
                    engineId = fallback.engineType.id,
                    voiceId = voiceId,
                    stylePrompt = stylePrompt,
                    chunkId = chunk.id,
                    text = chunk.text
                )
                cache.getIfValid(fbKey)?.let { cached ->
                    return SynthesisResult.AudioFileReady(cached, true, fallback.engineType)
                }
                return fallback.synthesizeToFile(request, cache.resolveFile(fbKey))
            }
        }

        return result
    }

    /**
     * Synthesizes the upcoming chunk in the background while the listener enjoys the current one,
     * eliminating awkward silence between passages.
     */
    fun prefetchNextChunk(
        scope: CoroutineScope,
        nextChunk: NarrationChunk?,
        prefs: UserPreferences,
        overrideVoiceId: String? = null
    ) {
        if (!prefs.autoPrefetchNextChunk || nextChunk == null) return
        prefetchJob?.cancel()
        prefetchJob = scope.launch(Dispatchers.IO) {
            runCatching { getOrSynthesizeChunk(nextChunk, prefs, overrideVoiceId) }
        }
    }

    fun cancelPrefetch() {
        prefetchJob?.cancel()
        prefetchJob = null
    }
}
