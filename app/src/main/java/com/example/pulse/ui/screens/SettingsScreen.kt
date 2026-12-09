package com.example.pulse.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.pulse.service.ScannerServiceState
import com.example.pulse.ui.components.AppleSegmentedControl
import com.example.pulse.ui.components.EqualizerBottomSheet
import com.example.pulse.ui.components.LibraryFilterBottomSheet
import com.example.pulse.ui.viewmodels.MainViewModel
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    val playbackConnection = viewModel.playbackConnection
    val minutesLeft by playbackConnection.sleepTimerMinutesLeft.collectAsState()
    val speed by playbackConnection.playbackSpeed.collectAsState()
    val isCrossfadeEnabled by playbackConnection.isCrossfadeEnabled.collectAsState()
    val crossfadeSeconds by playbackConnection.crossfadeSeconds.collectAsState()
    val isDarkTheme by viewModel.isDarkTheme.collectAsState()
    val playtimeStats by viewModel.playtimeStats.collectAsState()
    val isResumePlaybackEnabled by playbackConnection.isResumePlaybackEnabled.collectAsState()
    val isVolumeNormalizationEnabled by playbackConnection.isVolumeNormalizationEnabled.collectAsState()
    val minDurationSeconds by viewModel.minTrackDurationSeconds.collectAsState()
    val blacklistedFolders by viewModel.blacklistedFolders.collectAsState()

    var sleepValueInput by remember { mutableStateOf("") }
    var showPresetsSheet by remember { mutableStateOf(false) }
    var showLibraryFilterSheet by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 20.dp, vertical = 24.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        Text(
            text = "Settings",
            style = MaterialTheme.typography.headlineLarge,
            color = MaterialTheme.colorScheme.onBackground
        )

        // Appearance: Black / White Monochrome Theme Switcher
        SettingsSection(title = "APPEARANCE") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Background Theme",
                        color = MaterialTheme.colorScheme.onBackground,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = if (isDarkTheme) "Black" else "White",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                AppleSegmentedControl(
                    options = listOf("Black", "White"),
                    selectedIndex = if (isDarkTheme) 0 else 1,
                    onSelect = { idx -> viewModel.setDarkTheme(idx == 0) },
                    itemTagPrefix = "settings_theme_segment"
                )
            }
        }

        // Compact Listening Summary (Replaces heavy Wrapped & Playtime screens)
        val totalTracks by viewModel.totalTracksCount.collectAsState()
        SettingsSection(title = "LISTENING SUMMARY") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SummaryStatCell(
                    label = "TOTAL TIME",
                    value = formatListeningSummaryDuration(playtimeStats.totalPlayTimeMs),
                    modifier = Modifier.weight(1f)
                )
                SummaryStatCell(
                    label = "TOTAL PLAYS",
                    value = "${playtimeStats.totalPlays}",
                    modifier = Modifier.weight(1f)
                )
            }
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SummaryStatCell(
                    label = "LIBRARY TRACKS",
                    value = "$totalTracks",
                    modifier = Modifier.weight(1f)
                )
                SummaryStatCell(
                    label = "TOP ARTIST",
                    value = playtimeStats.topArtist.ifBlank { "—" },
                    modifier = Modifier.weight(1f)
                )
            }
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
            SettingsLinkRow(
                title = "Music Wrapped",
                subtitle = "Monthly & yearly listening recaps",
                onClick = { viewModel.openWrapped() },
                modifier = Modifier.testTag("settings_wrapped_row")
            )
        }

        // Background Scanner & Lyrics Sync
        val scannerState by viewModel.scannerServiceState.collectAsState()
        val lyricsCount by viewModel.tracksWithLyricsCount.collectAsState()

        SettingsSection(title = "SCANNER & LYRICS SYNC") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Online Lyrics Sync", color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.Medium)
                    val coveragePercent = if (totalTracks > 0) (lyricsCount * 100) / totalTracks else 0
                    Text(
                        text = "$lyricsCount of $totalTracks tracks synced ($coveragePercent%)",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.background,
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Text(
                        text = when (scannerState) {
                            is ScannerServiceState.Scanning -> "SCANNING"
                            is ScannerServiceState.FetchingLyrics -> "FETCHING"
                            is ScannerServiceState.Completed -> "SYNCED"
                            is ScannerServiceState.Failed -> "FAILED"
                            else -> "READY"
                        },
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            when (val state = scannerState) {
                is ScannerServiceState.Scanning -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(text = state.message, color = MaterialTheme.colorScheme.onBackground, fontSize = 12.sp)
                        LinearProgressIndicator(
                            progress = { state.progress },
                            modifier = Modifier.fillMaxWidth().height(3.dp),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.outline
                        )
                    }
                }
                is ScannerServiceState.FetchingLyrics -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = state.currentSong,
                                color = MaterialTheme.colorScheme.onBackground,
                                fontSize = 12.sp,
                                maxLines = 1,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${state.currentIndex} / ${state.totalMissing}",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 12.sp
                            )
                        }
                        LinearProgressIndicator(
                            progress = { state.progress },
                            modifier = Modifier.fillMaxWidth().height(3.dp),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.outline
                        )
                    }
                }
                is ScannerServiceState.Completed -> {
                    Text(
                        text = "Last sync: ${state.tracksScanned} tracks scanned, ${state.lyricsFetched} lyrics fetched.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                is ScannerServiceState.Failed -> {
                    Text(
                        text = "Scan error: ${state.reason}",
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = 12.sp
                    )
                }
                else -> Unit
            }

            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)

            val isRunning = scannerState is ScannerServiceState.Scanning ||
                scannerState is ScannerServiceState.FetchingLyrics

            if (!isRunning) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { viewModel.startAutomatedBackgroundScanAndLyrics() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("settings_start_full_scan_button")
                    ) {
                        Text("Full Scan", fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                    }

                    OutlinedButton(
                        onClick = { viewModel.startFetchMissingLyricsOnly() },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onBackground),
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("settings_fetch_lyrics_button")
                    ) {
                        Text("Fetch Lyrics", fontSize = 12.5.sp)
                    }
                }
            } else {
                OutlinedButton(
                    onClick = { viewModel.cancelBackgroundScan() },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onBackground),
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text("Cancel Scan")
                }
            }
        }

        // Sleep Timer
        SettingsSection(title = "SLEEP TIMER") {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Countdown", color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.Medium)
                Text(
                    text = if (minutesLeft > 0) "$minutesLeft mins left" else "Inactive",
                    color = if (minutesLeft > 0) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (minutesLeft > 0) FontWeight.SemiBold else FontWeight.Normal,
                    fontSize = 13.sp
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = sleepValueInput,
                    onValueChange = { sleepValueInput = it.filter { c -> c.isDigit() } },
                    label = { Text("Minutes") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = MaterialTheme.colorScheme.onBackground,
                        unfocusedTextColor = MaterialTheme.colorScheme.onBackground,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("sleep_timer_input")
                )

                Button(
                    onClick = {
                        val mins = sleepValueInput.toIntOrNull() ?: 0
                        if (mins > 0) {
                            playbackConnection.startSleepTimer(mins)
                            sleepValueInput = ""
                        }
                    },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("Set", fontWeight = FontWeight.SemiBold)
                }

                if (minutesLeft > 0) {
                    TextButton(onClick = { playbackConnection.cancelSleepTimer() }) {
                        Text("Clear", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        // Audio & Playback (Sound Presets, Speed, Persisted Crossfade)
        val eqEnabled by playbackConnection.isEqualizerEnabled.collectAsState()
        val selectedPresetId by playbackConnection.selectedPresetId.collectAsState()

        SettingsSection(title = "AUDIO & PLAYBACK") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showPresetsSheet = true }
                    .padding(vertical = 4.dp)
                    .testTag("settings_equalizer_card"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Sound Presets",
                        color = MaterialTheme.colorScheme.onBackground,
                        fontWeight = FontWeight.Medium,
                        fontSize = 15.sp
                    )
                    Text(
                        text = if (eqEnabled) {
                            "Preset: ${selectedPresetId.replace('_', ' ').replaceFirstChar { it.uppercase() }}"
                        } else {
                            "Bypassed"
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = if (eqEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.background,
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Text(
                        text = if (eqEnabled) "ON" else "OFF",
                        color = if (eqEnabled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)

            Column {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Playback Speed", color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.Medium)
                    Text(String.format("%.1fx", speed), color = MaterialTheme.colorScheme.onBackground)
                }
                Slider(
                    value = speed,
                    onValueChange = { playbackConnection.setPlaybackSpeed(it) },
                    valueRange = 0.5f..2.0f,
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                        inactiveTrackColor = MaterialTheme.colorScheme.outline
                    )
                )
            }

            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)

            Column {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Text("Gapless Crossfade", color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.Medium)
                        Text(
                            "Smooth fade transitions between tracks",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                    }
                    Switch(
                        checked = isCrossfadeEnabled,
                        onCheckedChange = { playbackConnection.setCrossfadeEnabled(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                            checkedTrackColor = MaterialTheme.colorScheme.primary,
                            uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            uncheckedTrackColor = MaterialTheme.colorScheme.tertiaryContainer,
                            uncheckedBorderColor = MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier.testTag("settings_crossfade_switch")
                    )
                }
                if (isCrossfadeEnabled) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Duration", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                        Text("${crossfadeSeconds}s", color = MaterialTheme.colorScheme.onBackground, fontSize = 12.sp)
                    }
                    Slider(
                        value = crossfadeSeconds.toFloat(),
                        onValueChange = { playbackConnection.setCrossfadeSeconds(it.roundToInt()) },
                        valueRange = 1f..12f,
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary,
                            inactiveTrackColor = MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier.testTag("settings_crossfade_slider")
                    )
                }
            }

            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)

            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Resume Playback Position", color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.Medium)
                    Text(
                        "Restore last queue & long tracks (5m+)",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                }
                Switch(
                    checked = isResumePlaybackEnabled,
                    onCheckedChange = { playbackConnection.setResumePlaybackEnabled(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                        checkedTrackColor = MaterialTheme.colorScheme.primary,
                        uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        uncheckedTrackColor = MaterialTheme.colorScheme.tertiaryContainer,
                        uncheckedBorderColor = MaterialTheme.colorScheme.outline
                    ),
                    modifier = Modifier.testTag("settings_resume_playback_switch")
                )
            }

            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)

            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Volume Normalization", color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.Medium)
                    Text(
                        "Balance loudness evenly across local tracks",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                }
                Switch(
                    checked = isVolumeNormalizationEnabled,
                    onCheckedChange = { playbackConnection.setVolumeNormalizationEnabled(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                        checkedTrackColor = MaterialTheme.colorScheme.primary,
                        uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        uncheckedTrackColor = MaterialTheme.colorScheme.tertiaryContainer,
                        uncheckedBorderColor = MaterialTheme.colorScheme.outline
                    ),
                    modifier = Modifier.testTag("settings_volume_norm_switch")
                )
            }

            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)

            val durationSummary = if (minDurationSeconds > 0) "Min ${minDurationSeconds}s" else "All lengths"
            val folderSummary = if (blacklistedFolders.isNotEmpty()) "${blacklistedFolders.size} excluded" else "All folders"
            SettingsLinkRow(
                title = "Library Filters",
                subtitle = "$durationSummary · $folderSummary",
                onClick = { showLibraryFilterSheet = true },
                modifier = Modifier.testTag("settings_library_filters_row")
            )
        }

        // Hands-Free Voice Assistant
        val voiceManager = viewModel.voiceCommandManager
        val isTtsEnabled by voiceManager.isTtsEnabled.collectAsState()

        SettingsSection(title = "VOICE CONTROL") {
            SettingsLinkRow(
                title = "Voice Assistant",
                subtitle = "Hands-free search and playback commands",
                onClick = { viewModel.openVoiceAssistant() },
                modifier = Modifier.testTag("settings_open_voice_assistant")
            )

            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Spoken Feedback", color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.Medium)
                    Text(
                        "TTS confirmation after voice commands",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                }
                Switch(
                    checked = isTtsEnabled,
                    onCheckedChange = { voiceManager.toggleTtsFeedback(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                        checkedTrackColor = MaterialTheme.colorScheme.primary,
                        uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        uncheckedTrackColor = MaterialTheme.colorScheme.tertiaryContainer,
                        uncheckedBorderColor = MaterialTheme.colorScheme.outline
                    ),
                    modifier = Modifier.testTag("settings_voice_tts_switch")
                )
            }

            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Example Commands",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "\"Play [Title]\" · \"Pause\" · \"Set point A\" · \"Show lyrics\"\n" +
                        "\"Show monthly wrap\" · \"Show yearly wrap\"\n" +
                        "\"Shuffle on and play favorites\" · \"Preset rock\"",
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 16.sp
                )
            }
        }

        // System
        SettingsSection(title = "SYSTEM") {
            Column {
                Text("Version", color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.Medium)
                Text(
                    "Pulse Audio v1.3.0",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp
                )
            }
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
            Column {
                Text("Engines", color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.Medium)
                Text(
                    "Media3 ExoPlayer · LRCLIB · Gemini API",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(100.dp))
    }

    if (showPresetsSheet) {
        EqualizerBottomSheet(
            playbackConnection = playbackConnection,
            onDismiss = { showPresetsSheet = false }
        )
    }

    if (showLibraryFilterSheet) {
        LibraryFilterBottomSheet(
            viewModel = viewModel,
            onDismiss = { showLibraryFilterSheet = false }
        )
    }
}

@Composable
private fun SummaryStatCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            letterSpacing = 0.8.sp
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun formatListeningSummaryDuration(ms: Long): String {
    val totalMinutes = (ms / 60_000L).coerceAtLeast(0L)
    val hours = totalMinutes / 60L
    val mins = totalMinutes % 60L
    return if (hours > 0L) "${hours}h ${mins}m" else "${mins}m"
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                content = content
            )
        }
    }
}

@Composable
private fun SettingsLinkRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.Medium)
            Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
        }
        Text(
            text = "Open",
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
