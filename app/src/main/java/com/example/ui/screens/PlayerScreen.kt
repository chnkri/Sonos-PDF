package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Forward30
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ai.AiCleanChapterUiState
import com.example.ai.LessonBriefUiState
import com.example.ai.StudyQaUiState
import com.example.audio.PlaybackMode
import com.example.audio.PlaybackState
import com.example.audio.TtsStatusState
import com.example.ui.components.AiStudyCompanionSheet
import com.example.ui.components.BookCoverArt
import com.example.ui.components.Formatters
import com.example.ui.components.LiveSoundwaveVisualizer
import com.example.ui.components.neonStudioBorderBrush
import com.example.ui.components.primaryGradientBrush
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalStudioAccents
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    playbackState: PlaybackState,
    ttsStatus: TtsStatusState,
    defaultReaderMode: Boolean,
    readerFontScale: Float,
    lessonBriefState: LessonBriefUiState,
    studyQaState: StudyQaUiState,
    aiCleanChapterState: AiCleanChapterUiState,
    onBack: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekMs: (Long) -> Unit,
    onSkipDeltaMs: (Long) -> Unit,
    onPreviousChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onSelectChapter: (Int) -> Unit,
    onJumpToParagraph: (Int) -> Unit,
    onRepeatParagraph: () -> Unit,
    onParagraphPauseChange: (Long) -> Unit,
    onSwitchMode: (PlaybackMode) -> Unit,
    onSpeechRateChange: (Float) -> Unit,
    onSelectVoice: (String) -> Unit,
    onAddBookmark: () -> Unit,
    onSetSleepTimer: (Int?) -> Unit,
    onReaderFontScaleChange: (Float) -> Unit,
    onGenerateLessonBrief: () -> Unit,
    onAskChapterQuestion: (String) -> Unit,
    onAiDeepCleanChapter: () -> Unit,
    onListenCompanionText: (String) -> Unit,
    onStopCompanionSpeech: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showReaderMode by remember(defaultReaderMode) { mutableStateOf(defaultReaderMode) }
    var keepScreenAwake by remember { mutableStateOf(true) }
    var showChaptersSheet by remember { mutableStateOf(false) }
    var showSleepSheet by remember { mutableStateOf(false) }
    var showSpeedSheet by remember { mutableStateOf(false) }
    var showVoiceSheet by remember { mutableStateOf(false) }
    var showAiCompanionSheet by remember { mutableStateOf(false) }

    val view = LocalView.current
    DisposableEffect(view, keepScreenAwake, showReaderMode) {
        view.keepScreenOn = keepScreenAwake && showReaderMode
        onDispose {
            view.keepScreenOn = false
        }
    }

    val accents = LocalStudioAccents.current
    val primaryGradient = primaryGradientBrush()
    val scheme = MaterialTheme.colorScheme

    val pulseTransition = rememberInfiniteTransition(label = "stageAura")
    val auraPulse by pulseTransition.animateFloat(
        initialValue = 0.20f,
        targetValue = 0.34f,
        animationSpec = infiniteRepeatable(tween(2400), RepeatMode.Reverse),
        label = "auraAlpha"
    )
    val activeAuraAlpha = if (playbackState.isPlaying) auraPulse else 0.16f

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(scheme.background)
            .drawBehind {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            scheme.primary.copy(alpha = activeAuraAlpha),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.50f, size.height * 0.25f),
                        radius = size.maxDimension * 0.58f
                    )
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            scheme.secondary.copy(alpha = activeAuraAlpha * 0.55f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.18f, size.height * 0.55f),
                        radius = size.maxDimension * 0.45f
                    )
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            scheme.tertiary.copy(alpha = activeAuraAlpha * 0.5f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.85f, size.height * 0.60f),
                        radius = size.maxDimension * 0.48f
                    )
                )
            }
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
                .padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("player_collapse_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.cd_back),
                        modifier = Modifier.size(30.dp)
                    )
                }

                // Mode Switcher Pill (WAV Audio File vs Live Google TTS)
                Surface(
                    color = scheme.surface,
                    border = BorderStroke(1.dp, scheme.outline),
                    shape = RoundedCornerShape(22.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        val isWav = playbackState.mode == PlaybackMode.AUDIO_FILE
                        ModeChip(
                            label = "Live TTS",
                            selected = !isWav,
                            enabled = true,
                            onClick = { onSwitchMode(PlaybackMode.LIVE_TTS) }
                        )
                        ModeChip(
                            label = "Audio WAV",
                            selected = isWav,
                            enabled = playbackState.hasAudioForCurrentChapter,
                            onClick = { onSwitchMode(PlaybackMode.AUDIO_FILE) }
                        )
                    }
                }

                IconButton(
                    onClick = { showReaderMode = !showReaderMode },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("player_toggle_reader_button")
                ) {
                    Icon(
                        imageVector = if (showReaderMode) Icons.Filled.Headphones else Icons.AutoMirrored.Filled.MenuBook,
                        contentDescription = stringResource(
                            if (showReaderMode) R.string.player_toggle_cover else R.string.player_toggle_reader
                        ),
                        tint = accents.highlightAccent
                    )
                }
            }

            if (playbackState.pausedByAudioFocus) {
                Surface(
                    color = scheme.tertiaryContainer,
                    border = BorderStroke(1.dp, scheme.tertiary.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    Text(
                        text = "Paused for another app · Will resume automatically",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = scheme.onTertiaryContainer
                        ),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            // Centerpiece: Floating Luminous Cover Art or Synchronized Follow-Along Text
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                if (showReaderMode) {
                    FollowAlongTextView(
                        paragraphs = playbackState.paragraphs,
                        activeIndex = playbackState.currentParagraphIndex,
                        fontScale = readerFontScale,
                        keepScreenAwake = keepScreenAwake,
                        onToggleKeepScreenAwake = { keepScreenAwake = !keepScreenAwake },
                        onRepeatParagraph = onRepeatParagraph,
                        onFontScaleChange = onReaderFontScaleChange,
                        onOpenAiStudy = { showAiCompanionSheet = true },
                        onParagraphClick = onJumpToParagraph
                    )
                } else {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        border = BorderStroke(1.5.dp, neonStudioBorderBrush()),
                        shadowElevation = 22.dp,
                        modifier = Modifier
                            .fillMaxWidth(0.66f)
                            .aspectRatio(0.73f)
                    ) {
                        BookCoverArt(
                            coverPath = playbackState.coverPath,
                            format = playbackState.format,
                            title = playbackState.bookTitle,
                            cornerRadius = 24.dp,
                            hasAudioReady = playbackState.hasAudioForCurrentChapter,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }

            // Dancing Acoustic Soundwave Visualizer
            LiveSoundwaveVisualizer(
                isPlaying = playbackState.isPlaying,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(8.dp))

            // Title & Chapter Metadata
            Text(
                text = playbackState.bookTitle.ifBlank { "No Book Loaded" },
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = playbackState.currentChapter?.title ?: playbackState.author,
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = scheme.onSurfaceVariant
                ),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(10.dp))

            // Timeline Scrubber (Smooth commit on release)
            if (playbackState.mode == PlaybackMode.AUDIO_FILE && playbackState.durationMs > 0L) {
                val dur = playbackState.durationMs.toFloat().coerceAtLeast(1f)
                var draggingMs by remember { mutableStateOf<Float?>(null) }
                val displayedMs = draggingMs ?: playbackState.positionMs.toFloat().coerceIn(0f, dur)

                Slider(
                    value = displayedMs,
                    onValueChange = { draggingMs = it },
                    onValueChangeFinished = {
                        draggingMs?.let { onSeekMs(it.toLong()) }
                        draggingMs = null
                    },
                    valueRange = 0f..dur,
                    colors = SliderDefaults.colors(
                        thumbColor = accents.gradientEnd,
                        activeTrackColor = scheme.primary,
                        inactiveTrackColor = scheme.surfaceVariant
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("player_seek_slider")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = Formatters.formatTimestampMs(displayedMs.toLong()),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = JetBrainsMonoFamily,
                            color = accents.highlightAccent
                        )
                    )
                    Text(
                        text = Formatters.formatTimestampMs(playbackState.durationMs),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = JetBrainsMonoFamily,
                            color = scheme.onSurfaceVariant
                        )
                    )
                }
            } else {
                val totalParas = playbackState.paragraphs.size.coerceAtLeast(1)
                val maxIdx = (totalParas - 1).coerceAtLeast(1).toFloat()
                var draggingPara by remember { mutableStateOf<Float?>(null) }
                val displayedPara = draggingPara ?: playbackState.currentParagraphIndex.toFloat().coerceIn(0f, maxIdx)

                Slider(
                    value = displayedPara,
                    onValueChange = { draggingPara = it },
                    onValueChangeFinished = {
                        draggingPara?.let { onJumpToParagraph(it.toInt()) }
                        draggingPara = null
                    },
                    valueRange = 0f..maxIdx,
                    colors = SliderDefaults.colors(
                        thumbColor = accents.gradientEnd,
                        activeTrackColor = scheme.primary,
                        inactiveTrackColor = scheme.surfaceVariant
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("player_paragraph_slider")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Passage ${displayedPara.toInt() + 1} / $totalParas",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = JetBrainsMonoFamily,
                            color = accents.highlightAccent
                        )
                    )
                    Text(
                        text = "Ch ${playbackState.currentChapterIndex + 1} / ${playbackState.chapters.size.coerceAtLeast(1)}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = JetBrainsMonoFamily,
                            color = scheme.onSurfaceVariant
                        )
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // Primary Transport Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onPreviousChapter,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("player_prev_chapter")
                ) {
                    Icon(
                        imageVector = Icons.Filled.SkipPrevious,
                        contentDescription = stringResource(R.string.cd_skip_previous),
                        modifier = Modifier.size(30.dp)
                    )
                }

                IconButton(
                    onClick = { onSkipDeltaMs(-15_000L) },
                    modifier = Modifier
                        .size(52.dp)
                        .testTag("player_rewind")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Replay10,
                        contentDescription = stringResource(R.string.cd_rewind),
                        modifier = Modifier.size(32.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .clip(CircleShape)
                        .background(primaryGradient)
                        .clickable(onClick = onTogglePlayPause)
                        .testTag("player_play_pause_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (playbackState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = stringResource(
                            if (playbackState.isPlaying) R.string.cd_pause else R.string.cd_play
                        ),
                        tint = accents.onGradient,
                        modifier = Modifier.size(40.dp)
                    )
                }

                IconButton(
                    onClick = { onSkipDeltaMs(30_000L) },
                    modifier = Modifier
                        .size(52.dp)
                        .testTag("player_forward")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Forward30,
                        contentDescription = stringResource(R.string.cd_forward),
                        modifier = Modifier.size(32.dp)
                    )
                }

                IconButton(
                    onClick = onNextChapter,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("player_next_chapter")
                ) {
                    Icon(
                        imageVector = Icons.Filled.SkipNext,
                        contentDescription = stringResource(R.string.cd_skip_next),
                        modifier = Modifier.size(30.dp)
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // Sleek Dark Glass Utility Dock
            Surface(
                color = scheme.surface,
                border = BorderStroke(1.dp, scheme.outline),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PlayerUtilityButton(
                        icon = Icons.Filled.Speed,
                        label = String.format(Locale.US, "%.2gx", playbackState.speechRate),
                        onClick = { showSpeedSheet = true },
                        testTag = "player_speed_button",
                        modifier = Modifier.weight(1f)
                    )
                    PlayerUtilityButton(
                        icon = Icons.Filled.RecordVoiceOver,
                        label = "Voice",
                        onClick = { showVoiceSheet = true },
                        testTag = "player_voice_button",
                        modifier = Modifier.weight(1f)
                    )
                    PlayerUtilityButton(
                        icon = Icons.Filled.AutoAwesome,
                        label = "AI Study",
                        highlighted = true,
                        onClick = { showAiCompanionSheet = true },
                        testTag = "player_ai_study_button",
                        modifier = Modifier.weight(1f)
                    )
                    PlayerUtilityButton(
                        icon = Icons.AutoMirrored.Filled.FormatListBulleted,
                        label = "Chaps",
                        onClick = { showChaptersSheet = true },
                        testTag = "player_chapters_button",
                        modifier = Modifier.weight(1f)
                    )
                    PlayerUtilityButton(
                        icon = Icons.Filled.BookmarkAdd,
                        label = "Save",
                        onClick = onAddBookmark,
                        testTag = "player_bookmark_button",
                        modifier = Modifier.weight(1f)
                    )
                    val sleepLabel = when {
                        playbackState.sleepAtEndOfChapter -> "End Ch"
                        playbackState.sleepTimerRemainingSec != null -> "${(playbackState.sleepTimerRemainingSec + 59) / 60}m"
                        else -> "Sleep"
                    }
                    PlayerUtilityButton(
                        icon = Icons.Filled.Bedtime,
                        label = sleepLabel,
                        highlighted = playbackState.sleepAtEndOfChapter || playbackState.sleepTimerRemainingSec != null,
                        onClick = { showSleepSheet = true },
                        testTag = "player_sleep_button",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    // AI Study & Audio Lesson Companion Sheet
    if (showAiCompanionSheet) {
        AiStudyCompanionSheet(
            chapterId = playbackState.currentChapter?.id,
            chapterTitle = playbackState.currentChapter?.title ?: playbackState.bookTitle,
            lessonBriefState = lessonBriefState,
            studyQaState = studyQaState,
            aiCleanChapterState = aiCleanChapterState,
            onGenerateLessonBrief = onGenerateLessonBrief,
            onAskQuestion = onAskChapterQuestion,
            onAiDeepCleanChapter = onAiDeepCleanChapter,
            onListenText = onListenCompanionText,
            onStopListening = onStopCompanionSpeech,
            onDismiss = { showAiCompanionSheet = false }
        )
    }

    // Chapters & Hard-Copy Page Jump Bottom Sheet
    if (showChaptersSheet) {
        ModalBottomSheet(onDismissRequest = { showChaptersSheet = false }) {
            var chapterQuery by remember { mutableStateOf("") }
            val filteredChapters = remember(playbackState.chapters, chapterQuery) {
                playbackState.chapters.mapIndexedNotNull { idx, ch ->
                    if (chapterMatchesQuery(ch.title, chapterQuery)) idx to ch else null
                }
            }
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text(
                    text = stringResource(R.string.player_chapters),
                    style = MaterialTheme.typography.headlineSmall
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = chapterQuery,
                    onValueChange = { chapterQuery = it },
                    placeholder = { Text(stringResource(R.string.readalong_chapters_search_hint)) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (chapterQuery.isNotEmpty()) {
                            IconButton(onClick = { chapterQuery = "" }) {
                                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cd_clear_search))
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = scheme.surface,
                        focusedContainerColor = scheme.surface,
                        unfocusedBorderColor = scheme.outlineVariant,
                        focusedBorderColor = scheme.primary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("chapters_search_input")
                )
                Spacer(Modifier.height(10.dp))
                LazyColumn(
                    modifier = Modifier.height(340.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(filteredChapters, key = { _, pair -> pair.second.id }) { _, (origIndex, ch) ->
                        val active = origIndex == playbackState.currentChapterIndex
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (active) scheme.primaryContainer else scheme.surface,
                            border = BorderStroke(1.dp, if (active) scheme.primary else scheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSelectChapter(origIndex)
                                    showChaptersSheet = false
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${origIndex + 1}. ${ch.title}",
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (active) {
                                    Icon(Icons.Filled.Check, contentDescription = null, tint = scheme.primary)
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }

    // Quick Google TTS Voice Switcher Bottom Sheet
    if (showVoiceSheet) {
        ModalBottomSheet(onDismissRequest = { showVoiceSheet = false }) {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text(
                    text = "${ttsStatus.activeEngineLabel} Voices",
                    style = MaterialTheme.typography.headlineSmall
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(
                    modifier = Modifier.height(340.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(ttsStatus.availableVoices.take(40)) { _, voice ->
                        val selected = voice.name == ttsStatus.selectedVoiceName
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) scheme.primaryContainer else scheme.surface,
                            border = BorderStroke(1.dp, if (selected) scheme.primary else scheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSelectVoice(voice.name)
                                    showVoiceSheet = false
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(text = voice.displayName, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = "${voice.qualityLabel} · ${if (voice.isNetworkRequired) "Cloud" else "Offline"}",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            color = scheme.onSurfaceVariant
                                        )
                                    )
                                }
                                if (selected) {
                                    Icon(Icons.Filled.Check, contentDescription = null, tint = scheme.primary)
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }

    // Speed & Hard-Copy Study Pace Bottom Sheet
    if (showSpeedSheet) {
        ModalBottomSheet(onDismissRequest = { showSpeedSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("Narration Speed", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = String.format(Locale.US, "%.2fx", playbackState.speechRate),
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontFamily = JetBrainsMonoFamily,
                        color = accents.gradientEnd
                    )
                )
                Slider(
                    value = playbackState.speechRate,
                    onValueChange = onSpeechRateChange,
                    valueRange = 0.6f..2.0f
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    listOf(0.8f, 1.0f, 1.25f, 1.5f, 1.8f).forEach { speed ->
                        FilterChip(
                            selected = kotlin.math.abs(playbackState.speechRate - speed) < 0.04f,
                            onClick = { onSpeechRateChange(speed) },
                            label = { Text("${speed}x") }
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                HorizontalDivider(color = scheme.outlineVariant)
                Spacer(Modifier.height(14.dp))
                Text(
                    text = stringResource(R.string.readalong_pace_pause_label),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.readalong_pace_pause_hint),
                    style = MaterialTheme.typography.bodySmall.copy(color = scheme.onSurfaceVariant),
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    listOf(0L to "Off", 1000L to "1s", 2000L to "2s", 3000L to "3s").forEach { (pauseMs, label) ->
                        FilterChip(
                            selected = playbackState.paragraphPauseMs == pauseMs,
                            onClick = { onParagraphPauseChange(pauseMs) },
                            label = { Text(label) },
                            modifier = Modifier.testTag("paragraph_pause_$pauseMs")
                        )
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    // Sleep Timer Bottom Sheet
    if (showSleepSheet) {
        ModalBottomSheet(onDismissRequest = { showSleepSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(stringResource(R.string.player_sleep_timer), style = MaterialTheme.typography.headlineSmall)
                val options = listOf(
                    null to "Off",
                    10 to "10 minutes",
                    15 to "15 minutes",
                    30 to "30 minutes",
                    45 to "45 minutes",
                    60 to "60 minutes",
                    -1 to "End of current chapter"
                )
                options.forEach { (mins, label) ->
                    TextButton(
                        onClick = {
                            onSetSleepTimer(mins)
                            showSleepSheet = false
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(label, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Start)
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun ModeChip(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Surface(
        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.SemiBold,
                color = when {
                    selected -> MaterialTheme.colorScheme.onPrimary
                    enabled -> MaterialTheme.colorScheme.onSurfaceVariant
                    else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                }
            ),
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun FollowAlongTextView(
    paragraphs: List<String>,
    activeIndex: Int,
    fontScale: Float,
    keepScreenAwake: Boolean,
    onToggleKeepScreenAwake: () -> Unit,
    onRepeatParagraph: () -> Unit,
    onFontScaleChange: (Float) -> Unit,
    onOpenAiStudy: () -> Unit,
    onParagraphClick: (Int) -> Unit
) {
    val listState = rememberLazyListState()
    val scheme = MaterialTheme.colorScheme
    val accents = LocalStudioAccents.current
    val scaledSp = (16f * fontScale.coerceIn(0.8f, 1.6f))

    var showSearchBar by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }

    val displayedItems = remember(paragraphs, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) {
            paragraphs.mapIndexed { idx, text -> idx to text }
        } else {
            paragraphs.mapIndexedNotNull { idx, text ->
                if (text.contains(q, ignoreCase = true)) idx to text else null
            }
        }
    }

    LaunchedEffect(activeIndex, searchQuery) {
        if (searchQuery.isBlank() && activeIndex in paragraphs.indices) {
            listState.animateScrollToItem((activeIndex - 1).coerceAtLeast(0))
        }
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = scheme.surface.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, scheme.outlineVariant),
        modifier = Modifier.fillMaxSize()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Hard-Copy Read-Along Companion Toolbar (Sync phrase finder, Repeat, Keep Awake, Font size, AI)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${activeIndex + 1}/${paragraphs.size.coerceAtLeast(1)}",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = JetBrainsMonoFamily,
                        color = accents.highlightAccent,
                        fontWeight = FontWeight.Bold
                    )
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    IconButton(
                        onClick = {
                            showSearchBar = !showSearchBar
                            if (!showSearchBar) searchQuery = ""
                        },
                        modifier = Modifier
                            .size(44.dp)
                            .testTag("readalong_search_toggle")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = stringResource(R.string.cd_find_in_chapter),
                            tint = if (showSearchBar) scheme.primary else scheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = onRepeatParagraph,
                        modifier = Modifier
                            .size(44.dp)
                            .testTag("readalong_repeat_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Replay,
                            contentDescription = stringResource(R.string.cd_repeat_passage),
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = onToggleKeepScreenAwake,
                        modifier = Modifier
                            .size(44.dp)
                            .testTag("readalong_keep_awake_button")
                    ) {
                        Icon(
                            imageVector = if (keepScreenAwake) Icons.Filled.LightMode else Icons.Outlined.LightMode,
                            contentDescription = stringResource(R.string.cd_keep_screen_awake),
                            tint = if (keepScreenAwake) accents.highlightAccent else scheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    TextButton(
                        onClick = { onFontScaleChange((fontScale - 0.15f).coerceAtLeast(0.8f)) },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                        modifier = Modifier
                            .defaultMinSize(minWidth = 36.dp, minHeight = 40.dp)
                            .testTag("reader_font_smaller")
                    ) {
                        Text("A-", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
                    }
                    TextButton(
                        onClick = { onFontScaleChange((fontScale + 0.15f).coerceAtMost(1.6f)) },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                        modifier = Modifier
                            .defaultMinSize(minWidth = 36.dp, minHeight = 40.dp)
                            .testTag("reader_font_larger")
                    ) {
                        Text("A+", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
                    }
                    Surface(
                        color = scheme.primary.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, scheme.primary.copy(alpha = 0.45f)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onOpenAiStudy)
                            .testTag("reader_ai_study_pill")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = stringResource(R.string.cd_ai_study_companion),
                                tint = scheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(3.dp))
                            Text(
                                text = "AI",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = scheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(visible = showSearchBar) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(stringResource(R.string.readalong_find_placeholder)) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cd_clear_search))
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = scheme.surfaceVariant.copy(alpha = 0.45f),
                        focusedContainerColor = scheme.surfaceVariant.copy(alpha = 0.65f),
                        unfocusedBorderColor = scheme.outlineVariant,
                        focusedBorderColor = scheme.primary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("readalong_search_input")
                )
            }

            HorizontalDivider(color = scheme.outlineVariant, thickness = 1.dp)

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(displayedItems, key = { _, pair -> pair.first }) { _, (origIndex, text) ->
                    val isActive = origIndex == activeIndex
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isActive) {
                            scheme.primary.copy(alpha = 0.18f)
                        } else {
                            Color.Transparent
                        },
                        border = if (isActive) BorderStroke(1.dp, scheme.primary.copy(alpha = 0.6f)) else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onParagraphClick(origIndex)
                                if (searchQuery.isNotBlank()) {
                                    searchQuery = ""
                                    showSearchBar = false
                                }
                            }
                    ) {
                        Text(
                            text = text,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = scaledSp.sp,
                                lineHeight = (scaledSp * 1.55f).sp,
                                color = if (isActive) {
                                    scheme.onSurface
                                } else {
                                    scheme.onSurface.copy(alpha = 0.68f)
                                },
                                fontWeight = if (isActive) FontWeight.Medium else FontWeight.Normal
                            ),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        }
    }
}

private val PAGE_RANGE_REGEX = Regex("""(?:p\.|pages?)\s*(\d+)\s*[–\-]\s*(\d+)""", RegexOption.IGNORE_CASE)
private val SINGLE_PAGE_REGEX = Regex("""(?:p\.|page)\s*(\d+)""", RegexOption.IGNORE_CASE)

internal fun chapterMatchesQuery(title: String, rawQuery: String): Boolean {
    val q = rawQuery.trim()
    if (q.isEmpty()) return true
    if (title.contains(q, ignoreCase = true)) return true
    val pageNum = q.toIntOrNull() ?: return false
    PAGE_RANGE_REGEX.find(title)?.let { match ->
        val start = match.groupValues[1].toIntOrNull()
        val end = match.groupValues[2].toIntOrNull()
        if (start != null && end != null && pageNum in start..end) return true
    }
    SINGLE_PAGE_REGEX.find(title)?.let { match ->
        val single = match.groupValues[1].toIntOrNull()
        if (single != null && pageNum == single) return true
    }
    return false
}

@Composable
private fun PlayerUtilityButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    highlighted: Boolean = false,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val accents = LocalStudioAccents.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp)
            .testTag(testTag)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (highlighted) accents.highlightAccent else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(21.dp)
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                color = if (highlighted) accents.highlightAccent else MaterialTheme.colorScheme.onSurfaceVariant
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
