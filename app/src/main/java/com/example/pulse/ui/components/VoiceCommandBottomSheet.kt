package com.example.pulse.ui.components

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.pulse.ui.viewmodels.MainViewModel
import com.example.pulse.voice.VoiceCommand
import com.example.pulse.voice.VoiceState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceCommandBottomSheet(
    viewModel: MainViewModel,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val voiceManager = viewModel.voiceCommandManager
    val voiceState by voiceManager.voiceState.collectAsState()
    val isTtsEnabled by voiceManager.isTtsEnabled.collectAsState()
    val commandHistory by voiceManager.commandHistory.collectAsState()

    var manualTextInput by remember { mutableStateOf("") }
    var selectedCategoryIndex by remember { mutableIntStateOf(0) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            voiceManager.startListening()
        }
    }

    LaunchedEffect(Unit) {
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (hasPermission) {
            voiceManager.startListening()
        } else {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val fgColor = MaterialTheme.colorScheme.onBackground
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant

    ModalBottomSheet(
        onDismissRequest = {
            voiceManager.cancelListening()
            onDismiss()
        },
        containerColor = MaterialTheme.colorScheme.background,
        dragHandle = {
            BottomSheetDefaults.DragHandle(color = MaterialTheme.colorScheme.outline)
        },
        modifier = modifier.testTag("voice_command_bottom_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Voice Commands",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = fgColor
                    )
                    Text(
                        text = "Hands-free library search and playback control",
                        fontSize = 12.sp,
                        color = mutedColor
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { voiceManager.toggleTtsFeedback(!isTtsEnabled) },
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("voice_tts_toggle_button")
                    ) {
                        Icon(
                            imageVector = if (isTtsEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                            contentDescription = if (isTtsEnabled) "Mute Voice Feedback" else "Enable Voice Feedback",
                            tint = if (isTtsEnabled) fgColor else mutedColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    IconButton(
                        onClick = {
                            voiceManager.cancelListening()
                            onDismiss()
                        },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = mutedColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            val infiniteTransition = rememberInfiniteTransition(label = "PulseOrb")
            val pulseScale by infiniteTransition.animateFloat(
                initialValue = 1.0f,
                targetValue = 1.15f,
                animationSpec = infiniteRepeatable(
                    animation = tween(900, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "OrbPulse"
            )

            val rms = when (val state = voiceState) {
                is VoiceState.Listening -> state.rmsDb
                else -> 0f
            }

            val dynamicScale = (1.0f + (rms / 35f)).coerceIn(1.0f, 1.4f)
            val isListening = voiceState is VoiceState.Listening

            Box(
                modifier = Modifier.size(124.dp),
                contentAlignment = Alignment.Center
            ) {
                if (isListening) {
                    Box(
                        modifier = Modifier
                            .size(116.dp)
                            .scale(dynamicScale * pulseScale)
                            .background(
                                Brush.radialGradient(
                                    listOf(
                                        fgColor.copy(alpha = 0.22f),
                                        Color.Transparent
                                    )
                                ),
                                shape = CircleShape
                            )
                    )
                }

                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                        .clickable {
                            if (isListening) {
                                voiceManager.finishListening()
                            } else {
                                val hasPermission = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (hasPermission) {
                                    voiceManager.startListening()
                                } else {
                                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            }
                        }
                        .testTag("voice_mic_trigger_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isListening) Icons.Default.GraphicEq else Icons.Default.Mic,
                        contentDescription = if (isListening) "Finish listening" else "Tap to Speak",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(34.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            when (val state = voiceState) {
                is VoiceState.Idle -> {
                    Text(
                        text = "Tap the microphone to speak",
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = fgColor
                    )
                    Text(
                        text = "Try \"Play Blinding Lights\" or \"Sleep in 20 minutes\"",
                        fontSize = 12.sp,
                        color = mutedColor,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                is VoiceState.Listening -> {
                    Text(
                        text = if (state.isSpeechDetected) "Hearing you..." else "Listening...",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = fgColor
                    )
                    Text(
                        text = "Speak clearly · Tap mic when done",
                        fontSize = 11.5.sp,
                        color = mutedColor,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                    if (state.partialText.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier
                                .padding(top = 8.dp)
                                .fillMaxWidth(0.9f)
                        ) {
                            Text(
                                text = "“${state.partialText}”",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = fgColor,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                    }
                }

                is VoiceState.Processing -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 4.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = fgColor,
                            strokeWidth = 2.dp
                        )
                        Text(
                            text = if (state.spokenText.isNotBlank()) "Executing: “${state.spokenText}”" else "Processing speech...",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = fgColor
                        )
                    }
                }

                is VoiceState.Success -> {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(
                            0.5.dp,
                            if (state.command !is VoiceCommand.Unknown) MaterialTheme.colorScheme.primary.copy(alpha = 0.4f) else MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "“${state.spokenText}”",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = fgColor,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.background,
                                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
                                    modifier = Modifier
                                        .clickable { manualTextInput = state.spokenText }
                                        .testTag("voice_edit_heard_button")
                                ) {
                                    Text(
                                        text = "Edit",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = fgColor,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            Text(
                                text = state.responseText,
                                fontSize = 13.5.sp,
                                color = mutedColor
                            )

                            if (state.alternatives.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = "Other heard interpretations",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = mutedColor
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    items(state.alternatives) { alt ->
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.background,
                                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
                                            modifier = Modifier
                                                .clickable { voiceManager.executeVoiceCommand(alt) }
                                                .testTag("voice_alternative_chip")
                                        ) {
                                            Text(
                                                text = alt,
                                                fontSize = 11.5.sp,
                                                color = fgColor,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            if (state.matchedTrack != null) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.background, RoundedCornerShape(10.dp))
                                        .border(0.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
                                        .padding(8.dp)
                                ) {
                                    AsyncImage(
                                        model = state.matchedTrack.albumArtUri,
                                        contentDescription = "Track Artwork",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = state.matchedTrack.title,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = fgColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${state.matchedTrack.artist} • ${state.matchedTrack.album}",
                                            fontSize = 11.sp,
                                            color = mutedColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                is VoiceState.Error -> {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ErrorOutline,
                                    contentDescription = "Error",
                                    tint = fgColor,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = state.message,
                                    fontSize = 12.5.sp,
                                    color = fgColor,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.clickable { voiceManager.startListening() }
                                ) {
                                    Text(
                                        text = "Try Again",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                                if (state.lastPartialText.isNotBlank()) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.background,
                                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
                                        modifier = Modifier.clickable { manualTextInput = state.lastPartialText }
                                    ) {
                                        Text(
                                            text = "Edit “${state.lastPartialText}”",
                                            fontSize = 11.5.sp,
                                            color = fgColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            val categories = listOf("Play & Search", "Playback", "Modes & Queue", "Equalizer", "Library")

            ScrollableTabRow(
                selectedTabIndex = selectedCategoryIndex,
                containerColor = Color.Transparent,
                contentColor = fgColor,
                edgePadding = 0.dp,
                divider = {},
                modifier = Modifier.fillMaxWidth()
            ) {
                categories.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedCategoryIndex == index,
                        onClick = { selectedCategoryIndex = index },
                        text = {
                            Text(
                                text = title,
                                fontSize = 12.sp,
                                fontWeight = if (selectedCategoryIndex == index) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selectedCategoryIndex == index) fgColor else mutedColor
                            )
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            val suggestionPrompts = when (selectedCategoryIndex) {
                0 -> listOf(
                    "Play Blinding Lights",
                    "Play songs by The Weeknd",
                    "Play favorites",
                    "Play most played",
                    "Play random song",
                    "Search jazz"
                )
                1 -> listOf(
                    "Pause",
                    "Resume playback",
                    "Next track",
                    "Previous track",
                    "Fast forward 30 seconds",
                    "Rewind 15 seconds"
                )
                2 -> listOf(
                    "Shuffle on and play favorites",
                    "Turn on shuffle",
                    "Repeat one",
                    "Set point A",
                    "Set point B",
                    "Clear loop"
                )
                3 -> listOf(
                    "Max bass boost",
                    "Preset rock",
                    "Preset electronic",
                    "Preset flat",
                    "Enable equalizer",
                    "Disable equalizer"
                )
                else -> listOf(
                    "Show monthly wrap",
                    "Show yearly wrap",
                    "Add to favorites",
                    "What song is this?",
                    "Sleep in 20 minutes",
                    "Cancel sleep timer"
                )
            }

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(suggestionPrompts) { prompt ->
                    SuggestionChip(
                        onClick = {
                            voiceManager.executeVoiceCommand(prompt)
                        },
                        label = {
                            Text(
                                text = prompt,
                                fontSize = 12.sp,
                                color = fgColor
                            )
                        },
                        colors = SuggestionChipDefaults.suggestionChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        ),
                        border = SuggestionChipDefaults.suggestionChipBorder(
                            enabled = true,
                            borderColor = MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier.testTag("voice_suggestion_chip_$prompt")
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(16.dp))
                    .border(0.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextField(
                    value = manualTextInput,
                    onValueChange = { manualTextInput = it },
                    placeholder = {
                        Text("Or type a command...", fontSize = 13.sp, color = mutedColor)
                    },
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        disabledContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        focusedTextColor = fgColor,
                        unfocusedTextColor = fgColor
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("voice_manual_text_field"),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (manualTextInput.isNotBlank()) {
                                voiceManager.executeVoiceCommand(manualTextInput)
                                manualTextInput = ""
                            }
                        }
                    ),
                    singleLine = true
                )

                if (manualTextInput.isNotBlank()) {
                    IconButton(
                        onClick = {
                            voiceManager.executeVoiceCommand(manualTextInput)
                            manualTextInput = ""
                        },
                        modifier = Modifier
                            .size(36.dp)
                            .background(MaterialTheme.colorScheme.primary, CircleShape)
                            .testTag("voice_manual_send_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Send Command",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            if (commandHistory.isNotEmpty()) {
                Spacer(modifier = Modifier.height(16.dp))
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.Start
                ) {
                    Text(
                        text = "Recent Commands (${commandHistory.size})",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = mutedColor,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                    commandHistory.take(3).forEach { result ->
                        Text(
                            text = "• “${result.spokenText}” → ${result.feedbackMessage}",
                            fontSize = 11.5.sp,
                            color = if (result.isSuccess) fgColor.copy(alpha = 0.85f) else mutedColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(vertical = 3.dp)
                        )
                    }
                }
            }
        }
    }
}
