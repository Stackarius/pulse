package com.example.pulse.ui.components

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.pulse.domain.model.Track
import com.example.pulse.ui.screens.formatTime
import com.example.pulse.ui.viewmodels.MainViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackActionsBottomSheet(
    track: Track,
    viewModel: MainViewModel,
    onDismiss: () -> Unit,
    onAfterNavigate: (() -> Unit)? = null
) {
    val playlists by viewModel.playlists.collectAsState()
    val favorites by viewModel.favoriteTracks.collectAsState()
    val isFav = favorites.any { it.id == track.id } || track.isFavorite

    var showPlaylistPicker by remember { mutableStateOf(false) }
    var showEditDialog by remember { mutableStateOf(false) }
    var showDetailsDialog by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background,
        dragHandle = {
            BottomSheetDefaults.DragHandle(color = MaterialTheme.colorScheme.outline)
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Track Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AsyncImage(
                    model = track.albumArtUri,
                    contentDescription = track.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .border(0.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${track.artist} · ${track.album}",
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Playback & Queue Group
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    TrackActionRow(
                        icon = Icons.Default.SkipNext,
                        label = "Play Next",
                        testTag = "track_action_play_next",
                        onClick = {
                            viewModel.playbackConnection.playNext(track)
                            viewModel.notifyMessage("'${track.title}' will play next.")
                            onDismiss()
                        }
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(horizontal = 16.dp))
                    TrackActionRow(
                        icon = Icons.AutoMirrored.Filled.QueueMusic,
                        label = "Add to Queue",
                        testTag = "track_action_add_queue",
                        onClick = {
                            viewModel.playbackConnection.addToQueue(track)
                            viewModel.notifyMessage("Added '${track.title}' to queue.")
                            onDismiss()
                        }
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(horizontal = 16.dp))
                    TrackActionRow(
                        icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                        label = "Add to Playlist",
                        testTag = "track_action_add_playlist",
                        onClick = { showPlaylistPicker = true }
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(horizontal = 16.dp))
                    TrackActionRow(
                        icon = if (isFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        label = if (isFav) "Remove from Favorites" else "Add to Favorites",
                        testTag = "track_action_favorite",
                        onClick = {
                            viewModel.toggleFavorite(track)
                            onDismiss()
                        }
                    )
                }
            }

            // Library Navigation & Metadata Group
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    TrackActionRow(
                        icon = Icons.Default.Album,
                        label = "Go to Album",
                        testTag = "track_action_go_album",
                        onClick = {
                            onDismiss()
                            onAfterNavigate?.invoke()
                            viewModel.openLibraryAlbum(track.album)
                        }
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(horizontal = 16.dp))
                    TrackActionRow(
                        icon = Icons.Default.Person,
                        label = "Go to Artist",
                        testTag = "track_action_go_artist",
                        onClick = {
                            onDismiss()
                            onAfterNavigate?.invoke()
                            viewModel.openLibraryArtist(track.artist)
                        }
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(horizontal = 16.dp))
                    TrackActionRow(
                        icon = Icons.Default.Edit,
                        label = "Edit Track Info",
                        testTag = "track_action_edit_info",
                        onClick = { showEditDialog = true }
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(horizontal = 16.dp))
                    TrackActionRow(
                        icon = Icons.Default.Info,
                        label = "Track Details",
                        testTag = "track_action_details",
                        onClick = { showDetailsDialog = true }
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }

    if (showPlaylistPicker) {
        AlertDialog(
            onDismissRequest = { showPlaylistPicker = false },
            title = { Text("Add to Playlist", color = MaterialTheme.colorScheme.onBackground) },
            text = {
                if (playlists.isEmpty()) {
                    Text(
                        "No playlists yet. Create one in Playlists first.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 260.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(playlists) { playlist ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.background),
                                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        viewModel.addTrackToPlaylist(playlist.id, track.id)
                                        showPlaylistPicker = false
                                        onDismiss()
                                    }
                            ) {
                                Text(
                                    text = playlist.name,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPlaylistPicker = false }) {
                    Text("Close", color = MaterialTheme.colorScheme.onBackground)
                }
            },
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    }

    if (showEditDialog) {
        val context = LocalContext.current
        var editTitle by remember(track.id) { mutableStateOf(track.title) }
        var editArtist by remember(track.id) { mutableStateOf(track.artist) }
        var editAlbum by remember(track.id) { mutableStateOf(track.album) }
        var editArtUri by remember(track.id) { mutableStateOf(track.albumArtUri) }

        val pickCoverLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.PickVisualMedia()
        ) { uri ->
            uri?.let {
                try {
                    context.contentResolver.takePersistableUriPermission(
                        it,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: SecurityException) {
                } catch (_: UnsupportedOperationException) {
                }
                editArtUri = it.toString()
            }
        }

        val defaultMediaStoreArt = remember(track.id, track.path) {
            if (!track.path.startsWith("http", ignoreCase = true) && track.id > 0L) {
                "content://media/external/audio/media/${track.id}/albumart"
            } else {
                null
            }
        }

        AlertDialog(
            onDismissRequest = { showEditDialog = false },
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Edit Track Info",
                        color = MaterialTheme.colorScheme.onBackground,
                        fontWeight = FontWeight.Bold
                    )
                    OutlinedButton(
                        onClick = {
                            val cleaned = TrackTagCleaner.clean(editTitle, editArtist, editAlbum)
                            editTitle = cleaned.title
                            editArtist = cleaned.artist
                            editAlbum = cleaned.album
                        },
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier
                            .heightIn(min = 36.dp)
                            .testTag("metadata_editor_autoclean_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoFixHigh,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "Auto-Clean",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                }
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(76.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.background)
                                .border(0.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (editArtUri != null) {
                                AsyncImage(
                                    model = editArtUri,
                                    contentDescription = "Track Cover Art Preview",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.matchParentSize()
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.MusicNote,
                                    contentDescription = "Default Cover",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    pickCoverLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 42.dp)
                                    .testTag("metadata_editor_pick_art_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Image,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Choose Cover",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                            }

                            TextButton(
                                onClick = {
                                    editArtUri = if (editArtUri != defaultMediaStoreArt) {
                                        defaultMediaStoreArt
                                    } else {
                                        null
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier.testTag("metadata_editor_reset_art_button")
                            ) {
                                Text(
                                    text = if (editArtUri != defaultMediaStoreArt && defaultMediaStoreArt != null) {
                                        "Reset Art"
                                    } else {
                                        "Clear Art"
                                    },
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = editTitle,
                        onValueChange = { editTitle = it },
                        label = { Text("Title") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = MaterialTheme.colorScheme.onBackground,
                            unfocusedTextColor = MaterialTheme.colorScheme.onBackground,
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("metadata_editor_title")
                    )
                    OutlinedTextField(
                        value = editArtist,
                        onValueChange = { editArtist = it },
                        label = { Text("Artist") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = MaterialTheme.colorScheme.onBackground,
                            unfocusedTextColor = MaterialTheme.colorScheme.onBackground,
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("metadata_editor_artist")
                    )
                    OutlinedTextField(
                        value = editAlbum,
                        onValueChange = { editAlbum = it },
                        label = { Text("Album") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = MaterialTheme.colorScheme.onBackground,
                            unfocusedTextColor = MaterialTheme.colorScheme.onBackground,
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("metadata_editor_album")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.updateTrackMetadata(track.id, editTitle, editArtist, editAlbum)
                        if (editArtUri != track.albumArtUri) {
                            viewModel.updateTrackArtwork(track.id, editArtUri)
                        }
                        showEditDialog = false
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier.testTag("metadata_editor_save_button")
                ) {
                    Text("Save", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditDialog = false }) {
                    Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    }

    if (showDetailsDialog) {
        val formatExt = remember(track.path) {
            track.path.substringAfterLast('.', "").substringBefore('?').uppercase().ifBlank { "AUDIO" }
        }
        AlertDialog(
            onDismissRequest = { showDetailsDialog = false },
            title = { Text("Track Details", color = MaterialTheme.colorScheme.onBackground) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DetailRow("Duration", formatTime(track.duration))
                    DetailRow("Format", formatExt)
                    DetailRow("Play Count", "${track.playCount} plays")
                    DetailRow("Lyrics", if (track.lyrics.isNullOrBlank()) "Not synced" else "Available")
                    DetailRow("Source", track.path)
                }
            },
            confirmButton = {
                TextButton(onClick = { showDetailsDialog = false }) {
                    Text("Done", color = MaterialTheme.colorScheme.onBackground)
                }
            },
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    }
}

@Composable
private fun TrackActionRow(
    icon: ImageVector,
    label: String,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.size(19.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Text(
            text = label,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onBackground
        )
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Column {
        Text(
            text = label.uppercase(),
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

data class CleanedTrackTags(
    val title: String,
    val artist: String,
    val album: String
)

object TrackTagCleaner {
    private val EXTENSION_REGEX = Regex("""\.(mp3|flac|wav|m4a|aac|ogg|opus|wma)$""", RegexOption.IGNORE_CASE)
    private val NOISE_TAG_REGEX = Regex(
        """[\[(]\s*(official\s*(music\s*)?(video|audio|visualizer)|lyric\s*video|lyrics?|hd|4k|hq|320\s*kbps|audio\s*only|explicit)\s*[\])]""",
        RegexOption.IGNORE_CASE
    )
    private val LEADING_TRACK_NUM_REGEX = Regex("""^\d{1,2}\s*(?:[.-]\s+|\s+-\s+)""")
    private val MULTI_SPACE_REGEX = Regex("""\s{2,}""")

    fun clean(rawTitle: String, rawArtist: String, rawAlbum: String): CleanedTrackTags {
        var title = rawTitle.trim()
        title = EXTENSION_REGEX.replace(title, "")
        title = NOISE_TAG_REGEX.replace(title, "")
        title = LEADING_TRACK_NUM_REGEX.replace(title, "")
        title = MULTI_SPACE_REGEX.replace(title, " ").trim()

        var artist = rawArtist.trim()
        val isUnknownArtist = artist.isBlank() || artist.equals("Unknown Artist", ignoreCase = true)
        if (isUnknownArtist && title.contains(" - ")) {
            val parts = title.split(" - ", limit = 2)
            val parsedArtist = parts[0].trim()
            val parsedTitle = parts[1].trim()
            if (parsedArtist.isNotEmpty() && parsedTitle.isNotEmpty()) {
                artist = parsedArtist
                title = parsedTitle
            }
        }

        if (title.contains('_') && !title.contains(' ')) {
            title = title.replace('_', ' ')
        }
        title = MULTI_SPACE_REGEX.replace(title, " ").trim()

        val finalTitle = title.ifBlank { rawTitle.trim().ifBlank { "Unknown Song" } }
        val finalArtist = artist.ifBlank { "Unknown Artist" }
        val finalAlbum = MULTI_SPACE_REGEX.replace(rawAlbum.trim(), " ").ifBlank { "Unknown Album" }
        return CleanedTrackTags(
            title = finalTitle,
            artist = finalArtist,
            album = finalAlbum
        )
    }
}
