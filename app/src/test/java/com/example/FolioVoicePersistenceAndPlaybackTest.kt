package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.audio.AudiobookAudioEngine
import com.example.audio.PlaybackMode
import com.example.data.AudiobookDatabase
import com.example.data.AudiobookRepository
import com.example.data.BookmarkEntity
import com.example.data.StudioPreferences
import com.example.parser.BookFormat
import com.example.parser.ParsedBook
import com.example.parser.ParsedChapter
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FolioVoicePersistenceAndPlaybackTest {

    private lateinit var context: Context
    private lateinit var database: AudiobookDatabase
    private lateinit var repository: AudiobookRepository
    private lateinit var preferences: StudioPreferences

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AudiobookDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = AudiobookRepository(context, database.audiobookDao())
        preferences = StudioPreferences(context)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun remembersExactChapterParagraphAndTimestampAcrossAppRestart() {
        runBlocking {
            val dummyWav = File(context.cacheDir, "remember_test_ch2.wav").apply {
                writeBytes(ByteArray(2048))
            }

            val bookId = repository.saveParsedBook(
                ParsedBook(
                    title = "The Remembered Journey",
                    author = "Clara Oswald",
                    format = BookFormat.EPUB,
                    coverImagePath = null,
                    chapters = listOf(
                        ParsedChapter(0, "Chapter 1: Departure", "Paragraph one.\n\nParagraph two.\n\nParagraph three.", 6),
                        ParsedChapter(1, "Chapter 2: Midpoint", "First passage of chapter two.\n\nSecond passage of chapter two.\n\nThird passage of chapter two.", 15)
                    ),
                    totalWords = 21,
                    estimatedDurationSec = 120,
                    fileSizeBytes = 4096
                )
            )
            val chapters = repository.getChaptersForBook(bookId)
            repository.updateChapterAudio(chapters[1].id, dummyWav.absolutePath, 180_000L)

            // Session 1: User listens in Chapter 2 and seeks to 47,500ms, then closes app
            val engineSession1 = AudiobookAudioEngine(context, repository, preferences)
            val updatedBook = repository.getBookById(bookId)!!
            val updatedChapters = repository.getChaptersForBook(bookId)

            engineSession1.loadBook(
                book = updatedBook,
                chapters = updatedChapters,
                startChapterIndex = 1,
                preferredMode = PlaybackMode.AUDIO_FILE,
                autoPlay = false
            )
            engineSession1.seekToMs(47_500L)
            engineSession1.flushPlaybackProgress()
            delay(250) // allow async IO persistence to complete

            val savedSettings = preferences.settingsFlow.first()
            assertEquals(bookId, savedSettings.lastActiveBookId)
            assertEquals(PlaybackMode.AUDIO_FILE.name, savedSettings.lastPlaybackMode)
            engineSession1.release()

            // Session 2: Simulate full app reopen with a fresh engine instance
            val engineSession2 = AudiobookAudioEngine(context, repository, preferences)
            val restored = engineSession2.restoreLastSession(
                preferredBookId = savedSettings.lastActiveBookId,
                preferredModeName = savedSettings.lastPlaybackMode
            )

            assertTrue("Session should restore automatically on reopen", restored)
            val restoredState = engineSession2.playbackState.value
            assertEquals(bookId, restoredState.activeBookId)
            assertEquals(1, restoredState.currentChapterIndex)
            assertEquals(PlaybackMode.AUDIO_FILE, restoredState.mode)
            assertEquals(47_500L, restoredState.positionMs)

            engineSession2.release()
            dummyWav.delete()
        }
    }

    @Test
    fun remembersLiveTtsParagraphAndBookmarksAndCleansUpOnDelete() {
        runBlocking {
            val bookId = repository.saveParsedBook(
                ParsedBook(
                    title = "Live Narration Novel",
                    author = "Jules",
                    format = BookFormat.MOBI,
                    coverImagePath = null,
                    chapters = listOf(
                        ParsedChapter(
                            index = 0,
                            title = "Opening",
                            content = "Alpha paragraph.\n\nBeta paragraph.\n\nGamma paragraph.",
                            wordCount = 6
                        )
                    ),
                    totalWords = 6,
                    estimatedDurationSec = 60,
                    fileSizeBytes = 1024
                )
            )

            // Persist paragraph index 2
            repository.updatePlaybackProgress(bookId, chapterIndex = 0, paragraphIndex = 2, positionMs = 0L)
            preferences.setLastPlaybackSession(bookId, PlaybackMode.LIVE_TTS.name)

            // Verify bookmark add & query
            val bmId = repository.addBookmark(
                BookmarkEntity(
                    bookId = bookId,
                    chapterIndex = 0,
                    chapterTitle = "Opening",
                    paragraphIndex = 2,
                    positionMs = 0L,
                    excerpt = "Gamma paragraph."
                )
            )
            assertEquals(1, repository.observeBookmarks(bookId).first().size)

            // Restore into a fresh engine and confirm paragraph 2 is remembered
            val engine = AudiobookAudioEngine(context, repository, preferences)
            val restored = engine.restoreLastSession(bookId, PlaybackMode.LIVE_TTS.name)
            assertTrue(restored)
            assertEquals(2, engine.playbackState.value.currentParagraphIndex)
            assertEquals(PlaybackMode.LIVE_TTS, engine.playbackState.value.mode)

            // Delete bookmark & book, confirm active playback state clears cleanly
            repository.deleteBookmark(bmId)
            assertTrue(repository.observeBookmarks(bookId).first().isEmpty())

            engine.clearActiveBookIfMatches(bookId)
            repository.deleteBook(bookId)
            assertNull(engine.playbackState.value.activeBookId)
            assertNull(repository.getBookById(bookId))

            engine.release()
        }
    }
}
