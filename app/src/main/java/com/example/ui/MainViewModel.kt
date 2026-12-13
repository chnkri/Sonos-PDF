package com.example.ui

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiCleanChapterUiState
import com.example.ai.LessonBriefUiState
import com.example.ai.StudyQaUiState
import com.example.audio.AudiobookAppContainer
import com.example.audio.PlaybackMode
import com.example.audio.PlaybackState
import com.example.audio.SynthesisProgressState
import com.example.audio.TtsStatusState
import com.example.data.BookEntity
import com.example.data.BookmarkEntity
import com.example.data.ChapterEntity
import com.example.data.StudioSettings
import com.example.firebase.CloudBook
import com.example.firebase.CloudBookmark
import com.example.firebase.CloudLessonBrief
import com.example.firebase.CloudSyncRepository
import com.example.firebase.CloudUiState
import com.example.parser.TextCleaningUtils
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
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

class MainViewModel(
    private val appContext: Context,
    private val cloudRepository: CloudSyncRepository,
    val currentUserId: String,
    val currentUserName: String,
    val currentUserEmail: String?
) : ViewModel() {

    private val container = AudiobookAppContainer.getInstance(appContext)
    private val repository = container.repository
    private val preferences = container.preferences
    private val aiAssistant = container.aiAssistant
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

    val cloudBooksState: StateFlow<CloudUiState<List<CloudBook>>> =
        cloudRepository.observeCloudBooks(currentUserId)
            .map<List<CloudBook>, CloudUiState<List<CloudBook>>> { CloudUiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                emit(
                    CloudUiState.Error(
                        firestoreError?.localizedMessage
                            ?: error.localizedMessage
                            ?: "Unable to sync cloud library right now."
                    )
                )
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000L),
                initialValue = CloudUiState.Loading
            )

    val cloudBookmarksState: StateFlow<CloudUiState<List<CloudBookmark>>> =
        cloudRepository.observeCloudBookmarks(currentUserId)
            .map<List<CloudBookmark>, CloudUiState<List<CloudBookmark>>> { CloudUiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                emit(
                    CloudUiState.Error(
                        firestoreError?.localizedMessage
                            ?: error.localizedMessage
                            ?: "Unable to sync cloud bookmarks right now."
                    )
                )
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000L),
                initialValue = CloudUiState.Loading
            )

    val cloudLessonBriefsState: StateFlow<CloudUiState<List<CloudLessonBrief>>> =
        cloudRepository.observeCloudLessonBriefs(currentUserId)
            .map<List<CloudLessonBrief>, CloudUiState<List<CloudLessonBrief>>> { CloudUiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                emit(
                    CloudUiState.Error(
                        firestoreError?.localizedMessage
                            ?: error.localizedMessage
                            ?: "Unable to sync AI lesson briefs right now."
                    )
                )
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000L),
                initialValue = CloudUiState.Loading
            )

    val playbackState: StateFlow<PlaybackState> = audioEngine.playbackState
    val synthesisState: StateFlow<SynthesisProgressState> = audioEngine.synthesisState
    val ttsStatus: StateFlow<TtsStatusState> = audioEngine.ttsStatus

    private val _importState = MutableStateFlow(ImportUiState())
    val importState: StateFlow<ImportUiState> = _importState.asStateFlow()

    private val _lessonBriefState = MutableStateFlow<LessonBriefUiState>(LessonBriefUiState.Idle)
    val lessonBriefState: StateFlow<LessonBriefUiState> = _lessonBriefState.asStateFlow()

    private val _studyQaState = MutableStateFlow<StudyQaUiState>(StudyQaUiState.Idle)
    val studyQaState: StateFlow<StudyQaUiState> = _studyQaState.asStateFlow()

    private val _aiCleanChapterState = MutableStateFlow<AiCleanChapterUiState>(AiCleanChapterUiState.Idle)
    val aiCleanChapterState: StateFlow<AiCleanChapterUiState> = _aiCleanChapterState.asStateFlow()

    private var activeQaJob: Job? = null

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
        viewModelScope.launch {
            cloudRepository.ensureUserProfile(
                userId = currentUserId,
                displayName = currentUserName,
                email = currentUserEmail
            ).onFailure { err ->
                Log.w("MainViewModel", "Initial cloud profile sync deferred: ${err.message}")
            }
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
                val aiCleanup = settings.value.aiStudyCleanupEnabled
                val parsed = importManager.importFromUri(
                    uri = uri,
                    smartClean = smartClean,
                    aiStudyCleanup = aiCleanup,
                    onProgress = { msg ->
                        _importState.update { state ->
                            if (state.isImporting) state.copy(statusMessage = msg) else state
                        }
                    }
                )
                _importState.update { it.copy(statusMessage = "Saving ${parsed.chapters.size} study chapters...") }
                val bookId = repository.saveParsedBook(parsed)
                repository.getBookById(bookId)?.let { savedBook ->
                    viewModelScope.launch {
                        cloudRepository.upsertCloudBook(currentUserId, savedBook).onFailure { err ->
                            Log.w("MainViewModel", "Cloud sync skipped for imported book: ${err.message}")
                        }
                    }
                }
                val details = buildList {
                    add("${parsed.chapters.size} chapters")
                    if (parsed.scannedPagesOcrCount > 0) {
                        add("AI OCR'd ${parsed.scannedPagesOcrCount} scanned pages")
                    }
                    if (parsed.cleanupStats.totalRemoved > 0) {
                        add("Removed ${parsed.cleanupStats.totalRemoved} watermarks/headers/page #s")
                    }
                }.joinToString(" · ")
                _importState.value = ImportUiState(
                    isImporting = false,
                    lastImportedBookId = bookId,
                    snackbarMessage = "Imported \"${parsed.title}\" ($details)"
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
                repository.getBookById(bookId)?.let { savedBook ->
                    viewModelScope.launch {
                        cloudRepository.upsertCloudBook(currentUserId, savedBook).onFailure { err ->
                            Log.w("MainViewModel", "Cloud sync skipped for sample book: ${err.message}")
                        }
                    }
                }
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
            resetChapterCompanionStates()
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
                    appContext.contentResolver.openOutputStream(destinationUri)?.use { out ->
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
            val existingBook = repository.getBookById(bookId)
            audioEngine.clearActiveBookIfMatches(bookId)
            repository.deleteBook(bookId)
            if (existingBook != null) {
                cloudRepository.deleteCloudBook(currentUserId, existingBook).onFailure { err ->
                    Log.w("MainViewModel", "Cloud delete skipped: ${err.message}")
                }
            }
            showSnackbar("Removed book from library.")
        }
    }

    fun addCurrentBookmark(note: String = "") {
        val state = playbackState.value
        val bookId = state.activeBookId ?: return
        val chapter = state.currentChapter ?: return
        val excerpt = state.paragraphs.getOrNull(state.currentParagraphIndex)?.take(140).orEmpty()
        val bookmarkEntity = BookmarkEntity(
            bookId = bookId,
            chapterIndex = state.currentChapterIndex,
            chapterTitle = chapter.title,
            paragraphIndex = state.currentParagraphIndex,
            positionMs = state.positionMs,
            excerpt = excerpt,
            note = note.trim()
        )
        viewModelScope.launch {
            repository.addBookmark(bookmarkEntity)
            cloudRepository.addCloudBookmark(
                userId = currentUserId,
                bookTitle = state.bookTitle.ifBlank { "Untitled Book" },
                bookmark = bookmarkEntity
            ).onFailure { err ->
                Log.w("MainViewModel", "Cloud bookmark sync skipped: ${err.message}")
            }
            showSnackbar("Bookmark saved in ${chapter.title}")
        }
    }

    fun syncAllLocalBooksToCloud() {
        viewModelScope.launch {
            val localBooks = books.value
            if (localBooks.isEmpty()) {
                showSnackbar("No local books to sync yet.")
                return@launch
            }
            var syncedCount = 0
            var failedCount = 0
            for (book in localBooks) {
                val res = cloudRepository.upsertCloudBook(currentUserId, book)
                if (res.isSuccess) syncedCount++ else failedCount++
            }
            val message = if (failedCount == 0) {
                "Synced $syncedCount book(s) to your Google cloud library."
            } else {
                "Synced $syncedCount book(s); $failedCount could not be synced."
            }
            showSnackbar(message)
        }
    }

    fun prepareForSignOut() {
        audioEngine.pause(abandonFocus = true)
        audioEngine.flushPlaybackProgress()
        syncActiveBookProgressToCloud()
    }

    private fun resetChapterCompanionStates() {
        activeQaJob?.cancel()
        _studyQaState.value = StudyQaUiState.Idle
        _aiCleanChapterState.value = AiCleanChapterUiState.Idle
    }

    private fun syncActiveBookProgressToCloud() {
        val activeId = playbackState.value.activeBookId ?: return
        viewModelScope.launch {
            val book = repository.getBookById(activeId) ?: return@launch
            cloudRepository.upsertCloudBook(currentUserId, book).onFailure { err ->
                Log.w("MainViewModel", "Background progress sync deferred: ${err.message}")
            }
        }
    }

    fun deleteBookmark(bookmarkId: Long) {
        viewModelScope.launch {
            repository.deleteBookmark(bookmarkId)
        }
    }

    // Playback controls
    fun togglePlayPause() {
        val wasPlaying = playbackState.value.isPlaying
        audioEngine.togglePlayPause()
        if (wasPlaying) syncActiveBookProgressToCloud()
    }
    fun play() = audioEngine.play()
    fun pause() {
        audioEngine.pause()
        syncActiveBookProgressToCloud()
    }
    fun seekToMs(ms: Long) = audioEngine.seekToMs(ms)
    fun skipDeltaMs(deltaMs: Long) = audioEngine.skipDeltaMs(deltaMs)
    fun selectChapter(index: Int, autoPlay: Boolean = true) {
        resetChapterCompanionStates()
        audioEngine.selectChapter(index, autoPlay)
        syncActiveBookProgressToCloud()
    }
    fun nextChapter() {
        resetChapterCompanionStates()
        audioEngine.nextChapter()
        syncActiveBookProgressToCloud()
    }
    fun previousChapter() {
        resetChapterCompanionStates()
        audioEngine.previousChapter()
        syncActiveBookProgressToCloud()
    }
    fun jumpToParagraph(index: Int) = audioEngine.jumpToParagraph(index)
    fun repeatCurrentParagraph() = audioEngine.repeatCurrentParagraph()
    fun setParagraphPauseMs(pauseMs: Long) = audioEngine.setParagraphPauseMs(pauseMs)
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

    fun setAiStudyCleanupEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setAiStudyCleanupEnabled(enabled) }
    }

    fun setReaderModeDefault(enabled: Boolean) {
        viewModelScope.launch { preferences.setReaderModeDefault(enabled) }
    }

    fun setReaderFontScale(scale: Float) {
        viewModelScope.launch { preferences.setReaderFontScale(scale) }
    }

    fun setDarkTheme(enabled: Boolean) {
        viewModelScope.launch { preferences.setDarkTheme(enabled) }
    }

    fun setThemePalette(palette: com.example.ui.theme.AppThemePalette) {
        viewModelScope.launch { preferences.setThemePalette(palette.id) }
    }

    // AI Study & Audio Lesson Companion Actions
    fun generateActiveChapterBrief() {
        val chapter = playbackState.value.currentChapter ?: return
        if (_lessonBriefState.value is LessonBriefUiState.Loading) return
        viewModelScope.launch {
            _lessonBriefState.value = LessonBriefUiState.Loading
            try {
                val brief = withContext(Dispatchers.IO) {
                    aiAssistant.generateLessonBrief(
                        chapterTitle = chapter.title,
                        chapterText = chapter.content
                    )
                }
                _lessonBriefState.value = LessonBriefUiState.Success(chapterId = chapter.id, brief = brief)
                val bookTitle = playbackState.value.bookTitle.ifBlank { "Untitled Book" }
                viewModelScope.launch {
                    cloudRepository.saveCloudLessonBrief(
                        userId = currentUserId,
                        bookTitle = bookTitle,
                        chapterTitle = chapter.title,
                        brief = brief
                    ).onFailure { err ->
                        Log.w("MainViewModel", "Cloud lesson brief sync skipped: ${err.message}")
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _lessonBriefState.value = LessonBriefUiState.Error(
                    t.message ?: "Could not generate lesson brief. Check your internet connection and try again."
                )
            }
        }
    }

    fun askActiveChapterQuestion(question: String) {
        val trimmed = question.trim()
        val chapter = playbackState.value.currentChapter ?: return
        if (trimmed.isBlank()) return

        activeQaJob?.cancel()
        activeQaJob = viewModelScope.launch {
            _studyQaState.value = StudyQaUiState.Loading
            try {
                val fullAnswer = withContext(Dispatchers.IO) {
                    aiAssistant.askChapterQuestionStream(
                        chapterTitle = chapter.title,
                        chapterText = chapter.content,
                        question = trimmed,
                        onPartialText = { partial ->
                            _studyQaState.value = StudyQaUiState.Streaming(partial)
                        }
                    )
                }
                _studyQaState.value = StudyQaUiState.Success(
                    fullAnswer.ifBlank { "No answer was returned. Please try rephrasing your question." }
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _studyQaState.value = StudyQaUiState.Error(
                    t.message ?: "Could not answer right now. Check your internet connection and try again."
                )
            }
        }
    }

    fun aiDeepCleanActiveChapter() {
        val state = playbackState.value
        val bookId = state.activeBookId ?: return
        val chapter = state.currentChapter ?: return
        if (_aiCleanChapterState.value is AiCleanChapterUiState.Cleaning) return

        viewModelScope.launch {
            _aiCleanChapterState.value = AiCleanChapterUiState.Cleaning
            try {
                val cleanedRaw = withContext(Dispatchers.IO) {
                    aiAssistant.deepCleanStudyText(chapter.content)
                }
                val normalized = TextCleaningUtils.normalizePlainText(cleanedRaw)
                val newWords = TextCleaningUtils.countWords(normalized)
                if (newWords < 5) {
                    throw IllegalStateException("AI returned insufficient text; original chapter was kept unchanged.")
                }
                withContext(Dispatchers.IO) {
                    repository.updateChapterContent(
                        chapterId = chapter.id,
                        content = normalized,
                        wordCount = newWords
                    )
                }
                val updatedChapters = withContext(Dispatchers.IO) {
                    repository.getChaptersForBook(bookId)
                }
                audioEngine.refreshLoadedBookChapters(bookId, updatedChapters)
                val diff = (chapter.wordCount - newWords).coerceAtLeast(0)
                val summary = if (diff > 0) {
                    "Chapter cleaned and saved! Removed ~$diff clutter words and refreshed Read-Along text."
                } else {
                    "Chapter polished and saved! Read-Along and narration text updated."
                }
                _aiCleanChapterState.value = AiCleanChapterUiState.Success(summary)
                showSnackbar("AI Deep Clean updated \"${chapter.title}\"")
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _aiCleanChapterState.value = AiCleanChapterUiState.Error(
                    t.message ?: "AI Deep Clean failed. Check your internet connection and try again."
                )
            }
        }
    }

    fun listenToCompanionText(text: String) {
        audioEngine.speakAdHocText(text)
    }

    fun stopCompanionSpeech() {
        audioEngine.stopAdHocSpeech()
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
