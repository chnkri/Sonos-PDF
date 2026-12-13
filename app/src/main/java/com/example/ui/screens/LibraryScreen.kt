package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.PlaybackMode
import com.example.audio.PlaybackState
import com.example.audio.SynthesisProgressState
import com.example.data.BookEntity
import com.example.ui.ImportUiState
import com.example.ui.components.BookCoverArt
import com.example.ui.components.Formatters
import com.example.ui.components.neonStudioBorderBrush
import com.example.ui.components.nocturneStudioBackdrop
import com.example.ui.components.primaryGradientBrush
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalStudioAccents

@Composable
fun LibraryScreen(
    books: List<BookEntity>,
    importState: ImportUiState,
    playbackState: PlaybackState,
    synthesisState: SynthesisProgressState,
    smartCleanupEnabled: Boolean,
    hasMiniPlayer: Boolean,
    onImportClick: () -> Unit,
    onTrySampleClick: () -> Unit,
    onBookClick: (Long) -> Unit,
    onQuickPlayClick: (Long) -> Unit,
    onResumeActiveBook: (Long) -> Unit,
    onOpenThemePicker: () -> Unit,
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedFormat by remember { mutableStateOf("ALL") }
    val accents = LocalStudioAccents.current
    val primaryGradient = primaryGradientBrush()

    val filteredBooks = remember(books, searchQuery, selectedFormat) {
        books.filter { book ->
            val formatMatch = selectedFormat == "ALL" || book.format.equals(selectedFormat, ignoreCase = true)
            val queryMatch = searchQuery.isBlank() ||
                book.title.contains(searchQuery, ignoreCase = true) ||
                book.author.contains(searchQuery, ignoreCase = true)
            formatMatch && queryMatch
        }
    }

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
                bottom = if (hasMiniPlayer) 174.dp else 108.dp
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Dynamic Dark Studio Masthead with Quick Theme Customizer Button
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(18.dp)
                                    .height(3.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(primaryGradient)
                            )
                            Text(
                                text = stringResource(R.string.library_subtitle).uppercase(),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = accents.gradientEnd,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.displayLarge.copy(
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (smartCleanupEnabled) {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)),
                                shape = RoundedCornerShape(20.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.AutoFixHigh,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Clean",
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    )
                                }
                            }
                        }

                        // Quick In-App Theme Switcher Button
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                            shape = CircleShape,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onOpenThemePicker)
                                .testTag("open_theme_picker_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.Palette,
                                    contentDescription = "Customize theme",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Active Import Progress Card
            item {
                AnimatedVisibility(visible = importState.isImporting) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(28.dp),
                                strokeWidth = 3.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.importing_book_title),
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = importState.statusMessage,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                )
                            }
                        }
                    }
                }
            }

            if (books.isEmpty()) {
                item {
                    EmptyLibraryCard(
                        onImportClick = onImportClick,
                        onTrySampleClick = onTrySampleClick,
                        isBusy = importState.isImporting
                    )
                }
            } else {
                // Remembered Session "Continue Listening" Hero Card
                val activeId = playbackState.activeBookId
                if (activeId != null && books.any { it.id == activeId }) {
                    item {
                        ContinueListeningCard(
                            playbackState = playbackState,
                            onContinue = { onResumeActiveBook(activeId) }
                        )
                    }
                }

                // Luminous Studio Metrics Strip
                item {
                    val totalDurationSec = remember(books) { books.sumOf { it.estimatedDurationSec } }
                    val audioReadyCount = remember(books) {
                        books.count { it.audioStatus == BookEntity.AUDIO_STATUS_READY }
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            LibraryMetric(label = "BOOKS", value = books.size.toString(), accent = MaterialTheme.colorScheme.onSurface)
                            LibraryMetric(label = "AUDIO READY", value = "$audioReadyCount / ${books.size}", accent = accents.highlightAccent)
                            LibraryMetric(label = "EST. RUNTIME", value = Formatters.formatDurationLong(totalDurationSec), accent = accents.gradientEnd)
                        }
                    }
                }

                // Search & Format Filter Chips
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text(stringResource(R.string.library_search_hint)) },
                            leadingIcon = {
                                Icon(Icons.Filled.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(
                                            Icons.Filled.Close,
                                            contentDescription = stringResource(R.string.cd_clear_search)
                                        )
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                                focusedContainerColor = MaterialTheme.colorScheme.surface,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                                focusedBorderColor = MaterialTheme.colorScheme.primary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("library_search_input")
                        )

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val formats = listOf("ALL" to "All", "PDF" to "PDF", "EPUB" to "EPUB", "MOBI" to "MOBI")
                            items(formats) { (key, label) ->
                                FilterChip(
                                    selected = selectedFormat == key,
                                    onClick = { selectedFormat = key },
                                    label = { Text(label, fontWeight = FontWeight.SemiBold) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = MaterialTheme.colorScheme.surface,
                                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    modifier = Modifier.testTag("filter_chip_${key.lowercase()}")
                                )
                            }
                        }
                    }
                }

                if (filteredBooks.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 36.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No books match your filter.",
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                        }
                    }
                } else {
                    items(filteredBooks, key = { it.id }) { book ->
                        val isBuildingThis = synthesisState.isSynthesizing && synthesisState.bookId == book.id
                        BookLibraryCard(
                            book = book,
                            isBuilding = isBuildingThis,
                            buildProgress = if (isBuildingThis) synthesisState.progress else 0f,
                            onClick = { onBookClick(book.id) },
                            onQuickPlay = { onQuickPlayClick(book.id) }
                        )
                    }
                }
            }
        }

        // Dynamic Theme Import Book FAB
        ExtendedFloatingActionButton(
            onClick = onImportClick,
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            icon = {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = stringResource(R.string.cd_import_book)
                )
            },
            text = { Text(stringResource(R.string.library_import_book), fontWeight = FontWeight.Bold) },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(
                    end = 20.dp,
                    bottom = if (hasMiniPlayer) 92.dp else 20.dp
                )
                .testTag("import_book_fab")
        )
    }
}

@Composable
private fun ContinueListeningCard(
    playbackState: PlaybackState,
    onContinue: () -> Unit
) {
    val accents = LocalStudioAccents.current
    val chapterTitle = playbackState.currentChapter?.title
        ?: "Chapter ${playbackState.currentChapterIndex + 1}"
    val positionLabel = if (playbackState.mode == PlaybackMode.AUDIO_FILE && playbackState.durationMs > 0L) {
        "${Formatters.formatTimestampMs(playbackState.positionMs)} / ${Formatters.formatTimestampMs(playbackState.durationMs)}"
    } else {
        "Passage ${playbackState.currentParagraphIndex + 1} of ${playbackState.paragraphs.size.coerceAtLeast(1)}"
    }

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        ),
        border = BorderStroke(1.2.dp, neonStudioBorderBrush()),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onContinue)
            .testTag("continue_listening_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            Color.Transparent,
                            MaterialTheme.colorScheme.secondary.copy(alpha = 0.10f)
                        )
                    )
                )
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BookCoverArt(
                coverPath = playbackState.coverPath,
                format = playbackState.format,
                title = playbackState.bookTitle,
                cornerRadius = 12.dp,
                showFormatBadge = false,
                modifier = Modifier.size(width = 62.dp, height = 84.dp)
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (playbackState.isPlaying) "NOW PLAYING" else "CONTINUE LISTENING",
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = accents.gradientEnd,
                        fontWeight = FontWeight.Bold
                    )
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = playbackState.bookTitle,
                    style = MaterialTheme.typography.titleMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = chapterTitle,
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = positionLabel,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = JetBrainsMonoFamily,
                        color = accents.highlightAccent,
                        fontWeight = FontWeight.SemiBold
                    )
                )
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = onContinue,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                modifier = Modifier.testTag("continue_listening_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = stringResource(R.string.cd_play),
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(if (playbackState.isPlaying) "Open" else "Resume", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun LibraryMetric(label: String, value: String, accent: Color) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold,
                color = accent
            )
        )
    }
}

@Composable
private fun EmptyLibraryCard(
    onImportClick: () -> Unit,
    onTrySampleClick: () -> Unit,
    isBusy: Boolean
) {
    val accents = LocalStudioAccents.current
    val primaryGradient = primaryGradientBrush()

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, neonStudioBorderBrush()),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(225.dp)
                    .clip(RoundedCornerShape(18.dp))
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_dark_hero_studio_1797171075202),
                    contentDescription = stringResource(R.string.library_empty_title),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                    Color(0xC8070910)
                                )
                            )
                        )
                )
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("PDF", "EPUB", "MOBI").forEach { fmt ->
                        Surface(
                            color = Color(0xCC101524),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = fmt,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold
                                ),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            Text(
                text = stringResource(R.string.library_empty_title),
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(8.dp))

            Text(
                text = stringResource(R.string.library_empty_body),
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                ),
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(20.dp))

            Button(
                onClick = onImportClick,
                enabled = !isBusy,
                colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                contentPadding = PaddingValues(0.dp),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(primaryGradient)
                    .testTag("empty_import_button")
            ) {
                Icon(Icons.Outlined.UploadFile, contentDescription = null, tint = accents.onGradient)
                Spacer(Modifier.width(8.dp))
                Text("Import PDF, EPUB, or MOBI", color = accents.onGradient, fontWeight = FontWeight.Bold)
            }

            Spacer(Modifier.height(10.dp))

            OutlinedButton(
                onClick = onTrySampleClick,
                enabled = !isBusy,
                border = BorderStroke(1.dp, accents.highlightAccent.copy(alpha = 0.65f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = accents.highlightAccent),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("try_sample_epub_button")
            ) {
                Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.library_try_sample), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun BookLibraryCard(
    book: BookEntity,
    isBuilding: Boolean,
    buildProgress: Float,
    onClick: () -> Unit,
    onQuickPlay: () -> Unit
) {
    val accents = LocalStudioAccents.current
    val primaryGradient = primaryGradientBrush()
    val isAudioReady = book.audioStatus == BookEntity.AUDIO_STATUS_READY
    val progressFraction = if (book.chapterCount > 0) {
        (book.currentChapterIndex.toFloat() / book.chapterCount.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = 1.dp,
            color = if (isAudioReady) accents.successAccent.copy(alpha = 0.4f) else MaterialTheme.colorScheme.outlineVariant
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("book_card_${book.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BookCoverArt(
                coverPath = book.coverImagePath,
                format = book.format,
                title = book.title,
                hasAudioReady = isAudioReady,
                modifier = Modifier.size(width = 76.dp, height = 104.dp)
            )

            Spacer(Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = book.author,
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(Modifier.height(8.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "${book.chapterCount} ch · ${Formatters.formatDurationLong(book.estimatedDurationSec)}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    )
                    if (book.totalCleanedItems > 0) {
                        Text(
                            text = "· ${book.totalCleanedItems} cleaned",
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = accents.highlightAccent
                            )
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                if (isBuilding) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LinearProgressIndicator(
                            progress = { buildProgress.coerceIn(0.02f, 1f) },
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .weight(1f)
                                .height(6.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )
                        Text(
                            text = "${(buildProgress * 100).toInt()}%",
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = accents.gradientEnd
                            )
                        )
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            color = if (isAudioReady) {
                                accents.successAccent.copy(alpha = 0.16f)
                            } else {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                            },
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = if (isAudioReady) Icons.Filled.Headphones else Icons.AutoMirrored.Filled.MenuBook,
                                    contentDescription = null,
                                    tint = if (isAudioReady) accents.successAccent else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = if (isAudioReady) "Audiobook Ready" else "Live TTS Ready",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = if (isAudioReady) accents.successAccent else MaterialTheme.colorScheme.primary
                                    )
                                )
                            }
                        }

                        if (progressFraction > 0f) {
                            Text(
                                text = "Ch ${book.currentChapterIndex + 1}/${book.chapterCount}",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = accents.gradientEnd
                                )
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.width(8.dp))

            IconButton(
                onClick = onQuickPlay,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("quick_play_book_${book.id}")
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(primaryGradient),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isBuilding) Icons.Filled.GraphicEq else Icons.Filled.PlayArrow,
                        contentDescription = stringResource(R.string.cd_play),
                        tint = accents.onGradient,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}
