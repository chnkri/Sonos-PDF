package com.example.audio

import android.content.Context
import com.example.ai.GeminiStudyAssistant
import com.example.data.AudiobookDatabase
import com.example.data.AudiobookRepository
import com.example.data.StudioPreferences
import com.example.parser.BookImportManager

/**
 * Application-scoped dependency container so AudiobookAudioEngine stays alive across
 * Activity lifecycle changes, screen lock, and minimized background playback.
 */
class AudiobookAppContainer private constructor(context: Context) {
    private val appContext = context.applicationContext
    val database: AudiobookDatabase = AudiobookDatabase.getInstance(appContext)
    val repository: AudiobookRepository = AudiobookRepository(appContext, database.audiobookDao())
    val preferences: StudioPreferences = StudioPreferences(appContext)
    val aiAssistant: GeminiStudyAssistant = GeminiStudyAssistant()
    val importManager: BookImportManager = BookImportManager(appContext, aiAssistant)
    val audioEngine: AudiobookAudioEngine = AudiobookAudioEngine(appContext, repository, preferences)

    companion object {
        @Volatile
        private var instance: AudiobookAppContainer? = null

        fun getInstance(context: Context): AudiobookAppContainer {
            return instance ?: synchronized(this) {
                instance ?: AudiobookAppContainer(context.applicationContext).also { instance = it }
            }
        }
    }
}
