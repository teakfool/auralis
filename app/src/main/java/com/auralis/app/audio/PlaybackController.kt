package com.auralis.app.audio

import android.content.Context
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.auralis.app.data.LibraryRepository
import com.auralis.app.model.AmbientSoundscape
import com.auralis.app.model.BookChapter
import com.auralis.app.model.BookItem
import com.auralis.app.model.NarrationChunk
import com.auralis.app.model.TtsEngineType
import com.auralis.app.model.UserPreferences
import com.auralis.app.tts.SynthesisResult
import com.auralis.app.tts.TtsOrchestrator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PlaybackUiState(
    val activeBook: BookItem? = null,
    val chapters: List<BookChapter> = emptyList(),
    val chunks: List<NarrationChunk> = emptyList(),
    val currentChunkIndex: Int = 0,
    val currentPositionMs: Long = 0L,
    val currentDurationMs: Long = 0L,
    val isPlaying: Boolean = false,
    val isSynthesizing: Boolean = false,
    val activeEngineUsed: TtsEngineType? = null,
    val lastFromCache: Boolean = false,
    val sleepTimerRemainingSec: Int = 0,
    val stopAtEndOfChapter: Boolean = false,
    val statusBanner: String? = null
) {
    val currentChunk: NarrationChunk?
        get() = chunks.getOrNull(currentChunkIndex)

    val currentChapter: BookChapter?
        get() {
            val chIdx = currentChunk?.chapterIndex ?: return chapters.firstOrNull()
            return chapters.firstOrNull { it.index == chIdx }
        }

    val bookProgressFraction: Float
        get() {
            if (chunks.isEmpty()) return 0f
            val chunkFrac = if (currentDurationMs > 0L) {
                (currentPositionMs.toFloat() / currentDurationMs.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
            return ((currentChunkIndex + chunkFrac) / chunks.size.toFloat()).coerceIn(0f, 1f)
        }
}

/**
 * Pure state-transition helper for skip/chapter math, easily verified by unit tests.
 */
object PlaybackQueueMath {
    fun nextChunkIndex(currentIndex: Int, totalChunks: Int): Int? {
        if (totalChunks <= 0) return null
        val next = currentIndex + 1
        return if (next < totalChunks) next else null
    }

    fun previousChunkIndex(currentIndex: Int, positionMs: Long): Int {
        // If > 3 seconds into the passage, restart the current passage; otherwise step back
        return if (positionMs > 3000L || currentIndex <= 0) currentIndex else currentIndex - 1
    }

    fun clampedSeekPositionMs(currentMs: Long, deltaSec: Int, durationMs: Long): Long {
        val target = currentMs + (deltaSec * 1000L)
        return target.coerceIn(0L, durationMs.coerceAtLeast(0L))
    }

    fun computeFadeVolume(remainingSec: Int, fadeWindowSec: Int = 10): Float {
        if (remainingSec <= 0) return 0f
        if (remainingSec >= fadeWindowSec) return 1f
        return (remainingSec.toFloat() / fadeWindowSec.toFloat()).coerceIn(0.05f, 1f)
    }
}

/**
 * Coordinates ExoPlayer audiobook playback, AI TTS chunk synthesis, prefetching,
 * sleep timers with gentle fade-out, ambient soundscapes, and Room position persistence.
 */
class PlaybackController(
    context: Context,
    private val scope: CoroutineScope,
    private val libraryRepository: LibraryRepository,
    private val ttsOrchestrator: TtsOrchestrator,
    private val preferencesProvider: () -> UserPreferences
) {
    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    private val ambientMixer = AmbientAudioMixer(scope)
    private var positionTrackerJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var loadChunkJob: Job? = null

    private val player: ExoPlayer = ExoPlayer.Builder(context.applicationContext)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                .build(),
            true
        )
        .setHandleAudioBecomingNoisy(true)
        .build()

    init {
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.update { it.copy(isPlaying = isPlaying) }
                val prefs = preferencesProvider()
                if (isPlaying) {
                    startPositionTracker()
                    if (prefs.ambientSoundscape != AmbientSoundscape.NONE) {
                        ambientMixer.start(prefs.ambientSoundscape, prefs.ambientVolume)
                    }
                } else {
                    ambientMixer.stop()
                    persistCurrentPosition()
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    handleChunkEnded()
                }
            }
        })
    }

    val bufferState = ttsOrchestrator.bufferState

    fun openAndPlayBook(book: BookItem, startFromSaved: Boolean = true) {
        scope.launch {
            ttsOrchestrator.resetBufferTracking()
            val chapters = libraryRepository.getChapters(book.id)
            val chunks = libraryRepository.getChunks(book.id)
            if (chunks.isEmpty()) {
                _state.update { it.copy(statusBanner = "This book has no readable text passages.") }
                return@launch
            }

            val startChunk = if (startFromSaved) {
                book.currentChunkIndex.coerceIn(0, chunks.lastIndex)
            } else {
                0
            }
            val startPos = if (startFromSaved) book.currentPositionMs.coerceAtLeast(0L) else 0L

            _state.update {
                it.copy(
                    activeBook = book,
                    chapters = chapters,
                    chunks = chunks,
                    currentChunkIndex = startChunk,
                    currentPositionMs = startPos,
                    statusBanner = null
                )
            }
            playChunk(startChunk, seekMs = startPos, autoPlay = true)
        }
    }

    fun prebufferChapter(chapterIndex: Int) {
        val current = _state.value
        val book = current.activeBook ?: return
        val chapter = current.chapters.firstOrNull { it.index == chapterIndex } ?: return
        val chapterChunks = current.chunks.filter { it.chapterIndex == chapterIndex }
        ttsOrchestrator.prebufferChapter(
            scope = scope,
            chapterTitle = chapter.title,
            chapterChunks = chapterChunks,
            prefs = preferencesProvider(),
            overrideVoiceId = book.preferredVoiceId
        )
    }

    fun togglePlayPause() {
        val current = _state.value
        if (current.activeBook == null) return
        if (current.isSynthesizing) return

        if (player.isPlaying) {
            player.pause()
        } else if (player.mediaItemCount > 0 && player.playbackState != Player.STATE_ENDED) {
            applyCurrentAudioParams()
            player.play()
        } else {
            playChunk(current.currentChunkIndex, seekMs = current.currentPositionMs, autoPlay = true)
        }
    }

    fun seekToChapter(chapterIndex: Int) {
        val targetChapter = _state.value.chapters.firstOrNull { it.index == chapterIndex } ?: return
        playChunk(targetChapter.startChunkIndex, seekMs = 0L, autoPlay = true)
    }

    fun seekToChunk(chunkIndex: Int, positionMs: Long = 0L) {
        val chunks = _state.value.chunks
        if (chunks.isEmpty()) return
        val clamped = chunkIndex.coerceIn(0, chunks.lastIndex)
        playChunk(clamped, seekMs = positionMs, autoPlay = true)
    }

    fun skipForward(seconds: Int = preferencesProvider().skipForwardSec) {
        val duration = player.duration.coerceAtLeast(0L)
        if (duration <= 0L) return
        val nextPos = PlaybackQueueMath.clampedSeekPositionMs(player.currentPosition, seconds, duration)
        if (nextPos >= duration - 250L) {
            PlaybackQueueMath.nextChunkIndex(_state.value.currentChunkIndex, _state.value.chunks.size)
                ?.let { playChunk(it, 0L, autoPlay = true) }
        } else {
            player.seekTo(nextPos)
            _state.update { it.copy(currentPositionMs = nextPos) }
        }
    }

    fun skipBackward(seconds: Int = preferencesProvider().skipBackwardSec) {
        val pos = player.currentPosition
        if (pos < seconds * 1000L && _state.value.currentChunkIndex > 0) {
            val prev = PlaybackQueueMath.previousChunkIndex(_state.value.currentChunkIndex, pos)
            playChunk(prev, 0L, autoPlay = true)
        } else {
            val target = PlaybackQueueMath.clampedSeekPositionMs(pos, -seconds, player.duration.coerceAtLeast(0L))
            player.seekTo(target)
            _state.update { it.copy(currentPositionMs = target) }
        }
    }

    fun nextPassage() {
        val next = PlaybackQueueMath.nextChunkIndex(_state.value.currentChunkIndex, _state.value.chunks.size)
        if (next != null) {
            playChunk(next, 0L, autoPlay = true)
        }
    }

    fun previousPassage() {
        val prev = PlaybackQueueMath.previousChunkIndex(_state.value.currentChunkIndex, player.currentPosition)
        playChunk(prev, 0L, autoPlay = true)
    }

    fun seekWithinCurrentChunk(fraction: Float) {
        val duration = player.duration.coerceAtLeast(0L)
        if (duration <= 0L) return
        val target = (duration * fraction.coerceIn(0f, 1f)).toLong()
        player.seekTo(target)
        _state.update { it.copy(currentPositionMs = target) }
    }

    fun applySpeedAndPitch(speed: Float, pitch: Float) {
        val params = PlaybackParameters(speed.coerceIn(0.5f, 3.0f), pitch.coerceIn(0.7f, 1.4f))
        player.playbackParameters = params
    }

    fun updateAmbient(soundscape: AmbientSoundscape, volume: Float) {
        if (player.isPlaying && soundscape != AmbientSoundscape.NONE) {
            ambientMixer.start(soundscape, volume)
        } else {
            ambientMixer.stop()
        }
    }

    fun updateAmbientVolume(volume: Float) {
        ambientMixer.setVolume(volume)
    }

    /**
     * Configures sleep timer: `minutes > 0` starts a live countdown with optional gentle fade-out;
     * `minutes == -1` stops gracefully at the end of the current chapter; `0` turns it off.
     */
    fun setSleepTimer(minutes: Int) {
        sleepTimerJob?.cancel()
        player.volume = 1f

        when {
            minutes == 0 -> {
                _state.update { it.copy(sleepTimerRemainingSec = 0, stopAtEndOfChapter = false) }
            }
            minutes < 0 -> {
                _state.update { it.copy(sleepTimerRemainingSec = 0, stopAtEndOfChapter = true) }
            }
            else -> {
                val totalSeconds = minutes * 60
                _state.update { it.copy(sleepTimerRemainingSec = totalSeconds, stopAtEndOfChapter = false) }
                sleepTimerJob = scope.launch {
                    var remaining = totalSeconds
                    while (isActive && remaining > 0) {
                        delay(1_000L)
                        if (player.isPlaying) {
                            remaining -= 1
                            _state.update { it.copy(sleepTimerRemainingSec = remaining) }
                            if (preferencesProvider().sleepFadeOutEnabled && remaining <= 10) {
                                player.volume = PlaybackQueueMath.computeFadeVolume(remaining)
                            }
                        }
                    }
                    if (isActive) {
                        player.pause()
                        player.volume = 1f
                        _state.update {
                            it.copy(
                                sleepTimerRemainingSec = 0,
                                statusBanner = "Sleep timer gently paused playback. Rest well!"
                            )
                        }
                    }
                }
            }
        }
    }

    fun clearStatusBanner() {
        _state.update { it.copy(statusBanner = null) }
    }

    private fun playChunk(chunkIndex: Int, seekMs: Long, autoPlay: Boolean) {
        val current = _state.value
        val chunk = current.chunks.getOrNull(chunkIndex) ?: return
        val book = current.activeBook ?: return

        loadChunkJob?.cancel()
        loadChunkJob = scope.launch {
            _state.update {
                it.copy(
                    currentChunkIndex = chunkIndex,
                    currentPositionMs = seekMs,
                    isSynthesizing = true,
                    statusBanner = null
                )
            }

            val prefs = preferencesProvider()
            val result = ttsOrchestrator.getOrSynthesizeChunk(
                chunk = chunk,
                prefs = prefs,
                overrideVoiceId = book.preferredVoiceId
            )

            when (result) {
                is SynthesisResult.AudioFileReady -> {
                    _state.update {
                        it.copy(
                            isSynthesizing = false,
                            activeEngineUsed = result.engineUsed,
                            lastFromCache = result.fromCache
                        )
                    }
                    player.setMediaItem(MediaItem.fromUri(Uri.fromFile(result.file)))
                    applyCurrentAudioParams()
                    player.prepare()
                    if (seekMs > 0L) player.seekTo(seekMs)
                    if (autoPlay) player.play()

                    // Audible-like Background Generation Queue: pre-buffer chunks i+1, i+2, i+3
                    ttsOrchestrator.bufferAhead(
                        scope = scope,
                        allChunks = current.chunks,
                        currentIndex = chunkIndex,
                        prefs = prefs,
                        overrideVoiceId = book.preferredVoiceId
                    )
                    persistCurrentPosition()
                }
                is SynthesisResult.Error -> {
                    _state.update {
                        it.copy(
                            isSynthesizing = false,
                            isPlaying = false,
                            statusBanner = result.message
                        )
                    }
                }
            }
        }
    }

    private fun handleChunkEnded() {
        val current = _state.value
        val currentChunk = current.currentChunk ?: return
        val nextIdx = PlaybackQueueMath.nextChunkIndex(current.currentChunkIndex, current.chunks.size)

        if (nextIdx == null) {
            ambientMixer.stop()
            _state.update {
                it.copy(
                    isPlaying = false,
                    statusBanner = "Finished '${current.activeBook?.title}'! Hope you feel refreshed."
                )
            }
            persistCurrentPosition()
            return
        }

        val nextChunk = current.chunks[nextIdx]
        if (current.stopAtEndOfChapter && nextChunk.chapterIndex != currentChunk.chapterIndex) {
            ambientMixer.stop()
            _state.update {
                it.copy(
                    isPlaying = false,
                    stopAtEndOfChapter = false,
                    currentChunkIndex = nextIdx,
                    currentPositionMs = 0L,
                    statusBanner = "Paused at the end of chapter as requested."
                )
            }
            persistCurrentPosition()
            return
        }

        scope.launch {
            val pauseMs = preferencesProvider().paragraphPauseMs.toLong()
            if (pauseMs > 0L) delay(pauseMs)
            playChunk(nextIdx, 0L, autoPlay = true)
        }
    }

    private fun applyCurrentAudioParams() {
        val prefs = preferencesProvider()
        val bookSpeed = _state.value.activeBook?.preferredSpeed ?: prefs.playbackSpeed
        applySpeedAndPitch(bookSpeed, prefs.voicePitch)
    }

    private fun startPositionTracker() {
        positionTrackerJob?.cancel()
        positionTrackerJob = scope.launch(Dispatchers.Main) {
            var tick = 0
            while (isActive && player.isPlaying) {
                _state.update {
                    it.copy(
                        currentPositionMs = player.currentPosition.coerceAtLeast(0L),
                        currentDurationMs = player.duration.coerceAtLeast(0L)
                    )
                }
                tick++
                if (tick % 6 == 0) { // Persist exact millisecond offset every 3 seconds
                    persistCurrentPosition()
                }
                delay(500L)
            }
        }
    }

    private fun persistCurrentPosition() {
        val current = _state.value
        val book = current.activeBook ?: return
        val activeChunk = current.currentChunk
        val chapterIdx = activeChunk?.chapterIndex ?: 0
        val pageIdx = activeChunk?.pageIndex ?: 0
        scope.launch(Dispatchers.IO) {
            libraryRepository.updatePlaybackProgress(
                bookId = book.id,
                pageIndex = pageIdx,
                chapterIndex = chapterIdx,
                chunkIndex = current.currentChunkIndex,
                positionMs = current.currentPositionMs,
                totalChunks = current.chunks.size
            )
        }
    }

    fun release() {
        positionTrackerJob?.cancel()
        sleepTimerJob?.cancel()
        loadChunkJob?.cancel()
        ttsOrchestrator.cancelPrefetch()
        ambientMixer.stop()
        player.release()
    }
}
