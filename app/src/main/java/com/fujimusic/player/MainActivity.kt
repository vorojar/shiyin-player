package com.fujimusic.player

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.unit.dp
import com.fujimusic.player.ui.components.rememberReduceMotion
import com.fujimusic.player.ui.screens.LibraryScreen
import com.fujimusic.player.ui.screens.NowPlayingScreen
import com.fujimusic.player.ui.theme.FujiColors
import com.fujimusic.player.ui.theme.FujiMusicTheme
import com.fujimusic.player.viewmodel.PlayerViewModel

class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_OPEN_NOW_PLAYING = "open_now_playing"
    }

    private val viewModel: PlayerViewModel by viewModels()
    private val openNowPlayingSignal = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleLaunchIntent(intent)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )

        setContent {
            FujiMusicTheme {
                FujiMusicApp(
                    viewModel = viewModel,
                    openNowPlayingSignal = openNowPlayingSignal.intValue
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLaunchIntent(intent)
    }

    private fun handleLaunchIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_OPEN_NOW_PLAYING, false) == true) {
            openNowPlayingSignal.intValue += 1
            intent.removeExtra(EXTRA_OPEN_NOW_PLAYING)
        }
    }
}

@Composable
private fun FujiMusicApp(
    viewModel: PlayerViewModel,
    openNowPlayingSignal: Int
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val uiState by viewModel.uiState.collectAsState()
    val reduceMotion = rememberReduceMotion()
    var showNowPlaying by remember { mutableStateOf(false) }
    var pendingLrcTrackId by remember { mutableStateOf<String?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(openNowPlayingSignal) {
        if (openNowPlayingSignal > 0) {
            showNowPlaying = true
        }
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            viewModel.importFolder(treeUri)
        }
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importFiles(uris)
        }
    }

    val lrcPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val targetId = pendingLrcTrackId
        pendingLrcTrackId = null
        if (uri != null && targetId != null) {
            viewModel.attachLyricsToTrack(targetId, uri)
        }
    }

    LaunchedEffect(uiState.statusMessage) {
        val msg = uiState.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(
            message = msg,
            duration = SnackbarDuration.Short
        )
        viewModel.clearStatusMessage()
    }

    LaunchedEffect(uiState.currentTrack) {
        if (uiState.currentTrack == null) {
            showNowPlaying = false
        }
    }

    BackHandler(enabled = showNowPlaying) {
        showNowPlaying = false
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = showNowPlaying && uiState.currentTrack != null,
            transitionSpec = {
                if (reduceMotion) {
                    fadeIn(tween(180)) togetherWith fadeOut(tween(160))
                } else if (targetState) {
                    // Depth sheet expansion: Now Playing rises & scales in while Library gently recedes
                    (slideInVertically(tween(340, easing = FastOutSlowInEasing)) { it / 3 } +
                        scaleIn(tween(340, easing = FastOutSlowInEasing), initialScale = 0.94f) +
                        fadeIn(tween(240))) togetherWith
                        (scaleOut(tween(280), targetScale = 0.96f) + fadeOut(tween(200)))
                } else {
                    (scaleIn(tween(280), initialScale = 0.96f) + fadeIn(tween(220))) togetherWith
                        (slideOutVertically(tween(300, easing = FastOutSlowInEasing)) { it / 3 } +
                            scaleOut(tween(300), targetScale = 0.94f) +
                            fadeOut(tween(200)))
                }
            },
            label = "screenTransition"
        ) { isNowPlaying ->
            if (isNowPlaying) {
                NowPlayingScreen(
                    uiState = uiState,
                    onBack = { showNowPlaying = false },
                    onToggleFavorite = viewModel::toggleFavorite,
                    onAttachLyricsRequest = { trackId ->
                        pendingLrcTrackId = trackId
                        lrcPickerLauncher.launch(arrayOf("*/*"))
                    },
                    onAdjustLyricOffset = viewModel::adjustLyricOffset,
                    onResetLyricOffset = viewModel::resetLyricOffset,
                    onSelectSleepTimer = viewModel::setSleepTimer,
                    onTogglePlayPause = viewModel::togglePlayPause,
                    onSkipPrevious = viewModel::skipPrevious,
                    onSkipNext = viewModel::skipNext,
                    onSeekTo = viewModel::seekTo,
                    onTogglePlayMode = viewModel::togglePlayMode,
                    onSelectQueueTrack = { track -> viewModel.playTrackEnsurePlaying(track, uiState.currentQueue) }
                )
            } else {
                LibraryScreen(
                    uiState = uiState,
                    onImportFolderClick = { folderPickerLauncher.launch(null) },
                    onImportFilesClick = { filePickerLauncher.launch(arrayOf("audio/*")) },
                    onFilterSelected = viewModel::setFilter,
                    onFolderSelected = viewModel::selectFolder,
                    onSearchQueryChanged = viewModel::setSearchQuery,
                    onSortOrderSelected = viewModel::setSortOrder,
                    onTrackRowClick = { track -> viewModel.playTrackEnsurePlaying(track, uiState.displayedTracks) },
                    onTrackPlayToggle = { track -> viewModel.playTrack(track, uiState.displayedTracks) },
                    onToggleFavorite = viewModel::toggleFavorite,
                    onAttachLyricsRequest = { trackId ->
                        pendingLrcTrackId = trackId
                        lrcPickerLauncher.launch(arrayOf("*/*"))
                    },
                    onRemoveTrack = viewModel::removeTrack,
                    onRemoveFolder = viewModel::removeFolder,
                    onCleanupInvalidTracks = viewModel::cleanupInvalidTracks,
                    onToggleLockScreen = viewModel::setLockScreenEnabled,
                    onOpenLockPermissions = {
                        val miuiIntent = Intent("miui.intent.action.APP_PERM_EDITOR").apply {
                            putExtra("extra_pkgname", context.packageName)
                        }
                        val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.fromParts("package", context.packageName, null)
                        }
                        runCatching { context.startActivity(miuiIntent) }
                            .onFailure { runCatching { context.startActivity(fallback) } }
                    },
                    onOpenNowPlaying = { showNowPlaying = true },
                    onTogglePlayPause = viewModel::togglePlayPause,
                    onClearLibrary = viewModel::clearLibrary
                )
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(
                    bottom = when {
                        showNowPlaying -> 104.dp
                        uiState.currentTrack != null -> 96.dp
                        else -> 24.dp
                    },
                    start = 20.dp,
                    end = 20.dp
                )
        ) { data ->
            Snackbar(
                snackbarData = data,
                containerColor = FujiColors.Indigo,
                contentColor = FujiColors.Cream,
                shape = RoundedCornerShape(16.dp)
            )
        }
    }
}
