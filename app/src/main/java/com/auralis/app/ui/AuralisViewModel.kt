package com.auralis.app.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.auralis.app.AuralisApplication
import com.auralis.app.audio.PlaybackController
import com.auralis.app.audio.PlaybackUiState
import com.auralis.app.ingest.ImportResult
import com.auralis.app.model.AmbientSoundscape
import com.auralis.app.model.AppThemeMode
import com.auralis.app.model.BookItem
import com.auralis.app.model.BookmarkItem
import com.auralis.app.model.NarrationStylePreset
import com.auralis.app.model.TtsEngineType
import com.auralis.app.model.UserPreferences
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ImportProgressUiState(
    val isImporting: Boolean = false,
    val progress: Float = 0f,
    val message: String = "",
    val lastToast: String? = null
)

data class CacheStatsUiState(
    val totalBytes: Long = 0L,
    val fileCount: Int = 0
)

class AuralisViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as AuralisApplication
    private val libraryRepo = app.libraryRepository
    private val prefsRepo = app.preferencesRepository
    private val importManager = app.importManager
    private val audioCache = app.audioCache
    private val kokoroManager = app.kokoroModelManager

    val kokoroInstalledPacks: StateFlow<Set<String>> = kokoroManager.installedPacks
    val kokoroDownloadState = kokoroManager.downloadState

    val preferences: StateFlow<UserPreferences> = prefsRepo.preferencesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = UserPreferences()
    )

    val books: StateFlow<List<BookItem>> = libraryRepo.allBooks.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    val playbackController = PlaybackController(
        context = application,
        scope = viewModelScope,
        libraryRepository = libraryRepo,
        ttsOrchestrator = app.ttsOrchestrator,
        preferencesProvider = { preferences.value }
    )

    val playbackState: StateFlow<PlaybackUiState> = playbackController.state
    val bufferState = playbackController.bufferState

    @OptIn(ExperimentalCoroutinesApi::class)
    val activeBookBookmarks: StateFlow<List<BookmarkItem>> = playbackState
        .map { it.activeBook?.id }
        .flatMapLatest { id ->
            if (id == null) flowOf(emptyList()) else libraryRepo.observeBookmarks(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _importState = MutableStateFlow(ImportProgressUiState())
    val importState: StateFlow<ImportProgressUiState> = _importState.asStateFlow()

    private val _cacheStats = MutableStateFlow(CacheStatsUiState())
    val cacheStats: StateFlow<CacheStatsUiState> = _cacheStats.asStateFlow()

    init {
        viewModelScope.launch {
            libraryRepo.seedStarterBooksIfEmpty()
            refreshCacheStats()
            preferences.collect { prefs ->
                app.activeKokoroPackId = prefs.selectedKokoroPackId
            }
        }
    }

    fun openAndPlay(book: BookItem, startFromSaved: Boolean = true) {
        playbackController.openAndPlayBook(book, startFromSaved)
        refreshCacheStats()
    }

    fun importSingleDocument(uri: Uri, collectionTag: String = "Personal Library") {
        viewModelScope.launch {
            _importState.value = ImportProgressUiState(
                isImporting = true,
                progress = 0.05f,
                message = "Inspecting document..."
            )
            val result = importManager.importDocumentUri(
                uri = uri,
                configuredMaxMb = preferences.value.maxUploadSizeMb,
                collectionTag = collectionTag,
                onProgress = { pct, msg ->
                    _importState.update { it.copy(progress = pct, message = msg) }
                }
            )
            when (result) {
                is ImportResult.Success -> {
                    libraryRepo.saveImportedBook(result.bundle)
                    _importState.value = ImportProgressUiState(
                        isImporting = false,
                        progress = 1f,
                        lastToast = "Ready to listen: '${result.bundle.book.title}' (${result.bundle.chapters.size} chapters)"
                    )
                }
                is ImportResult.Failure -> {
                    _importState.value = ImportProgressUiState(
                        isImporting = false,
                        progress = 0f,
                        lastToast = result.message
                    )
                }
            }
        }
    }

    fun syncLocalFolder(treeUri: Uri) {
        viewModelScope.launch {
            prefsRepo.update { it.copy(plexSyncFolderUri = treeUri.toString()) }
            _importState.value = ImportProgressUiState(
                isImporting = true,
                progress = 0.1f,
                message = "Scanning local library folder..."
            )
            val existing = libraryRepo.getExistingSourceUris()
            val results = importManager.scanFolderTree(
                treeUri = treeUri,
                existingSourceUris = existing,
                configuredMaxMb = preferences.value.maxUploadSizeMb,
                onFileDiscovered = { fileName ->
                    _importState.update { it.copy(message = "Importing $fileName...") }
                }
            )
            var added = 0
            results.forEach { res ->
                if (res is ImportResult.Success) {
                    libraryRepo.saveImportedBook(res.bundle)
                    added++
                }
            }
            _importState.value = ImportProgressUiState(
                isImporting = false,
                progress = 1f,
                lastToast = if (added > 0) {
                    "Synced $added new book${if (added == 1) "" else "s"} from your local folder!"
                } else {
                    "Your local library folder is already up to date."
                }
            )
        }
    }

    fun dismissToast() {
        _importState.update { it.copy(lastToast = null) }
    }

    fun toggleFavorite(book: BookItem) {
        viewModelScope.launch { libraryRepo.toggleFavorite(book) }
    }

    fun updateBookDetails(bookId: String, title: String, author: String, collection: String) {
        viewModelScope.launch {
            libraryRepo.updateBookMetadata(bookId, title, author)
            libraryRepo.updateCollectionTag(bookId, collection)
        }
    }

    fun deleteBook(bookId: String) {
        viewModelScope.launch {
            libraryRepo.deleteBook(bookId)
            audioCache.deleteBookCache(bookId)
            refreshCacheStats()
        }
    }

    fun addBookmarkForCurrentMoment(note: String) {
        val state = playbackState.value
        val book = state.activeBook ?: return
        val chunk = state.currentChunk ?: return
        viewModelScope.launch {
            libraryRepo.addBookmark(
                bookId = book.id,
                chapterIndex = chunk.chapterIndex,
                chunkIndex = chunk.chunkIndex,
                positionMs = state.currentPositionMs,
                snippet = chunk.text,
                note = note
            )
        }
    }

    fun deleteBookmark(bookmarkId: String) {
        viewModelScope.launch { libraryRepo.deleteBookmark(bookmarkId) }
    }

    fun setTheme(mode: AppThemeMode) {
        viewModelScope.launch { prefsRepo.update { it.copy(themeMode = mode) } }
    }

    fun setEngine(engine: TtsEngineType) {
        viewModelScope.launch { prefsRepo.update { it.copy(engineType = engine) } }
    }

    fun setVoice(voiceId: String) {
        viewModelScope.launch { prefsRepo.update { it.copy(selectedVoiceId = voiceId) } }
    }

    fun setKokoroVoice(kokoroVoiceId: String) {
        viewModelScope.launch { prefsRepo.update { it.copy(selectedKokoroVoiceId = kokoroVoiceId) } }
    }

    fun selectKokoroPack(packId: String) {
        app.activeKokoroPackId = packId
        viewModelScope.launch {
            prefsRepo.update {
                it.copy(
                    selectedKokoroPackId = packId,
                    engineType = TtsEngineType.LOCAL_NEURAL_KOKORO
                )
            }
        }
    }

    fun downloadKokoroPack(pack: com.auralis.app.tts.LocalNeuralVoicePack) {
        viewModelScope.launch {
            val result = kokoroManager.downloadAndInstallPack(pack)
            if (result.isSuccess) {
                app.activeKokoroPackId = pack.id
                prefsRepo.update {
                    it.copy(
                        selectedKokoroPackId = pack.id,
                        engineType = TtsEngineType.LOCAL_NEURAL_KOKORO
                    )
                }
                _importState.update {
                    it.copy(lastToast = "${pack.displayName} is ready! Enjoy 100% offline Kokoro AI narration.")
                }
            }
        }
    }

    fun deleteKokoroPack(packId: String) {
        app.localNeuralEngine.release()
        kokoroManager.deletePack(packId)
    }

    fun setStylePreset(preset: NarrationStylePreset) {
        viewModelScope.launch {
            prefsRepo.update { it.copy(stylePreset = preset, customStyleOverride = "") }
        }
    }

    fun setCustomStyle(styleText: String) {
        viewModelScope.launch { prefsRepo.update { it.copy(customStyleOverride = styleText) } }
    }

    fun setGeminiApiKey(key: String) {
        viewModelScope.launch { prefsRepo.update { it.copy(geminiApiKey = key.trim()) } }
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 3.0f)
        playbackController.applySpeedAndPitch(clamped, preferences.value.voicePitch)
        viewModelScope.launch { prefsRepo.update { it.copy(playbackSpeed = clamped) } }
    }

    fun setVoicePitch(pitch: Float) {
        val clamped = pitch.coerceIn(0.7f, 1.4f)
        playbackController.applySpeedAndPitch(preferences.value.playbackSpeed, clamped)
        viewModelScope.launch { prefsRepo.update { it.copy(voicePitch = clamped) } }
    }

    fun setSkipIntervals(backwardSec: Int, forwardSec: Int) {
        viewModelScope.launch {
            prefsRepo.update { it.copy(skipBackwardSec = backwardSec, skipForwardSec = forwardSec) }
        }
    }

    fun setParagraphPause(ms: Int) {
        viewModelScope.launch { prefsRepo.update { it.copy(paragraphPauseMs = ms) } }
    }

    fun setSleepTimer(minutes: Int) {
        playbackController.setSleepTimer(minutes)
        viewModelScope.launch { prefsRepo.update { it.copy(sleepTimerMinutes = minutes) } }
    }

    fun setSleepFadeOut(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.update { it.copy(sleepFadeOutEnabled = enabled) } }
    }

    fun setAmbientSoundscape(soundscape: AmbientSoundscape) {
        playbackController.updateAmbient(soundscape, preferences.value.ambientVolume)
        viewModelScope.launch { prefsRepo.update { it.copy(ambientSoundscape = soundscape) } }
    }

    fun setAmbientVolume(volume: Float) {
        playbackController.updateAmbientVolume(volume)
        viewModelScope.launch { prefsRepo.update { it.copy(ambientVolume = volume) } }
    }

    fun setShowReadAlong(show: Boolean) {
        viewModelScope.launch { prefsRepo.update { it.copy(showReadAlongText = show) } }
    }

    fun setAutoPrefetch(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.update { it.copy(autoPrefetchNextChunk = enabled) } }
    }

    fun setMaxUploadSizeMb(mb: Int) {
        viewModelScope.launch { prefsRepo.update { it.copy(maxUploadSizeMb = mb) } }
    }

    fun setMaxAudioCacheMb(mb: Int) {
        viewModelScope.launch {
            prefsRepo.update { it.copy(maxAudioCacheMb = mb) }
            audioCache.enforceLimit(mb.toLong() * 1024L * 1024L)
            refreshCacheStats()
        }
    }

    fun clearAudioCache() {
        audioCache.clearAll()
        refreshCacheStats()
    }

    fun refreshCacheStats() {
        _cacheStats.value = CacheStatsUiState(
            totalBytes = audioCache.totalCacheBytes(),
            fileCount = audioCache.cachedFileCount()
        )
    }

    override fun onCleared() {
        playbackController.release()
        super.onCleared()
    }
}
