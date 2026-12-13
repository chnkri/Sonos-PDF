package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.provider.Settings
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SettingsVoice
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.TtsStatusState
import com.example.audio.TtsVoiceOption
import com.example.data.StudioSettings
import com.example.firebase.CloudBook
import com.example.firebase.CloudBookmark
import com.example.firebase.CloudLessonBrief
import com.example.firebase.CloudUiState
import com.example.ui.components.ThemeSwatchGrid
import com.example.ui.components.neonStudioBorderBrush
import com.example.ui.components.nocturneStudioBackdrop
import com.example.ui.theme.AppThemePalette
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalStudioAccents
import java.util.Locale

@Composable
fun VoicesScreen(
    settings: StudioSettings,
    activePalette: AppThemePalette,
    ttsStatus: TtsStatusState,
    hasMiniPlayer: Boolean,
    userName: String,
    userEmail: String?,
    cloudBooksState: CloudUiState<List<CloudBook>>,
    cloudBookmarksState: CloudUiState<List<CloudBookmark>>,
    cloudLessonBriefsState: CloudUiState<List<CloudLessonBrief>>,
    onSyncLibraryNow: () -> Unit,
    onSignOut: () -> Unit,
    onSelectEngine: (String) -> Unit,
    onSelectVoice: (String) -> Unit,
    onPreviewVoice: (String, String) -> Unit,
    onSpeechRateChange: (Float) -> Unit,
    onPitchChange: (Float) -> Unit,
    onToggleDarkTheme: (Boolean) -> Unit,
    onSelectThemePalette: (AppThemePalette) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val sampleText = stringResource(R.string.voices_sample_text)
    val accents = LocalStudioAccents.current
    val scheme = MaterialTheme.colorScheme

    var voiceSearch by remember { mutableStateOf("") }
    var selectedLanguage by remember { mutableStateOf("ALL") }
    var offlineOnly by remember { mutableStateOf(false) }

    val languages = remember(ttsStatus.availableVoices) {
        ttsStatus.availableVoices
            .map { it.languageCode to it.languageDisplay }
            .distinctBy { it.first }
            .sortedBy { it.second }
    }

    val filteredVoices = remember(ttsStatus.availableVoices, voiceSearch, selectedLanguage, offlineOnly) {
        ttsStatus.availableVoices.filter { voice ->
            val langMatch = selectedLanguage == "ALL" || voice.languageCode == selectedLanguage
            val offlineMatch = !offlineOnly || !voice.isNetworkRequired
            val searchMatch = voiceSearch.isBlank() ||
                voice.displayName.contains(voiceSearch, ignoreCase = true) ||
                voice.name.contains(voiceSearch, ignoreCase = true) ||
                voice.languageDisplay.contains(voiceSearch, ignoreCase = true)
            langMatch && offlineMatch && searchMatch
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
                bottom = if (hasMiniPlayer) 128.dp else 32.dp
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Column {
                    Surface(
                        color = accents.highlightAccent.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, accents.highlightAccent.copy(alpha = 0.42f)),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = "VOICES, ENGINE & THEMES",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFamily,
                                color = accents.highlightAccent,
                                fontWeight = FontWeight.Bold
                            ),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.voices_title),
                        style = MaterialTheme.typography.headlineLarge
                    )
                    Text(
                        text = stringResource(R.string.voices_subtitle),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = scheme.onSurfaceVariant
                        )
                    )
                }
            }

            // Google Account & Real-Time Cloud Sync Card
            item {
                CloudAccountSyncCard(
                    userName = userName,
                    userEmail = userEmail,
                    cloudBooksState = cloudBooksState,
                    cloudBookmarksState = cloudBookmarksState,
                    cloudLessonBriefsState = cloudLessonBriefsState,
                    onSyncLibraryNow = onSyncLibraryNow,
                    onSignOut = onSignOut
                )
            }

            // In-App Theme & Appearance Customization Studio Card
            item {
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = scheme.surface),
                    border = BorderStroke(1.dp, neonStudioBorderBrush()),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    color = scheme.primary.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Filled.Palette,
                                            contentDescription = null,
                                            tint = scheme.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                Column {
                                    Text(
                                        text = "Appearance & Theme Studio",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                    )
                                    Text(
                                        text = "Active: ${activePalette.displayName}",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            color = scheme.primary,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    )
                                }
                            }
                        }

                        ThemeSwatchGrid(
                            selectedPalette = activePalette,
                            onSelectPalette = onSelectThemePalette
                        )

                        // Dark / Light Display Mode Toggle
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DarkMode,
                                    contentDescription = null,
                                    tint = scheme.tertiary
                                )
                                Text(
                                    text = stringResource(R.string.voices_theme_dark),
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                                )
                            }
                            Switch(
                                checked = settings.darkTheme,
                                onCheckedChange = onToggleDarkTheme,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = scheme.onPrimary,
                                    checkedTrackColor = scheme.primary
                                ),
                                modifier = Modifier.testTag("dark_theme_switch")
                            )
                        }
                    }
                }
            }

            // TTS Engine Selector (Google Speech Services prioritized)
            item {
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = scheme.surface),
                    border = BorderStroke(1.dp, scheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Text-to-Speech Engine",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                            if (ttsStatus.isGoogleEngineActive) {
                                Surface(
                                    color = accents.highlightAccent.copy(alpha = 0.16f),
                                    border = BorderStroke(1.dp, accents.highlightAccent.copy(alpha = 0.5f)),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text(
                                        text = "Google TTS Active",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            color = accents.highlightAccent,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        if (ttsStatus.availableEngines.isEmpty()) {
                            Text(
                                text = ttsStatus.errorMessage ?: "Loading device TTS engines...",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = scheme.onSurfaceVariant
                                )
                            )
                        } else {
                            ttsStatus.availableEngines.forEach { engine ->
                                val isSelected = engine.packageName == ttsStatus.activeEnginePackage
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (isSelected) {
                                        scheme.primary.copy(alpha = 0.12f)
                                    } else {
                                        scheme.surfaceVariant.copy(alpha = 0.55f)
                                    },
                                    border = BorderStroke(
                                        width = if (isSelected) 1.2.dp else 1.dp,
                                        color = if (isSelected) {
                                            scheme.primary
                                        } else {
                                            scheme.outlineVariant
                                        }
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onSelectEngine(engine.packageName) }
                                        .testTag("engine_option_${engine.packageName}")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RadioButton(
                                            selected = isSelected,
                                            onClick = { onSelectEngine(engine.packageName) },
                                            colors = RadioButtonDefaults.colors(
                                                selectedColor = scheme.primary
                                            )
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = engine.label,
                                                    style = MaterialTheme.typography.titleSmall.copy(
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                )
                                                if (engine.isGoogleEngine) {
                                                    Surface(
                                                        color = scheme.primary,
                                                        shape = RoundedCornerShape(6.dp)
                                                    ) {
                                                        Text(
                                                            text = "RECOMMENDED",
                                                            style = MaterialTheme.typography.labelSmall.copy(
                                                                color = scheme.onPrimary,
                                                                fontWeight = FontWeight.Bold
                                                            ),
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            Text(
                                                text = engine.packageName,
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontFamily = JetBrainsMonoFamily,
                                                    color = scheme.onSurfaceVariant
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    val intent = Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)
                                    context.startActivity(intent)
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, scheme.outline),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .testTag("install_google_voices_button")
                        ) {
                            Icon(Icons.Filled.SettingsVoice, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Download More Google TTS Voices")
                        }
                    }
                }
            }

            // Speed & Pitch Card
            item {
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = scheme.surface),
                    border = BorderStroke(1.dp, scheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Speech Rate
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.voices_speech_rate),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = String.format(Locale.US, "%.2fx", settings.speechRate),
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontFamily = JetBrainsMonoFamily,
                                    color = accents.gradientEnd,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }
                        Slider(
                            value = settings.speechRate,
                            onValueChange = onSpeechRateChange,
                            valueRange = 0.6f..2.0f,
                            colors = SliderDefaults.colors(
                                thumbColor = scheme.primary,
                                activeTrackColor = scheme.primary,
                                inactiveTrackColor = scheme.outlineVariant
                            ),
                            modifier = Modifier.testTag("speech_rate_slider")
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val presets = listOf(0.85f, 1.0f, 1.15f, 1.3f, 1.5f, 1.75f)
                            items(presets) { speed ->
                                FilterChip(
                                    selected = kotlin.math.abs(settings.speechRate - speed) < 0.04f,
                                    onClick = { onSpeechRateChange(speed) },
                                    label = { Text("${speed}x") },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = scheme.primary,
                                        selectedLabelColor = scheme.onPrimary
                                    )
                                )
                            }
                        }

                        // Pitch
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.voices_pitch),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = String.format(Locale.US, "%.2fx", settings.pitch),
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontFamily = JetBrainsMonoFamily,
                                    color = accents.highlightAccent,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }
                        Slider(
                            value = settings.pitch,
                            onValueChange = onPitchChange,
                            valueRange = 0.7f..1.4f,
                            colors = SliderDefaults.colors(
                                thumbColor = accents.highlightAccent,
                                activeTrackColor = accents.highlightAccent,
                                inactiveTrackColor = scheme.outlineVariant
                            ),
                            modifier = Modifier.testTag("voice_pitch_slider")
                        )
                    }
                }
            }

            // Background & Lock-Screen Playback Optimization Card (One UI / OxygenOS)
            item {
                val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                val isUnrestricted = powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = scheme.surface),
                    border = BorderStroke(1.dp, scheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Background & Lock-Screen Audio",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                            )
                            val badgeColor = if (isUnrestricted) accents.successAccent else scheme.tertiary
                            Surface(
                                color = badgeColor.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.5f)),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = if (isUnrestricted) "Unrestricted" else "Battery Managed",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = badgeColor,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        Text(
                            text = "Lock-screen controls, auto-pause/resume when other apps play, and screen-off playback are active. For Samsung One UI and OxygenOS, set Sonos PDF to Unrestricted battery usage for marathon sessions.",
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = scheme.onSurfaceVariant
                            )
                        )
                        if (!isUnrestricted) {
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                        )
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, scheme.outline),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(46.dp)
                                    .testTag("battery_optimization_settings_button")
                            ) {
                                Text("Open Battery Optimization Settings")
                            }
                        }
                    }
                }
            }

            // Voice Catalog Header + Search + Language Filters
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Available Voices (${filteredVoices.size})",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        FilterChip(
                            selected = offlineOnly,
                            onClick = { offlineOnly = !offlineOnly },
                            label = { Text("Offline Only") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = accents.highlightAccent.copy(alpha = 0.18f),
                                selectedLabelColor = accents.highlightAccent,
                                selectedLeadingIconColor = accents.highlightAccent
                            ),
                            leadingIcon = {
                                Icon(
                                    Icons.Filled.DownloadForOffline,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        )
                    }

                    OutlinedTextField(
                        value = voiceSearch,
                        onValueChange = { voiceSearch = it },
                        placeholder = { Text("Search Google TTS voices or languages") },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        trailingIcon = {
                            if (voiceSearch.isNotEmpty()) {
                                IconButton(onClick = { voiceSearch = "" }) {
                                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cd_clear_search))
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            unfocusedContainerColor = scheme.surface,
                            focusedContainerColor = scheme.surface,
                            unfocusedBorderColor = scheme.outlineVariant,
                            focusedBorderColor = scheme.primary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("voice_search_input")
                    )

                    if (languages.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                FilterChip(
                                    selected = selectedLanguage == "ALL",
                                    onClick = { selectedLanguage = "ALL" },
                                    label = { Text("All Languages") },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = scheme.primary,
                                        selectedLabelColor = scheme.onPrimary
                                    )
                                )
                            }
                            items(languages, key = { it.first }) { (code, display) ->
                                FilterChip(
                                    selected = selectedLanguage == code,
                                    onClick = { selectedLanguage = code },
                                    label = { Text(display) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = scheme.primary,
                                        selectedLabelColor = scheme.onPrimary
                                    )
                                )
                            }
                        }
                    }
                }
            }

            if (filteredVoices.isEmpty()) {
                item {
                    Surface(
                        color = scheme.surface,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, scheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (ttsStatus.isReady) {
                                "No voices match your current filter."
                            } else {
                                "Initializing Google TTS voice catalog..."
                            },
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = scheme.onSurfaceVariant
                            ),
                            modifier = Modifier.padding(20.dp)
                        )
                    }
                }
            } else {
                items(filteredVoices.take(80), key = { it.name }) { voice ->
                    VoiceOptionCard(
                        voice = voice,
                        isSelected = voice.name == ttsStatus.selectedVoiceName,
                        onSelect = { onSelectVoice(voice.name) },
                        onPreview = { onPreviewVoice(voice.name, sampleText) }
                    )
                }
            }
        }
    }
}

@Composable
private fun VoiceOptionCard(
    voice: TtsVoiceOption,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onPreview: () -> Unit
) {
    val accents = LocalStudioAccents.current
    val scheme = MaterialTheme.colorScheme

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) scheme.surfaceVariant else scheme.surface
        ),
        border = if (isSelected) {
            BorderStroke(1.5.dp, neonStudioBorderBrush())
        } else {
            BorderStroke(1.dp, scheme.outlineVariant)
        },
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect)
            .testTag("voice_card_${voice.name}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (isSelected) Icons.Filled.CheckCircle else Icons.Filled.RecordVoiceOver,
                contentDescription = null,
                tint = if (isSelected) scheme.primary else scheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = voice.displayName,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        color = scheme.surfaceVariant,
                        border = BorderStroke(0.5.dp, scheme.outlineVariant),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = voice.qualityLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFamily,
                                color = scheme.onSurfaceVariant
                            ),
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = if (voice.isNetworkRequired) Icons.Filled.Cloud else Icons.Filled.DownloadForOffline,
                            contentDescription = null,
                            tint = if (voice.isNetworkRequired) scheme.tertiary else accents.highlightAccent,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = if (voice.isNetworkRequired) "Cloud" else "Offline",
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = if (voice.isNetworkRequired) scheme.onSurfaceVariant else accents.highlightAccent
                            )
                        )
                    }
                }
            }
            IconButton(
                onClick = onPreview,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("preview_voice_${voice.name}")
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(scheme.primary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = stringResource(R.string.voices_preview),
                        tint = scheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CloudAccountSyncCard(
    userName: String,
    userEmail: String?,
    cloudBooksState: CloudUiState<List<CloudBook>>,
    cloudBookmarksState: CloudUiState<List<CloudBookmark>>,
    cloudLessonBriefsState: CloudUiState<List<CloudLessonBrief>>,
    onSyncLibraryNow: () -> Unit,
    onSignOut: () -> Unit
) {
    val accents = LocalStudioAccents.current
    val scheme = MaterialTheme.colorScheme

    val isLoading = cloudBooksState is CloudUiState.Loading ||
        cloudBookmarksState is CloudUiState.Loading ||
        cloudLessonBriefsState is CloudUiState.Loading
    val syncError = (cloudBooksState as? CloudUiState.Error)?.message
        ?: (cloudBookmarksState as? CloudUiState.Error)?.message
        ?: (cloudLessonBriefsState as? CloudUiState.Error)?.message

    val booksCount = (cloudBooksState as? CloudUiState.Success)?.data?.size
    val bookmarksCount = (cloudBookmarksState as? CloudUiState.Success)?.data?.size
    val briefsCount = (cloudLessonBriefsState as? CloudUiState.Success)?.data?.size

    val statusColor = when {
        syncError != null -> scheme.error
        isLoading -> scheme.tertiary
        else -> accents.successAccent
    }
    val statusLabel = when {
        syncError != null -> stringResource(R.string.cloud_sync_error)
        isLoading -> stringResource(R.string.cloud_sync_loading)
        else -> stringResource(R.string.cloud_sync_live)
    }

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = scheme.surface),
        border = BorderStroke(1.dp, neonStudioBorderBrush()),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("cloud_account_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        color = scheme.primary.copy(alpha = 0.16f),
                        shape = CircleShape,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.AccountCircle,
                                contentDescription = stringResource(R.string.cloud_account_title),
                                tint = scheme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = userName,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!userEmail.isNullOrBlank()) {
                            Text(
                                text = userEmail,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = scheme.onSurfaceVariant
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(Modifier.width(8.dp))

                Surface(
                    color = statusColor.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, statusColor.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                color = statusColor,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(12.dp)
                            )
                        } else {
                            Icon(
                                imageVector = if (syncError != null) Icons.Filled.CloudOff else Icons.Filled.CloudDone,
                                contentDescription = null,
                                tint = statusColor,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = statusColor,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                }
            }

            // Live Firestore sync counters
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CloudStatPill(
                    label = stringResource(R.string.cloud_stat_books),
                    value = booksCount?.toString() ?: "—",
                    modifier = Modifier.weight(1f)
                )
                CloudStatPill(
                    label = stringResource(R.string.cloud_stat_bookmarks),
                    value = bookmarksCount?.toString() ?: "—",
                    modifier = Modifier.weight(1f)
                )
                CloudStatPill(
                    label = stringResource(R.string.cloud_stat_briefs),
                    value = briefsCount?.toString() ?: "—",
                    modifier = Modifier.weight(1f)
                )
            }

            if (syncError != null) {
                Text(
                    text = syncError,
                    style = MaterialTheme.typography.bodySmall.copy(color = scheme.error)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onSyncLibraryNow,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = scheme.primary,
                        contentColor = scheme.onPrimary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("cloud_sync_now_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.CloudSync,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.cloud_sync_now),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onSignOut,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, scheme.outline),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("sign_out_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Logout,
                        contentDescription = stringResource(R.string.cloud_sign_out),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(text = stringResource(R.string.cloud_sign_out))
                }
            }
        }
    }
}

@Composable
private fun CloudStatPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        color = scheme.surfaceVariant.copy(alpha = 0.6f),
        border = BorderStroke(1.dp, scheme.outlineVariant),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.Bold,
                    color = scheme.primary
                )
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    color = scheme.onSurfaceVariant
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
