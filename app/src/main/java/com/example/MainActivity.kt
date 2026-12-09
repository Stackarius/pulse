package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.PlaylistPlay
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.pulse.ui.components.MiniPlayer
import com.example.pulse.ui.components.TrackActionsBottomSheet
import com.example.pulse.ui.components.VoiceCommandBottomSheet
import com.example.pulse.ui.screens.HomeScreen
import com.example.pulse.ui.screens.LibraryScreen
import com.example.pulse.ui.screens.MusicWrappedScreen
import com.example.pulse.ui.screens.PlayerScreen
import com.example.pulse.ui.screens.PlaylistsScreen
import com.example.pulse.ui.screens.SearchScreen
import com.example.pulse.ui.screens.SettingsScreen
import com.example.pulse.ui.viewmodels.MainViewModel
import com.example.pulse.ui.widget.PulseWidgetProvider
import com.example.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {

    private lateinit var mainViewModel: MainViewModel
    private var pendingWidgetActionState = mutableStateOf<String?>(null)

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val granted = permissions.entries.all { it.value }
        if (granted) {
            if (::mainViewModel.isInitialized) {
                mainViewModel.triggerScan()
            }
        } else {
            Toast.makeText(this, "Audio permission is needed to scan your local music.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pendingWidgetActionState.value = intent?.getStringExtra(PulseWidgetProvider.EXTRA_WIDGET_ACTION)

        setContent {
            mainViewModel = viewModel()
            val isDarkTheme by mainViewModel.isDarkTheme.collectAsState()
            val pendingWidgetAction by pendingWidgetActionState

            LaunchedEffect(pendingWidgetAction) {
                when (pendingWidgetAction) {
                    PulseWidgetProvider.WIDGET_ACTION_VOICE -> {
                        mainViewModel.openVoiceAssistant()
                        pendingWidgetActionState.value = null
                    }
                    PulseWidgetProvider.WIDGET_ACTION_WRAPPED -> {
                        mainViewModel.openWrapped()
                        pendingWidgetActionState.value = null
                    }
                }
            }

            SideEffect {
                enableEdgeToEdge(
                    statusBarStyle = if (isDarkTheme) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    },
                    navigationBarStyle = if (isDarkTheme) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    }
                )
            }

            MyApplicationTheme(darkTheme = isDarkTheme) {
                LaunchedEffect(Unit) {
                    mainViewModel.playbackConnection.ensureConnected()
                }

                LaunchedEffect(Unit) {
                    val requiredPermissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        arrayOf(
                            Manifest.permission.READ_MEDIA_AUDIO,
                            Manifest.permission.POST_NOTIFICATIONS,
                            Manifest.permission.RECORD_AUDIO
                        )
                    } else {
                        arrayOf(
                            Manifest.permission.READ_EXTERNAL_STORAGE,
                            Manifest.permission.RECORD_AUDIO
                        )
                    }

                    val allGranted = requiredPermissions.all {
                        ContextCompat.checkSelfPermission(this@MainActivity, it) == PackageManager.PERMISSION_GRANTED
                    }

                    if (!allGranted) {
                        permissionLauncher.launch(requiredPermissions)
                    } else {
                        mainViewModel.triggerScan()
                    }
                }

                PulseMainLayout(viewModel = mainViewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(PulseWidgetProvider.EXTRA_WIDGET_ACTION)?.let { action ->
            pendingWidgetActionState.value = action
        }
    }
}

@Composable
fun PulseMainLayout(viewModel: MainViewModel) {
    val currentScreen by viewModel.currentScreen.collectAsState()
    val playbackConnection = viewModel.playbackConnection
    val currentTrack by playbackConnection.currentTrack.collectAsState()
    val playbackError by playbackConnection.playbackError.collectAsState()
    val scanMessage by viewModel.scanNotificationMessage.collectAsState()

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(scanMessage) {
        if (scanMessage != null) {
            snackbarHostState.showSnackbar(
                message = scanMessage!!,
                duration = SnackbarDuration.Short
            )
            viewModel.clearNotificationMessage()
        }
    }

    LaunchedEffect(playbackError) {
        if (playbackError != null) {
            snackbarHostState.showSnackbar(
                message = playbackError!!,
                duration = SnackbarDuration.Short
            )
            playbackConnection.clearPlaybackError()
        }
    }

    var isPlayerExpanded by rememberSaveable { mutableStateOf(false) }
    val isVoiceAssistantOpen by viewModel.isVoiceAssistantOpen.collectAsState()
    val selectedTrackForMenu by viewModel.selectedTrackForMenu.collectAsState()

    LaunchedEffect(currentScreen) {
        if (currentScreen is MainViewModel.Screen.Wrapped) {
            isPlayerExpanded = false
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            Column(modifier = Modifier.background(MaterialTheme.colorScheme.background)) {
                AnimatedVisibility(
                    visible = currentTrack != null && !isPlayerExpanded,
                    enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                    exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
                ) {
                    MiniPlayer(
                        playbackConnection = playbackConnection,
                        onExpandRequest = { isPlayerExpanded = true },
                        viewModel = viewModel
                    )
                }

                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outline
                )

                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.background,
                    contentColor = MaterialTheme.colorScheme.onBackground,
                    tonalElevation = 0.dp,
                    modifier = Modifier.navigationBarsPadding()
                ) {
                    val navItemColors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.onBackground,
                        selectedTextColor = MaterialTheme.colorScheme.onBackground,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        indicatorColor = Color.Transparent
                    )

                    val isHome = currentScreen is MainViewModel.Screen.Home
                    val isSearch = currentScreen is MainViewModel.Screen.Search
                    val isLibrary = currentScreen is MainViewModel.Screen.Library
                    val isPlaylists = currentScreen is MainViewModel.Screen.Playlists
                    val isSettings = currentScreen is MainViewModel.Screen.Settings

                    NavigationBarItem(
                        selected = isHome,
                        onClick = { viewModel.navigateTo(MainViewModel.Screen.Home) },
                        icon = {
                            Icon(
                                if (isHome) Icons.Filled.Home else Icons.Outlined.Home,
                                contentDescription = "Home",
                                modifier = Modifier.size(22.dp)
                            )
                        },
                        label = {
                            Text(
                                "Home",
                                fontSize = 10.sp,
                                fontWeight = if (isHome) FontWeight.SemiBold else FontWeight.Normal
                            )
                        },
                        colors = navItemColors,
                        modifier = Modifier.testTag("nav_home")
                    )

                    NavigationBarItem(
                        selected = isSearch,
                        onClick = { viewModel.navigateTo(MainViewModel.Screen.Search) },
                        icon = {
                            Icon(
                                if (isSearch) Icons.Filled.Search else Icons.Outlined.Search,
                                contentDescription = "Search",
                                modifier = Modifier.size(22.dp)
                            )
                        },
                        label = {
                            Text(
                                "Search",
                                fontSize = 10.sp,
                                fontWeight = if (isSearch) FontWeight.SemiBold else FontWeight.Normal
                            )
                        },
                        colors = navItemColors,
                        modifier = Modifier.testTag("nav_search")
                    )

                    NavigationBarItem(
                        selected = isLibrary,
                        onClick = { viewModel.navigateTo(MainViewModel.Screen.Library) },
                        icon = {
                            Icon(
                                if (isLibrary) Icons.Filled.LibraryMusic else Icons.Outlined.LibraryMusic,
                                contentDescription = "Library",
                                modifier = Modifier.size(22.dp)
                            )
                        },
                        label = {
                            Text(
                                "Library",
                                fontSize = 10.sp,
                                fontWeight = if (isLibrary) FontWeight.SemiBold else FontWeight.Normal
                            )
                        },
                        colors = navItemColors,
                        modifier = Modifier.testTag("nav_library")
                    )

                    NavigationBarItem(
                        selected = isPlaylists,
                        onClick = { viewModel.navigateTo(MainViewModel.Screen.Playlists) },
                        icon = {
                            Icon(
                                if (isPlaylists) Icons.Filled.PlaylistPlay else Icons.Outlined.PlaylistPlay,
                                contentDescription = "Playlists",
                                modifier = Modifier.size(22.dp)
                            )
                        },
                        label = {
                            Text(
                                "Playlists",
                                fontSize = 10.sp,
                                fontWeight = if (isPlaylists) FontWeight.SemiBold else FontWeight.Normal
                            )
                        },
                        colors = navItemColors,
                        modifier = Modifier.testTag("nav_playlists")
                    )

                    NavigationBarItem(
                        selected = isSettings,
                        onClick = { viewModel.navigateTo(MainViewModel.Screen.Settings) },
                        icon = {
                            Icon(
                                if (isSettings) Icons.Filled.Settings else Icons.Outlined.Settings,
                                contentDescription = "Settings",
                                modifier = Modifier.size(22.dp)
                            )
                        },
                        label = {
                            Text(
                                "Settings",
                                fontSize = 10.sp,
                                fontWeight = if (isSettings) FontWeight.SemiBold else FontWeight.Normal
                            )
                        },
                        colors = navItemColors,
                        modifier = Modifier.testTag("nav_settings")
                    )
                }
            }
        },
        contentWindowInsets = WindowInsets.statusBars
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            AnimatedContent(
                targetState = currentScreen,
                transitionSpec = {
                    fadeIn(animationSpec = tween(200)) togetherWith fadeOut(animationSpec = tween(200))
                },
                label = "ScreenTransition"
            ) { screen ->
                val playTrackLambda = { track: com.example.pulse.domain.model.Track, list: List<com.example.pulse.domain.model.Track> ->
                    playbackConnection.playTrack(track, list)
                }

                when (screen) {
                    is MainViewModel.Screen.Home -> HomeScreen(
                        viewModel = viewModel,
                        onTrackSelect = playTrackLambda
                    )
                    is MainViewModel.Screen.Search -> SearchScreen(
                        viewModel = viewModel,
                        onTrackSelect = playTrackLambda
                    )
                    is MainViewModel.Screen.Library -> LibraryScreen(
                        viewModel = viewModel,
                        onTrackSelect = playTrackLambda
                    )
                    is MainViewModel.Screen.Playlists -> PlaylistsScreen(
                        viewModel = viewModel,
                        onTrackSelect = playTrackLambda
                    )
                    is MainViewModel.Screen.Settings -> SettingsScreen(
                        viewModel = viewModel
                    )
                    is MainViewModel.Screen.Wrapped -> MusicWrappedScreen(
                        viewModel = viewModel,
                        onTrackSelect = playTrackLambda
                    )
                }
            }
        }
    }

    AnimatedVisibility(
        visible = isPlayerExpanded,
        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
        modifier = Modifier.fillMaxSize()
    ) {
        PlayerScreen(
            playbackConnection = playbackConnection,
            onCollapse = { isPlayerExpanded = false },
            viewModel = viewModel
        )
    }

    if (isVoiceAssistantOpen) {
        VoiceCommandBottomSheet(
            viewModel = viewModel,
            onDismiss = { viewModel.closeVoiceAssistant() }
        )
    }

    selectedTrackForMenu?.let { track ->
        TrackActionsBottomSheet(
            track = track,
            viewModel = viewModel,
            onDismiss = { viewModel.dismissTrackMenu() },
            onAfterNavigate = { isPlayerExpanded = false }
        )
    }
}
