package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import com.example.ai.AiCleanChapterUiState
import com.example.ai.LessonBriefUiState
import com.example.ai.StudyQaUiState
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalStudioAccents

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AiStudyCompanionSheet(
    chapterId: Long?,
    chapterTitle: String,
    lessonBriefState: LessonBriefUiState,
    studyQaState: StudyQaUiState,
    aiCleanChapterState: AiCleanChapterUiState,
    onGenerateLessonBrief: () -> Unit,
    onAskQuestion: (String) -> Unit,
    onAiDeepCleanChapter: () -> Unit,
    onListenText: (String) -> Unit,
    onStopListening: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by remember { mutableIntStateOf(0) }
    var questionInput by remember { mutableStateOf("") }
    var isSpeakingBrief by remember { mutableStateOf(false) }
    var isSpeakingQa by remember { mutableStateOf(false) }

    val scheme = MaterialTheme.colorScheme
    val accents = LocalStudioAccents.current
    val primaryGradient = primaryGradientBrush()

    ModalBottomSheet(
        onDismissRequest = {
            if (isSpeakingBrief || isSpeakingQa) {
                onStopListening()
                isSpeakingBrief = false
                isSpeakingQa = false
            }
            onDismiss()
        },
        sheetState = sheetState,
        containerColor = scheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            // Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    color = scheme.primary.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, scheme.primary.copy(alpha = 0.45f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.size(42.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = scheme.primary
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.ai_companion_title),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = chapterTitle.ifBlank { "Active Chapter" },
                        style = MaterialTheme.typography.bodySmall.copy(color = scheme.onSurfaceVariant),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // 3-tab study mode switcher
            Surface(
                color = scheme.surfaceVariant.copy(alpha = 0.7f),
                border = BorderStroke(1.dp, scheme.outlineVariant),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    CompanionTabChip(
                        label = stringResource(R.string.ai_lesson_brief_tab),
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("ai_tab_brief")
                    )
                    CompanionTabChip(
                        label = stringResource(R.string.ai_ask_tab),
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("ai_tab_ask")
                    )
                    CompanionTabChip(
                        label = stringResource(R.string.ai_deep_clean_tab),
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("ai_tab_clean")
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 240.dp, max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (selectedTab) {
                    // TAB 0: AUDIO LESSON BRIEF
                    0 -> {
                        val activeBrief = (lessonBriefState as? LessonBriefUiState.Success)
                            ?.takeIf { chapterId != null && it.chapterId == chapterId }

                        when {
                            lessonBriefState is LessonBriefUiState.Loading -> {
                                CompanionLoadingCard("Distilling chapter into an audio lesson brief...")
                            }
                            lessonBriefState is LessonBriefUiState.Error -> {
                                CompanionErrorCard(
                                    message = lessonBriefState.message,
                                    onRetry = onGenerateLessonBrief
                                )
                            }
                            activeBrief != null -> {
                                val brief = activeBrief.brief
                                Card(
                                    shape = RoundedCornerShape(16.dp),
                                    colors = CardDefaults.cardColors(containerColor = scheme.surfaceVariant.copy(alpha = 0.55f)),
                                    border = BorderStroke(1.dp, scheme.primary.copy(alpha = 0.4f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(14.dp)) {
                                        Text(
                                            text = "AUDIO LESSON SUMMARY",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontFamily = JetBrainsMonoFamily,
                                                color = accents.highlightAccent,
                                                fontWeight = FontWeight.Bold
                                            )
                                        )
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = brief.listenSummary,
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        Spacer(Modifier.height(12.dp))
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Button(
                                                onClick = {
                                                    if (isSpeakingBrief) {
                                                        onStopListening()
                                                        isSpeakingBrief = false
                                                    } else {
                                                        onListenText(brief.listenSummary)
                                                        isSpeakingBrief = true
                                                    }
                                                },
                                                shape = RoundedCornerShape(12.dp),
                                                colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                                                contentPadding = PaddingValues(0.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(48.dp)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(primaryGradient)
                                                    .testTag("ai_listen_brief_button")
                                            ) {
                                                Icon(
                                                    imageVector = if (isSpeakingBrief) Icons.Filled.Stop else Icons.Filled.Headphones,
                                                    contentDescription = null,
                                                    tint = accents.onGradient,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(Modifier.width(6.dp))
                                                Text(
                                                    text = stringResource(
                                                        if (isSpeakingBrief) R.string.ai_stop_brief else R.string.ai_listen_brief
                                                    ),
                                                    color = accents.onGradient,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                            OutlinedButton(
                                                onClick = onGenerateLessonBrief,
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier.height(48.dp)
                                            ) {
                                                Text("Refresh")
                                            }
                                        }
                                    }
                                }

                                if (brief.keyConcepts.isNotEmpty()) {
                                    Text(
                                        text = "Key Concepts",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                                    )
                                    brief.keyConcepts.forEach { concept ->
                                        Surface(
                                            color = scheme.surfaceVariant.copy(alpha = 0.4f),
                                            border = BorderStroke(1.dp, scheme.outlineVariant),
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(12.dp),
                                                verticalAlignment = Alignment.Top,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.CheckCircle,
                                                    contentDescription = null,
                                                    tint = accents.highlightAccent,
                                                    modifier = Modifier
                                                        .padding(top = 2.dp)
                                                        .size(16.dp)
                                                )
                                                Text(
                                                    text = concept,
                                                    style = MaterialTheme.typography.bodyMedium
                                                )
                                            }
                                        }
                                    }
                                }

                                if (brief.quickReviewQuestions.isNotEmpty()) {
                                    Text(
                                        text = "Quick Self-Check",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                                    )
                                    brief.quickReviewQuestions.forEachIndexed { idx, q ->
                                        Surface(
                                            color = scheme.surfaceVariant.copy(alpha = 0.35f),
                                            border = BorderStroke(1.dp, scheme.outlineVariant),
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = "${idx + 1}. $q",
                                                style = MaterialTheme.typography.bodyMedium,
                                                modifier = Modifier.padding(12.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            else -> {
                                Card(
                                    shape = RoundedCornerShape(16.dp),
                                    colors = CardDefaults.cardColors(containerColor = scheme.surfaceVariant.copy(alpha = 0.45f)),
                                    border = BorderStroke(1.dp, scheme.outlineVariant),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(
                                            text = "Turn this chapter into a spoken study brief",
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                                        )
                                        Text(
                                            text = "Get a clear 60-second audio overview, key study takeaways, and quick self-check questions tailored to this chapter.",
                                            style = MaterialTheme.typography.bodySmall.copy(color = scheme.onSurfaceVariant)
                                        )
                                        Button(
                                            onClick = onGenerateLessonBrief,
                                            shape = RoundedCornerShape(12.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                                            contentPadding = PaddingValues(0.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(48.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(primaryGradient)
                                                .testTag("ai_generate_brief_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.AutoAwesome,
                                                contentDescription = null,
                                                tint = accents.onGradient,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                text = stringResource(R.string.ai_generate_brief),
                                                color = accents.onGradient,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // TAB 1: ASK ABOUT THIS CHAPTER (STREAMING TUTOR)
                    1 -> {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            listOf(
                                "Explain the main idea simply",
                                "What are the key exam points?",
                                "Give a real-world example"
                            ).forEach { prompt ->
                                SuggestionChip(
                                    onClick = {
                                        questionInput = prompt
                                        onAskQuestion(prompt)
                                    },
                                    label = { Text(prompt, style = MaterialTheme.typography.labelMedium) }
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedTextField(
                                value = questionInput,
                                onValueChange = { questionInput = it },
                                placeholder = { Text(stringResource(R.string.ai_ask_placeholder)) },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("ai_question_input")
                            )
                            IconButton(
                                onClick = {
                                    val q = questionInput.trim()
                                    if (q.isNotBlank()) onAskQuestion(q)
                                },
                                enabled = questionInput.isNotBlank() && studyQaState !is StudyQaUiState.Loading,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(scheme.primary)
                                    .testTag("ai_send_question_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Send,
                                    contentDescription = "Send question",
                                    tint = scheme.onPrimary
                                )
                            }
                        }

                        when (studyQaState) {
                            is StudyQaUiState.Idle -> {
                                Surface(
                                    color = scheme.surfaceVariant.copy(alpha = 0.35f),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Psychology,
                                            contentDescription = null,
                                            tint = scheme.primary
                                        )
                                        Text(
                                            text = "Ask any question while reading or listening — answers stay grounded in this chapter.",
                                            style = MaterialTheme.typography.bodySmall.copy(color = scheme.onSurfaceVariant)
                                        )
                                    }
                                }
                            }
                            is StudyQaUiState.Loading -> {
                                CompanionLoadingCard("Thinking through this chapter...")
                            }
                            is StudyQaUiState.Streaming -> {
                                Card(
                                    shape = RoundedCornerShape(14.dp),
                                    colors = CardDefaults.cardColors(containerColor = scheme.surfaceVariant.copy(alpha = 0.5f)),
                                    border = BorderStroke(1.dp, scheme.primary.copy(alpha = 0.45f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = studyQaState.answer,
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.padding(14.dp)
                                    )
                                }
                            }
                            is StudyQaUiState.Success -> {
                                Card(
                                    shape = RoundedCornerShape(14.dp),
                                    colors = CardDefaults.cardColors(containerColor = scheme.surfaceVariant.copy(alpha = 0.5f)),
                                    border = BorderStroke(1.dp, scheme.primary.copy(alpha = 0.45f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(14.dp)) {
                                        Text(
                                            text = studyQaState.answer,
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        Spacer(Modifier.height(10.dp))
                                        FilledTonalButton(
                                            onClick = {
                                                if (isSpeakingQa) {
                                                    onStopListening()
                                                    isSpeakingQa = false
                                                } else {
                                                    isSpeakingBrief = false
                                                    onListenText(studyQaState.answer)
                                                    isSpeakingQa = true
                                                }
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.height(44.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (isSpeakingQa) Icons.Filled.Stop else Icons.Filled.Headphones,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(if (isSpeakingQa) "Stop Reading" else "Read Answer Aloud")
                                        }
                                    }
                                }
                            }
                            is StudyQaUiState.Error -> {
                                CompanionErrorCard(
                                    message = studyQaState.message,
                                    onRetry = {
                                        val q = questionInput.trim()
                                        if (q.isNotBlank()) onAskQuestion(q)
                                    }
                                )
                            }
                        }
                    }

                    // TAB 2: AI DEEP CLEAN CHAPTER
                    else -> {
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = scheme.surfaceVariant.copy(alpha = 0.45f)),
                            border = BorderStroke(1.dp, scheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "Intelligent AI Watermark & Clutter Removal",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                                )
                                Text(
                                    text = "Still hearing a stubborn watermark, coaching URL, running header, page number, or footnote in this chapter? Run AI Deep Clean to strip non-essential clutter while keeping every lesson paragraph intact.",
                                    style = MaterialTheme.typography.bodySmall.copy(color = scheme.onSurfaceVariant)
                                )

                                when (aiCleanChapterState) {
                                    is AiCleanChapterUiState.Cleaning -> {
                                        CompanionLoadingCard("AI is stripping watermarks, headers & noise from this chapter...")
                                    }
                                    is AiCleanChapterUiState.Success -> {
                                        Surface(
                                            color = accents.successAccent.copy(alpha = 0.14f),
                                            border = BorderStroke(1.dp, accents.successAccent.copy(alpha = 0.45f)),
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.CheckCircle,
                                                    contentDescription = null,
                                                    tint = accents.successAccent
                                                )
                                                Text(
                                                    text = aiCleanChapterState.message,
                                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium)
                                                )
                                            }
                                        }
                                    }
                                    is AiCleanChapterUiState.Error -> {
                                        CompanionErrorCard(
                                            message = aiCleanChapterState.message,
                                            onRetry = onAiDeepCleanChapter
                                        )
                                    }
                                    is AiCleanChapterUiState.Idle -> Unit
                                }

                                if (aiCleanChapterState !is AiCleanChapterUiState.Cleaning) {
                                    Button(
                                        onClick = onAiDeepCleanChapter,
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                                        contentPadding = PaddingValues(0.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(primaryGradient)
                                            .testTag("ai_deep_clean_chapter_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.AutoFixHigh,
                                            contentDescription = null,
                                            tint = accents.onGradient,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = stringResource(R.string.ai_deep_clean_action),
                                            color = accents.onGradient,
                                            fontWeight = FontWeight.Bold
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

@Composable
private fun CompanionTabChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CompanionLoadingCard(statusText: String) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(22.dp),
                strokeWidth = 2.5.dp
            )
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

@Composable
private fun CompanionErrorCard(
    message: String,
    onRetry: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        color = scheme.errorContainer.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, scheme.error.copy(alpha = 0.5f)),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.ErrorOutline,
                    contentDescription = null,
                    tint = scheme.onErrorContainer,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall.copy(color = scheme.onErrorContainer)
                )
            }
            OutlinedButton(
                onClick = onRetry,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.height(40.dp)
            ) {
                Text("Try Again")
            }
        }
    }
}
