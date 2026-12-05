package com.fujimusic.player.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.fujimusic.player.R
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fujimusic.player.model.LibraryFilter
import com.fujimusic.player.model.SortOrder
import com.fujimusic.player.model.Track
import com.fujimusic.player.ui.components.GlassCircleButton
import com.fujimusic.player.ui.components.PlayingEqualizerIndicator
import com.fujimusic.player.ui.components.TrackArtwork
import com.fujimusic.player.ui.components.formatDuration
import com.fujimusic.player.ui.components.rememberReduceMotion
import com.fujimusic.player.ui.theme.FujiColors
import com.fujimusic.player.viewmodel.PlayerUiState

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    uiState: PlayerUiState,
    onImportFolderClick: () -> Unit,
    onImportFilesClick: () -> Unit,
    onFilterSelected: (LibraryFilter) -> Unit,
    onFolderSelected: (String?) -> Unit,
    onSearchQueryChanged: (String) -> Unit,
    onSortOrderSelected: (SortOrder) -> Unit,
    onTrackRowClick: (Track) -> Unit,
    onTrackPlayToggle: (Track) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onAttachLyricsRequest: (String) -> Unit,
    onRemoveTrack: (String) -> Unit,
    onRemoveFolder: (String) -> Unit,
    onCleanupInvalidTracks: () -> Unit,
    onToggleLockScreen: (Boolean) -> Unit,
    onOpenLockPermissions: () -> Unit,
    onOpenNowPlaying: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onClearLibrary: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var showImportSheet by remember { mutableStateOf(false) }
    var showMoreSheet by remember { mutableStateOf(false) }
    var showClearConfirmDialog by remember { mutableStateOf(false) }
    var showSearchBar by remember { mutableStateOf(false) }
    var activeTrackMenu by remember { mutableStateOf<Track?>(null) }
    var activeFolderMenu by remember { mutableStateOf<String?>(null) }
    var pendingClearFolder by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(FujiColors.NightBase)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Top bar: Left = Import (+), Center = App Name + Live EQ, Right = Search + More (…)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 16.dp)
            ) {
                GlassCircleButton(
                    icon = Icons.Rounded.Add,
                    contentDescription = "导入音乐",
                    onClick = { showImportSheet = true },
                    containerColor = FujiColors.SurfaceElevated,
                    borderColor = Color.Transparent,
                    modifier = Modifier.align(Alignment.CenterStart)
                )

                // Centered title with subtle live equalizer return-to-now-playing pill when a track is active
                Row(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(50))
                        .clickable(enabled = uiState.currentTrack != null) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenNowPlaying()
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge,
                        color = FujiColors.Cream
                    )
                    if (uiState.currentTrack != null) {
                        PlayingEqualizerIndicator(
                            isPlaying = uiState.isPlaying,
                            color = FujiColors.Peach
                        )
                    }
                }

                Row(
                    modifier = Modifier.align(Alignment.CenterEnd),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlassCircleButton(
                        icon = if (showSearchBar) Icons.Rounded.Close else Icons.Rounded.Search,
                        contentDescription = if (showSearchBar) "关闭搜索" else "搜索歌曲",
                        onClick = {
                            showSearchBar = !showSearchBar
                            if (!showSearchBar) onSearchQueryChanged("")
                        },
                        containerColor = if (showSearchBar) FujiColors.Peach else FujiColors.SurfaceElevated,
                        contentColor = if (showSearchBar) FujiColors.NightBase else FujiColors.Cream,
                        borderColor = Color.Transparent
                    )
                    GlassCircleButton(
                        icon = Icons.Rounded.MoreHoriz,
                        contentDescription = "更多与设置",
                        onClick = { showMoreSheet = true },
                        containerColor = FujiColors.SurfaceElevated,
                        borderColor = Color.Transparent
                    )
                }
            }

            // Inline search bar toggled directly from top-right Search button
            AnimatedVisibility(visible = showSearchBar) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 12.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(FujiColors.SurfaceElevated)
                        .padding(horizontal = 16.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = FujiColors.Lavender,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (uiState.searchQuery.isEmpty()) {
                            Text(
                                text = "搜索歌名、歌手或文件夹…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = FujiColors.TextTertiary
                            )
                        }
                        BasicTextField(
                            value = uiState.searchQuery,
                            onValueChange = onSearchQueryChanged,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = FujiColors.Cream),
                            cursorBrush = SolidColor(FujiColors.Peach),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (uiState.searchQuery.isNotEmpty()) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "清空搜索词",
                            tint = FujiColors.Lavender,
                            modifier = Modifier
                                .size(20.dp)
                                .clickable { onSearchQueryChanged("") }
                        )
                    }
                }
            }

            // Filter pills + Sort cycle chip
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(LibraryFilter.entries) { filter ->
                    val isSelected = uiState.activeFilter == filter
                    FilterPill(
                        text = filter.label,
                        selected = isSelected,
                        onClick = { onFilterSelected(filter) }
                    )
                }

                if (uiState.tracks.size > 1) {
                    item {
                        val nextOrder = SortOrder.entries[
                            (uiState.sortOrder.ordinal + 1) % SortOrder.entries.size
                        ]
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(FujiColors.SurfaceElevated)
                                .clickable { onSortOrderSelected(nextOrder) }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Sort,
                                contentDescription = "切换排序",
                                tint = FujiColors.Lavender,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = uiState.sortOrder.label,
                                style = MaterialTheme.typography.bodyMedium,
                                color = FujiColors.Lavender
                            )
                        }
                    }
                }
            }

            // Folder sub-chips when "文件夹" filter is selected — supports long-press folder menu!
            if (uiState.activeFilter == LibraryFilter.FOLDERS && uiState.folders.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(uiState.folders, key = { it }) { folder ->
                        val selected = uiState.selectedFolder == folder
                        val folderCount = uiState.tracks.count { it.folderName == folder }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(
                                    if (selected) FujiColors.Cream.copy(alpha = 0.16f)
                                    else FujiColors.SurfaceCard
                                )
                                .combinedClickable(
                                    onClick = { onFolderSelected(folder) },
                                    onLongClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        activeFolderMenu = folder
                                    }
                                )
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = "$folder ($folderCount)",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) FujiColors.Peach else FujiColors.Lavender,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (uiState.isImporting) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(FujiColors.SurfaceElevated)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = FujiColors.Peach
                    )
                    Text(
                        text = "正在扫描音频、封面与匹配歌词…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = FujiColors.Cream
                    )
                }
            }

            val displayed = uiState.displayedTracks
            if (displayed.isEmpty() && !uiState.isImporting) {
                EmptyLibraryView(
                    isTotalEmpty = uiState.tracks.isEmpty(),
                    hasSearchQuery = uiState.searchQuery.isNotBlank(),
                    activeFilter = uiState.activeFilter,
                    onImportFolderClick = onImportFolderClick,
                    onImportFilesClick = onImportFilesClick,
                    onClearSearch = { onSearchQueryChanged("") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
            } else {
                // Clean open obsidian track list extending gracefully to the bottom (no mini-player bar)
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                        .drawWithContent {
                            drawContent()
                            drawRect(
                                brush = Brush.verticalGradient(
                                    0.00f to Color.Transparent,
                                    0.02f to Color.Black,
                                    0.95f to Color.Black,
                                    1.00f to Color.Transparent
                                ),
                                blendMode = BlendMode.DstIn
                            )
                        },
                    contentPadding = PaddingValues(
                        start = 20.dp,
                        end = 20.dp,
                        top = 6.dp,
                        bottom = 24.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(displayed, key = { it.id }) { track ->
                        val isCurrent = uiState.currentTrack?.id == track.id
                        TrackListRow(
                            track = track,
                            isCurrent = isCurrent,
                            isPlaying = isCurrent && uiState.isPlaying,
                            onRowClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onTrackRowClick(track)
                                onOpenNowPlaying()
                            },
                            onRowLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                activeTrackMenu = track
                            },
                            onPlayButtonClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onTrackPlayToggle(track)
                            }
                        )
                    }
                }
            }

            // Minimalist bottom current/last-played bar: artwork + title/artist + single Play/Pause button
            uiState.currentTrack?.let { current ->
                MiniNowPlayingBar(
                    track = current,
                    isPlaying = uiState.isPlaying,
                    onBarClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onOpenNowPlaying()
                    },
                    onPlayPauseClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onTogglePlayPause()
                    }
                )
            }
        }
    }

    // Pure Import Sheet (opened from top-left +)
    if (showImportSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showImportSheet = false },
            sheetState = sheetState,
            containerColor = FujiColors.SurfaceCard,
            contentColor = FujiColors.Cream,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "导入音乐",
                    style = MaterialTheme.typography.titleLarge,
                    color = FujiColors.Cream
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "支持 MP3、FLAC、WAV、M4A、AAC、OGG 本地音频",
                    style = MaterialTheme.typography.bodyMedium,
                    color = FujiColors.Lavender
                )
                Spacer(modifier = Modifier.height(18.dp))

                ImportActionRow(
                    icon = Icons.Rounded.FolderOpen,
                    title = "选择本地文件夹导入",
                    subtitle = "递归扫描音频并自动匹配同名 LRC 歌词",
                    accent = true,
                    onClick = {
                        showImportSheet = false
                        onImportFolderClick()
                    }
                )
                Spacer(modifier = Modifier.height(10.dp))
                ImportActionRow(
                    icon = Icons.Rounded.AudioFile,
                    title = "选择音频文件导入",
                    subtitle = "单选或多选本地音频文件加入歌单",
                    accent = false,
                    onClick = {
                        showImportSheet = false
                        onImportFilesClick()
                    }
                )
                Spacer(modifier = Modifier.height(22.dp))
            }
        }
    }

    // Settings & Library Maintenance Sheet (opened from top-right …)
    if (showMoreSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showMoreSheet = false },
            sheetState = sheetState,
            containerColor = FujiColors.SurfaceCard,
            contentColor = FujiColors.Cream,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "更多与设置",
                    style = MaterialTheme.typography.titleLarge,
                    color = FujiColors.Cream
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "长按列表中的歌曲或文件夹标签可单独管理",
                    style = MaterialTheme.typography.bodyMedium,
                    color = FujiColors.Lavender
                )
                Spacer(modifier = Modifier.height(18.dp))

                // Optional Full-Screen Album Lock Screen toggle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(FujiColors.SurfaceElevated)
                        .clickable { onToggleLockScreen(!uiState.lockScreenEnabled) }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .requiredSize(42.dp)
                            .clip(CircleShape)
                            .background(if (uiState.lockScreenEnabled) FujiColors.Peach else FujiColors.Indigo),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = "全屏专辑锁屏",
                            tint = if (uiState.lockScreenEnabled) FujiColors.NightBase else FujiColors.Cream,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "全屏专辑锁屏",
                            style = MaterialTheme.typography.titleMedium,
                            color = FujiColors.Cream
                        )
                        Text(
                            text = "锁屏亮屏时展示全屏封面、大时钟与当前歌词",
                            style = MaterialTheme.typography.labelMedium,
                            color = FujiColors.Lavender
                        )
                    }
                    Switch(
                        checked = uiState.lockScreenEnabled,
                        onCheckedChange = onToggleLockScreen,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = FujiColors.NightBase,
                            checkedTrackColor = FujiColors.Peach,
                            uncheckedThumbColor = FujiColors.Lavender,
                            uncheckedTrackColor = FujiColors.SurfaceCard
                        )
                    )
                }

                if (uiState.lockScreenEnabled) {
                    Spacer(modifier = Modifier.height(10.dp))
                    ImportActionRow(
                        icon = Icons.Rounded.Tune,
                        title = "去开启锁屏与后台弹出权限",
                        subtitle = "小米/澎湃 OS 需允许「锁屏显示」和「后台弹出界面」",
                        accent = false,
                        onClick = {
                            showMoreSheet = false
                            onOpenLockPermissions()
                        }
                    )
                }

                if (uiState.tracks.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    ImportActionRow(
                        icon = Icons.Rounded.CleaningServices,
                        title = "清理失效音频记录",
                        subtitle = "移除已被系统删除或移动的文件记录",
                        accent = false,
                        onClick = {
                            showMoreSheet = false
                            onCleanupInvalidTracks()
                        }
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    ImportActionRow(
                        icon = Icons.Rounded.DeleteOutline,
                        title = "清空全部歌单",
                        subtitle = "仅移除列表记录，不删除手机本地文件",
                        accent = false,
                        isDestructive = true,
                        onClick = {
                            showMoreSheet = false
                            showClearConfirmDialog = true
                        }
                    )
                }

                Spacer(modifier = Modifier.height(22.dp))
            }
        }
    }

    // Folder long-press management sheet
    activeFolderMenu?.let { folder ->
        val folderTracks = uiState.tracks.filter { it.folderName == folder }
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { activeFolderMenu = null },
            sheetState = sheetState,
            containerColor = FujiColors.SurfaceCard,
            contentColor = FujiColors.Cream,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .requiredSize(46.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(FujiColors.SurfaceElevated),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = FujiColors.Peach,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = folder,
                            style = MaterialTheme.typography.titleMedium,
                            color = FujiColors.Cream,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "共 ${folderTracks.size} 首歌曲",
                            style = MaterialTheme.typography.labelMedium,
                            color = FujiColors.Lavender
                        )
                    }
                }
                Spacer(modifier = Modifier.height(18.dp))

                if (folderTracks.isNotEmpty()) {
                    ImportActionRow(
                        icon = Icons.Rounded.PlayArrow,
                        title = "播放该文件夹",
                        subtitle = "从第 1 首开始按顺序播放",
                        accent = true,
                        onClick = {
                            onFolderSelected(folder)
                            onTrackRowClick(folderTracks.first())
                            onOpenNowPlaying()
                            activeFolderMenu = null
                        }
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                }

                ImportActionRow(
                    icon = Icons.Rounded.DeleteOutline,
                    title = "清空当前文件夹歌单",
                    subtitle = "仅从播放器移除这 ${folderTracks.size} 首记录，保留手机原文件",
                    accent = false,
                    isDestructive = true,
                    onClick = {
                        pendingClearFolder = folder
                        activeFolderMenu = null
                    }
                )
                Spacer(modifier = Modifier.height(22.dp))
            }
        }
    }

    // Single-track long-press management sheet
    activeTrackMenu?.let { target ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { activeTrackMenu = null },
            sheetState = sheetState,
            containerColor = FujiColors.SurfaceCard,
            contentColor = FujiColors.Cream,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TrackArtwork(
                        track = target,
                        size = 48.dp,
                        shape = RoundedCornerShape(12.dp),
                        initialFontSize = 19.sp
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = target.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = FujiColors.Cream,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${target.artist} · ${target.folderName}",
                            style = MaterialTheme.typography.labelMedium,
                            color = FujiColors.Lavender,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.height(18.dp))

                ImportActionRow(
                    icon = if (target.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    title = if (target.isFavorite) "取消收藏" else "加入收藏",
                    subtitle = if (target.isFavorite) "从收藏分组中移出" else "在收藏标签页中快速找到",
                    accent = false,
                    onClick = {
                        onToggleFavorite(target.id)
                        activeTrackMenu = null
                    }
                )
                Spacer(modifier = Modifier.height(10.dp))
                ImportActionRow(
                    icon = Icons.Rounded.Lyrics,
                    title = "手动匹配 LRC 歌词",
                    subtitle = if (target.lrcUriString != null) "已关联歌词文件，点击可重新选择" else "选择本地 .lrc 歌词文件绑定到此曲目",
                    accent = true,
                    onClick = {
                        val id = target.id
                        activeTrackMenu = null
                        onAttachLyricsRequest(id)
                    }
                )
                Spacer(modifier = Modifier.height(10.dp))
                ImportActionRow(
                    icon = Icons.Rounded.DeleteOutline,
                    title = "从歌单移除",
                    subtitle = "仅从播放器列表移除，保留手机原文件",
                    accent = false,
                    isDestructive = true,
                    onClick = {
                        onRemoveTrack(target.id)
                        activeTrackMenu = null
                    }
                )
                Spacer(modifier = Modifier.height(22.dp))
            }
        }
    }

    // Confirm clearing a single folder's playlist
    pendingClearFolder?.let { folder ->
        val count = uiState.tracks.count { it.folderName == folder }
        AlertDialog(
            onDismissRequest = { pendingClearFolder = null },
            containerColor = FujiColors.SurfaceCard,
            titleContentColor = FujiColors.Cream,
            textContentColor = FujiColors.Lavender,
            title = { Text("清空「$folder」？", style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(
                    "将从歌单中移除该文件夹下的 $count 首歌曲记录，不会删除手机本地存储的原始音频文件。",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRemoveFolder(folder)
                        pendingClearFolder = null
                    }
                ) {
                    Text(
                        "确认清空",
                        color = Color(0xFFFF8E8E),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingClearFolder = null }) {
                    Text("取消", color = FujiColors.Cream)
                }
            }
        )
    }

    // Confirm clearing entire library
    if (showClearConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showClearConfirmDialog = false },
            containerColor = FujiColors.SurfaceCard,
            titleContentColor = FujiColors.Cream,
            textContentColor = FujiColors.Lavender,
            title = { Text("清空全部歌单？", style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(
                    "将清空已导入的 ${uiState.tracks.size} 首歌曲记录与收藏标记，不会删除手机本地存储的原始音频文件。",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirmDialog = false
                        onClearLibrary()
                    }
                ) {
                    Text(
                        "确认清空",
                        color = Color(0xFFFF8E8E),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirmDialog = false }) {
                    Text("取消", color = FujiColors.Cream)
                }
            }
        )
    }
}

@Composable
private fun FilterPill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(
                if (selected) FujiColors.Peach else FujiColors.SurfaceElevated
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
            ),
            color = if (selected) FujiColors.NightBase else FujiColors.Lavender
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackListRow(
    track: Track,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onRowClick: () -> Unit,
    onRowLongClick: () -> Unit,
    onPlayButtonClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (isCurrent) FujiColors.ActiveRowFill else Color.Transparent)
            .combinedClickable(
                onClick = onRowClick,
                onLongClick = onRowLongClick
            )
            .padding(horizontal = if (isCurrent) 8.dp else 2.dp, vertical = if (isCurrent) 6.dp else 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(contentAlignment = Alignment.Center) {
            TrackArtwork(
                track = track,
                size = 56.dp,
                shape = RoundedCornerShape(14.dp),
                initialFontSize = 21.sp
            )
            if (isCurrent) {
                Box(
                    modifier = Modifier
                        .requiredSize(56.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.Black.copy(alpha = 0.48f)),
                    contentAlignment = Alignment.Center
                ) {
                    PlayingEqualizerIndicator(
                        isPlaying = isPlaying,
                        color = FujiColors.Peach
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.SemiBold
                ),
                color = if (isCurrent) FujiColors.Peach else FujiColors.Cream,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val metaText = buildString {
                append(track.artist)
                if (track.durationMs > 0L) {
                    append("  •  ")
                    append(formatDuration(track.durationMs))
                }
                if (isCurrent) {
                    append("  •  ")
                    append(if (isPlaying) "播放中" else "已暂停")
                }
            }
            Text(
                text = metaText,
                style = MaterialTheme.typography.labelMedium,
                color = FujiColors.Lavender,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(10.dp))

        Box(
            modifier = Modifier
                .requiredSize(42.dp)
                .clip(CircleShape)
                .background(
                    if (isCurrent) FujiColors.Peach else FujiColors.SurfaceElevated
                )
                .clickable(onClick = onPlayButtonClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (isPlaying) "暂停" else "播放",
                tint = if (isCurrent) FujiColors.NightBase else FujiColors.Cream,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun EmptyLibraryView(
    isTotalEmpty: Boolean,
    hasSearchQuery: Boolean,
    activeFilter: LibraryFilter,
    onImportFolderClick: () -> Unit,
    onImportFilesClick: () -> Unit,
    onClearSearch: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .requiredSize(72.dp)
                    .clip(CircleShape)
                    .background(FujiColors.SurfaceElevated),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (hasSearchQuery) Icons.Rounded.Search else Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = FujiColors.Peach,
                    modifier = Modifier.size(32.dp)
                )
            }
            Spacer(modifier = Modifier.height(20.dp))
            Text(
                text = when {
                    hasSearchQuery -> "未找到匹配的歌曲"
                    isTotalEmpty -> "导入你的本地音乐"
                    activeFilter == LibraryFilter.FAVORITES -> "还没有收藏的歌曲"
                    else -> "当前分组暂无歌曲"
                },
                style = MaterialTheme.typography.titleLarge,
                color = FujiColors.Cream
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = when {
                    hasSearchQuery -> "换一个关键词试试，或清空搜索条件"
                    isTotalEmpty -> "选择本地文件夹或音频文件，自动读取封面并匹配 LRC 歌词"
                    else -> "在播放页点击右上角爱心，或长按歌曲即可收藏"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = FujiColors.Lavender
            )

            if (hasSearchQuery) {
                Spacer(modifier = Modifier.height(22.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(FujiColors.Peach)
                        .clickable(onClick = onClearSearch)
                        .padding(horizontal = 24.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = "清空搜索",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = FujiColors.NightBase
                    )
                }
            } else if (isTotalEmpty) {
                Spacer(modifier = Modifier.height(26.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(FujiColors.Peach)
                            .clickable(onClick = onImportFolderClick)
                            .padding(horizontal = 20.dp, vertical = 13.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FolderOpen,
                                contentDescription = null,
                                tint = FujiColors.NightBase,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "选择文件夹",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = FujiColors.NightBase
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(FujiColors.SurfaceElevated)
                            .clickable(onClick = onImportFilesClick)
                            .padding(horizontal = 20.dp, vertical = 13.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AudioFile,
                                contentDescription = null,
                                tint = FujiColors.Cream,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "选择音频",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = FujiColors.Cream
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniNowPlayingBar(
    track: Track,
    isPlaying: Boolean,
    onBarClick: () -> Unit,
    onPlayPauseClick: () -> Unit
) {
    val reduceMotion = rememberReduceMotion()
    var rotationDegrees by remember(track.id) { mutableFloatStateOf(0f) }

    LaunchedEffect(isPlaying, reduceMotion, track.id) {
        if (!isPlaying || reduceMotion) return@LaunchedEffect
        var lastFrameNanos = withFrameNanos { it }
        while (true) {
            val nowNanos = withFrameNanos { it }
            val dtSec = ((nowNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.1f)
            lastFrameNanos = nowNanos
            rotationDegrees = (rotationDegrees + dtSec * (360f / 22f)) % 360f
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(FujiColors.SurfaceElevated)
            .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(22.dp))
            .clickable(onClick = onBarClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .requiredSize(44.dp)
                .graphicsLayer { rotationZ = rotationDegrees },
            contentAlignment = Alignment.Center
        ) {
            TrackArtwork(
                track = track,
                size = 44.dp,
                shape = CircleShape,
                initialFontSize = 17.sp
            )
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(FujiColors.NightBase)
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = FujiColors.Cream,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = track.artist,
                style = MaterialTheme.typography.labelMedium,
                color = FujiColors.Lavender,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Box(
            modifier = Modifier
                .requiredSize(42.dp)
                .clip(CircleShape)
                .background(FujiColors.Peach)
                .clickable(onClick = onPlayPauseClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (isPlaying) "暂停" else "播放",
                tint = FujiColors.NightBase,
                modifier = Modifier.size(21.dp)
            )
        }
    }
}

@Composable
private fun ImportActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Boolean,
    isDestructive: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(FujiColors.SurfaceElevated)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .requiredSize(42.dp)
                .clip(CircleShape)
                .background(
                    when {
                        accent -> FujiColors.Peach
                        isDestructive -> Color(0x33FF6B6B)
                        else -> FujiColors.Indigo
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = when {
                    accent -> FujiColors.NightBase
                    isDestructive -> Color(0xFFFF8E8E)
                    else -> FujiColors.Cream
                },
                modifier = Modifier.size(21.dp)
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = if (isDestructive) Color(0xFFFF8E8E) else FujiColors.Cream
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelMedium,
                color = FujiColors.Lavender
            )
        }
    }
}
