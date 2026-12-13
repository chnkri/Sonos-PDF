package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.studioDataStore by preferencesDataStore(name = "foliovoice_studio_prefs")

data class StudioSettings(
    val ttsEnginePackage: String = GOOGLE_TTS_PACKAGE,
    val selectedVoiceName: String = "",
    val speechRate: Float = 1.0f,
    val pitch: Float = 1.0f,
    val smartCleanupEnabled: Boolean = true,
    val aiStudyCleanupEnabled: Boolean = true,
    val readerModeDefault: Boolean = false,
    val readerFontScale: Float = 1.0f,
    val darkTheme: Boolean = true,
    val themePaletteId: String = com.example.ui.theme.AppThemePalette.DEFAULT.id,
    val lastActiveBookId: Long = -1L,
    val lastPlaybackMode: String = "LIVE_TTS"
) {
    companion object {
        const val GOOGLE_TTS_PACKAGE = "com.google.android.tts"
    }
}

class StudioPreferences(private val context: Context) {

    private object Keys {
        val TTS_ENGINE = stringPreferencesKey("tts_engine_package")
        val VOICE_NAME = stringPreferencesKey("selected_voice_name")
        val SPEECH_RATE = floatPreferencesKey("speech_rate")
        val PITCH = floatPreferencesKey("pitch")
        val SMART_CLEANUP = booleanPreferencesKey("smart_cleanup_enabled")
        val AI_STUDY_CLEANUP = booleanPreferencesKey("ai_study_cleanup_enabled")
        val READER_MODE_DEFAULT = booleanPreferencesKey("reader_mode_default")
        val READER_FONT_SCALE = floatPreferencesKey("reader_font_scale")
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val THEME_PALETTE = stringPreferencesKey("theme_palette_id")
        val LAST_ACTIVE_BOOK_ID = androidx.datastore.preferences.core.longPreferencesKey("last_active_book_id")
        val LAST_PLAYBACK_MODE = stringPreferencesKey("last_playback_mode")
    }

    val settingsFlow: Flow<StudioSettings> = context.studioDataStore.data.map { prefs ->
        StudioSettings(
            ttsEnginePackage = prefs[Keys.TTS_ENGINE] ?: StudioSettings.GOOGLE_TTS_PACKAGE,
            selectedVoiceName = prefs[Keys.VOICE_NAME] ?: "",
            speechRate = (prefs[Keys.SPEECH_RATE] ?: 1.0f).coerceIn(0.5f, 2.0f),
            pitch = (prefs[Keys.PITCH] ?: 1.0f).coerceIn(0.6f, 1.5f),
            smartCleanupEnabled = prefs[Keys.SMART_CLEANUP] ?: true,
            aiStudyCleanupEnabled = prefs[Keys.AI_STUDY_CLEANUP] ?: true,
            readerModeDefault = prefs[Keys.READER_MODE_DEFAULT] ?: false,
            readerFontScale = (prefs[Keys.READER_FONT_SCALE] ?: 1.0f).coerceIn(0.8f, 1.6f),
            darkTheme = prefs[Keys.DARK_THEME] ?: true,
            themePaletteId = prefs[Keys.THEME_PALETTE] ?: com.example.ui.theme.AppThemePalette.DEFAULT.id,
            lastActiveBookId = prefs[Keys.LAST_ACTIVE_BOOK_ID] ?: -1L,
            lastPlaybackMode = prefs[Keys.LAST_PLAYBACK_MODE] ?: "LIVE_TTS"
        )
    }

    suspend fun setLastPlaybackSession(bookId: Long, mode: String) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.LAST_ACTIVE_BOOK_ID] = bookId
            prefs[Keys.LAST_PLAYBACK_MODE] = mode
        }
    }

    suspend fun clearLastPlaybackSession() {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.LAST_ACTIVE_BOOK_ID] = -1L
        }
    }

    suspend fun setTtsEngine(enginePackage: String) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.TTS_ENGINE] = enginePackage
            prefs[Keys.VOICE_NAME] = ""
        }
    }

    suspend fun setVoiceName(voiceName: String) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.VOICE_NAME] = voiceName
        }
    }

    suspend fun setSpeechRate(rate: Float) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.SPEECH_RATE] = rate.coerceIn(0.5f, 2.0f)
        }
    }

    suspend fun setPitch(pitch: Float) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.PITCH] = pitch.coerceIn(0.6f, 1.5f)
        }
    }

    suspend fun setSmartCleanupEnabled(enabled: Boolean) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.SMART_CLEANUP] = enabled
        }
    }

    suspend fun setAiStudyCleanupEnabled(enabled: Boolean) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.AI_STUDY_CLEANUP] = enabled
        }
    }

    suspend fun setReaderModeDefault(enabled: Boolean) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.READER_MODE_DEFAULT] = enabled
        }
    }

    suspend fun setReaderFontScale(scale: Float) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.READER_FONT_SCALE] = scale.coerceIn(0.8f, 1.6f)
        }
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.DARK_THEME] = enabled
        }
    }

    suspend fun setThemePalette(paletteId: String) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.THEME_PALETTE] = paletteId
        }
    }
}
