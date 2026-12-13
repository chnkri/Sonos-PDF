package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.AudiobookAppContainer
import com.example.audio.PlaybackMode
import com.example.audio.PlaybackState
import com.example.audio.SynthesisProgressState
import com.example.audio.TtsStatusState
import com.example.data.BookEntity
import com.example.data.BookmarkEntity
import com.example.data.ChapterEntity
import com.example.data.StudioSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class ImportUiState(
    val isImporting: Boolean = false,
    val statusMessage: String = "",
    val snackbarMessage: String? = null,
    val lastImportedBookId: Long? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val container = AudiobookAppContainer.getInstance(application)
    private val repository = container.repository
    private val preferences = container.preferences
    private val importManager = container.importManager
    private val audioEngine = container.audioEngine

    val books: StateFlow<List<BookEntity>> = repository.allBooks.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    val settings: StateFlow<StudioSettings> = preferences.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = StudioSettings()
    )

    val playbackState: StateFlow<PlaybackState> = audioEngine.playbackState
    val synthesisState: StateFlow<SynthesisProgressState> = audioEngine.synthesisState
    val ttsStatus: StateFlow<TtsStatusState> = audioEngine.ttsStatus

    private val _importState = MutableStateFlow(ImportUiState())
    val importState: StateFlow<ImportUiState> = _importState.asStateFlow()

    init {
        viewModelScope.launch {
            val saved = preferences.settingsFlow.first()
            audioEngine.initializeTtsIfNeeded(
                preferredEnginePackage = saved.ttsEnginePackage,
                preferredVoiceName = saved.selectedVoiceName,
                speechRate = saved.speechRate,
                pitch = saved.pitch
            )
            // Remember & restore exact book, chapter, paragraph, and timestamp from previous session
            audioEngine.restoreLastSession(
                preferredBookId = saved.lastActiveBookId,
                preferredModeName = saved.lastPlaybackMode
            )
        }
    }

    fun observeBook(bookId: Long): Flow<BookEntity?> = repository.observeBook(bookId)

    fun observeChapters(bookId: Long): Flow<List<ChapterEntity>> = repository.observeChapters(bookId)

    fun observeBookmarks(bookId: Long): Flow<List<BookmarkEntity>> = repository.observeBookmarks(bookId)

    fun importDocument(uri: Uri) {
        if (_importState.value.isImporting) return
        viewModelScope.launch {
            _importState.value = ImportUiState(
                isImporting = true,
                statusMessage = "Preparing document & Study Smart Cleanup..."
            )
            try {
                val smartClean = settings.value.smartCleanupEnabled
                val parsed = importManager.importFromUri(
                    uri = uri,
                    smartClean = smartClean,
                    onProgress = { msg ->
                        _importState.update { state ->
                            if (state.isImporting) state.copy(statusMessage = msg) else state
                        }
                    }
                )
                _importState.update { it.copy(statusMessage = "Saving ${parsed.chapters.size} study chapters...") }
                val bookId = repository.saveParsedBook(parsed)
                val cleanedSummary = if (parsed.cleanupStats.totalRemoved > 0) {
                    " · Removed ${parsed.cleanupStats.totalRemoved} watermarks/headers/page #s"
                } else ""
                _importState.value = ImportUiState(
                    isImporting = false,
                    lastImportedBookId = bookId,
                    snackbarMessage = "Imported \"${parsed.title}\" (${parsed.chapters.size} chapters$cleanedSummary)"
                )
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (_: OutOfMemoryError) {
                System.gc()
                _importState.value = ImportUiState(
                    isImporting = false,
                    snackbarMessage = "This file is extremely large and ran low on memory. Try closing other apps or splitting the PDF into smaller volumes."
                )
            } catch (t: Throwable) {
                _importState.value = ImportUiState(
                    isImporting = false,
                    snackbarMessage = t.message ?: "Unable to import document."
                )
            }
        }
    }

    fun importSampleEpub() {
        if (_importState.value.isImporting) return
        viewModelScope.launch {
            _importState.value = ImportUiState(
                isImporting = true,
                statusMessage = "Parsing sample EPUB & running Smart Cleanup..."
            )
            try {
                val smartClean = settings.value.smartCleanupEnabled
                val parsed = importManager.importBuiltInSampleEpub(smartClean = smartClean)
                val bookId = repository.saveParsedBook(parsed)
                val cleanedSummary = if (parsed.cleanupStats.totalRemoved > 0) {
                    " · Filtered ${parsed.cleanupStats.totalRemoved} headers/page #s"
                } else ""
                _importState.value = ImportUiState(
                    isImporting = false,
                    lastImportedBookId = bookId,
                    snackbarMessage = "Imported \"${parsed.title}\"$cleanedSummary"
                )
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _importState.value = ImportUiState(
                    isImporting = false,
                    snackbarMessage = t.message ?: "Unable to load sample EPUB."
                )
            }
        }
    }

    fun openAndPlayBook(
        bookId: Long,
        chapterIndex: Int? = null,
        paragraphIndex: Int? = null,
        positionMs: Long? = null,
        autoPlay: Boolean = true
    ) {
        viewModelScope.launch {
            // If this book is already active and no explicit jump target was requested, just resume seamlessly
            val current = playbackState.value
            if (current.activeBookId == bookId && chapterIndex == null && paragraphIndex == null && positionMs == null) {
                if (autoPlay && !current.isPlaying) {
                    audioEngine.play()
                }
                return@launch
            }
            val book = repository.getBookById(bookId) ?: return@launch
            val chapters = repository.getChaptersForBook(bookId)
            if (chapters.isEmpty()) return@launch
            val savedMode = if (settings.value.lastActiveBookId == bookId && chapterIndex == null && paragraphIndex == null && positionMs == null) {
                runCatching { PlaybackMode.valueOf(settings.value.lastPlaybackMode) }.getOrNull()
            } else if (positionMs != null && positionMs > 0L) {
                PlaybackMode.AUDIO_FILE
            } else {
                null
            }
            audioEngine.loadBook(
                book = book,
                chapters = chapters,
                startChapterIndex = chapterIndex,
                startParagraphIndex = paragraphIndex,
                startPositionMs = positionMs,
                preferredMode = savedMode,
                autoPlay = autoPlay
            )
        }
    }

    fun flushPlaybackProgress() {
        audioEngine.flushPlaybackProgress()
    }

    fun ensureBookLoaded(bookId: Long) {
        if (playbackState.value.activeBookId == bookId) return
        openAndPlayBook(bookId = bookId, autoPlay = false)
    }

    fun startAudiobookBuild(bookId: Long) {
        viewModelScope.launch {
            val book = repository.getBookById(bookId) ?: return@launch
            val chapters = repository.getChaptersForBook(bookId)
            if (chapters.isEmpty()) return@launch
            audioEngine.synthesizeAudiobook(book, chapters)
        }
    }

    fun cancelAudiobookBuild() {
        audioEngine.cancelSynthesis()
    }

    fun exportAudiobookToUri(bookId: Long, destinationUri: Uri) {
        viewModelScope.launch {
            val book = repository.getBookById(bookId)
            val sourcePath = book?.combinedAudioPath
            if (sourcePath.isNullOrBlank() || !File(sourcePath).exists()) {
                showSnackbar("Build the audiobook first before exporting.")
                return@launch
            }
            try {
                withContext(Dispatchers.IO) {
                    val srcFile = File(sourcePath)
                    getApplication<Application>().contentResolver.openOutputStream(destinationUri)?.use { out ->
                        srcFile.inputStream().use { input ->
                            input.copyTo(out)
                        }
                    } ?: throw IllegalStateException("Could not write to selected location.")
                }
                showSnackbar("Saved \"${book.title}.wav\" successfully!")
            } catch (e: Exception) {
                showSnackbar("Export failed: ${e.message}")
            }
        }
    }

    fun deleteBook(bookId: Long) {
        viewModelScope.launch {
            audioEngine.clearActiveBookIfMatches(bookId)
            repository.deleteBook(bookId)
            showSnackbar("Removed book from library.")
        }
    }

    fun addCurrentBookmark(note: String = "") {
        val state = playbackState.value
        val bookId = state.activeBookId ?: return
        val chapter = state.currentChapter ?: return
        val excerpt = state.paragraphs.getOrNull(state.currentParagraphIndex)?.take(140).orEmpty()
        viewModelScope.launch {
            repository.addBookmark(
                BookmarkEntity(
                    bookId = bookId,
                    chapterIndex = state.currentChapterIndex,
                    chapterTitle = chapter.title,
                    paragraphIndex = state.currentParagraphIndex,
                    positionMs = state.positionMs,
                    excerpt = excerpt,
                    note = note.trim()
                )
            )
            showSnackbar("Bookmark saved in ${chapter.title}")
        }
    }

    fun deleteBookmark(bookmarkId: Long) {
        viewModelScope.launch {
            repository.deleteBookmark(bookmarkId)
        }
    }

    // Playback controls
    fun togglePlayPause() = audioEngine.togglePlayPause()
    fun play() = audioEngine.play()
    fun pause() = audioEngine.pause()
    fun seekToMs(ms: Long) = audioEngine.seekToMs(ms)
    fun skipDeltaMs(deltaMs: Long) = audioEngine.skipDeltaMs(deltaMs)
    fun selectChapter(index: Int, autoPlay: Boolean = true) = audioEngine.selectChapter(index, autoPlay)
    fun nextChapter() = audioEngine.nextChapter()
    fun previousChapter() = audioEngine.previousChapter()
    fun jumpToParagraph(index: Int) = audioEngine.jumpToParagraph(index)
    fun switchPlaybackMode(mode: PlaybackMode) = audioEngine.switchPlaybackMode(mode)
    fun setSleepTimerMinutes(minutes: Int?) = audioEngine.setSleepTimerMinutes(minutes)

    // Voice, Engine & Studio Preferences
    fun selectTtsEngine(enginePackage: String) {
        viewModelScope.launch { preferences.setTtsEngine(enginePackage) }
        audioEngine.selectEngine(enginePackage)
    }

    fun selectVoice(voiceName: String) {
        viewModelScope.launch { preferences.setVoiceName(voiceName) }
        audioEngine.selectVoice(voiceName)
    }

    fun previewVoice(voiceName: String, sampleText: String) {
        audioEngine.previewVoice(voiceName, sampleText)
    }

    fun setSpeechRate(rate: Float) {
        viewModelScope.launch { preferences.setSpeechRate(rate) }
        audioEngine.updateSpeechRate(rate)
    }

    fun setPitch(pitch: Float) {
        viewModelScope.launch { preferences.setPitch(pitch) }
        audioEngine.updatePitch(pitch)
    }

    fun setSmartCleanupEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setSmartCleanupEnabled(enabled) }
    }

    fun setDarkTheme(enabled: Boolean) {
        viewModelScope.launch { preferences.setDarkTheme(enabled) }
    }

    fun setThemePalette(palette: com.example.ui.theme.AppThemePalette) {
        viewModelScope.launch { preferences.setThemePalette(palette.id) }
    }

    fun showSnackbar(message: String) {
        _importState.update { it.copy(snackbarMessage = message) }
    }

    fun clearSnackbar() {
        _importState.update { it.copy(snackbarMessage = null) }
    }

    fun clearSynthesisMessage() {
        audioEngine.clearSynthesisMessage()
    }

    fun clearPlaybackError() {
        audioEngine.clearPlaybackError()
    }
}
