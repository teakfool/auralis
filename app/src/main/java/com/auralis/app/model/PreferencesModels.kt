package com.auralis.app.model

/**
 * Refreshing, curated visual themes tailored for comfortable day and night listening.
 */
enum class AppThemeMode(
    val displayName: String,
    val subtitle: String,
    val isDark: Boolean
) {
    SUNLIT_SAGE("Sunlit Sage", "Fresh daylight calm with warm apricot accents", false),
    NORDIC_MIST("Nordic Mist", "Airy morning clarity with crisp ocean tones", false),
    ESPRESSO_PAPER("Warm Paper", "Soft sepia book-page warmth for relaxed eyes", false),
    TWILIGHT_INDIGO("Twilight Indigo", "Deep serene night sky for bedtime listening", true)
}

/**
 * Pluggable AI & local voiceover engines supported by Auralis.
 */
enum class TtsEngineType(
    val id: String,
    val displayName: String,
    val modelId: String,
    val badge: String,
    val description: String,
    val requiresApiKey: Boolean,
    val offlineCapable: Boolean
) {
    GEMINI_FLASH_TTS(
        id = "gemini_flash_tts",
        displayName = "Gemini 3.8 Flash TTS",
        modelId = "gemini-3.8-flash-tts",
        badge = "Studio Quality",
        description = "Expressive audiobook acting, 30 studio voices + Extended Library, 130+ languages, style & pacing control.",
        requiresApiKey = true,
        offlineCapable = false
    ),
    GEMINI_FLASH_LITE_TTS(
        id = "gemini_flash_lite_tts",
        displayName = "Gemini 3.8 Flash-Lite TTS",
        modelId = "gemini-3.8-flash-lite-tts",
        badge = "Fast & Economical",
        description = "High-throughput narration for long PDFs, textbooks, and multi-hundred-page books across 100+ languages.",
        requiresApiKey = true,
        offlineCapable = false
    ),
    LOCAL_NEURAL_KOKORO(
        id = "local_neural_kokoro",
        displayName = "Kokoro-82M ONNX (On-Device AI)",
        modelId = "kokoro-int8-en-v0_19",
        badge = "100% Offline AI",
        description = "Real native Sherpa-ONNX Kokoro-82M neural narrator running directly on your phone. 11 US/UK voices, zero API cost, complete privacy.",
        requiresApiKey = false,
        offlineCapable = true
    ),
    ANDROID_SYSTEM_TTS(
        id = "android_system_tts",
        displayName = "Instant Offline Voice (Android TTS)",
        modelId = "android-system-tts",
        badge = "Zero Setup",
        description = "Works immediately out of the box with no API key or download using your phone's installed speech voices.",
        requiresApiKey = false,
        offlineCapable = true
    )
}

/**
 * Curated voices drawn from Gemini 3.8 TTS prebuilt studio voices (and mapped gracefully
 * to local voice descriptors when running offline).
 */
data class VoiceProfile(
    val id: String,
    val displayName: String,
    val toneTag: String,
    val idealFor: String,
    val defaultStylePrompt: String,
    val pitchHint: Float = 1.0f
)

object CuratedVoices {
    val all: List<VoiceProfile> = listOf(
        VoiceProfile(
            id = "Sulafat",
            displayName = "Sulafat",
            toneTag = "Warm",
            idealFor = "Fiction, memoirs, cozy evening listening",
            defaultStylePrompt = "warm, inviting audiobook narrator with natural storytelling cadence"
        ),
        VoiceProfile(
            id = "Gacrux",
            displayName = "Gacrux",
            toneTag = "Mature",
            idealFor = "History, biographies, deep non-fiction",
            defaultStylePrompt = "grounded, resonant documentary narrator with clear articulation"
        ),
        VoiceProfile(
            id = "Despina",
            displayName = "Despina",
            toneTag = "Smooth",
            idealFor = "Literary fiction, essays, mindfulness",
            defaultStylePrompt = "smooth, soothing storyteller with gentle pacing"
        ),
        VoiceProfile(
            id = "Vindemiatrix",
            displayName = "Vindemiatrix",
            toneTag = "Gentle",
            idealFor = "Bedtime chapters, poetry, relaxing reads",
            defaultStylePrompt = "soft, calm, unhurried bedtime narration"
        ),
        VoiceProfile(
            id = "Charon",
            displayName = "Charon",
            toneTag = "Informative",
            idealFor = "Research PDFs, technical manuals, business books",
            defaultStylePrompt = "clear, articulate, engaging educational narrator"
        ),
        VoiceProfile(
            id = "Kore",
            displayName = "Kore",
            toneTag = "Firm",
            idealFor = "Thrillers, investigative journalism, leadership",
            defaultStylePrompt = "confident, crisp narrator with balanced dramatic emphasis"
        ),
        VoiceProfile(
            id = "Puck",
            displayName = "Puck",
            toneTag = "Upbeat",
            idealFor = "Humor, adventure, creative essays",
            defaultStylePrompt = "lively, bright, conversational storyteller"
        ),
        VoiceProfile(
            id = "Zephyr",
            displayName = "Zephyr",
            toneTag = "Bright",
            idealFor = "Self-growth, morning briefings, articles",
            defaultStylePrompt = "fresh, uplifting, articulate narrator"
        ),
        VoiceProfile(
            id = "Achird",
            displayName = "Achird",
            toneTag = "Friendly",
            idealFor = "Casual reads, podcasts-style documents",
            defaultStylePrompt = "friendly, approachable, conversational tone"
        ),
        VoiceProfile(
            id = "Sadaltager",
            displayName = "Sadaltager",
            toneTag = "Knowledgeable",
            idealFor = "Science, textbooks, academic papers",
            defaultStylePrompt = "thoughtful, steady academic lecturer with crisp diction"
        )
    )

    fun findById(id: String): VoiceProfile =
        all.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: all.first()
}

/**
 * User-selectable narration mood presets mapped directly to Gemini 3.8 TTS `speech_metadata.style`.
 */
enum class NarrationStylePreset(
    val displayName: String,
    val styleInstruction: String
) {
    STORYTELLER(
        "Warm Storyteller",
        "warm, expressive audiobook narrator with natural pauses and gentle emotional nuance"
    ),
    CALM_BEDTIME(
        "Calm Bedtime",
        "soft, soothing, unhurried narration with relaxed breath and gentle cadence"
    ),
    FOCUS_STUDY(
        "Crisp Study Focus",
        "clear, articulate, steady educational delivery with crisp pronunciation"
    ),
    DRAMATIC_FICTION(
        "Cinematic Fiction",
        "immersive theatrical audiobook performance with dynamic pacing and subtle character tone"
    ),
    CONVERSATIONAL(
        "Relaxed & Friendly",
        "friendly, approachable conversational tone like a friend reading aloud"
    )
}

/**
 * Optional soothing background soundscapes mixed softly behind narration.
 */
enum class AmbientSoundscape(
    val displayName: String,
    val subtitle: String
) {
    NONE("Off", "Pure voice narration"),
    SOFT_RAIN("Gentle Rain", "Soft rainfall on a windowpane"),
    COZY_FIRE("Fireside Warmth", "Subtle crackling hearth ambience"),
    CAFE_HUM("Quiet Library", "Warm low acoustic room tone"),
    FOREST_BREEZE("Morning Breeze", "Airy soft wind through leaves")
}

/**
 * Complete user customization profile persisted locally in DataStore.
 */
data class UserPreferences(
    val themeMode: AppThemeMode = AppThemeMode.SUNLIT_SAGE,
    val engineType: TtsEngineType = TtsEngineType.LOCAL_NEURAL_KOKORO,
    val selectedVoiceId: String = "Sulafat",
    val selectedKokoroVoiceId: String = "af_bella",
    val selectedKokoroPackId: String = "kokoro-int8-en-v0_19",
    val stylePreset: NarrationStylePreset = NarrationStylePreset.STORYTELLER,
    val customStyleOverride: String = "",
    val playbackSpeed: Float = 1.0f,
    val voicePitch: Float = 1.0f,
    val skipBackwardSec: Int = 15,
    val skipForwardSec: Int = 30,
    val paragraphPauseMs: Int = 450,
    val sleepTimerMinutes: Int = 0, // 0 = Off, -1 = End of chapter
    val sleepFadeOutEnabled: Boolean = true,
    val ambientSoundscape: AmbientSoundscape = AmbientSoundscape.NONE,
    val ambientVolume: Float = 0.18f,
    val showReadAlongText: Boolean = true,
    val autoPrefetchNextChunk: Boolean = true,
    val maxUploadSizeMb: Int = 500, // Configurable from 100 MB up to 1024 MB (1 GB)
    val maxAudioCacheMb: Int = 1024, // 1 GB local WAV narration cache
    val geminiApiKey: String = "",
    val plexSyncFolderUri: String = ""
) {
    val effectiveStylePrompt: String
        get() = customStyleOverride.trim().ifEmpty { stylePreset.styleInstruction }

    val activeVoiceIdForEngine: String
        get() = when (engineType) {
            TtsEngineType.LOCAL_NEURAL_KOKORO -> selectedKokoroVoiceId
            else -> selectedVoiceId
        }
}
