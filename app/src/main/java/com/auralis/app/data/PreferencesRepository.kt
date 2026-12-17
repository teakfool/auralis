package com.auralis.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.auralis.app.ingest.FileSizePolicy
import com.auralis.app.model.AmbientSoundscape
import com.auralis.app.model.AppThemeMode
import com.auralis.app.model.NarrationStylePreset
import com.auralis.app.model.TtsEngineType
import com.auralis.app.model.UserPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.auralisDataStore: DataStore<Preferences> by preferencesDataStore(name = "auralis_prefs")

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ENGINE_TYPE = stringPreferencesKey("engine_type")
        val SELECTED_VOICE = stringPreferencesKey("selected_voice")
        val STYLE_PRESET = stringPreferencesKey("style_preset")
        val CUSTOM_STYLE = stringPreferencesKey("custom_style")
        val PLAYBACK_SPEED = floatPreferencesKey("playback_speed")
        val VOICE_PITCH = floatPreferencesKey("voice_pitch")
        val SKIP_BACKWARD = intPreferencesKey("skip_backward_sec")
        val SKIP_FORWARD = intPreferencesKey("skip_forward_sec")
        val PARAGRAPH_PAUSE = intPreferencesKey("paragraph_pause_ms")
        val SLEEP_TIMER = intPreferencesKey("sleep_timer_min")
        val SLEEP_FADE_OUT = booleanPreferencesKey("sleep_fade_out")
        val AMBIENT_SOUNDSCAPE = stringPreferencesKey("ambient_soundscape")
        val AMBIENT_VOLUME = floatPreferencesKey("ambient_volume")
        val SHOW_READ_ALONG = booleanPreferencesKey("show_read_along")
        val AUTO_PREFETCH = booleanPreferencesKey("auto_prefetch")
        val MAX_UPLOAD_MB = intPreferencesKey("max_upload_mb")
        val MAX_CACHE_MB = intPreferencesKey("max_cache_mb")
        val GEMINI_API_KEY = stringPreferencesKey("gemini_api_key")
        val PLEX_SYNC_FOLDER_URI = stringPreferencesKey("plex_sync_folder_uri")
    }

    val preferencesFlow: Flow<UserPreferences> = context.auralisDataStore.data.map { p ->
        UserPreferences(
            themeMode = p[Keys.THEME_MODE]?.let { runCatching { AppThemeMode.valueOf(it) }.getOrNull() }
                ?: AppThemeMode.SUNLIT_SAGE,
            engineType = p[Keys.ENGINE_TYPE]?.let { runCatching { TtsEngineType.valueOf(it) }.getOrNull() }
                ?: TtsEngineType.ANDROID_SYSTEM_TTS,
            selectedVoiceId = p[Keys.SELECTED_VOICE] ?: "Sulafat",
            stylePreset = p[Keys.STYLE_PRESET]?.let { runCatching { NarrationStylePreset.valueOf(it) }.getOrNull() }
                ?: NarrationStylePreset.STORYTELLER,
            customStyleOverride = p[Keys.CUSTOM_STYLE] ?: "",
            playbackSpeed = (p[Keys.PLAYBACK_SPEED] ?: 1.0f).coerceIn(0.5f, 3.0f),
            voicePitch = (p[Keys.VOICE_PITCH] ?: 1.0f).coerceIn(0.7f, 1.4f),
            skipBackwardSec = (p[Keys.SKIP_BACKWARD] ?: 15).coerceIn(5, 60),
            skipForwardSec = (p[Keys.SKIP_FORWARD] ?: 30).coerceIn(5, 60),
            paragraphPauseMs = (p[Keys.PARAGRAPH_PAUSE] ?: 450).coerceIn(100, 1500),
            sleepTimerMinutes = p[Keys.SLEEP_TIMER] ?: 0,
            sleepFadeOutEnabled = p[Keys.SLEEP_FADE_OUT] ?: true,
            ambientSoundscape = p[Keys.AMBIENT_SOUNDSCAPE]?.let { runCatching { AmbientSoundscape.valueOf(it) }.getOrNull() }
                ?: AmbientSoundscape.NONE,
            ambientVolume = (p[Keys.AMBIENT_VOLUME] ?: 0.18f).coerceIn(0f, 0.7f),
            showReadAlongText = p[Keys.SHOW_READ_ALONG] ?: true,
            autoPrefetchNextChunk = p[Keys.AUTO_PREFETCH] ?: true,
            maxUploadSizeMb = (p[Keys.MAX_UPLOAD_MB] ?: FileSizePolicy.DEFAULT_MAX_FILE_SIZE_MB)
                .coerceIn(FileSizePolicy.MIN_CONFIGURABLE_LIMIT_MB, FileSizePolicy.MAX_CONFIGURABLE_LIMIT_MB),
            maxAudioCacheMb = (p[Keys.MAX_CACHE_MB] ?: 1024).coerceIn(128, 4096),
            geminiApiKey = p[Keys.GEMINI_API_KEY] ?: "",
            plexSyncFolderUri = p[Keys.PLEX_SYNC_FOLDER_URI] ?: ""
        )
    }

    suspend fun update(transform: (UserPreferences) -> UserPreferences) {
        context.auralisDataStore.edit { prefs ->
            val current = UserPreferences(
                themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { AppThemeMode.valueOf(it) }.getOrNull() }
                    ?: AppThemeMode.SUNLIT_SAGE,
                engineType = prefs[Keys.ENGINE_TYPE]?.let { runCatching { TtsEngineType.valueOf(it) }.getOrNull() }
                    ?: TtsEngineType.ANDROID_SYSTEM_TTS,
                selectedVoiceId = prefs[Keys.SELECTED_VOICE] ?: "Sulafat",
                stylePreset = prefs[Keys.STYLE_PRESET]?.let { runCatching { NarrationStylePreset.valueOf(it) }.getOrNull() }
                    ?: NarrationStylePreset.STORYTELLER,
                customStyleOverride = prefs[Keys.CUSTOM_STYLE] ?: "",
                playbackSpeed = prefs[Keys.PLAYBACK_SPEED] ?: 1.0f,
                voicePitch = prefs[Keys.VOICE_PITCH] ?: 1.0f,
                skipBackwardSec = prefs[Keys.SKIP_BACKWARD] ?: 15,
                skipForwardSec = prefs[Keys.SKIP_FORWARD] ?: 30,
                paragraphPauseMs = prefs[Keys.PARAGRAPH_PAUSE] ?: 450,
                sleepTimerMinutes = prefs[Keys.SLEEP_TIMER] ?: 0,
                sleepFadeOutEnabled = prefs[Keys.SLEEP_FADE_OUT] ?: true,
                ambientSoundscape = prefs[Keys.AMBIENT_SOUNDSCAPE]?.let { runCatching { AmbientSoundscape.valueOf(it) }.getOrNull() }
                    ?: AmbientSoundscape.NONE,
                ambientVolume = prefs[Keys.AMBIENT_VOLUME] ?: 0.18f,
                showReadAlongText = prefs[Keys.SHOW_READ_ALONG] ?: true,
                autoPrefetchNextChunk = prefs[Keys.AUTO_PREFETCH] ?: true,
                maxUploadSizeMb = prefs[Keys.MAX_UPLOAD_MB] ?: FileSizePolicy.DEFAULT_MAX_FILE_SIZE_MB,
                maxAudioCacheMb = prefs[Keys.MAX_CACHE_MB] ?: 1024,
                geminiApiKey = prefs[Keys.GEMINI_API_KEY] ?: "",
                plexSyncFolderUri = prefs[Keys.PLEX_SYNC_FOLDER_URI] ?: ""
            )
            val updated = transform(current)
            prefs[Keys.THEME_MODE] = updated.themeMode.name
            prefs[Keys.ENGINE_TYPE] = updated.engineType.name
            prefs[Keys.SELECTED_VOICE] = updated.selectedVoiceId
            prefs[Keys.STYLE_PRESET] = updated.stylePreset.name
            prefs[Keys.CUSTOM_STYLE] = updated.customStyleOverride
            prefs[Keys.PLAYBACK_SPEED] = updated.playbackSpeed.coerceIn(0.5f, 3.0f)
            prefs[Keys.VOICE_PITCH] = updated.voicePitch.coerceIn(0.7f, 1.4f)
            prefs[Keys.SKIP_BACKWARD] = updated.skipBackwardSec.coerceIn(5, 60)
            prefs[Keys.SKIP_FORWARD] = updated.skipForwardSec.coerceIn(5, 60)
            prefs[Keys.PARAGRAPH_PAUSE] = updated.paragraphPauseMs.coerceIn(100, 1500)
            prefs[Keys.SLEEP_TIMER] = updated.sleepTimerMinutes
            prefs[Keys.SLEEP_FADE_OUT] = updated.sleepFadeOutEnabled
            prefs[Keys.AMBIENT_SOUNDSCAPE] = updated.ambientSoundscape.name
            prefs[Keys.AMBIENT_VOLUME] = updated.ambientVolume.coerceIn(0f, 0.7f)
            prefs[Keys.SHOW_READ_ALONG] = updated.showReadAlongText
            prefs[Keys.AUTO_PREFETCH] = updated.autoPrefetchNextChunk
            prefs[Keys.MAX_UPLOAD_MB] = updated.maxUploadSizeMb.coerceIn(
                FileSizePolicy.MIN_CONFIGURABLE_LIMIT_MB,
                FileSizePolicy.MAX_CONFIGURABLE_LIMIT_MB
            )
            prefs[Keys.MAX_CACHE_MB] = updated.maxAudioCacheMb.coerceIn(128, 4096)
            prefs[Keys.GEMINI_API_KEY] = updated.geminiApiKey
            prefs[Keys.PLEX_SYNC_FOLDER_URI] = updated.plexSyncFolderUri
        }
    }
}
