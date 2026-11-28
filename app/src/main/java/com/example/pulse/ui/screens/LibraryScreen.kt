package com.example.pulse.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.pulse.domain.model.Track
import com.example.pulse.ui.components.AppleSegmentedControl
import com.example.pulse.ui.components.LibraryFilterBottomSheet
import com.example.pulse.ui.viewmodels.LibrarySortOption
import com.example.pulse.ui.viewmodels.MainViewModel
import java.io.File

@Composable
fun LibraryScreen(
    viewModel: MainViewModel,
    onTrackSelect: (Track, List<Track>) -> Unit,
    modifier: Modifier = Modifier
) {
    val allTracks by viewModel.allTracks.collectAsState()
    val sortedTracks by viewModel.sortedTracks.collectAsState()
    val sortedFavorites by viewModel.sortedFavoriteTracks.collectAsState()
    val sortOption by viewModel.sortOption.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
    val pendingTarget by viewModel.pendingLibraryTarget.collectAsState()
    val minDurationSeconds by viewModel.minTrackDurationSeconds.collectAsState()
    val blacklistedFolders by viewModel.blacklistedFolders.collectAsState()

    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = remember { listOf("Songs", "Favs", "Albums", "Artists", "Folders") }

    var selectedAlbum by remember { mutableStateOf<String?>(null) }
    var selectedArtist by remember { mutableStateOf<String?>(null) }
    var selectedFolder by remember { mutableStateOf<String?>(null) }

    var isMultiSelectMode by remember { mutableStateOf(false) }
    var selectedTrackIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var showBatchPlaylistDialog by remember { mutableStateOf(false) }
    var showFilterSheet by remember { mutableStateOf(false) }

    LaunchedEffect(pendingTarget) {
        pendingTarget?.let { target ->
            isMultiSelectMode = false
            selectedTrackIds = emptySet()
            when (target.type) {
                "ALBUM" -> {
                    selectedTab = 2
                    selectedAlbum = target.key
                    selectedArtist = null
                    selectedFolder = null
                }
                "ARTIST" -> {
                    selectedTab = 3
                    selectedArtist = target.key
                    selectedAlbum = null
                    selectedFolder = null
                }
                "FOLDER" -> {
                    selectedTab = 4
                    selectedFolder = target.key
                    selectedAlbum = null
                    selectedArtist = null
                }
            }
            viewModel.consumePendingLibraryTarget()
        }
    }

    val inDrillDown = selectedAlbum != null || selectedArtist != null || selectedFolder != null
    BackHandler(enabled = inDrillDown || isMultiSelectMode) {
        when {
            isMultiSelectMode -> {
                isMultiSelectMode = false
                selectedTrackIds = emptySet()
            }
            selectedAlbum != null -> selectedAlbum = null
            selectedArtist != null -> selectedArtist = null
            selectedFolder != null -> selectedFolder = null
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 20.dp, vertical = 24.dp)
    ) {
        if (!inDrillDown) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isMultiSelectMode) "${selectedTrackIds.size} Selected" else "Library",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val activeFilterCount = (if (minDurationSeconds > 0) 1 else 0) + blacklistedFolders.size
                    Surface(
                        shape = CircleShape,
                        color = if (activeFilterCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .clickable { showFilterSheet = true }
                            .testTag("library_filter_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.FilterList,
                                contentDescription = "Library Filters",
                                tint = if (activeFilterCount > 0) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = if (activeFilterCount > 0) "Filter ($activeFilterCount)" else "Filter",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (activeFilterCount > 0) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onBackground
                            )
                        }
                    }

                    if (selectedTab == 0 || selectedTab == 1) {
                        Surface(
                            shape = CircleShape,
                            color = if (isMultiSelectMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .clickable {
                                    if (isMultiSelectMode) {
                                        isMultiSelectMode = false
                                        selectedTrackIds = emptySet()
                                    } else {
                                        isMultiSelectMode = true
                                    }
                                }
                                .testTag("library_multi_select_toggle")
                        ) {
                            Text(
                                text = if (isMultiSelectMode) "Done" else "Select",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isMultiSelectMode) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }

            AppleSegmentedControl(
                options = tabs,
                selectedIndex = selectedTab,
                onSelect = { idx ->
                    selectedTab = idx
                    selectedAlbum = null
                    selectedArtist = null
                    selectedFolder = null
                    isMultiSelectMode = false
                    selectedTrackIds = emptySet()
                },
                itemTagPrefix = "tab"
            )

            Spacer(modifier = Modifier.height(14.dp))
        }

        Box(modifier = Modifier.weight(1f)) {
            when {
                selectedAlbum != null -> {
                    val albumTracks = remember(allTracks, selectedAlbum) {
                        allTracks.filter { it.album == selectedAlbum }
                    }
                    val albumArtist = albumTracks.firstOrNull()?.artist ?: "Unknown Artist"
                    val albumArt = albumTracks.firstOrNull()?.albumArtUri
                    LibraryCollectionDetail(
                        title = selectedAlbum ?: "Album",
                        subtitle = "$albumArtist · ${albumTracks.size} tracks",
                        artUri = albumArt,
                        tracks = albumTracks,
                        onBack = { selectedAlbum = null },
                        onPlayAll = {
                            if (albumTracks.isNotEmpty()) onTrackSelect(albumTracks.first(), albumTracks)
                        },
                        onShuffleAll = {
                            if (albumTracks.isNotEmpty()) {
                                val shuffled = albumTracks.shuffled()
                                onTrackSelect(shuffled.first(), shuffled)
                            }
                        },
                        onTrackSelect = onTrackSelect,
                        onFavToggle = { viewModel.toggleFavorite(it) },
                        onMoreClick = { viewModel.openTrackMenu(it) }
                    )
                }
                selectedArtist != null -> {
                    val artistTracks = remember(allTracks, selectedArtist) {
                        allTracks.filter { it.artist == selectedArtist }
                    }
                    val albumCount = remember(artistTracks) {
                        artistTracks.map { it.album }.distinct().size
                    }
                    LibraryCollectionDetail(
                        title = selectedArtist ?: "Artist",
                        subtitle = "$albumCount albums · ${artistTracks.size} tracks",
                        artUri = artistTracks.firstOrNull()?.albumArtUri,
                        tracks = artistTracks,
                        onBack = { selectedArtist = null },
                        onPlayAll = {
                            if (artistTracks.isNotEmpty()) onTrackSelect(artistTracks.first(), artistTracks)
                        },
                        onShuffleAll = {
                            if (artistTracks.isNotEmpty()) {
                                val shuffled = artistTracks.shuffled()
                                onTrackSelect(shuffled.first(), shuffled)
                            }
                        },
                        onTrackSelect = onTrackSelect,
                        onFavToggle = { viewModel.toggleFavorite(it) },
                        onMoreClick = { viewModel.openTrackMenu(it) }
                    )
                }
                selectedFolder != null -> {
                    val folderGroup = remember(allTracks, selectedFolder) {
                        allTracks.groupBy { extractFolderKeyAndLabel(it.path).first }[selectedFolder].orEmpty()
                    }
                    val folderLabel = remember(folderGroup, selectedFolder) {
                        folderGroup.firstOrNull()?.let { extractFolderKeyAndLabel(it.path).second } ?: "Folder"
                    }
                    val currentFolderKey = selectedFolder ?: ""
                    LibraryCollectionDetail(
                        title = folderLabel,
                        subtitle = "${folderGroup.size} tracks",
                        artUri = folderGroup.firstOrNull()?.albumArtUri,
                        tracks = folderGroup,
                        onBack = { selectedFolder = null },
                        onPlayAll = {
                            if (folderGroup.isNotEmpty()) onTrackSelect(folderGroup.first(), folderGroup)
                        },
                        onShuffleAll = {
                            if (folderGroup.isNotEmpty()) {
                                val shuffled = folderGroup.shuffled()
                                onTrackSelect(shuffled.first(), shuffled)
                            }
                        },
                        onTrackSelect = onTrackSelect,
                        onFavToggle = { viewModel.toggleFavorite(it) },
                        onMoreClick = { viewModel.openTrackMenu(it) },
                        onExcludeFolder = if (currentFolderKey.isNotBlank() && currentFolderKey != "stream://remote") {
                            {
                                viewModel.toggleBlacklistedFolder(currentFolderKey)
                                selectedFolder = null
                                viewModel.notifyMessage("Excluded '$folderLabel' from library.")
                            }
                        } else null
                    )
                }
                selectedTab == 0 || selectedTab == 1 -> {
                    val activeTracks = if (selectedTab == 0) sortedTracks else sortedFavorites
                    SongsListTab(
                        tracks = activeTracks,
                        sortOption = sortOption,
                        onSortChange = { viewModel.setSortOption(it) },
                        isMultiSelectMode = isMultiSelectMode,
                        selectedTrackIds = selectedTrackIds,
                        onToggleSelect = { trackId ->
                            selectedTrackIds = if (trackId in selectedTrackIds) {
                                selectedTrackIds - trackId
                            } else {
                                selectedTrackIds + trackId
                            }
                        },
                        onStartMultiSelect = { trackId ->
                            isMultiSelectMode = true
                            selectedTrackIds = selectedTrackIds + trackId
                        },
                        onSelectAll = {
                            selectedTrackIds = if (selectedTrackIds.size == activeTracks.size) {
                                emptySet()
                            } else {
                                activeTracks.map { it.id }.toSet()
                            }
                        },
                        onBatchAddToQueue = {
                            val selected = activeTracks.filter { it.id in selectedTrackIds }
                            if (selected.isNotEmpty()) {
                                viewModel.playbackConnection.addAllToQueue(selected)
                                viewModel.notifyMessage("Added ${selected.size} tracks to queue.")
                            }
                            isMultiSelectMode = false
                            selectedTrackIds = emptySet()
                        },
                        onBatchAddToPlaylist = {
                            if (selectedTrackIds.isNotEmpty()) {
                                showBatchPlaylistDialog = true
                            }
                        },
                        onCancelMultiSelect = {
                            isMultiSelectMode = false
                            selectedTrackIds = emptySet()
                        },
                        onTrackSelect = onTrackSelect,
                        onFavToggle = { viewModel.toggleFavorite(it) },
                        onMoreClick = { viewModel.openTrackMenu(it) }
                    )
                }
                selectedTab == 2 -> AlbumsGridTab(
                    tracks = allTracks,
                    onAlbumClick = { albumName -> selectedAlbum = albumName }
                )
                selectedTab == 3 -> ArtistsGridTab(
                    tracks = allTracks,
                    onArtistClick = { artistName -> selectedArtist = artistName }
                )
                else -> FoldersListTab(
                    tracks = allTracks,
                    onFolderClick = { folderKey -> selectedFolder = folderKey }
                )
            }
        }
    }

    if (showFilterSheet) {
        LibraryFilterBottomSheet(
            viewModel = viewModel,
            onDismiss = { showFilterSheet = false }
        )
    }

    if (showBatchPlaylistDialog) {
        AlertDialog(
            onDismissRequest = { showBatchPlaylistDialog = false },
            title = { Text("Add ${selectedTrackIds.size} Tracks to Playlist", color = MaterialTheme.colorScheme.onBackground) },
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
                                        viewModel.addTracksToPlaylist(playlist.id, selectedTrackIds.toList())
                                        showBatchPlaylistDialog = false
                                        isMultiSelectMode = false
                                        selectedTrackIds = emptySet()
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
                TextButton(onClick = { showBatchPlaylistDialog = false }) {
                    Text("Close", color = MaterialTheme.colorScheme.onBackground)
                }
            },
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SongsListTab(
    tracks: List<Track>,
    sortOption: LibrarySortOption,
    onSortChange: (LibrarySortOption) -> Unit,
    isMultiSelectMode: Boolean,
    selectedTrackIds: Set<Long>,
    onToggleSelect: (Long) -> Unit,
    onStartMultiSelect: (Long) -> Unit,
    onSelectAll: () -> Unit,
    onBatchAddToQueue: () -> Unit,
    onBatchAddToPlaylist: () -> Unit,
    onCancelMultiSelect: () -> Unit,
    onTrackSelect: (Track, List<Track>) -> Unit,
    onFavToggle: (Track) -> Unit,
    onMoreClick: (Track) -> Unit
) {
    var sortMenuExpanded by remember { mutableStateOf(false) }

    if (tracks.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = "Library is empty. Scan for local tracks.",
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${tracks.size} tracks",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Box {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .clickable { sortMenuExpanded = true }
                        .testTag("library_sort_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Sort,
                            contentDescription = "Sort tracks",
                            tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = sortOption.label,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                }

                DropdownMenu(
                    expanded = sortMenuExpanded,
                    onDismissRequest = { sortMenuExpanded = false },
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    LibrarySortOption.entries.forEach { option ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = option.label,
                                    fontWeight = if (option == sortOption) FontWeight.Bold else FontWeight.Normal,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                            },
                            onClick = {
                                onSortChange(option)
                                sortMenuExpanded = false
                            }
                        )
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            contentPadding = PaddingValues(bottom = if (isMultiSelectMode) 16.dp else 128.dp)
        ) {
            items(tracks, key = { it.id }) { track ->
                if (isMultiSelectMode) {
                    val isSelected = track.id in selectedTrackIds
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.background
                            )
                            .clickable { onToggleSelect(track.id) }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { onToggleSelect(track.id) },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = if (isSelected) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank,
                                contentDescription = if (isSelected) "Deselect" else "Select",
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                            )
                            Text(
                                text = track.artist,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .combinedClickable(
                                onClick = { onTrackSelect(track, tracks) },
                                onLongClick = { onStartMultiSelect(track.id) }
                            )
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AsyncImage(
                            model = track.albumArtUri,
                            contentDescription = track.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.tertiaryContainer)
                                .border(0.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                            )
                            Text(
                                text = track.artist,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                        }
                        IconButton(
                            onClick = { onMoreClick(track) },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("track_more_button_${track.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreHoriz,
                                contentDescription = "Track Options",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

        if (isMultiSelectMode) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 104.dp)
                    .testTag("multi_select_action_bar")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onSelectAll) {
                        Text(
                            text = if (selectedTrackIds.size == tracks.size) "None" else "All",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onBatchAddToQueue,
                            enabled = selectedTrackIds.isNotEmpty(),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("batch_add_queue_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                                contentDescription = "Add Selected to Queue",
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                        IconButton(
                            onClick = onBatchAddToPlaylist,
                            enabled = selectedTrackIds.isNotEmpty(),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("batch_add_playlist_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                                contentDescription = "Add Selected to Playlist",
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                        IconButton(
                            onClick = onCancelMultiSelect,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Cancel Selection",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AlbumsGridTab(
    tracks: List<Track>,
    onAlbumClick: (String) -> Unit
) {
    val albums = remember(tracks) {
        tracks.groupBy { it.album }.map { (albumName, albumTracks) ->
            AlbumGroup(
                name = albumName,
                artist = albumTracks.firstOrNull()?.artist ?: "Unknown artist",
                tracks = albumTracks
            )
        }.sortedBy { it.name.lowercase() }
    }

    if (albums.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = "No albums found.",
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    } else {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 128.dp)
        ) {
            items(albums, key = { it.name }) { album ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onAlbumClick(album.name) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val artUri = album.tracks.firstOrNull()?.albumArtUri
                        AsyncImage(
                            model = artUri,
                            contentDescription = album.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(54.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.tertiaryContainer)
                                .border(0.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column {
                            Text(
                                text = album.name,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${album.artist} · ${album.tracks.size} tracks",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ArtistsGridTab(
    tracks: List<Track>,
    onArtistClick: (String) -> Unit
) {
    val artists = remember(tracks) {
        tracks.groupBy { it.artist }.map { (artistName, artistTracks) ->
            ArtistGroup(name = artistName, tracks = artistTracks)
        }.sortedBy { it.name.lowercase() }
    }

    if (artists.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = "No artists found.",
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    } else {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 128.dp)
        ) {
            items(artists, key = { it.name }) { artist ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onArtistClick(artist.name) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.tertiaryContainer)
                                .border(0.5.dp, MaterialTheme.colorScheme.outline, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = artist.name.trim().firstOrNull()?.uppercase() ?: "?",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 16.sp,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column {
                            Text(
                                text = artist.name,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${artist.tracks.size} tracks",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FoldersListTab(
    tracks: List<Track>,
    onFolderClick: (String) -> Unit
) {
    val folders = remember(tracks) {
        tracks.groupBy { extractFolderKeyAndLabel(it.path).first }.map { (key, folderTracks) ->
            val label = extractFolderKeyAndLabel(folderTracks.first().path).second
            FolderGroup(key = key, name = label, tracks = folderTracks)
        }.sortedBy { it.name.lowercase() }
    }

    if (folders.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = "No folders found.",
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    } else {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 128.dp)
        ) {
            items(folders, key = { it.key }) { folder ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onFolderClick(folder.key) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.tertiaryContainer)
                                .border(0.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Folder,
                                contentDescription = folder.name,
                                tint = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column {
                            Text(
                                text = folder.name,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${folder.tracks.size} tracks",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryCollectionDetail(
    title: String,
    subtitle: String,
    artUri: String?,
    tracks: List<Track>,
    onBack: () -> Unit,
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit,
    onTrackSelect: (Track, List<Track>) -> Unit,
    onFavToggle: (Track) -> Unit,
    onMoreClick: (Track) -> Unit,
    onExcludeFolder: (() -> Unit)? = null
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("collection_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            if (artUri != null) {
                AsyncImage(
                    model = artUri,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .border(0.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
                )
                Spacer(modifier = Modifier.width(12.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (onExcludeFolder != null) {
                IconButton(
                    onClick = onExcludeFolder,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("exclude_folder_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.VisibilityOff,
                        contentDescription = "Exclude Folder",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onPlayAll,
                enabled = tracks.isNotEmpty(),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("collection_play_all_button")
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Play All", fontWeight = FontWeight.SemiBold)
            }

            OutlinedButton(
                onClick = onShuffleAll,
                enabled = tracks.isNotEmpty(),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onBackground),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("collection_shuffle_button")
            ) {
                Icon(Icons.Default.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Shuffle")
            }
        }

        if (tracks.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No tracks found.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = PaddingValues(bottom = 128.dp)
            ) {
                items(tracks, key = { it.id }) { track ->
                    TrackRowItem(
                        track = track,
                        onFavToggle = { onFavToggle(track) },
                        onClick = { onTrackSelect(track, tracks) },
                        onMoreClick = { onMoreClick(track) }
                    )
                }
            }
        }
    }
}

private fun extractFolderKeyAndLabel(path: String): Pair<String, String> {
    if (path.startsWith("http://", ignoreCase = true) || path.startsWith("https://", ignoreCase = true)) {
        return "stream://remote" to "Remote Audio"
    }
    val parent = File(path).parentFile
    val key = parent?.absolutePath ?: path.substringBeforeLast('/', "Device Storage")
    val label = parent?.name?.takeIf { it.isNotBlank() } ?: "Device Storage"
    return key to label
}

data class AlbumGroup(val name: String, val artist: String, val tracks: List<Track>)
data class ArtistGroup(val name: String, val tracks: List<Track>)
data class FolderGroup(val key: String, val name: String, val tracks: List<Track>)
