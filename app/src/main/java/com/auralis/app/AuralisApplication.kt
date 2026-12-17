package com.auralis.app

import android.app.Application
import androidx.room.Room
import com.auralis.app.data.AuralisDatabase
import com.auralis.app.data.LibraryRepository
import com.auralis.app.data.PreferencesRepository
import com.auralis.app.ingest.LibraryImportManager
import com.auralis.app.model.TtsEngineType
import com.auralis.app.tts.AndroidSystemTtsEngine
import com.auralis.app.tts.AudioChunkCache
import com.auralis.app.tts.GeminiTtsEngine
import com.auralis.app.tts.KokoroModelManager
import com.auralis.app.tts.LocalNeuralTtsEngine
import com.auralis.app.tts.TtsOrchestrator
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import java.io.File

class AuralisApplication : Application() {

    lateinit var database: AuralisDatabase
        private set

    lateinit var libraryRepository: LibraryRepository
        private set

    lateinit var preferencesRepository: PreferencesRepository
        private set

    lateinit var importManager: LibraryImportManager
        private set

    lateinit var audioCache: AudioChunkCache
        private set

    lateinit var kokoroModelManager: KokoroModelManager
        private set

    lateinit var localNeuralEngine: LocalNeuralTtsEngine
        private set

    lateinit var ttsOrchestrator: TtsOrchestrator
        private set

    lateinit var systemTtsEngine: AndroidSystemTtsEngine
        private set

    @Volatile
    var activeKokoroPackId: String = "kokoro-int8-en-v0_19"

    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(applicationContext)

        database = Room.databaseBuilder(
            applicationContext,
            AuralisDatabase::class.java,
            "auralis_library.db"
        ).fallbackToDestructiveMigration().build()

        libraryRepository = LibraryRepository(
            bookDao = database.bookDao(),
            bookmarkDao = database.bookmarkDao()
        )
        preferencesRepository = PreferencesRepository(applicationContext)
        importManager = LibraryImportManager(applicationContext)

        audioCache = AudioChunkCache(File(filesDir, "audio_narration_cache"))
        kokoroModelManager = KokoroModelManager(File(filesDir, "kokoro_onnx_models"))
        systemTtsEngine = AndroidSystemTtsEngine(applicationContext)
        localNeuralEngine = LocalNeuralTtsEngine(
            modelManager = kokoroModelManager,
            preferredPackIdProvider = { activeKokoroPackId },
            fallbackEngine = systemTtsEngine
        )
        val geminiFlashEngine = GeminiTtsEngine(TtsEngineType.GEMINI_FLASH_TTS)
        val geminiFlashLiteEngine = GeminiTtsEngine(TtsEngineType.GEMINI_FLASH_LITE_TTS)

        ttsOrchestrator = TtsOrchestrator(
            engines = mapOf(
                TtsEngineType.GEMINI_FLASH_TTS to geminiFlashEngine,
                TtsEngineType.GEMINI_FLASH_LITE_TTS to geminiFlashLiteEngine,
                TtsEngineType.LOCAL_NEURAL_KOKORO to localNeuralEngine,
                TtsEngineType.ANDROID_SYSTEM_TTS to systemTtsEngine
            ),
            cache = audioCache,
            fallbackEngineType = TtsEngineType.ANDROID_SYSTEM_TTS
        )
    }
}
