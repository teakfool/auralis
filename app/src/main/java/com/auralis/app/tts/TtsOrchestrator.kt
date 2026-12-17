package com.auralis.app.tts

import com.auralis.app.model.NarrationChunk
import com.auralis.app.model.TtsEngineType
import com.auralis.app.model.UserPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Live telemetry of the Audible-style lookahead background synthesis queue.
 */
data class BufferQueueState(
    val bufferedChunkIndices: Set<Int> = emptySet(),
    val currentlyBufferingChunkIndex: Int? = null,
    val prebufferingChapterTitle: String? = null,
    val chapterProgressDone: Int = 0,
    val chapterProgressTotal: Int = 0
)

/**
 * Coordinates multi-engine narration routing, per-book WAV caching (`audiobooks/{bookId}/`),
 * automatic offline fallback, and a multi-chunk background buffer queue that continuously
 * pre-generates `chunk[i + 1]`, `chunk[i + 2]`, and `chunk[i + 3]` while `chunk[i]` plays.
 */
class TtsOrchestrator(
    private val engines: Map<TtsEngineType, TtsEngine>,
    private val cache: AudioChunkCache,
    private val fallbackEngineType: TtsEngineType = TtsEngineType.ANDROID_SYSTEM_TTS
) {
    private var bufferQueueJob: Job? = null
    private var chapterPrebufferJob: Job? = null

    private val _bufferState = MutableStateFlow(BufferQueueState())
    val bufferState: StateFlow<BufferQueueState> = _bufferState.asStateFlow()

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

        // Instant Resume: check per-book WAV cache first (`audiobooks/{bookId}/{bookId}_chX_kY_hash.wav`)
        cache.getCachedChunkIfValid(
            bookId = chunk.bookId,
            chapterIndex = chunk.chapterIndex,
            chunkIndex = chunk.chunkIndex,
            engineId = effectiveEngine.engineType.id,
            voiceId = voiceId,
            stylePrompt = stylePrompt,
            text = chunk.text
        )?.let { cachedFile ->
            markBuffered(chunk.chunkIndex)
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

        val destFile = cache.resolveChunkFile(
            bookId = chunk.bookId,
            chapterIndex = chunk.chapterIndex,
            chunkIndex = chunk.chunkIndex,
            engineId = effectiveEngine.engineType.id,
            voiceId = voiceId,
            stylePrompt = stylePrompt,
            text = chunk.text
        )

        val result = effectiveEngine.synthesizeToFile(request, destFile)

        if (result is SynthesisResult.AudioFileReady) {
            markBuffered(chunk.chunkIndex)
            cache.enforceLimit(prefs.maxAudioCacheMb.toLong() * 1024L * 1024L)
            return result
        }

        // Seamless resilience: if a cloud engine fails (airplane mode / quota), fall back cleanly offline
        if (result is SynthesisResult.Error &&
            result.recoverableWithOfflineFallback &&
            effectiveEngine.engineType != fallbackEngineType
        ) {
            val fallback = engines[fallbackEngineType]
            if (fallback != null) {
                cache.getCachedChunkIfValid(
                    bookId = chunk.bookId,
                    chapterIndex = chunk.chapterIndex,
                    chunkIndex = chunk.chunkIndex,
                    engineId = fallback.engineType.id,
                    voiceId = voiceId,
                    stylePrompt = stylePrompt,
                    text = chunk.text
                )?.let { cached ->
                    markBuffered(chunk.chunkIndex)
                    return SynthesisResult.AudioFileReady(cached, true, fallback.engineType)
                }

                val fbDest = cache.resolveChunkFile(
                    bookId = chunk.bookId,
                    chapterIndex = chunk.chapterIndex,
                    chunkIndex = chunk.chunkIndex,
                    engineId = fallback.engineType.id,
                    voiceId = voiceId,
                    stylePrompt = stylePrompt,
                    text = chunk.text
                )
                val fbResult = fallback.synthesizeToFile(request, fbDest)
                if (fbResult is SynthesisResult.AudioFileReady) {
                    markBuffered(chunk.chunkIndex)
                }
                return fbResult
            }
        }

        return result
    }

    /**
     * Audible-like Background Generation Queue:
     * While `chunk[currentIndex]` plays, sequentially pre-generates `chunk[i + 1]`,
     * `chunk[i + 2]`, and `chunk[i + 3]` into `audiobooks/{bookId}/` so paragraph transitions
     * have zero stutter or awkward silence.
     */
    fun bufferAhead(
        scope: CoroutineScope,
        allChunks: List<NarrationChunk>,
        currentIndex: Int,
        prefs: UserPreferences,
        overrideVoiceId: String? = null,
        lookAheadCount: Int = DEFAULT_LOOKAHEAD_CHUNKS
    ) {
        if (!prefs.autoPrefetchNextChunk || allChunks.isEmpty()) return
        bufferQueueJob?.cancel()

        val upcoming = (1..lookAheadCount)
            .mapNotNull { offset -> allChunks.getOrNull(currentIndex + offset) }
        if (upcoming.isEmpty()) return

        bufferQueueJob = scope.launch(Dispatchers.IO) {
            for (nextChunk in upcoming) {
                if (!isActive) break
                _bufferState.update { it.copy(currentlyBufferingChunkIndex = nextChunk.chunkIndex) }
                runCatching { getOrSynthesizeChunk(nextChunk, prefs, overrideVoiceId) }
            }
            _bufferState.update { it.copy(currentlyBufferingChunkIndex = null) }
        }
    }

    /**
     * Pre-renders an entire chapter into `audiobooks/{bookId}/` in the background so users
     * can listen offline on flights or commutes with zero latency.
     */
    fun prebufferChapter(
        scope: CoroutineScope,
        chapterTitle: String,
        chapterChunks: List<NarrationChunk>,
        prefs: UserPreferences,
        overrideVoiceId: String? = null
    ) {
        if (chapterChunks.isEmpty()) return
        chapterPrebufferJob?.cancel()
        chapterPrebufferJob = scope.launch(Dispatchers.IO) {
            _bufferState.update {
                it.copy(
                    prebufferingChapterTitle = chapterTitle,
                    chapterProgressDone = 0,
                    chapterProgressTotal = chapterChunks.size
                )
            }
            chapterChunks.forEachIndexed { idx, chunk ->
                if (!isActive) return@launch
                _bufferState.update { it.copy(currentlyBufferingChunkIndex = chunk.chunkIndex) }
                runCatching { getOrSynthesizeChunk(chunk, prefs, overrideVoiceId) }
                _bufferState.update { it.copy(chapterProgressDone = idx + 1) }
            }
            _bufferState.update {
                it.copy(
                    currentlyBufferingChunkIndex = null,
                    prebufferingChapterTitle = null,
                    chapterProgressDone = 0,
                    chapterProgressTotal = 0
                )
            }
        }
    }

    fun resetBufferTracking() {
        cancelPrefetch()
        _bufferState.value = BufferQueueState()
    }

    fun cancelPrefetch() {
        bufferQueueJob?.cancel()
        bufferQueueJob = null
        chapterPrebufferJob?.cancel()
        chapterPrebufferJob = null
        _bufferState.update {
            it.copy(
                currentlyBufferingChunkIndex = null,
                prebufferingChapterTitle = null
            )
        }
    }

    private fun markBuffered(chunkIndex: Int) {
        _bufferState.update { it.copy(bufferedChunkIndices = it.bufferedChunkIndices + chunkIndex) }
    }

    companion object {
        const val DEFAULT_LOOKAHEAD_CHUNKS = 3
    }
}
