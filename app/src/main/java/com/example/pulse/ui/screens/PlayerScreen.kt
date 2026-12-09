package com.example.pulse.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.pulse.domain.model.Track
import com.example.pulse.playback.PlaybackConnection
import com.example.pulse.ui.components.DynamicBlurredBackdrop
import com.example.pulse.ui.components.EqualizerBottomSheet
import com.example.pulse.ui.components.QueueBottomSheet
import com.example.pulse.ui.share.ShareCardGenerator
import com.example.pulse.ui.viewmodels.MainViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun PlayerScreen(
    playbackConnection: PlaybackConnection,
    onCollapse: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MainViewModel? = null
) {
    BackHandler { onCollapse() }

    val track by playbackConnection.currentTrack.collectAsState()
    val isPlaying by playbackConnection.isPlaying.collectAsState()
    val position by playbackConnection.playbackPosition.collectAsState()
    val duration by playbackConnection.playbackDuration.collectAsState()
    val shuffleEnabled by playbackConnection.shuffleEnabled.collectAsState()
    val repeatMode by playbackConnection.repeatMode.collectAsState()
    val loopPointAMs by playbackConnection.loopPointAMs.collectAsState()
    val loopPointBMs by playbackConnection.loopPointBMs.collectAsState()
    val resumedFromMs by playbackConnection.resumedFromMs.collectAsState()

    if (track == null) return

    val currentSong = track!!
    val context = LocalContext.current

    var showLyricInputDialog by remember { mutableStateOf(false) }
    var fileLyricText by remember { mutableStateOf<String?>(null) }
    var showLyricsPanel by remember { mutableStateOf(false) }
    var showAbLoopBar by remember { mutableStateOf(false) }
    var showEqualizerSheet by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }

    val isDarkTheme = viewModel?.isDarkTheme?.collectAsState()?.value ?: true
    val playerScope = rememberCoroutineScope()
    var showFavoriteBurst by remember { mutableStateOf(false) }

    val lyricsToggleSignal = viewModel?.lyricsToggleSignal?.collectAsState()?.value ?: 0
    var lastHandledLyricsSignal by remember { mutableStateOf(lyricsToggleSignal) }
    LaunchedEffect(lyricsToggleSignal) {
        if (lyricsToggleSignal > lastHandledLyricsSignal) {
            lastHandledLyricsSignal = lyricsToggleSignal
            showLyricsPanel = !showLyricsPanel
        }
    }

    LaunchedEffect(showFavoriteBurst) {
        if (showFavoriteBurst) {
            delay(750L)
            showFavoriteBurst = false
        }
    }

    val lyricLines = remember(currentSong.id, currentSong.lyrics, duration) {
        if (!currentSong.lyrics.isNullOrBlank()) {
            parseLyrics(currentSong.lyrics, duration)
        } else {
            emptyList()
        }
    }

    val currentLyricIndex = remember(position, lyricLines) {
        if (lyricLines.isEmpty()) {
            0
        } else {
            val idx = lyricLines.indexOfLast { position >= it.timestampMs }
            if (idx == -1) 0 else idx
        }
    }

    fun launchLyricCardShare(startIndex: Int) {
        val quoteSlice = if (lyricLines.isNotEmpty()) {
            val safeStart = startIndex.coerceIn(0, lyricLines.lastIndex)
            lyricLines.subList(safeStart, (safeStart + 4).coerceAtMost(lyricLines.size)).map { it.text }
        } else {
            emptyList()
        }
        playerScope.launch {
            try {
                val chooser = withContext(Dispatchers.IO) {
                    val art = ShareCardGenerator.loadTrackArtworkBitmap(context, currentSong.albumArtUri)
                    val bmp = ShareCardGenerator.renderLyricCardBitmap(
                        track = currentSong,
                        lyricLines = quoteSlice,
                        isDarkTheme = isDarkTheme,
                        artworkBitmap = art
                    )
                    ShareCardGenerator.saveBitmapAndCreateShareIntent(
                        context = context,
                        bitmap = bmp,
                        filenamePrefix = "pulse_lyrics_${currentSong.id}",
                        shareSubject = "${currentSong.title} · ${currentSong.artist}"
                    )
                }
                context.startActivity(chooser)
            } catch (_: Exception) {
                Toast.makeText(context, "Unable to share lyric card", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let {
            try {
                context.contentResolver.openInputStream(it)?.use { inputStream ->
                    val content = inputStream.bufferedReader().use { reader -> reader.readText() }
                    fileLyricText = content
                }
            } catch (e: Exception) {
                Toast.makeText(context, "Failed to read file: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    var dragOffsetY by remember { mutableStateOf(0f) }
    val animatedOffsetY by animateFloatAsState(
        targetValue = dragOffsetY,
        animationSpec = if (dragOffsetY == 0f) spring(stiffness = Spring.StiffnessMediumLow) else snap(),
        label = "PlayerDragOffset"
    )

    val fgColor = MaterialTheme.colorScheme.onBackground
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant

    Box(
        modifier = modifier
            .fillMaxSize()
            .offset { IntOffset(0, animatedOffsetY.roundToInt()) }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragEnd = {
                        if (dragOffsetY > 300f) {
                            onCollapse()
                        }
                        dragOffsetY = 0f
                    },
                    onDragCancel = {
                        dragOffsetY = 0f
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        dragOffsetY = (dragOffsetY + dragAmount.y).coerceAtLeast(0f)
                    }
                )
            }
    ) {
        DynamicBlurredBackdrop(
            albumArtUri = currentSong.albumArtUri,
            isPlaying = isPlaying,
            trackTitle = currentSong.title,
            modifier = Modifier.fillMaxSize()
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .width(36.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(mutedColor.copy(alpha = 0.45f))
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onCollapse) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = "Minimize Player",
                            tint = fgColor,
                            modifier = Modifier.size(30.dp)
                        )
                    }

                    Text(
                        text = if (showLyricsPanel) "LYRICS" else "NOW PLAYING",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = mutedColor,
                        letterSpacing = 1.6.sp
                    )

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { showQueueSheet = true },
                            modifier = Modifier.testTag("player_queue_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                                contentDescription = "Playing Queue",
                                tint = fgColor,
                                modifier = Modifier.size(21.dp)
                            )
                        }

                        IconButton(
                            onClick = { showEqualizerSheet = true },
                            modifier = Modifier.testTag("open_equalizer_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.GraphicEq,
                                contentDescription = "Sound Presets",
                                tint = fgColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        if (showLyricsPanel && lyricLines.isNotEmpty()) {
                            IconButton(
                                onClick = { launchLyricCardShare(currentLyricIndex) },
                                modifier = Modifier.testTag("share_lyric_card_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Share,
                                    contentDescription = "Share Lyric Card",
                                    tint = fgColor,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                        if (showLyricsPanel && viewModel != null) {
                            IconButton(onClick = { showLyricInputDialog = true }) {
                                Icon(
                                    imageVector = Icons.Default.Edit,
                                    contentDescription = "Edit Lyrics",
                                    tint = fgColor.copy(alpha = 0.85f),
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                        IconButton(onClick = { showLyricsPanel = !showLyricsPanel }) {
                            Icon(
                                imageVector = Icons.Default.Lyrics,
                                contentDescription = "Toggle Lyrics",
                                tint = if (showLyricsPanel) fgColor else mutedColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                if (!showLyricsPanel) {
                    var artworkDragX by remember(currentSong.id) { mutableStateOf(0f) }
                    val animatedArtworkX by animateFloatAsState(
                        targetValue = artworkDragX,
                        animationSpec = if (artworkDragX == 0f) spring(stiffness = Spring.StiffnessMediumLow) else snap(),
                        label = "ArtworkSwipeX"
                    )

                    Box(
                        modifier = Modifier
                            .size(304.dp)
                            .offset { IntOffset(animatedArtworkX.roundToInt(), 0) }
                            .pointerInput(currentSong.id) {
                                detectHorizontalDragGestures(
                                    onDragEnd = {
                                        when {
                                            artworkDragX < -110f -> playbackConnection.skipToNext()
                                            artworkDragX > 110f -> playbackConnection.skipToPrevious()
                                        }
                                        artworkDragX = 0f
                                    },
                                    onDragCancel = { artworkDragX = 0f },
                                    onHorizontalDrag = { change, dragAmount ->
                                        change.consume()
                                        artworkDragX = (artworkDragX + dragAmount).coerceIn(-180f, 180f)
                                    }
                                )
                            }
                            .pointerInput(currentSong.id, currentSong.isFavorite) {
                                detectTapGestures(
                                    onDoubleTap = {
                                        viewModel?.toggleFavorite(currentSong)
                                        showFavoriteBurst = true
                                    }
                                )
                            }
                            .testTag("player_artwork_gesture_container"),
                        contentAlignment = Alignment.Center
                    ) {
                        AsyncImage(
                            model = currentSong.albumArtUri,
                            contentDescription = "Album Cover",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .shadow(16.dp, RoundedCornerShape(22.dp))
                                .clip(RoundedCornerShape(22.dp))
                                .border(0.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(22.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                        )

                        androidx.compose.animation.AnimatedVisibility(
                            visible = showFavoriteBurst,
                            enter = androidx.compose.animation.scaleIn() + androidx.compose.animation.fadeIn(),
                            exit = androidx.compose.animation.scaleOut() + androidx.compose.animation.fadeOut()
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.92f),
                                modifier = Modifier.size(64.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Favorite,
                                        contentDescription = "Favorite Toggled",
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                            }
                        }
                    }
                } else {
                    SyncedLyricsPanel(
                        lyricLines = lyricLines,
                        activeIndex = currentLyricIndex,
                        onSeekTo = { timestamp -> playbackConnection.seekTo(timestamp) },
                        onImportClick = { showLyricInputDialog = true },
                        onFetchOnlineClick = { viewModel?.fetchLyricsForTrack(currentSong) },
                        onShareLine = { idx -> launchLyricCardShare(idx) },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = currentSong.title,
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 22.sp,
                                color = fgColor
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = currentSong.artist,
                            style = MaterialTheme.typography.titleMedium.copy(
                                color = mutedColor,
                                fontWeight = FontWeight.Medium
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val isAbActive = showAbLoopBar || loopPointAMs != null || loopPointBMs != null
                        Surface(
                            shape = CircleShape,
                            color = if (isAbActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier
                                .clickable { showAbLoopBar = !isAbActive }
                                .testTag("ab_loop_toggle_pill")
                        ) {
                            Text(
                                text = "A–B",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.5.sp,
                                color = if (isAbActive) MaterialTheme.colorScheme.onPrimary else fgColor,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                            )
                        }

                        Surface(
                            shape = CircleShape,
                            color = if (showLyricsPanel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier
                                .clickable { showLyricsPanel = !showLyricsPanel }
                                .testTag("lyrics_toggle_pill")
                        ) {
                            Text(
                                text = if (showLyricsPanel) "Artwork" else "Lyrics",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.5.sp,
                                color = if (showLyricsPanel) MaterialTheme.colorScheme.onPrimary else fgColor,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                            )
                        }

                        if (viewModel != null) {
                            IconButton(
                                onClick = { viewModel.openTrackMenu(currentSong) },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("player_more_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.MoreHoriz,
                                    contentDescription = "Track Options",
                                    tint = fgColor,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }

                val resumePosition = resumedFromMs
                if (resumePosition != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .clickable { playbackConnection.restartCurrentTrack() }
                            .testTag("resume_restart_pill")
                    ) {
                        Text(
                            text = "Resumed ${formatTime(resumePosition)} · Restart",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = fgColor,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }

                if (showAbLoopBar || loopPointAMs != null || loopPointBMs != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ab_loop_controls_row"),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val aSelected = loopPointAMs != null
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (aSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { playbackConnection.setLoopPointA() }
                                .testTag("ab_loop_set_a_button")
                        ) {
                            Text(
                                text = loopPointAMs?.let { "A ${formatTime(it)}" } ?: "Set A",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                                color = if (aSelected) MaterialTheme.colorScheme.onPrimary else fgColor,
                                modifier = Modifier.padding(vertical = 10.dp)
                            )
                        }

                        val bSelected = loopPointBMs != null
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (bSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { playbackConnection.setLoopPointB() }
                                .testTag("ab_loop_set_b_button")
                        ) {
                            Text(
                                text = loopPointBMs?.let { "B ${formatTime(it)}" } ?: "Set B",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                                color = if (bSelected) MaterialTheme.colorScheme.onPrimary else fgColor,
                                modifier = Modifier.padding(vertical = 10.dp)
                            )
                        }

                        if (aSelected || bSelected) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.background,
                                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier
                                    .clickable {
                                        playbackConnection.clearAbLoop()
                                        showAbLoopBar = false
                                    }
                                    .testTag("ab_loop_clear_button")
                            ) {
                                Text(
                                    text = "Clear",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = mutedColor,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }
                }
            }

            Column(modifier = Modifier.fillMaxWidth()) {
                val dragProgress = remember { mutableStateOf<Float?>(null) }
                val currentPositionRatio = if (duration > 0) position.toFloat() / duration else 0f
                val sliderValue = dragProgress.value ?: currentPositionRatio

                Slider(
                    value = sliderValue.coerceIn(0f, 1f),
                    onValueChange = { ratio -> dragProgress.value = ratio },
                    onValueChangeFinished = {
                        val newPos = (sliderValue * duration).toLong()
                        playbackConnection.seekTo(newPos)
                        dragProgress.value = null
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                        inactiveTrackColor = MaterialTheme.colorScheme.outline
                    ),
                    modifier = Modifier.testTag("track_seekbar")
                )

                val pointA = loopPointAMs
                val pointB = loopPointBMs
                if (duration > 0L && pointA != null) {
                    val startRatio = (pointA.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
                    val endRatio = ((pointB ?: pointA).toFloat() / duration.toFloat()).coerceIn(startRatio, 1f)
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                            .height(4.dp)
                    ) {
                        val barWidth = maxWidth
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp)
                                .align(Alignment.CenterStart)
                                .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.35f), CircleShape)
                        )
                        val spanFraction = (endRatio - startRatio).coerceAtLeast(0.015f)
                        Box(
                            modifier = Modifier
                                .offset(x = barWidth * startRatio)
                                .width(barWidth * spanFraction)
                                .height(4.dp)
                                .background(MaterialTheme.colorScheme.primary, CircleShape)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = formatTime(if (dragProgress.value != null) (sliderValue * duration).toLong() else position),
                        style = MaterialTheme.typography.bodySmall.copy(color = mutedColor)
                    )
                    Text(
                        text = formatTime(duration),
                        style = MaterialTheme.typography.bodySmall.copy(color = mutedColor)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 18.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { playbackConnection.toggleShuffle() }) {
                    Icon(
                        imageVector = Icons.Default.Shuffle,
                        contentDescription = "Shuffle",
                        tint = if (shuffleEnabled) fgColor else mutedColor.copy(alpha = 0.55f),
                        modifier = Modifier.size(22.dp)
                    )
                }

                IconButton(onClick = { playbackConnection.skipToPrevious() }) {
                    Icon(
                        Icons.Default.SkipPrevious,
                        contentDescription = "Previous Song",
                        tint = fgColor,
                        modifier = Modifier.size(34.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(70.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary, CircleShape)
                        .clickable { if (isPlaying) playbackConnection.pause() else playbackConnection.play() }
                        .testTag("play_pause_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = "Play or Pause",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(34.dp)
                    )
                }

                IconButton(onClick = { playbackConnection.skipToNext() }) {
                    Icon(
                        Icons.Default.SkipNext,
                        contentDescription = "Next Song",
                        tint = fgColor,
                        modifier = Modifier.size(34.dp)
                    )
                }

                val repeatIconColor = if (repeatMode != androidx.media3.common.Player.REPEAT_MODE_OFF) {
                    fgColor
                } else {
                    mutedColor.copy(alpha = 0.55f)
                }
                IconButton(onClick = { playbackConnection.cycleRepeatMode() }) {
                    Icon(
                        imageVector = if (repeatMode == androidx.media3.common.Player.REPEAT_MODE_ONE) {
                            Icons.Default.RepeatOne
                        } else {
                            Icons.Default.Repeat
                        },
                        contentDescription = "Repeat",
                        tint = repeatIconColor,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
        }
    }

    if (showLyricInputDialog && viewModel != null) {
        var lyricInputText by remember { mutableStateOf(currentSong.lyrics ?: "") }

        LaunchedEffect(fileLyricText) {
            fileLyricText?.let {
                lyricInputText = it
                fileLyricText = null
            }
        }

        AlertDialog(
            onDismissRequest = { showLyricInputDialog = false },
            title = {
                Text(
                    text = "Import Lyrics",
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "LRC Timed or Raw Text:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = {
                                filePickerLauncher.launch(arrayOf("*/*"))
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onBackground),
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Text("Open File", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    OutlinedTextField(
                        value = lyricInputText,
                        onValueChange = { lyricInputText = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(200.dp),
                        placeholder = {
                            Text(
                                "[00:10.50] Dancing in the skyline...",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = MaterialTheme.colorScheme.onBackground,
                            unfocusedTextColor = MaterialTheme.colorScheme.onBackground,
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                            focusedContainerColor = MaterialTheme.colorScheme.background,
                            unfocusedContainerColor = MaterialTheme.colorScheme.background
                        ),
                        maxLines = 200
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TextButton(
                            onClick = {
                                lyricInputText = """
                                    [00:02.00] Echoes through the quiet lights
                                    [00:08.50] Driving through the endless nights
                                    [00:15.00] Pulse is beating with the sound
                                    [00:22.00] Lost until the beat is found
                                    [00:30.00] Monochrome horizon in our eyes
                                    [00:38.00] Floating above the starry skies
                                    [00:46.00] Feel the vibration in your soul
                                    [00:54.00] Music is taking full control
                                """.trimIndent()
                            },
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                        ) {
                            Text("Insert Sample LRC", fontSize = 11.sp, color = MaterialTheme.colorScheme.onBackground)
                        }

                        if (lyricInputText.isNotEmpty()) {
                            TextButton(
                                onClick = { lyricInputText = "" },
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                            ) {
                                Text("Clear", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val cleaned = lyricInputText.trim()
                        viewModel.updateTrackLyrics(currentSong.id, cleaned.ifEmpty { null })
                        showLyricsPanel = true
                        showLyricInputDialog = false
                        Toast.makeText(context, "Lyrics imported and synchronized", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text("Save & Sync", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLyricInputDialog = false }) {
                    Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            textContentColor = MaterialTheme.colorScheme.onBackground
        )
    }

    if (showEqualizerSheet) {
        EqualizerBottomSheet(
            playbackConnection = playbackConnection,
            onDismiss = { showEqualizerSheet = false }
        )
    }

    if (showQueueSheet) {
        QueueBottomSheet(
            playbackConnection = playbackConnection,
            onDismiss = { showQueueSheet = false }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SyncedLyricsPanel(
    lyricLines: List<LyricLine>,
    activeIndex: Int,
    onSeekTo: (Long) -> Unit,
    onImportClick: () -> Unit,
    onFetchOnlineClick: (() -> Unit)? = null,
    onShareLine: ((Int) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val fgColor = MaterialTheme.colorScheme.onBackground
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant

    if (lyricLines.isEmpty()) {
        Box(
            modifier = modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.padding(24.dp)
            ) {
                Text(
                    text = "No lyrics available for this track",
                    color = mutedColor,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(16.dp))

                if (onFetchOnlineClick != null) {
                    Button(
                        onClick = onFetchOnlineClick,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("fetch_online_lyrics_button")
                    ) {
                        Text("Fetch Online Lyrics (LRCLIB)", fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }

                OutlinedButton(
                    onClick = onImportClick,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = fgColor),
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Import Lyrics (.lrc / .txt)")
                }
            }
        }
        return
    }

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    var isDragging by remember { mutableStateOf(false) }
    var isUserInteracting by remember { mutableStateOf(false) }

    LaunchedEffect(listState.interactionSource) {
        listState.interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is DragInteraction.Start -> {
                    isDragging = true
                    isUserInteracting = true
                }
                is DragInteraction.Stop, is DragInteraction.Cancel -> {
                    isDragging = false
                }
            }
        }
    }

    LaunchedEffect(isDragging, isUserInteracting) {
        if (!isDragging && isUserInteracting) {
            delay(3000L)
            isUserInteracting = false
        }
    }

    suspend fun scrollToCenter(index: Int) {
        if (index !in lyricLines.indices) return
        val layoutInfo = listState.layoutInfo
        val visibleItem = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
        val itemHeightPx = visibleItem?.size ?: with(density) { 52.dp.toPx().roundToInt() }
        val viewportCenterOffset = if (layoutInfo.viewportEndOffset > layoutInfo.viewportStartOffset) {
            (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
        } else {
            0
        }
        val scrollOffset = (itemHeightPx / 2) - viewportCenterOffset
        listState.animateScrollToItem(
            index = index,
            scrollOffset = scrollOffset
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithContent {
                drawContent()
                drawRect(
                    brush = Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.14f to Color.Black,
                        0.86f to Color.Black,
                        1.0f to Color.Transparent
                    ),
                    blendMode = BlendMode.DstIn
                )
            }
    ) {
        val halfViewportDp = maxHeight / 2

        LaunchedEffect(activeIndex, isUserInteracting, lyricLines) {
            if (!isUserInteracting && lyricLines.isNotEmpty() && activeIndex in lyricLines.indices) {
                scrollToCenter(activeIndex)
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("synced_lyrics_list"),
            contentPadding = PaddingValues(
                top = halfViewportDp,
                bottom = halfViewportDp
            ),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            itemsIndexed(lyricLines) { index, line ->
                val isActive = index == activeIndex
                val distance = abs(index - activeIndex)

                val targetScale = when {
                    isActive -> 1.05f
                    distance == 1 -> 0.96f
                    distance == 2 -> 0.92f
                    else -> 0.86f
                }

                val targetAlpha = when {
                    isActive -> 1.0f
                    distance == 1 -> 0.65f
                    distance == 2 -> 0.35f
                    else -> 0.16f
                }

                val scale by animateFloatAsState(
                    targetValue = targetScale,
                    animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
                    label = "LyricScale"
                )

                val alpha by animateFloatAsState(
                    targetValue = targetAlpha,
                    animationSpec = tween(durationMillis = 300),
                    label = "LyricAlpha"
                )

                val textColor by animateColorAsState(
                    targetValue = if (isActive) fgColor else fgColor.copy(alpha = 0.85f),
                    animationSpec = tween(durationMillis = 250),
                    label = "LyricColor"
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            this.alpha = alpha
                        }
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (isActive) fgColor.copy(alpha = 0.08f)
                            else Color.Transparent
                        )
                        .combinedClickable(
                            onClick = {
                                onSeekTo(line.timestampMs)
                                isUserInteracting = false
                                scope.launch {
                                    scrollToCenter(index)
                                }
                            },
                            onLongClick = {
                                onShareLine?.invoke(index)
                            }
                        )
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                        .testTag("lyric_line_$index"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = line.text,
                        fontSize = if (isActive) 22.sp else 18.sp,
                        lineHeight = if (isActive) 30.sp else 26.sp,
                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                        color = textColor,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        if (isUserInteracting && lyricLines.isNotEmpty() && activeIndex in lyricLines.indices) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 16.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shadowElevation = 4.dp,
                    modifier = Modifier
                        .clickable {
                            isUserInteracting = false
                            scope.launch {
                                scrollToCenter(activeIndex)
                            }
                        }
                        .testTag("sync_lyrics_button")
                ) {
                    Text(
                        text = "Sync with music",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }
}

data class LyricLine(val timestampMs: Long, val text: String)

fun formatTime(milliseconds: Long): String {
    val totalSeconds = (milliseconds / 1000).coerceAtLeast(0)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format("%02d:%02d", minutes, seconds)
}

fun parseLyrics(lyricsText: String, songDurationMs: Long = 0L): List<LyricLine> {
    if (lyricsText.isBlank()) return emptyList()
    val lines = lyricsText.split("\n", "\r")
    val result = mutableListOf<LyricLine>()

    val timestampPattern = """\[(\d+):(\d+)(?:[.:](\d+))?\]""".toRegex()
    val offsetPattern = """^\[offset:\s*([+-]?\d+)\s*\]$""".toRegex(RegexOption.IGNORE_CASE)
    val metadataHeaderPattern = """^\[(ti|ar|al|by|offset|re|ve|length):.*\]$""".toRegex(RegexOption.IGNORE_CASE)

    var offsetMs = 0L
    val unTimedLines = mutableListOf<String>()

    for (rawLine in lines) {
        val trimmed = rawLine.trim()
        if (trimmed.isEmpty()) continue

        val offsetMatch = offsetPattern.find(trimmed)
        if (offsetMatch != null) {
            offsetMs = offsetMatch.groupValues[1].toLongOrNull() ?: 0L
            continue
        }
        if (metadataHeaderPattern.matches(trimmed)) continue

        val matches = timestampPattern.findAll(trimmed).toList()
        if (matches.isNotEmpty()) {
            val text = trimmed.replace(timestampPattern, "").trim()
            for (match in matches) {
                val minutes = match.groupValues[1].toLongOrNull() ?: 0L
                val seconds = match.groupValues[2].toLongOrNull() ?: 0L
                val fractionStr = match.groupValues[3]
                val fractionMs = when (fractionStr.length) {
                    0 -> 0L
                    1 -> (fractionStr.toLongOrNull() ?: 0L) * 100L
                    2 -> (fractionStr.toLongOrNull() ?: 0L) * 10L
                    3 -> fractionStr.toLongOrNull() ?: 0L
                    else -> fractionStr.take(3).toLongOrNull() ?: 0L
                }
                val rawMs = (minutes * 60L + seconds) * 1000L + fractionMs
                val adjustedMs = (rawMs - offsetMs).coerceAtLeast(0L)
                result.add(LyricLine(adjustedMs, text.ifEmpty { "···" }))
            }
        } else {
            unTimedLines.add(trimmed)
        }
    }

    if (result.isNotEmpty()) {
        return result.sortedBy { it.timestampMs }
    }

    if (unTimedLines.isNotEmpty()) {
        val effectiveDurationMs = if (songDurationMs > 10_000L) {
            songDurationMs
        } else {
            unTimedLines.size * 4_000L
        }
        val introOffsetMs = (effectiveDurationMs * 0.04f).toLong().coerceAtMost(8_000L)
        val outroBufferMs = (effectiveDurationMs * 0.06f).toLong().coerceAtMost(10_000L)
        val singableWindowMs = (effectiveDurationMs - introOffsetMs - outroBufferMs)
            .coerceAtLeast(unTimedLines.size * 1_000L)

        val weights = unTimedLines.map { line -> (line.length.coerceIn(10, 75) + 18).toDouble() }
        val totalWeight = weights.sum().coerceAtLeast(1.0)

        var elapsed = introOffsetMs.toDouble()
        return unTimedLines.mapIndexed { idx, text ->
            val ts = elapsed.toLong()
            elapsed += (weights[idx] / totalWeight) * singableWindowMs
            LyricLine(ts, text)
        }
    }

    return emptyList()
}
