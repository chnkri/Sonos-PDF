package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.SynthesisProgressState
import com.example.data.BookEntity
import com.example.data.BookmarkEntity
import com.example.data.ChapterEntity
import com.example.ui.components.BookCoverArt
import com.example.ui.components.Formatters
import com.example.ui.components.neonStudioBorderBrush
import com.example.ui.components.nocturneStudioBackdrop
import com.example.ui.components.primaryGradientBrush
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalStudioAccents
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookDetailScreen(
    book: BookEntity?,
    chapters: List<ChapterEntity>,
    bookmarks: List<BookmarkEntity>,
    synthesisState: SynthesisProgressState,
    onBack: () -> Unit,
    onListenNow: () -> Unit,
    onPlayChapter: (Int) -> Unit,
    onPlayBookmark: (BookmarkEntity) -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    onBuildAudiobook: () -> Unit,
    onExportAudio: (BookEntity) -> Unit,
    onShareAudio: (BookEntity) -> Unit,
    onDeleteBook: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    val accents = LocalStudioAccents.current
    val primaryGradient = primaryGradientBrush()
    val scheme = MaterialTheme.colorScheme

    if (book == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .nocturneStudioBackdrop(),
            contentAlignment = Alignment.Center
        ) {
            Text("Book not found")
        }
        return
    }

    val isBuildingThis = synthesisState.isSynthesizing && synthesisState.bookId == book.id
    val audioReady = book.audioStatus == BookEntity.AUDIO_STATUS_READY &&
        book.combinedAudioPath?.let { File(it).exists() } == true

    Box(
        modifier = modifier
            .fillMaxSize()
            .nocturneStudioBackdrop()
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = book.format.uppercase() + " Edition",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.SemiBold
                            )
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("detail_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back)
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { showDeleteDialog = true },
                            modifier = Modifier.testTag("detail_delete_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Delete,
                                contentDescription = stringResource(R.string.detail_delete_book)
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent
                    )
                )
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 760.dp),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Book Hero Showcase Card
                    item {
                        Card(
                            shape = RoundedCornerShape(22.dp),
                            colors = CardDefaults.cardColors(containerColor = scheme.surface),
                            border = BorderStroke(1.dp, scheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(width = 112.dp, height = 156.dp)
                                        .border(1.2.dp, neonStudioBorderBrush(), RoundedCornerShape(14.dp))
                                        .padding(1.dp)
                                ) {
                                    BookCoverArt(
                                        coverPath = book.coverImagePath,
                                        format = book.format,
                                        title = book.title,
                                        hasAudioReady = audioReady,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = book.title,
                                        style = MaterialTheme.typography.headlineSmall.copy(
                                            fontWeight = FontWeight.Bold
                                        ),
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = book.author,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            color = scheme.onSurfaceVariant
                                        )
                                    )
                                    Spacer(Modifier.height(12.dp))
                                    Surface(
                                        color = scheme.primary.copy(alpha = 0.14f),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text(
                                            text = "${book.chapterCount} chapters · ${Formatters.formatDurationLong(book.estimatedDurationSec)}",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontFamily = JetBrainsMonoFamily,
                                                color = scheme.primary,
                                                fontWeight = FontWeight.Bold
                                            ),
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = "${book.totalWords} words · ${Formatters.formatFileSize(book.fileSizeBytes)}",
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            color = scheme.onSurfaceVariant
                                        )
                                    )
                                }
                            }
                        }
                    }

                    // Smart Cleanup Telemetry Pill
                    if (book.totalCleanedItems > 0) {
                        item {
                            Surface(
                                color = accents.highlightAccent.copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, accents.highlightAccent.copy(alpha = 0.45f)),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.AutoFixHigh,
                                        contentDescription = null,
                                        tint = accents.highlightAccent,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    val parts = buildList {
                                        if (book.headersFootersRemoved > 0) add("${book.headersFootersRemoved} headers/footers")
                                        if (book.pageNumbersRemoved > 0) add("${book.pageNumbersRemoved} page numbers")
                                        if (book.watermarksRemoved > 0) add("${book.watermarksRemoved} watermarks")
                                    }
                                    Text(
                                        text = "Smart Cleanup ignored ${parts.joinToString(", ")}",
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            color = scheme.onSurface,
                                            fontWeight = FontWeight.Medium
                                        )
                                    )
                                }
                            }
                        }
                    }

                    // Primary Actions: Listen Now & Make / Export Audiobook
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = onListenNow,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                                    contentPadding = PaddingValues(0.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(52.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(primaryGradient)
                                        .testTag("detail_listen_now_button")
                                ) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = accents.onGradient)
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        stringResource(R.string.detail_listen_now),
                                        color = accents.onGradient,
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                FilledTonalButton(
                                    onClick = onBuildAudiobook,
                                    enabled = !synthesisState.isSynthesizing,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(52.dp)
                                        .testTag("detail_build_audiobook_button")
                                ) {
                                    Icon(Icons.Filled.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        if (isBuildingThis) "${(synthesisState.progress * 100).toInt()}%"
                                        else if (audioReady) "Rebuild WAV"
                                        else "Make WAV",
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }

                            if (isBuildingThis) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    LinearProgressIndicator(
                                        progress = { synthesisState.progress.coerceIn(0.02f, 1f) },
                                        color = scheme.primary,
                                        trackColor = scheme.outlineVariant,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(6.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                    )
                                    Text(
                                        text = synthesisState.statusText,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            color = accents.highlightAccent
                                        )
                                    )
                                }
                            }

                            if (audioReady) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { onExportAudio(book) },
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, scheme.outline),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(46.dp)
                                            .testTag("detail_export_wav_button")
                                    ) {
                                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(stringResource(R.string.studio_export_audiobook))
                                    }
                                    OutlinedButton(
                                        onClick = { onShareAudio(book) },
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, scheme.outline),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(46.dp)
                                            .testTag("detail_share_wav_button")
                                    ) {
                                        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(stringResource(R.string.studio_share_audiobook))
                                    }
                                }
                            }
                        }
                    }

                    // Chapters / Bookmarks Tabs
                    item {
                        SecondaryTabRow(
                            selectedTabIndex = selectedTab,
                            containerColor = Color.Transparent
                        ) {
                            Tab(
                                selected = selectedTab == 0,
                                onClick = { selectedTab = 0 },
                                text = { Text("${stringResource(R.string.player_chapters)} (${chapters.size})") }
                            )
                            Tab(
                                selected = selectedTab == 1,
                                onClick = { selectedTab = 1 },
                                text = { Text("${stringResource(R.string.player_bookmarks)} (${bookmarks.size})") }
                            )
                        }
                    }

                    if (selectedTab == 0) {
                        items(chapters, key = { it.id }) { chapter ->
                            val hasWav = chapter.audioFilePath?.let { File(it).exists() } == true
                            val isCurrent = chapter.chapterIndex == book.currentChapterIndex
                            Card(
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isCurrent) scheme.surfaceVariant else scheme.surface
                                ),
                                border = if (isCurrent) {
                                    BorderStroke(1.2.dp, neonStudioBorderBrush())
                                } else {
                                    BorderStroke(1.dp, scheme.outlineVariant)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onPlayChapter(chapter.chapterIndex) }
                                    .testTag("chapter_item_${chapter.chapterIndex}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        color = if (isCurrent) {
                                            scheme.primary.copy(alpha = 0.2f)
                                        } else {
                                            scheme.surfaceVariant
                                        },
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text(
                                            text = "${chapter.chapterIndex + 1}".padStart(2, '0'),
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontFamily = JetBrainsMonoFamily,
                                                color = if (isCurrent) scheme.primary else scheme.onSurfaceVariant,
                                                fontWeight = FontWeight.Bold
                                            ),
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = chapter.title,
                                            style = MaterialTheme.typography.titleSmall.copy(
                                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold
                                            ),
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val durationLabel = if (hasWav && chapter.audioDurationMs > 0) {
                                            Formatters.formatTimestampMs(chapter.audioDurationMs)
                                        } else {
                                            "~${Formatters.formatDurationLong((chapter.wordCount / 150.0 * 60).toInt())}"
                                        }
                                        Text(
                                            text = "${chapter.wordCount} words · $durationLabel",
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                color = scheme.onSurfaceVariant
                                            )
                                        )
                                    }
                                    if (hasWav) {
                                        Icon(
                                            imageVector = Icons.Filled.Headphones,
                                            contentDescription = "Audio ready",
                                            tint = accents.successAccent,
                                            modifier = Modifier
                                                .padding(end = 6.dp)
                                                .size(18.dp)
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Filled.PlayArrow,
                                        contentDescription = stringResource(R.string.cd_play),
                                        tint = scheme.primary
                                    )
                                }
                            }
                        }
                    } else {
                        if (bookmarks.isEmpty()) {
                            item {
                                Surface(
                                    color = scheme.surface,
                                    border = BorderStroke(1.dp, scheme.outlineVariant),
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "No bookmarks yet. Tap the bookmark icon inside the player to save any moment.",
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            color = scheme.onSurfaceVariant
                                        ),
                                        modifier = Modifier.padding(20.dp)
                                    )
                                }
                            }
                        } else {
                            items(bookmarks, key = { it.id }) { bm ->
                                Card(
                                    shape = RoundedCornerShape(16.dp),
                                    colors = CardDefaults.cardColors(containerColor = scheme.surface),
                                    border = BorderStroke(1.dp, scheme.outlineVariant),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onPlayBookmark(bm) }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Bookmark,
                                            contentDescription = null,
                                            tint = scheme.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = bm.chapterTitle,
                                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                                            )
                                            if (bm.excerpt.isNotBlank()) {
                                                Spacer(Modifier.height(3.dp))
                                                Text(
                                                    text = "\"${bm.excerpt}\"",
                                                    style = MaterialTheme.typography.bodySmall.copy(
                                                        color = scheme.onSurfaceVariant
                                                    ),
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        IconButton(onClick = { onDeleteBookmark(bm.id) }) {
                                            Icon(
                                                imageVector = Icons.Filled.Delete,
                                                contentDescription = "Delete bookmark",
                                                tint = scheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text(stringResource(R.string.detail_delete_book)) },
            text = { Text(stringResource(R.string.detail_delete_confirm)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        onDeleteBook()
                    }
                ) {
                    Text(stringResource(R.string.action_delete), color = scheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}
