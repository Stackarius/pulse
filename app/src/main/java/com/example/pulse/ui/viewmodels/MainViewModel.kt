package com.example.pulse.ui.viewmodels

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.pulse.PulseApplication
import com.example.pulse.data.local.PlayerPreferences
import com.example.pulse.data.local.ThemePreferences
import com.example.pulse.data.remote.gemini.GeminiPlaylistService
import com.example.pulse.domain.model.GeminiPlaylistUiState
import com.example.pulse.domain.model.GeminiSmartPlaylist
import com.example.pulse.domain.model.MusicWrapped
import com.example.pulse.domain.model.Playlist
import com.example.pulse.domain.model.PlaytimeStats
import com.example.pulse.domain.model.Track
import com.example.pulse.domain.repository.MusicRepository
import com.example.pulse.playback.PlaybackConnection
import com.example.pulse.service.BackgroundMusicScannerService
import com.example.pulse.service.ScannerServiceState
import com.example.pulse.voice.VoiceCommandManager
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

import java.io.File
import java.util.Calendar

enum class LibrarySortOption(val label: String) {
    TITLE("Title"),
    ARTIST("Artist"),
    RECENTLY_ADDED("Recent"),
    MOST_PLAYED("Most Played"),
    DURATION("Duration")
}

data class LibraryTarget(
    val type: String, // "ALBUM", "ARTIST", "FOLDER"
    val key: String
)

data class LibraryFolderInfo(
    val path: String,
    val displayName: String,
    val trackCount: Int,
    val isBlacklisted: Boolean
)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val musicRepository: MusicRepository = PulseApplication.instance.musicRepository
    val playbackConnection: PlaybackConnection = PulseApplication.instance.playbackConnection
    private val themePreferences = ThemePreferences(application.applicationContext)
    private val playerPreferences = PlayerPreferences(application.applicationContext)

    val isDarkTheme: StateFlow<Boolean> = themePreferences.isDarkTheme
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    fun setDarkTheme(isDark: Boolean) {
        viewModelScope.launch {
            themePreferences.setDarkTheme(isDark)
            com.example.pulse.ui.widget.PulseWidgetProvider.updateAllWidgets(getApplication())
        }
    }

    fun toggleTheme() {
        setDarkTheme(!isDarkTheme.value)
    }

    // Navigation State
    private val _currentScreen = MutableStateFlow<Screen>(Screen.Home)
    val currentScreen: StateFlow<Screen> = _currentScreen.asStateFlow()

    private val _pendingLibraryTarget = MutableStateFlow<LibraryTarget?>(null)
    val pendingLibraryTarget: StateFlow<LibraryTarget?> = _pendingLibraryTarget.asStateFlow()

    // Track Actions Bottom Sheet State
    private val _selectedTrackForMenu = MutableStateFlow<Track?>(null)
    val selectedTrackForMenu: StateFlow<Track?> = _selectedTrackForMenu.asStateFlow()

    // Library Sort Option (Persisted)
    val sortOption: StateFlow<LibrarySortOption> = playerPreferences.librarySortOrder
        .map { key -> LibrarySortOption.entries.find { it.name == key } ?: LibrarySortOption.TITLE }
        .stateIn(viewModelScope, SharingStarted.Eagerly, LibrarySortOption.TITLE)

    fun setSortOption(option: LibrarySortOption) {
        viewModelScope.launch {
            playerPreferences.setLibrarySortOrder(option.name)
        }
    }

    // Library Filter & Folder Blacklist (Persisted)
    val minTrackDurationSeconds: StateFlow<Int> = playerPreferences.minTrackDurationSeconds
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    val blacklistedFolders: StateFlow<Set<String>> = playerPreferences.blacklistedFolders
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    fun setMinTrackDurationSeconds(seconds: Int) {
        viewModelScope.launch {
            playerPreferences.setMinTrackDurationSeconds(seconds)
        }
    }

    fun toggleBlacklistedFolder(folderPath: String) {
        viewModelScope.launch {
            playerPreferences.toggleBlacklistedFolder(folderPath)
        }
    }

    fun clearBlacklistedFolders() {
        viewModelScope.launch {
            playerPreferences.clearBlacklistedFolders()
        }
    }

    // Raw & Filtered Library Flows
    private val rawAllTracks: StateFlow<List<Track>> = musicRepository.getAllTracks()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val availableLibraryFolders: StateFlow<List<LibraryFolderInfo>> = combine(
        rawAllTracks,
        blacklistedFolders
    ) { tracks, blacklisted ->
        tracks.groupBy { track -> resolveFolderPath(track.path) }
            .map { (folderPath, folderTracks) ->
                val name = if (folderPath == "Remote Audio") {
                    "Remote Audio"
                } else {
                    File(folderPath).name.ifBlank { folderPath }
                }
                LibraryFolderInfo(
                    path = folderPath,
                    displayName = name,
                    trackCount = folderTracks.size,
                    isBlacklisted = isFolderBlacklisted(folderPath, blacklisted)
                )
            }
            .sortedBy { it.displayName.lowercase() }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allTracks: StateFlow<List<Track>> = combine(
        rawAllTracks,
        minTrackDurationSeconds,
        blacklistedFolders
    ) { tracks, minSec, blacklisted ->
        tracks.filter { isTrackVisible(it, minSec, blacklisted) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val sortedTracks: StateFlow<List<Track>> = combine(allTracks, sortOption) { tracks, sort ->
        applySorting(tracks, sort)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val favoriteTracks: StateFlow<List<Track>> = combine(
        musicRepository.getFavoriteTracks(),
        minTrackDurationSeconds,
        blacklistedFolders
    ) { tracks, minSec, blacklisted ->
        tracks.filter { isTrackVisible(it, minSec, blacklisted) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val sortedFavoriteTracks: StateFlow<List<Track>> = combine(favoriteTracks, sortOption) { tracks, sort ->
        applySorting(tracks, sort)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val mostPlayedTracks: StateFlow<List<Track>> = combine(
        musicRepository.getMostPlayedTracks(),
        minTrackDurationSeconds,
        blacklistedFolders
    ) { tracks, minSec, blacklisted ->
        tracks.filter { isTrackVisible(it, minSec, blacklisted) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentlyAddedTracks: StateFlow<List<Track>> = combine(
        musicRepository.getRecentlyAddedTracks(),
        minTrackDurationSeconds,
        blacklistedFolders
    ) { tracks, minSec, blacklisted ->
        tracks.filter { isTrackVisible(it, minSec, blacklisted) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentlyPlayedTracks: StateFlow<List<Track>> = combine(
        musicRepository.getRecentlyPlayedTracks(25),
        minTrackDurationSeconds,
        blacklistedFolders
    ) { tracks, minSec, blacklisted ->
        tracks.filter { isTrackVisible(it, minSec, blacklisted) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val playlists: StateFlow<List<Playlist>> = musicRepository.getAllPlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val playtimeStats: StateFlow<PlaytimeStats> = musicRepository.getPlaytimeStats()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PlaytimeStats())

    // Gemini Smart Playlist Generator (Habits + Metadata Mood)
    private val geminiPlaylistService = GeminiPlaylistService()
    private val _geminiPlaylistState = MutableStateFlow<GeminiPlaylistUiState>(GeminiPlaylistUiState.Idle)
    val geminiPlaylistState: StateFlow<GeminiPlaylistUiState> = _geminiPlaylistState.asStateFlow()

    // Search Mode State
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    // Voice Assistant Sheet Overlay State
    private val _isVoiceAssistantOpen = MutableStateFlow(false)
    val isVoiceAssistantOpen: StateFlow<Boolean> = _isVoiceAssistantOpen.asStateFlow()

    // Voice-triggered Lyrics Panel toggle counter (observed by PlayerScreen)
    private val _lyricsToggleSignal = MutableStateFlow(0)
    val lyricsToggleSignal: StateFlow<Int> = _lyricsToggleSignal.asStateFlow()

    // Music Wrapped State (Monthly & Annual)
    private val initialCalendar = Calendar.getInstance()
    private val _wrappedIsAnnual = MutableStateFlow(false)
    val wrappedIsAnnual: StateFlow<Boolean> = _wrappedIsAnnual.asStateFlow()

    private val _wrappedYear = MutableStateFlow(initialCalendar.get(Calendar.YEAR))
    val wrappedYear: StateFlow<Int> = _wrappedYear.asStateFlow()

    private val _wrappedMonthIndex = MutableStateFlow(initialCalendar.get(Calendar.MONTH))
    val wrappedMonthIndex: StateFlow<Int> = _wrappedMonthIndex.asStateFlow()

    private val _wrappedState = MutableStateFlow<MusicWrapped?>(null)
    val wrappedState: StateFlow<MusicWrapped?> = _wrappedState.asStateFlow()

    private val _isWrappedLoading = MutableStateFlow(false)
    val isWrappedLoading: StateFlow<Boolean> = _isWrappedLoading.asStateFlow()

    private var previousScreenBeforeWrapped: Screen = Screen.Home

    // Hands-free Voice Command Engine
    val voiceCommandManager: VoiceCommandManager = VoiceCommandManager(
        context = application.applicationContext,
        playbackConnection = playbackConnection,
        musicRepository = musicRepository,
        tracksProvider = { allTracks.value },
        playlistsProvider = { playlists.value },
        onNavigateToScreen = { destination ->
            when {
                destination.startsWith("Search:") -> {
                    val query = destination.removePrefix("Search:").trim()
                    updateSearchQuery(query)
                    navigateTo(Screen.Search)
                }
                destination == "Library" -> navigateTo(Screen.Library)
                destination == "Playlists" -> navigateTo(Screen.Playlists)
                destination == "Settings" -> navigateTo(Screen.Settings)
                destination == "Home" -> navigateTo(Screen.Home)
                destination == "Wrapped" -> openWrapped()
            }
        },
        onOpenWrapped = { isAnnual ->
            openWrapped(isAnnual = isAnnual)
        },
        onToggleLyrics = {
            _lyricsToggleSignal.value += 1
        }
    )

    val searchResults: StateFlow<List<Track>> = combine(
        _searchQuery
            .debounce(300)
            .flatMapLatest { query ->
                if (query.isBlank()) {
                    flowOf(emptyList())
                } else {
                    musicRepository.searchTracks(query)
                }
            },
        minTrackDurationSeconds,
        blacklistedFolders
    ) { tracks, minSec, blacklisted ->
        tracks.filter { isTrackVisible(it, minSec, blacklisted) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Scanner & Background Service Integration
    val scannerServiceState: StateFlow<ScannerServiceState> = BackgroundMusicScannerService.scannerState

    val tracksWithLyricsCount: StateFlow<Int> = musicRepository.getTracksWithLyricsCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val totalTracksCount: StateFlow<Int> = musicRepository.getTotalTracksCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    private val _isLibraryScanning = MutableStateFlow(false)
    val isLibraryScanning: StateFlow<Boolean> = _isLibraryScanning.asStateFlow()

    private val _scanNotificationMessage = MutableStateFlow<String?>(null)
    val scanNotificationMessage: StateFlow<String?> = _scanNotificationMessage.asStateFlow()

    init {
        triggerScan()
        viewModelScope.launch {
            rawAllTracks.collect { tracks ->
                if (tracks.isNotEmpty()) {
                    playbackConnection.restoreLastSessionIfIdle(tracks)
                }
            }
        }
    }

    private fun resolveFolderPath(path: String): String {
        if (path.startsWith("http://", ignoreCase = true) || path.startsWith("https://", ignoreCase = true)) {
            return "Remote Audio"
        }
        return File(path).parent ?: "Unknown Folder"
    }

    private fun isFolderBlacklisted(folderPath: String, blacklisted: Set<String>): Boolean {
        if (blacklisted.isEmpty()) return false
        return blacklisted.any { blocked ->
            folderPath == blocked || folderPath.startsWith("$blocked/")
        }
    }

    private fun isTrackVisible(track: Track, minSeconds: Int, blacklisted: Set<String>): Boolean {
        if (minSeconds > 0 && track.duration < minSeconds * 1000L) return false
        val folderPath = resolveFolderPath(track.path)
        if (isFolderBlacklisted(folderPath, blacklisted)) return false
        return true
    }

    private fun applySorting(tracks: List<Track>, sort: LibrarySortOption): List<Track> {
        return when (sort) {
            LibrarySortOption.TITLE -> tracks.sortedBy { it.title.lowercase() }
            LibrarySortOption.ARTIST -> tracks.sortedWith(compareBy({ it.artist.lowercase() }, { it.title.lowercase() }))
            LibrarySortOption.RECENTLY_ADDED -> tracks.sortedByDescending { it.dateAdded }
            LibrarySortOption.MOST_PLAYED -> tracks.sortedByDescending { it.playCount }
            LibrarySortOption.DURATION -> tracks.sortedByDescending { it.duration }
        }
    }

    fun navigateTo(screen: Screen) {
        _currentScreen.value = screen
    }

    fun openLibraryAlbum(albumName: String) {
        _pendingLibraryTarget.value = LibraryTarget("ALBUM", albumName)
        navigateTo(Screen.Library)
    }

    fun openLibraryArtist(artistName: String) {
        _pendingLibraryTarget.value = LibraryTarget("ARTIST", artistName)
        navigateTo(Screen.Library)
    }

    fun consumePendingLibraryTarget() {
        _pendingLibraryTarget.value = null
    }

    fun openTrackMenu(track: Track) {
        _selectedTrackForMenu.value = track
    }

    fun dismissTrackMenu() {
        _selectedTrackForMenu.value = null
    }

    fun notifyMessage(message: String) {
        _scanNotificationMessage.value = message
    }

    fun triggerScan() {
        if (_isLibraryScanning.value) return
        viewModelScope.launch {
            _isLibraryScanning.value = true
            val result = musicRepository.scanLocalMusic()
            _isLibraryScanning.value = false
            _scanNotificationMessage.value = result.fold(
                onSuccess = { count ->
                    if (count == 0) {
                        "No local audio files found on device."
                    } else {
                        "Indexed $count local tracks."
                    }
                },
                onFailure = { "Indexing finished." }
            )
        }
    }

    fun startAutomatedBackgroundScanAndLyrics() {
        BackgroundMusicScannerService.startFullScan(getApplication())
        _scanNotificationMessage.value = "Background music scanner & lyrics sync started."
    }

    fun startFetchMissingLyricsOnly() {
        BackgroundMusicScannerService.startLyricsFetchOnly(getApplication())
        _scanNotificationMessage.value = "Searching and fetching missing lyrics..."
    }

    fun cancelBackgroundScan() {
        BackgroundMusicScannerService.stopScan(getApplication())
        _scanNotificationMessage.value = "Background scan cancelled."
    }

    fun fetchLyricsForTrack(track: Track) {
        viewModelScope.launch {
            _scanNotificationMessage.value = "Fetching lyrics for '${track.title}'..."
            val result = musicRepository.fetchAndStoreLyrics(track.id)
            result.fold(
                onSuccess = { lyrics ->
                    if (!lyrics.isNullOrBlank()) {
                        playbackConnection.updateTrackLyrics(track.id, lyrics)
                        _scanNotificationMessage.value = "Lyrics synced for '${track.title}'."
                    } else {
                        _scanNotificationMessage.value = "No online lyrics found for '${track.title}'."
                    }
                },
                onFailure = { err ->
                    _scanNotificationMessage.value = "Failed to fetch lyrics: ${err.message}"
                }
            )
        }
    }

    fun clearNotificationMessage() {
        _scanNotificationMessage.value = null
    }

    fun toggleFavorite(track: Track) {
        viewModelScope.launch {
            musicRepository.toggleFavorite(track.id, !track.isFavorite)
        }
    }

    fun updateTrackLyrics(trackId: Long, lyrics: String?) {
        playbackConnection.updateTrackLyrics(trackId, lyrics)
        viewModelScope.launch {
            musicRepository.updateTrackLyrics(trackId, lyrics)
        }
    }

    fun updateTrackMetadata(trackId: Long, title: String, artist: String, album: String) {
        val cleanTitle = title.trim().ifBlank { return }
        val cleanArtist = artist.trim().ifBlank { "Unknown Artist" }
        val cleanAlbum = album.trim().ifBlank { "Unknown Album" }
        playbackConnection.updateTrackMetadata(trackId, cleanTitle, cleanArtist, cleanAlbum)
        viewModelScope.launch {
            musicRepository.updateTrackMetadata(trackId, cleanTitle, cleanArtist, cleanAlbum)
            _scanNotificationMessage.value = "Updated '$cleanTitle'."
        }
    }

    fun updateTrackArtwork(trackId: Long, albumArtUri: String?) {
        playbackConnection.updateTrackArtwork(trackId, albumArtUri)
        viewModelScope.launch {
            musicRepository.updateTrackArtwork(trackId, albumArtUri)
            _scanNotificationMessage.value = "Updated track artwork."
        }
    }

    fun createPlaylist(name: String) {
        viewModelScope.launch {
            musicRepository.createPlaylist(name)
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            musicRepository.deletePlaylist(playlistId)
        }
    }

    fun addTrackToPlaylist(playlistId: Long, trackId: Long) {
        viewModelScope.launch {
            musicRepository.addTrackToPlaylist(playlistId, trackId)
            _scanNotificationMessage.value = "Added track to playlist."
        }
    }

    fun addTracksToPlaylist(playlistId: Long, trackIds: List<Long>) {
        if (trackIds.isEmpty()) return
        viewModelScope.launch {
            trackIds.forEach { trackId ->
                musicRepository.addTrackToPlaylist(playlistId, trackId)
            }
            _scanNotificationMessage.value = "Added ${trackIds.size} tracks to playlist."
        }
    }

    fun removeTrackFromPlaylist(playlistId: Long, trackId: Long) {
        viewModelScope.launch {
            musicRepository.removeTrackFromPlaylist(playlistId, trackId)
        }
    }

    fun getTracksForPlaylist(playlistId: Long): Flow<List<Track>> {
        return musicRepository.getTracksForPlaylist(playlistId)
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun generateRecentlyPlayedPlaylist(name: String = "Recently Played", limit: Int = 30) {
        viewModelScope.launch {
            musicRepository.generateRecentlyPlayedPlaylist(name, limit)
            _scanNotificationMessage.value = "Saved '$name' playlist."
        }
    }

    fun generateMostPlayedPlaylist(name: String = "Heavy Rotation", limit: Int = 30) {
        viewModelScope.launch {
            musicRepository.generateMostPlayedPlaylist(name, limit)
            _scanNotificationMessage.value = "Saved '$name' playlist."
        }
    }

    fun generateGeminiSmartPlaylist(moodOrActivityHint: String? = null) {
        viewModelScope.launch {
            _geminiPlaylistState.value = GeminiPlaylistUiState.Loading
            val tracks = allTracks.value
            val recentEvents = musicRepository.getRecentPlaybackEvents(limit = 30)
            val result = geminiPlaylistService.generateSmartPlaylist(
                libraryTracks = tracks,
                recentEvents = recentEvents,
                moodOrActivityHint = moodOrActivityHint
            )
            result.fold(
                onSuccess = { generated ->
                    _geminiPlaylistState.value = GeminiPlaylistUiState.Success(generated)
                },
                onFailure = { error ->
                    _geminiPlaylistState.value = GeminiPlaylistUiState.Error(
                        error.message ?: "Failed to generate smart playlist."
                    )
                }
            )
        }
    }

    fun saveGeminiSmartPlaylist(playlist: GeminiSmartPlaylist) {
        viewModelScope.launch {
            musicRepository.generateSmartPlaylistFromTracks(playlist.title, playlist.tracks)
            _geminiPlaylistState.value = GeminiPlaylistUiState.Success(playlist.copy(isSaved = true))
            _scanNotificationMessage.value = "Saved '${playlist.title}' to Playlists."
        }
    }

    fun openVoiceAssistant() {
        _isVoiceAssistantOpen.value = true
    }

    fun closeVoiceAssistant() {
        _isVoiceAssistantOpen.value = false
        voiceCommandManager.cancelListening()
    }

    fun openWrapped(isAnnual: Boolean? = null) {
        if (_currentScreen.value !is Screen.Wrapped) {
            previousScreenBeforeWrapped = _currentScreen.value
        }
        if (isAnnual != null) {
            _wrappedIsAnnual.value = isAnnual
        }
        _isVoiceAssistantOpen.value = false
        navigateTo(Screen.Wrapped)
        loadMusicWrapped()
    }

    fun closeWrapped() {
        navigateTo(previousScreenBeforeWrapped)
    }

    fun selectWrappedMode(isAnnual: Boolean) {
        if (_wrappedIsAnnual.value != isAnnual) {
            _wrappedIsAnnual.value = isAnnual
            loadMusicWrapped()
        }
    }

    fun selectWrappedYear(year: Int) {
        val boundedYear = year.coerceIn(2020, Calendar.getInstance().get(Calendar.YEAR) + 1)
        if (_wrappedYear.value != boundedYear) {
            _wrappedYear.value = boundedYear
            loadMusicWrapped()
        }
    }

    fun selectWrappedMonth(monthIndex: Int) {
        val safeMonth = monthIndex.coerceIn(0, 11)
        if (_wrappedMonthIndex.value != safeMonth || _wrappedIsAnnual.value) {
            _wrappedIsAnnual.value = false
            _wrappedMonthIndex.value = safeMonth
            loadMusicWrapped()
        }
    }

    fun loadMusicWrapped() {
        viewModelScope.launch {
            _isWrappedLoading.value = true
            try {
                _wrappedState.value = musicRepository.getMusicWrapped(
                    isAnnual = _wrappedIsAnnual.value,
                    year = _wrappedYear.value,
                    monthIndex = _wrappedMonthIndex.value
                )
            } finally {
                _isWrappedLoading.value = false
            }
        }
    }

    fun saveWrappedPlaylist(wrapped: MusicWrapped) {
        if (wrapped.topTracks.isEmpty()) return
        viewModelScope.launch {
            musicRepository.generateSmartPlaylistFromTracks(wrapped.periodTitle, wrapped.topTracks)
            _scanNotificationMessage.value = "Saved '${wrapped.periodTitle}' to Playlists."
        }
    }

    override fun onCleared() {
        super.onCleared()
        voiceCommandManager.release()
    }

    sealed interface Screen {
        object Home : Screen
        object Search : Screen
        object Library : Screen
        object Playlists : Screen
        object Settings : Screen
        object Wrapped : Screen
    }
}
