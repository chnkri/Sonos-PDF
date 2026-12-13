package com.example.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.example.data.AudiobookRepository
import com.example.data.BookEntity
import com.example.data.ChapterEntity
import com.example.data.StudioPreferences
import com.example.data.StudioSettings
import com.example.parser.TextCleaningUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class PlaybackMode {
    AUDIO_FILE,
    LIVE_TTS
}

data class PlaybackState(
    val activeBookId: Long? = null,
    val bookTitle: String = "",
    val author: String = "",
    val coverPath: String? = null,
    val format: String = "EPUB",
    val chapters: List<ChapterEntity> = emptyList(),
    val currentChapterIndex: Int = 0,
    val paragraphs: List<String> = emptyList(),
    val currentParagraphIndex: Int = 0,
    val isPlaying: Boolean = false,
    val pausedByAudioFocus: Boolean = false,
    val mode: PlaybackMode = PlaybackMode.LIVE_TTS,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val speechRate: Float = 1.0f,
    val pitch: Float = 1.0f,
    val paragraphPauseMs: Long = 0L,
    val sleepTimerRemainingSec: Int? = null,
    val sleepAtEndOfChapter: Boolean = false,
    val errorMessage: String? = null
) {
    val currentChapter: ChapterEntity?
        get() = chapters.getOrNull(currentChapterIndex)

    val hasAudioForCurrentChapter: Boolean
        get() = currentChapter?.audioFilePath?.let { File(it).exists() } == true
}

data class SynthesisProgressState(
    val isSynthesizing: Boolean = false,
    val bookId: Long? = null,
    val bookTitle: String = "",
    val currentChapterIndex: Int = 0,
    val totalChapters: Int = 0,
    val currentChapterTitle: String = "",
    val progress: Float = 0f,
    val statusText: String = "",
    val lastError: String? = null,
    val completedBookId: Long? = null
)

data class TtsStatusState(
    val isReady: Boolean = false,
    val activeEnginePackage: String = "",
    val activeEngineLabel: String = "Google Speech Services",
    val isGoogleEngineActive: Boolean = false,
    val availableEngines: List<TtsEngineOption> = emptyList(),
    val availableVoices: List<TtsVoiceOption> = emptyList(),
    val selectedVoiceName: String = "",
    val errorMessage: String? = null
)

class AudiobookAudioEngine(
    private val context: Context,
    private val repository: AudiobookRepository,
    private val preferences: StudioPreferences? = null
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val _playbackState = MutableStateFlow(PlaybackState())
    val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

    private val _synthesisState = MutableStateFlow(SynthesisProgressState())
    val synthesisState: StateFlow<SynthesisProgressState> = _synthesisState.asStateFlow()

    private val _ttsStatus = MutableStateFlow(TtsStatusState())
    val ttsStatus: StateFlow<TtsStatusState> = _ttsStatus.asStateFlow()

    private var liveTts: TextToSpeech? = null
    private var voiceMap: Map<String, Voice> = emptyMap()
    private var mediaPlayer: MediaPlayer? = null
    private var progressTickerJob: Job? = null
    private var paragraphPauseJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var synthesisJob: Job? = null

    private var currentVoiceName: String = ""
    private var currentSpeechRate: Float = 1.0f
    private var currentPitch: Float = 1.0f
    private var requestedEnginePackage: String = StudioSettings.GOOGLE_TTS_PACKAGE
    private var isInitialized = false

    // Audio focus & headset disconnect handling
    private var hasAudioFocus = false
    private var resumeOnFocusGain = false
    private var audioFocusRequest: AudioFocusRequest? = null
    private var noisyReceiverRegistered = false

    private val speechAudioAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                if (_playbackState.value.isPlaying) {
                    pause(abandonFocus = true)
                }
            }
        }
    }

    private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        scope.launch {
            when (focusChange) {
                AudioManager.AUDIOFOCUS_LOSS -> {
                    // Another media app (e.g. Spotify/YouTube) took permanent focus
                    resumeOnFocusGain = false
                    hasAudioFocus = false
                    if (_playbackState.value.isPlaying) {
                        pause(abandonFocus = true)
                    }
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                    // Another app is playing temporarily (call, Reel/TikTok, Maps nav prompt, voice note)
                    // Pause speech cleanly so the listener never misses words, and auto-resume when it ends
                    if (_playbackState.value.isPlaying) {
                        resumeOnFocusGain = true
                        pause(abandonFocus = false, markPausedByFocus = true)
                    }
                }
                AudioManager.AUDIOFOCUS_GAIN -> {
                    hasAudioFocus = true
                    if (resumeOnFocusGain) {
                        resumeOnFocusGain = false
                        _playbackState.update { it.copy(pausedByAudioFocus = false) }
                        play()
                    }
                }
            }
        }
    }

    private val activeLiveUtterancePrefix = "live_"

    fun initializeTtsIfNeeded(
        preferredEnginePackage: String = StudioSettings.GOOGLE_TTS_PACKAGE,
        preferredVoiceName: String = "",
        speechRate: Float = 1.0f,
        pitch: Float = 1.0f
    ) {
        if (isInitialized && liveTts != null) return
        isInitialized = true
        requestedEnginePackage = preferredEnginePackage
        currentVoiceName = preferredVoiceName
        currentSpeechRate = speechRate
        currentPitch = pitch
        _playbackState.update { it.copy(speechRate = speechRate, pitch = pitch) }
        bindLiveTts(preferredEnginePackage, allowFallback = true)
    }

    private fun bindLiveTts(enginePackage: String, allowFallback: Boolean) {
        liveTts?.stop()
        liveTts?.shutdown()
        liveTts = null

        val targetEngine = enginePackage.takeIf { it.isNotBlank() }
        val onInitListener = TextToSpeech.OnInitListener { status ->
            if (status == TextToSpeech.SUCCESS) {
                val tts = liveTts ?: return@OnInitListener
                configureLiveTtsListeners(tts)
                populateEnginesAndVoices(tts, targetEngine)
            } else if (allowFallback && targetEngine != null) {
                bindLiveTts("", allowFallback = false)
            } else {
                _ttsStatus.update {
                    it.copy(
                        isReady = false,
                        errorMessage = "Text-to-Speech engine is unavailable on this device."
                    )
                }
            }
        }

        liveTts = if (targetEngine != null) {
            TextToSpeech(appContext, onInitListener, targetEngine)
        } else {
            TextToSpeech(appContext, onInitListener)
        }
    }

    private fun configureLiveTtsListeners(tts: TextToSpeech) {
        tts.setAudioAttributes(speechAudioAttributes)
        tts.setSpeechRate(currentSpeechRate)
        tts.setPitch(currentPitch)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit

            override fun onDone(utteranceId: String?) {
                if (utteranceId != null && utteranceId.startsWith(activeLiveUtterancePrefix)) {
                    scope.launch {
                        onLiveParagraphCompleted(utteranceId)
                    }
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                if (utteranceId != null && utteranceId.startsWith(activeLiveUtterancePrefix)) {
                    scope.launch {
                        _playbackState.update { it.copy(isPlaying = false) }
                    }
                }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                if (utteranceId != null && utteranceId.startsWith(activeLiveUtterancePrefix)) {
                    scope.launch {
                        _playbackState.update { it.copy(isPlaying = false) }
                    }
                }
            }
        })
    }

    private fun populateEnginesAndVoices(tts: TextToSpeech, boundEngine: String?) {
        val rawEngines = runCatching { tts.engines }.getOrDefault(emptyList())
        val engines = rawEngines.map { info ->
            TtsEngineOption(
                packageName = info.name,
                label = info.label.ifBlank { info.name },
                isGoogleEngine = VoiceNameFormatter.isGoogleEngine(info.name)
            )
        }.sortedByDescending { it.isGoogleEngine }

        val activePkg = boundEngine?.takeIf { pkg -> engines.any { it.packageName == pkg } }
            ?: runCatching { tts.defaultEngine }.getOrNull().orEmpty()
        val activeEngineInfo = engines.firstOrNull { it.packageName == activePkg }

        val rawVoices = runCatching { tts.voices?.toList().orEmpty() }.getOrDefault(emptyList())
        val filteredVoices = rawVoices.filter { voice ->
            !voice.features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
        }.ifEmpty { rawVoices }

        voiceMap = filteredVoices.associateBy { it.name }

        val deviceLang = Locale.getDefault().language.lowercase()
        val formattedVoices = filteredVoices
            .map { VoiceNameFormatter.fromAndroidVoice(it) }
            .sortedWith(
                compareByDescending<TtsVoiceOption> { it.languageCode == deviceLang }
                    .thenByDescending { !it.isNetworkRequired }
                    .thenByDescending { it.qualityScore }
                    .thenBy { it.displayName }
            )

        val resolvedVoice = currentVoiceName.takeIf { it.isNotBlank() && voiceMap.containsKey(it) }
            ?: runCatching { tts.voice?.name }.getOrNull()?.takeIf { voiceMap.containsKey(it) }
            ?: formattedVoices.firstOrNull()?.name.orEmpty()

        if (resolvedVoice.isNotBlank()) {
            voiceMap[resolvedVoice]?.let { v ->
                runCatching { tts.voice = v }
            }
            currentVoiceName = resolvedVoice
        }

        _ttsStatus.value = TtsStatusState(
            isReady = true,
            activeEnginePackage = activePkg,
            activeEngineLabel = activeEngineInfo?.label ?: if (VoiceNameFormatter.isGoogleEngine(activePkg)) "Google Speech Services" else "System TTS",
            isGoogleEngineActive = VoiceNameFormatter.isGoogleEngine(activePkg),
            availableEngines = engines,
            availableVoices = formattedVoices,
            selectedVoiceName = resolvedVoice,
            errorMessage = null
        )
    }

    fun selectEngine(enginePackage: String) {
        requestedEnginePackage = enginePackage
        currentVoiceName = ""
        stopPlaybackInternal()
        bindLiveTts(enginePackage, allowFallback = true)
    }

    fun selectVoice(voiceName: String) {
        currentVoiceName = voiceName
        val tts = liveTts
        val voice = voiceMap[voiceName]
        if (tts != null && voice != null) {
            runCatching { tts.voice = voice }
        }
        _ttsStatus.update { it.copy(selectedVoiceName = voiceName) }

        val state = _playbackState.value
        if (state.isPlaying && state.mode == PlaybackMode.LIVE_TTS) {
            speakCurrentParagraph()
        }
    }

    fun updateSpeechRate(rate: Float) {
        val clamped = rate.coerceIn(0.5f, 2.0f)
        currentSpeechRate = clamped
        liveTts?.setSpeechRate(clamped)
        _playbackState.update { it.copy(speechRate = clamped) }

        val mp = mediaPlayer
        if (mp != null && _playbackState.value.mode == PlaybackMode.AUDIO_FILE) {
            applyMediaPlayerSpeed(mp, clamped)
        } else if (_playbackState.value.isPlaying && _playbackState.value.mode == PlaybackMode.LIVE_TTS) {
            speakCurrentParagraph()
        }
    }

    fun updatePitch(pitch: Float) {
        val clamped = pitch.coerceIn(0.6f, 1.5f)
        currentPitch = clamped
        liveTts?.setPitch(clamped)
        _playbackState.update { it.copy(pitch = clamped) }
        if (_playbackState.value.isPlaying && _playbackState.value.mode == PlaybackMode.LIVE_TTS) {
            speakCurrentParagraph()
        }
    }

    fun previewVoice(voiceName: String, sampleText: String) {
        val tts = liveTts ?: return
        if (_playbackState.value.isPlaying) {
            pause()
        }
        requestAudioFocus()
        voiceMap[voiceName]?.let { runCatching { tts.voice = it } }
        tts.setSpeechRate(currentSpeechRate)
        tts.setPitch(currentPitch)
        tts.speak(sampleText, TextToSpeech.QUEUE_FLUSH, Bundle(), "preview_${UUID.randomUUID()}")
    }

    /**
     * Speaks an ad-hoc study companion passage (such as an AI Audio Lesson Brief or Q&A answer)
     * using the user's selected narrator voice, speed, and pitch.
     */
    fun speakAdHocText(text: String) {
        val tts = liveTts
        if (tts == null || !_ttsStatus.value.isReady) {
            _playbackState.update {
                it.copy(errorMessage = "TTS engine is still initializing. Please try again in a moment.")
            }
            return
        }
        val clean = TextCleaningUtils.sanitizeForTts(text)
        if (clean.isBlank()) return

        if (_playbackState.value.isPlaying) {
            pause()
        }
        requestAudioFocus()
        voiceMap[currentVoiceName]?.let { runCatching { tts.voice = it } }
        tts.setSpeechRate(currentSpeechRate)
        tts.setPitch(currentPitch)

        val chunks = TextCleaningUtils.splitIntoParagraphs(clean, maxChunkChars = 1200)
            .ifEmpty { listOf(clean) }
        chunks.forEachIndexed { idx, chunk ->
            val mode = if (idx == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            tts.speak(chunk, mode, Bundle(), "brief_${idx}_${UUID.randomUUID()}")
        }
    }

    fun stopAdHocSpeech() {
        if (!_playbackState.value.isPlaying) {
            liveTts?.stop()
        }
    }

    fun loadBook(
        book: BookEntity,
        chapters: List<ChapterEntity>,
        startChapterIndex: Int? = null,
        startParagraphIndex: Int? = null,
        startPositionMs: Long? = null,
        preferredMode: PlaybackMode? = null,
        autoPlay: Boolean = false
    ) {
        if (chapters.isEmpty()) return
        stopPlaybackInternal()

        val chIdx = (startChapterIndex ?: book.currentChapterIndex).coerceIn(0, chapters.lastIndex)
        val chapter = chapters[chIdx]
        val paragraphs = TextCleaningUtils.splitIntoParagraphs(chapter.content)
        val paraIdx = (startParagraphIndex ?: if (startChapterIndex == null) book.currentParagraphIndex else 0)
            .coerceIn(0, paragraphs.lastIndex.coerceAtLeast(0))

        val hasAudioFile = chapter.audioFilePath?.let { File(it).exists() } == true
        val initialMode = when {
            preferredMode == PlaybackMode.AUDIO_FILE && hasAudioFile -> PlaybackMode.AUDIO_FILE
            preferredMode == PlaybackMode.LIVE_TTS -> PlaybackMode.LIVE_TTS
            hasAudioFile && startParagraphIndex == null -> PlaybackMode.AUDIO_FILE
            else -> PlaybackMode.LIVE_TTS
        }
        val rawPosMs = when {
            startPositionMs != null -> startPositionMs.coerceAtLeast(0L)
            startChapterIndex == null -> book.currentAudioPositionMs.coerceAtLeast(0L)
            else -> 0L
        }
        val initialPosMs = if (initialMode == PlaybackMode.AUDIO_FILE) {
            if (chapter.audioDurationMs > 0L) rawPosMs.coerceAtMost(chapter.audioDurationMs) else rawPosMs
        } else {
            0L
        }

        _playbackState.value = PlaybackState(
            activeBookId = book.id,
            bookTitle = book.title,
            author = book.author,
            coverPath = book.coverImagePath,
            format = book.format,
            chapters = chapters,
            currentChapterIndex = chIdx,
            paragraphs = paragraphs,
            currentParagraphIndex = paraIdx,
            isPlaying = false,
            pausedByAudioFocus = false,
            mode = initialMode,
            positionMs = initialPosMs,
            durationMs = chapter.audioDurationMs,
            speechRate = currentSpeechRate,
            pitch = currentPitch,
            sleepTimerRemainingSec = _playbackState.value.sleepTimerRemainingSec,
            sleepAtEndOfChapter = _playbackState.value.sleepAtEndOfChapter
        )

        persistCurrentProgress()
        if (autoPlay) {
            play()
        }
    }

    suspend fun restoreLastSession(preferredBookId: Long, preferredModeName: String): Boolean {
        if (_playbackState.value.activeBookId != null) return true
        val book = (if (preferredBookId > 0L) repository.getBookById(preferredBookId) else null)
            ?: repository.getMostRecentlyPlayedBook()
            ?: return false
        val chapters = repository.getChaptersForBook(book.id)
        if (chapters.isEmpty()) return false
        val parsedMode = runCatching { PlaybackMode.valueOf(preferredModeName) }.getOrNull()
        withContext(Dispatchers.Main) {
            loadBook(
                book = book,
                chapters = chapters,
                preferredMode = parsedMode,
                autoPlay = false
            )
        }
        return true
    }

    fun clearActiveBookIfMatches(bookId: Long) {
        if (_playbackState.value.activeBookId != bookId) return
        pause(abandonFocus = true)
        _playbackState.value = PlaybackState(
            speechRate = currentSpeechRate,
            pitch = currentPitch
        )
        scope.launch(Dispatchers.IO) {
            preferences?.clearLastPlaybackSession()
        }
    }

    fun flushPlaybackProgress() {
        val mp = mediaPlayer
        if (mp != null && _playbackState.value.mode == PlaybackMode.AUDIO_FILE) {
            runCatching {
                val pos = mp.currentPosition.toLong()
                if (pos >= 0L) {
                    _playbackState.update { it.copy(positionMs = pos) }
                }
            }
        }
        persistCurrentProgress()
    }

    fun refreshLoadedBookChapters(bookId: Long, updatedChapters: List<ChapterEntity>) {
        val state = _playbackState.value
        if (state.activeBookId != bookId || updatedChapters.isEmpty()) return
        val safeIdx = state.currentChapterIndex.coerceIn(0, updatedChapters.lastIndex)
        val chapter = updatedChapters[safeIdx]
        val updatedParagraphs = TextCleaningUtils.splitIntoParagraphs(chapter.content)
        val safeParaIdx = state.currentParagraphIndex.coerceIn(0, updatedParagraphs.lastIndex.coerceAtLeast(0))
        _playbackState.update {
            it.copy(
                chapters = updatedChapters,
                paragraphs = updatedParagraphs,
                currentParagraphIndex = safeParaIdx,
                durationMs = if (it.mode == PlaybackMode.AUDIO_FILE) chapter.audioDurationMs else it.durationMs
            )
        }
    }

    fun switchPlaybackMode(mode: PlaybackMode) {
        val state = _playbackState.value
        if (state.activeBookId == null) return
        if (mode == PlaybackMode.AUDIO_FILE && !state.hasAudioForCurrentChapter) return
        val wasPlaying = state.isPlaying
        stopPlaybackInternal()
        val chapter = state.currentChapter
        _playbackState.update {
            it.copy(
                mode = mode,
                isPlaying = false,
                positionMs = 0L,
                durationMs = chapter?.audioDurationMs ?: 0L
            )
        }
        persistCurrentProgress()
        if (wasPlaying) play()
    }

    fun togglePlayPause() {
        if (_playbackState.value.isPlaying) pause() else play()
    }

    fun play() {
        val state = _playbackState.value
        if (state.activeBookId == null || state.chapters.isEmpty()) return

        if (!requestAudioFocus()) {
            _playbackState.update {
                it.copy(
                    isPlaying = false,
                    errorMessage = "Another app currently holds audio focus."
                )
            }
            return
        }

        resumeOnFocusGain = false
        _playbackState.update { it.copy(pausedByAudioFocus = false) }
        registerNoisyReceiver()
        // Keep playback alive when minimized or device is locked
        AudiobookPlaybackService.startOrSync(appContext)

        if (state.mode == PlaybackMode.AUDIO_FILE && state.hasAudioForCurrentChapter) {
            playAudioFile()
        } else {
            _playbackState.update { it.copy(mode = PlaybackMode.LIVE_TTS) }
            speakCurrentParagraph()
        }
    }

    fun pause(abandonFocus: Boolean = true, markPausedByFocus: Boolean = false) {
        val state = _playbackState.value
        if (state.mode == PlaybackMode.AUDIO_FILE) {
            mediaPlayer?.let { mp ->
                if (mp.isPlaying) {
                    mp.pause()
                    _playbackState.update { it.copy(positionMs = mp.currentPosition.toLong()) }
                }
            }
            progressTickerJob?.cancel()
        } else {
            paragraphPauseJob?.cancel()
            liveTts?.stop()
        }
        unregisterNoisyReceiver()
        if (abandonFocus) {
            resumeOnFocusGain = false
            abandonAudioFocus()
        }
        _playbackState.update {
            it.copy(
                isPlaying = false,
                pausedByAudioFocus = markPausedByFocus
            )
        }
        persistCurrentProgress()
    }

    fun seekToMs(targetMs: Long) {
        val state = _playbackState.value
        if (state.mode == PlaybackMode.AUDIO_FILE) {
            val maxDur = state.durationMs.coerceAtLeast(0L)
            val clamped = if (maxDur > 0L) targetMs.coerceIn(0L, maxDur) else targetMs.coerceAtLeast(0L)
            mediaPlayer?.seekTo(clamped.toInt())
            _playbackState.update { it.copy(positionMs = clamped) }
            persistCurrentProgress()
        }
    }

    fun skipDeltaMs(deltaMs: Long) {
        val state = _playbackState.value
        if (state.mode == PlaybackMode.AUDIO_FILE) {
            val newPos = (state.positionMs + deltaMs).coerceIn(0L, state.durationMs.coerceAtLeast(0L))
            mediaPlayer?.seekTo(newPos.toInt())
            _playbackState.update { it.copy(positionMs = newPos) }
            persistCurrentProgress()
        } else {
            val step = if (deltaMs < 0) -1 else 1
            jumpToParagraph((state.currentParagraphIndex + step).coerceIn(0, state.paragraphs.lastIndex.coerceAtLeast(0)))
        }
    }

    fun jumpToParagraph(paragraphIndex: Int) {
        val state = _playbackState.value
        if (state.paragraphs.isEmpty()) return
        val safeIdx = paragraphIndex.coerceIn(0, state.paragraphs.lastIndex)
        stopPlaybackInternal()
        _playbackState.update {
            it.copy(
                mode = PlaybackMode.LIVE_TTS,
                currentParagraphIndex = safeIdx,
                isPlaying = false
            )
        }
        play()
    }

    fun repeatCurrentParagraph() {
        val state = _playbackState.value
        if (state.mode == PlaybackMode.AUDIO_FILE) {
            skipDeltaMs(-10_000L)
        } else if (state.paragraphs.isNotEmpty()) {
            jumpToParagraph(state.currentParagraphIndex)
        }
    }

    fun setParagraphPauseMs(pauseMs: Long) {
        val clamped = pauseMs.coerceIn(0L, 5_000L)
        _playbackState.update { it.copy(paragraphPauseMs = clamped) }
    }

    fun selectChapter(chapterIndex: Int, autoPlay: Boolean = true) {
        val state = _playbackState.value
        if (state.chapters.isEmpty()) return
        val safeIdx = chapterIndex.coerceIn(0, state.chapters.lastIndex)
        stopPlaybackInternal()

        val chapter = state.chapters[safeIdx]
        val paragraphs = TextCleaningUtils.splitIntoParagraphs(chapter.content)
        val canUseAudio = state.mode == PlaybackMode.AUDIO_FILE &&
            chapter.audioFilePath?.let { File(it).exists() } == true

        _playbackState.update {
            it.copy(
                currentChapterIndex = safeIdx,
                paragraphs = paragraphs,
                currentParagraphIndex = 0,
                positionMs = 0L,
                durationMs = chapter.audioDurationMs,
                mode = if (canUseAudio) PlaybackMode.AUDIO_FILE else PlaybackMode.LIVE_TTS,
                isPlaying = false
            )
        }
        persistCurrentProgress()
        if (autoPlay) play()
    }

    fun nextChapter() {
        val state = _playbackState.value
        if (state.currentChapterIndex + 1 < state.chapters.size) {
            selectChapter(state.currentChapterIndex + 1, autoPlay = state.isPlaying)
        }
    }

    fun previousChapter() {
        val state = _playbackState.value
        if (state.currentChapterIndex > 0) {
            selectChapter(state.currentChapterIndex - 1, autoPlay = state.isPlaying)
        } else {
            selectChapter(0, autoPlay = state.isPlaying)
        }
    }

    fun setSleepTimerMinutes(minutes: Int?) {
        sleepTimerJob?.cancel()
        if (minutes == null) {
            _playbackState.update { it.copy(sleepTimerRemainingSec = null, sleepAtEndOfChapter = false) }
            return
        }
        if (minutes == -1) {
            _playbackState.update { it.copy(sleepTimerRemainingSec = null, sleepAtEndOfChapter = true) }
            return
        }
        val totalSeconds = minutes * 60
        _playbackState.update { it.copy(sleepTimerRemainingSec = totalSeconds, sleepAtEndOfChapter = false) }
        sleepTimerJob = scope.launch {
            var remaining = totalSeconds
            while (remaining > 0 && isActive) {
                delay(1000L)
                remaining--
                _playbackState.update { it.copy(sleepTimerRemainingSec = remaining) }
            }
            if (isActive) {
                pause()
                _playbackState.update { it.copy(sleepTimerRemainingSec = null) }
            }
        }
    }

    private fun requestAudioFocus(): Boolean {
        if (hasAudioFocus) return true
        val granted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(speechAudioAttributes)
                .setAcceptsDelayedFocusGain(true)
                .setWillPauseWhenDucked(true)
                .setOnAudioFocusChangeListener(audioFocusChangeListener)
                .build()
            audioFocusRequest = req
            audioManager.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                audioFocusChangeListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN
            ) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
        hasAudioFocus = granted
        return granted
    }

    private fun abandonAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
            audioFocusRequest = null
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(audioFocusChangeListener)
        }
        hasAudioFocus = false
    }

    private fun registerNoisyReceiver() {
        if (noisyReceiverRegistered) return
        runCatching {
            val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.registerReceiver(becomingNoisyReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                appContext.registerReceiver(becomingNoisyReceiver, filter)
            }
            noisyReceiverRegistered = true
        }
    }

    private fun unregisterNoisyReceiver() {
        if (!noisyReceiverRegistered) return
        runCatching {
            appContext.unregisterReceiver(becomingNoisyReceiver)
        }
        noisyReceiverRegistered = false
    }

    private fun playAudioFile() {
        val state = _playbackState.value
        val filePath = state.currentChapter?.audioFilePath ?: return
        val file = File(filePath)
        if (!file.exists()) {
            _playbackState.update { it.copy(mode = PlaybackMode.LIVE_TTS) }
            speakCurrentParagraph()
            return
        }

        val existing = mediaPlayer
        if (existing != null && !existing.isPlaying) {
            applyMediaPlayerSpeed(existing, currentSpeechRate)
            existing.start()
            _playbackState.update { it.copy(isPlaying = true) }
            startMediaProgressTicker()
            return
        }

        releaseMediaPlayer()
        try {
            val mp = MediaPlayer().apply {
                setAudioAttributes(speechAudioAttributes)
                setWakeMode(appContext, PowerManager.PARTIAL_WAKE_LOCK)
                setDataSource(file.absolutePath)
                prepare()
                if (state.positionMs > 0 && state.positionMs < duration - 500) {
                    seekTo(state.positionMs.toInt())
                }
                applyMediaPlayerSpeed(this, currentSpeechRate)
                setOnCompletionListener {
                    scope.launch { onChapterPlaybackFinished() }
                }
                start()
            }
            mediaPlayer = mp
            _playbackState.update {
                it.copy(
                    isPlaying = true,
                    durationMs = mp.duration.toLong().coerceAtLeast(state.durationMs),
                    errorMessage = null
                )
            }
            startMediaProgressTicker()
        } catch (e: Exception) {
            releaseMediaPlayer()
            _playbackState.update {
                it.copy(
                    isPlaying = false,
                    errorMessage = "Could not play audio file: ${e.message}"
                )
            }
        }
    }

    private fun applyMediaPlayerSpeed(mp: MediaPlayer, speed: Float) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            runCatching {
                val params = mp.playbackParams
                params.speed = speed.coerceIn(0.5f, 2.0f)
                mp.playbackParams = params
            }
        }
    }

    private fun startMediaProgressTicker() {
        progressTickerJob?.cancel()
        progressTickerJob = scope.launch {
            var tick = 0
            while (isActive) {
                val mp = mediaPlayer ?: break
                if (mp.isPlaying) {
                    val pos = mp.currentPosition.toLong()
                    val dur = mp.duration.toLong().coerceAtLeast(1L)
                    val paraCount = _playbackState.value.paragraphs.size
                    val estPara = if (paraCount > 0) {
                        ((pos.toFloat() / dur.toFloat()) * paraCount).toInt().coerceIn(0, paraCount - 1)
                    } else 0
                    _playbackState.update {
                        it.copy(
                            positionMs = pos,
                            durationMs = dur,
                            currentParagraphIndex = estPara
                        )
                    }
                    if (++tick % 8 == 0) persistCurrentProgress()
                }
                delay(250L)
            }
        }
    }

    private fun speakCurrentParagraph() {
        val tts = liveTts
        val state = _playbackState.value
        if (tts == null || !_ttsStatus.value.isReady) {
            _playbackState.update {
                it.copy(
                    isPlaying = false,
                    errorMessage = "TTS engine is still initializing. Please try again in a moment."
                )
            }
            return
        }
        val rawParagraph = state.paragraphs.getOrNull(state.currentParagraphIndex)
        if (rawParagraph.isNullOrBlank()) {
            onChapterPlaybackFinished()
            return
        }
        val speakable = TextCleaningUtils.sanitizeForTts(rawParagraph)
        if (speakable.isBlank()) {
            val nextPara = state.currentParagraphIndex + 1
            if (nextPara < state.paragraphs.size) {
                _playbackState.update { it.copy(currentParagraphIndex = nextPara) }
                speakCurrentParagraph()
            } else {
                onChapterPlaybackFinished()
            }
            return
        }

        voiceMap[currentVoiceName]?.let { runCatching { tts.voice = it } }
        tts.setSpeechRate(currentSpeechRate)
        tts.setPitch(currentPitch)

        val utteranceId = "${activeLiveUtterancePrefix}${state.currentChapterIndex}_${state.currentParagraphIndex}_${System.currentTimeMillis()}"
        _playbackState.update { it.copy(isPlaying = true, errorMessage = null) }
        tts.speak(speakable, TextToSpeech.QUEUE_FLUSH, Bundle(), utteranceId)
        persistCurrentProgress()
    }

    private fun onLiveParagraphCompleted(utteranceId: String) {
        val state = _playbackState.value
        if (!state.isPlaying || state.mode != PlaybackMode.LIVE_TTS) return
        val expectedPrefix = "${activeLiveUtterancePrefix}${state.currentChapterIndex}_${state.currentParagraphIndex}_"
        if (!utteranceId.startsWith(expectedPrefix)) return

        val nextPara = state.currentParagraphIndex + 1
        if (nextPara < state.paragraphs.size) {
            val pauseMs = state.paragraphPauseMs
            if (pauseMs > 0L) {
                paragraphPauseJob?.cancel()
                paragraphPauseJob = scope.launch {
                    delay(pauseMs)
                    val latest = _playbackState.value
                    if (latest.isPlaying && latest.mode == PlaybackMode.LIVE_TTS && latest.currentParagraphIndex == state.currentParagraphIndex) {
                        _playbackState.update { it.copy(currentParagraphIndex = nextPara) }
                        speakCurrentParagraph()
                    }
                }
            } else {
                _playbackState.update { it.copy(currentParagraphIndex = nextPara) }
                speakCurrentParagraph()
            }
        } else {
            onChapterPlaybackFinished()
        }
    }

    private fun onChapterPlaybackFinished() {
        val state = _playbackState.value
        if (state.sleepAtEndOfChapter) {
            pause(abandonFocus = true)
            _playbackState.update { it.copy(sleepAtEndOfChapter = false) }
            return
        }
        if (state.currentChapterIndex + 1 < state.chapters.size) {
            selectChapter(state.currentChapterIndex + 1, autoPlay = true)
        } else {
            pause(abandonFocus = true)
        }
    }

    private fun stopPlaybackInternal() {
        progressTickerJob?.cancel()
        paragraphPauseJob?.cancel()
        releaseMediaPlayer()
        liveTts?.stop()
    }

    private fun releaseMediaPlayer() {
        runCatching {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null
    }

    private fun persistCurrentProgress() {
        val state = _playbackState.value
        val bookId = state.activeBookId ?: return
        scope.launch(Dispatchers.IO) {
            repository.updatePlaybackProgress(
                bookId = bookId,
                chapterIndex = state.currentChapterIndex,
                paragraphIndex = state.currentParagraphIndex,
                positionMs = state.positionMs
            )
            preferences?.setLastPlaybackSession(bookId, state.mode.name)
        }
    }

    /**
     * Synthesizes a full audiobook from all chapters into real offline WAV files
     * (per-chapter WAV + merged full-book WAV) using the active Google TTS engine & selected voice.
     * Uses streaming per-chapter chunking, TTS sanitization, automatic split-and-retry on failed chunks,
     * and a partial WakeLock so long study textbooks complete reliably even when the screen locks.
     */
    fun synthesizeAudiobook(book: BookEntity, chapters: List<ChapterEntity>) {
        if (_synthesisState.value.isSynthesizing) return
        if (chapters.isEmpty()) return

        synthesisJob = scope.launch(Dispatchers.IO) {
            var synthTts: TextToSpeech? = null
            var synthWakeLock: PowerManager.WakeLock? = null
            val pendingUtterances = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()
            val bookDir = File(appContext.filesDir, "audiobooks/book_${book.id}").apply { mkdirs() }
            val tempDir = File(bookDir, "tmp").apply { mkdirs() }

            try {
                // Keep CPU awake while synthesizing long study textbooks so Android does not throttle TTS
                runCatching {
                    val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
                    synthWakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SonosPdf:AudiobookSynthesis")?.apply {
                        setReferenceCounted(false)
                        acquire(2 * 60 * 60 * 1000L)
                    }
                }

                _synthesisState.value = SynthesisProgressState(
                    isSynthesizing = true,
                    bookId = book.id,
                    bookTitle = book.title,
                    currentChapterIndex = 0,
                    totalChapters = chapters.size,
                    currentChapterTitle = chapters.first().title,
                    progress = 0.02f,
                    statusText = "Initializing ${_ttsStatus.value.activeEngineLabel}..."
                )
                repository.updateBookAudioStatus(book.id, BookEntity.AUDIO_STATUS_BUILDING, null)

                val ttsReady = CompletableDeferred<Boolean>()
                val enginePkg = _ttsStatus.value.activeEnginePackage.ifBlank { requestedEnginePackage }

                withContext(Dispatchers.Main) {
                    val listener = TextToSpeech.OnInitListener { status ->
                        ttsReady.complete(status == TextToSpeech.SUCCESS)
                    }
                    synthTts = if (enginePkg.isNotBlank()) {
                        TextToSpeech(appContext, listener, enginePkg)
                    } else {
                        TextToSpeech(appContext, listener)
                    }
                }

                val ok = withTimeoutOrNull(15_000L) { ttsReady.await() } == true
                val tts = synthTts
                if (!ok || tts == null) {
                    throw IllegalStateException("Could not initialize the TTS engine for audio synthesis.")
                }

                tts.setSpeechRate(currentSpeechRate)
                tts.setPitch(currentPitch)
                if (currentVoiceName.isNotBlank()) {
                    val match = runCatching {
                        tts.voices?.firstOrNull { it.name == currentVoiceName }
                    }.getOrNull()
                    if (match != null) {
                        runCatching { tts.voice = match }
                    }
                }

                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit
                    override fun onDone(utteranceId: String?) {
                        utteranceId?.let { pendingUtterances.remove(it)?.complete(true) }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        utteranceId?.let { pendingUtterances.remove(it)?.complete(false) }
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        utteranceId?.let { pendingUtterances.remove(it)?.complete(false) }
                    }
                })

                val chapterWavFiles = mutableListOf<File>()
                val totalChapters = chapters.size.coerceAtLeast(1)

                // Process one chapter at a time to keep memory footprint tiny on massive textbooks
                for ((chIdx, chapter) in chapters.withIndex()) {
                    if (!isActive) throw CancellationException()

                    val introTitle = TextCleaningUtils.sanitizeForTts(chapter.title)
                    val bodyChunks = TextCleaningUtils.splitIntoParagraphs(chapter.content, maxChunkChars = 1050)
                        .map { TextCleaningUtils.sanitizeForTts(it) }
                        .filter { it.isNotBlank() }
                    val chunks = buildList {
                        if (introTitle.isNotBlank()) add(introTitle)
                        addAll(bodyChunks)
                    }
                    if (chunks.isEmpty()) continue

                    val chunkFiles = mutableListOf<File>()

                    _synthesisState.update {
                        it.copy(
                            currentChapterIndex = chIdx,
                            currentChapterTitle = chapter.title,
                            statusText = "Synthesizing Chapter ${chIdx + 1} of $totalChapters"
                        )
                    }

                    for ((chunkIdx, chunkText) in chunks.withIndex()) {
                        if (!isActive) throw CancellationException()
                        val produced = synthesizeChunkWithRetry(
                            tts = tts,
                            pendingUtterances = pendingUtterances,
                            text = chunkText,
                            tempDir = tempDir,
                            prefix = "ch${chIdx}_p${chunkIdx}",
                            bookId = book.id
                        )
                        chunkFiles.addAll(produced)

                        val chapterFraction = (chunkIdx + 1).toFloat() / chunks.size.coerceAtLeast(1).toFloat()
                        val pct = ((chIdx + chapterFraction) / totalChapters.toFloat()) * 0.92f
                        _synthesisState.update {
                            it.copy(
                                progress = pct.coerceIn(0.03f, 0.92f),
                                statusText = "Chapter ${chIdx + 1}/$totalChapters · Part ${chunkIdx + 1}/${chunks.size}"
                            )
                        }
                    }

                    if (chunkFiles.isNotEmpty()) {
                        val chapterOut = File(bookDir, "chapter_${chIdx + 1}.wav")
                        val durationMs = WavAudioMerger.mergeWavFiles(
                            inputFiles = chunkFiles,
                            outputFile = chapterOut,
                            pauseBetweenMs = 280
                        )
                        if (chapterOut.exists() && chapterOut.length() > 44L) {
                            chapterWavFiles.add(chapterOut)
                            repository.updateChapterAudio(chapter.id, chapterOut.absolutePath, durationMs)
                        }
                        chunkFiles.forEach { it.delete() }
                    }
                }

                if (chapterWavFiles.isEmpty()) {
                    throw IllegalStateException(
                        "No audio output was produced by the TTS engine. Try selecting an offline local Google TTS voice."
                    )
                }

                val safeBookName = book.title
                    .replace(Regex("[^a-zA-Z0-9._ -]"), "")
                    .trim()
                    .replace(Regex("\\s+"), "_")
                    .take(40)
                    .ifBlank { "audiobook_${book.id}" }

                val estimatedMergedSize = WavAudioMerger.estimateMergedDataBytes(chapterWavFiles, pauseBetweenMs = 900)
                val finalCombinedPath: String
                val completionMessage: String

                if (estimatedMergedSize <= WavAudioMerger.MAX_WAV_DATA_BYTES) {
                    _synthesisState.update {
                        it.copy(
                            progress = 0.96f,
                            statusText = "Mastering full audiobook WAV..."
                        )
                    }
                    val combinedOut = File(bookDir, "${safeBookName}.wav")
                    WavAudioMerger.mergeWavFiles(
                        inputFiles = chapterWavFiles,
                        outputFile = combinedOut,
                        pauseBetweenMs = 900
                    )
                    finalCombinedPath = combinedOut.absolutePath
                    completionMessage = "Audiobook ready!"
                } else {
                    // Massive multi-hour textbook: keep every chapter WAV valid & playable without exceeding 2GB WAV RIFF limit
                    finalCombinedPath = chapterWavFiles.first().absolutePath
                    completionMessage = "Audiobook ready (${chapterWavFiles.size} chapter audio files)!"
                }

                repository.updateBookAudioStatus(
                    bookId = book.id,
                    status = BookEntity.AUDIO_STATUS_READY,
                    combinedAudioPath = finalCombinedPath
                )

                val updatedChapters = repository.getChaptersForBook(book.id)
                withContext(Dispatchers.Main) {
                    refreshLoadedBookChapters(book.id, updatedChapters)
                }

                _synthesisState.value = SynthesisProgressState(
                    isSynthesizing = false,
                    bookId = null,
                    completedBookId = book.id,
                    progress = 1f,
                    statusText = completionMessage
                )
            } catch (_: CancellationException) {
                repository.updateBookAudioStatus(book.id, BookEntity.AUDIO_STATUS_TEXT_ONLY, null)
                _synthesisState.value = SynthesisProgressState(
                    isSynthesizing = false,
                    statusText = "Synthesis canceled"
                )
            } catch (_: OutOfMemoryError) {
                System.gc()
                repository.updateBookAudioStatus(book.id, BookEntity.AUDIO_STATUS_TEXT_ONLY, null)
                _synthesisState.value = SynthesisProgressState(
                    isSynthesizing = false,
                    lastError = "Device ran low on memory during synthesis. Close background apps and try again."
                )
            } catch (t: Throwable) {
                repository.updateBookAudioStatus(book.id, BookEntity.AUDIO_STATUS_TEXT_ONLY, null)
                _synthesisState.value = SynthesisProgressState(
                    isSynthesizing = false,
                    lastError = t.message ?: "Audio synthesis failed."
                )
            } finally {
                runCatching {
                    val wl = synthWakeLock
                    if (wl != null && wl.isHeld) wl.release()
                }
                tempDir.deleteRecursively()
                pendingUtterances.clear()
                withContext(Dispatchers.Main) {
                    runCatching {
                        synthTts?.stop()
                        synthTts?.shutdown()
                    }
                }
            }
        }
    }

    /**
     * Synthesizes one TTS chunk to a WAV file; if Google TTS fails or times out on a dense study
     * paragraph, automatically splits the text in half and retries each part so audio is never lost.
     */
    private suspend fun synthesizeChunkWithRetry(
        tts: TextToSpeech,
        pendingUtterances: ConcurrentHashMap<String, CompletableDeferred<Boolean>>,
        text: String,
        tempDir: File,
        prefix: String,
        bookId: Long,
        allowSplitRetry: Boolean = true
    ): List<File> {
        val singleFile = File(tempDir, "${prefix}.wav")
        if (synthesizeSingleUtterance(tts, pendingUtterances, text, singleFile, bookId, prefix)) {
            return listOf(singleFile)
        }
        singleFile.delete()

        if (!allowSplitRetry || text.length < 140) {
            return emptyList()
        }

        // Split cleanly near midpoint at a sentence or word boundary and retry each half
        val mid = text.length / 2
        val splitPos = text.lastIndexOf(". ", mid).takeIf { it > 40 }?.plus(1)
            ?: text.lastIndexOf(' ', mid).takeIf { it > 40 }
            ?: mid
        val firstHalf = TextCleaningUtils.sanitizeForTts(text.substring(0, splitPos))
        val secondHalf = TextCleaningUtils.sanitizeForTts(text.substring(splitPos))

        val results = mutableListOf<File>()
        if (firstHalf.isNotBlank()) {
            results.addAll(
                synthesizeChunkWithRetry(
                    tts, pendingUtterances, firstHalf, tempDir, "${prefix}_a", bookId, allowSplitRetry = false
                )
            )
        }
        if (secondHalf.isNotBlank()) {
            results.addAll(
                synthesizeChunkWithRetry(
                    tts, pendingUtterances, secondHalf, tempDir, "${prefix}_b", bookId, allowSplitRetry = false
                )
            )
        }
        return results
    }

    private suspend fun synthesizeSingleUtterance(
        tts: TextToSpeech,
        pendingUtterances: ConcurrentHashMap<String, CompletableDeferred<Boolean>>,
        text: String,
        outputFile: File,
        bookId: Long,
        tag: String
    ): Boolean {
        val utteranceId = "synth_${bookId}_${tag}_${UUID.randomUUID()}"
        val deferred = CompletableDeferred<Boolean>()
        pendingUtterances[utteranceId] = deferred

        val result = runCatching {
            tts.synthesizeToFile(text, Bundle(), outputFile, utteranceId)
        }.getOrDefault(TextToSpeech.ERROR)

        if (result != TextToSpeech.SUCCESS) {
            pendingUtterances.remove(utteranceId)
            return false
        }

        val finished = withTimeoutOrNull(45_000L) { deferred.await() } == true
        pendingUtterances.remove(utteranceId)
        return finished && outputFile.exists() && outputFile.length() > 44L
    }

    fun cancelSynthesis() {
        synthesisJob?.cancel()
    }

    fun clearSynthesisMessage() {
        _synthesisState.update { it.copy(lastError = null, completedBookId = null) }
    }

    fun clearPlaybackError() {
        _playbackState.update { it.copy(errorMessage = null) }
    }

    fun release() {
        synthesisJob?.cancel()
        sleepTimerJob?.cancel()
        unregisterNoisyReceiver()
        abandonAudioFocus()
        stopPlaybackInternal()
        runCatching { liveTts?.shutdown() }
        liveTts = null
        scope.cancel()
    }
}
