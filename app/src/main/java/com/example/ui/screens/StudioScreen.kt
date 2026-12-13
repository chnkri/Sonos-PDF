package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.SynthesisProgressState
import com.example.audio.TtsStatusState
import com.example.data.BookEntity
import com.example.data.StudioSettings
import com.example.ui.components.BookCoverArt
import com.example.ui.components.Formatters
import com.example.ui.components.neonStudioBorderBrush
import com.example.ui.components.nocturneStudioBackdrop
import com.example.ui.components.primaryGradientBrush
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalStudioAccents
import java.io.File
import java.util.Locale

@Composable
fun StudioScreen(
    books: List<BookEntity>,
    settings: StudioSettings,
    ttsStatus: TtsStatusState,
    synthesisState: SynthesisProgressState,
    hasMiniPlayer: Boolean,
    onToggleSmartCleanup: (Boolean) -> Unit,
    onToggleAiStudyCleanup: (Boolean) -> Unit,
    onToggleReaderModeDefault: (Boolean) -> Unit,
    onOpenVoicesTab: () -> Unit,
    onBuildAudiobook: (Long) -> Unit,
    onCancelBuild: () -> Unit,
    onPlayBook: (Long) -> Unit,
    onExportBookAudio: (BookEntity) -> Unit,
    onShareBookAudio: (BookEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeVoice = ttsStatus.availableVoices.firstOrNull { it.name == ttsStatus.selectedVoiceName }
    val accents = LocalStudioAccents.current
    val scheme = MaterialTheme.colorScheme

    Box(
        modifier = modifier
            .fillMaxSize()
            .nocturneStudioBackdrop(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = 16.dp,
                bottom = if (hasMiniPlayer) 128.dp else 32.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Dynamic Acoustic Hero Studio Banner
            item {
                val bannerShape = RoundedCornerShape(24.dp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .clip(bannerShape)
                        .border(1.2.dp, neonStudioBorderBrush(), bannerShape)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_studio_banner_1797169521556),
                        contentDescription = stringResource(R.string.studio_title),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        scheme.primary.copy(alpha = 0.24f),
                                        Color(0xDE070910)
                                    )
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(18.dp)
                    ) {
                        Surface(
                            color = scheme.primary.copy(alpha = 0.24f),
                            border = BorderStroke(1.dp, accents.gradientEnd.copy(alpha = 0.65f)),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = "OFFLINE WAV PRESS",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = JetBrainsMonoFamily,
                                    color = accents.gradientEnd,
                                    fontWeight = FontWeight.Bold
                                ),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.studio_title),
                            style = MaterialTheme.typography.headlineMedium.copy(
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.studio_subtitle),
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = Color.White.copy(alpha = 0.84f)
                            )
                        )
                    }
                }
            }

            // Active Google TTS Narrator Banner
            item {
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = scheme.surface),
                    border = BorderStroke(1.dp, scheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = scheme.primary.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, scheme.primary.copy(alpha = 0.4f)),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.size(46.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.RecordVoiceOver,
                                    contentDescription = null,
                                    tint = scheme.primary
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = ttsStatus.activeEngineLabel.uppercase(),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = JetBrainsMonoFamily,
                                    color = scheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                            Text(
                                text = activeVoice?.displayName ?: "System Default Voice",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = String.format(
                                    Locale.US,
                                    "Speed %.2fx · Pitch %.2fx",
                                    settings.speechRate,
                                    settings.pitch
                                ),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = scheme.onSurfaceVariant
                                )
                            )
                        }
                        TextButton(
                            onClick = onOpenVoicesTab,
                            modifier = Modifier.testTag("studio_change_voice_button")
                        ) {
                            Text("Change", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            // Smart Document Cleanup Setting Card
            item {
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = scheme.surface),
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (settings.smartCleanupEnabled) {
                            accents.highlightAccent.copy(alpha = 0.45f)
                        } else {
                            scheme.outlineVariant
                        }
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = accents.highlightAccent.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.size(42.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.AutoFixHigh,
                                    contentDescription = null,
                                    tint = accents.highlightAccent,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Smart Document Cleanup",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = "Automatically ignores diagonal & repeating watermarks, page numbers, running headers, and footers on import.",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = scheme.onSurfaceVariant
                                )
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = settings.smartCleanupEnabled,
                            onCheckedChange = onToggleSmartCleanup,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = scheme.onSecondary,
                                checkedTrackColor = accents.highlightAccent
                            ),
                            modifier = Modifier.testTag("smart_cleanup_switch")
                        )
                    }
                }
            }

            // AI Scanned PDF OCR & Deep Study Cleanup Setting Card
            item {
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = scheme.surface),
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (settings.aiStudyCleanupEnabled) {
                            scheme.primary.copy(alpha = 0.5f)
                        } else {
                            scheme.outlineVariant
                        }
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = scheme.primary.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.size(42.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.AutoAwesome,
                                    contentDescription = null,
                                    tint = scheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.studio_ai_ocr_title),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = stringResource(R.string.studio_ai_ocr_subtitle),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = scheme.onSurfaceVariant
                                )
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = settings.aiStudyCleanupEnabled,
                            onCheckedChange = onToggleAiStudyCleanup,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = scheme.onPrimary,
                                checkedTrackColor = scheme.primary
                            ),
                            modifier = Modifier.testTag("ai_study_cleanup_switch")
                        )
                    }
                }
            }

            // Default to Read-Along Companion Toggle Card
            item {
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = scheme.surface),
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (settings.readerModeDefault) {
                            accents.highlightAccent.copy(alpha = 0.45f)
                        } else {
                            scheme.outlineVariant
                        }
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = scheme.tertiary.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.size(42.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.MenuBook,
                                    contentDescription = null,
                                    tint = scheme.tertiary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.studio_reader_default_title),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = stringResource(R.string.studio_reader_default_subtitle),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = scheme.onSurfaceVariant
                                )
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = settings.readerModeDefault,
                            onCheckedChange = onToggleReaderModeDefault,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = scheme.onTertiary,
                                checkedTrackColor = scheme.tertiary
                            ),
                            modifier = Modifier.testTag("reader_mode_default_switch")
                        )
                    }
                }
            }

            // Active Synthesis Live Progress Card
            item {
                AnimatedVisibility(visible = synthesisState.isSynthesizing) {
                    Card(
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(containerColor = scheme.surfaceVariant),
                        border = BorderStroke(1.2.dp, neonStudioBorderBrush()),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.GraphicEq,
                                        contentDescription = null,
                                        tint = scheme.primary
                                    )
                                    Text(
                                        text = "Building: ${synthesisState.bookTitle}",
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            color = scheme.onSurface,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = "${(synthesisState.progress * 100).toInt()}%",
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontFamily = JetBrainsMonoFamily,
                                        color = accents.highlightAccent,
                                        fontWeight = FontWeight.Bold
                                    )
                                )
                            }

                            Spacer(Modifier.height(10.dp))

                            LinearProgressIndicator(
                                progress = { synthesisState.progress.coerceIn(0.02f, 1f) },
                                color = scheme.primary,
                                trackColor = scheme.outlineVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(6.dp))
                            )

                            Spacer(Modifier.height(8.dp))

                            Text(
                                text = "${synthesisState.statusText} · ${synthesisState.currentChapterTitle}",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = scheme.onSurfaceVariant
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )

                            Spacer(Modifier.height(12.dp))

                            OutlinedButton(
                                onClick = onCancelBuild,
                                border = BorderStroke(1.dp, scheme.outline),
                                modifier = Modifier.testTag("cancel_synthesis_button")
                            ) {
                                Icon(Icons.Filled.Cancel, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.studio_cancel_build))
                            }
                        }
                    }
                }
            }

            item {
                Text(
                    text = "Audiobook Production Queue",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            }

            if (books.isEmpty()) {
                item {
                    Surface(
                        color = scheme.surface,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, scheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.studio_no_books),
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = scheme.onSurfaceVariant
                            ),
                            modifier = Modifier.padding(20.dp)
                        )
                    }
                }
            } else {
                items(books, key = { it.id }) { book ->
                    StudioBookCard(
                        book = book,
                        isAnyBuilding = synthesisState.isSynthesizing,
                        isBuildingThis = synthesisState.isSynthesizing && synthesisState.bookId == book.id,
                        onBuild = { onBuildAudiobook(book.id) },
                        onPlay = { onPlayBook(book.id) },
                        onExport = { onExportBookAudio(book) },
                        onShare = { onShareBookAudio(book) }
                    )
                }
            }
        }
    }
}

@Composable
private fun StudioBookCard(
    book: BookEntity,
    isAnyBuilding: Boolean,
    isBuildingThis: Boolean,
    onBuild: () -> Unit,
    onPlay: () -> Unit,
    onExport: () -> Unit,
    onShare: () -> Unit
) {
    val accents = LocalStudioAccents.current
    val primaryGradient = primaryGradientBrush()
    val scheme = MaterialTheme.colorScheme
    val audioReady = book.audioStatus == BookEntity.AUDIO_STATUS_READY &&
        book.combinedAudioPath?.let { File(it).exists() } == true
    val audioSizeText = book.combinedAudioPath?.let { path ->
        val f = File(path)
        if (f.exists()) Formatters.formatFileSize(f.length()) else null
    }

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = scheme.surface),
        border = BorderStroke(
            width = 1.dp,
            color = if (audioReady) {
                accents.successAccent.copy(alpha = 0.45f)
            } else {
                scheme.outlineVariant
            }
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BookCoverArt(
                    coverPath = book.coverImagePath,
                    format = book.format,
                    title = book.title,
                    hasAudioReady = audioReady,
                    modifier = Modifier.size(width = 56.dp, height = 76.dp)
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "${book.chapterCount} chapters · ${Formatters.formatDurationLong(book.estimatedDurationSec)}" +
                            (audioSizeText?.let { " · WAV $it" } ?: ""),
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = scheme.onSurfaceVariant
                        )
                    )
                    if (audioReady) {
                        Spacer(Modifier.height(6.dp))
                        Surface(
                            color = accents.successAccent.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Headphones,
                                    contentDescription = null,
                                    tint = accents.successAccent,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "Offline WAV Audiobook Ready",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = accents.successAccent,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            if (audioReady) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onPlay,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(primaryGradient)
                            .testTag("studio_play_${book.id}")
                    ) {
                        Icon(
                            Icons.Filled.PlayArrow,
                            contentDescription = null,
                            tint = accents.onGradient,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Play", color = accents.onGradient, fontWeight = FontWeight.Bold)
                    }
                    FilledTonalButton(
                        onClick = onExport,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("studio_export_${book.id}")
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Save WAV")
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onShare,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, scheme.outline),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .testTag("studio_share_${book.id}")
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.studio_share_audiobook))
                    }
                    OutlinedButton(
                        onClick = onBuild,
                        enabled = !isAnyBuilding,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, scheme.outline),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .testTag("studio_rebuild_${book.id}")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.studio_rebuild_audiobook))
                    }
                }
            } else {
                Button(
                    onClick = onBuild,
                    enabled = !isAnyBuilding,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isAnyBuilding) scheme.surfaceVariant else Color.Transparent
                    ),
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .then(if (!isAnyBuilding) Modifier.background(primaryGradient) else Modifier)
                        .testTag("studio_build_${book.id}")
                ) {
                    Icon(
                        Icons.Filled.GraphicEq,
                        contentDescription = null,
                        tint = if (isAnyBuilding) scheme.onSurfaceVariant else accents.onGradient,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (isBuildingThis) "Synthesizing..."
                        else stringResource(R.string.studio_build_audiobook),
                        color = if (isAnyBuilding) scheme.onSurfaceVariant else accents.onGradient,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
