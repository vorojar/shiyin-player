package com.fujimusic.player.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.fujimusic.player.model.LyricLine
import com.fujimusic.player.model.PlayMode
import com.fujimusic.player.model.Track
import com.fujimusic.player.ui.components.AmbientBlurredCoverBackdrop
import com.fujimusic.player.ui.components.GlassCircleButton
import com.fujimusic.player.ui.components.PlayingEqualizerIndicator
import com.fujimusic.player.ui.components.SleekProgressScrubber
import com.fujimusic.player.ui.components.TrackArtwork
import com.fujimusic.player.ui.components.VinylRecordDisc
import com.fujimusic.player.ui.components.formatDuration
import com.fujimusic.player.ui.theme.FujiColors
import com.fujimusic.player.viewmodel.PlayerUiState
import com.fujimusic.player.viewmodel.SleepTimerOption
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingScreen(
    uiState: PlayerUiState,
    onBack: () -> Unit,
    onToggleFavorite: (String) -> Unit,
    onAttachLyricsRequest: (String) -> Unit,
    onAdjustLyricOffset: (Long) -> Unit,
    onResetLyricOffset: () -> Unit,
    onSelectSleepTimer: (SleepTimerOption) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onTogglePlayMode: () -> Unit,
    onSelectQueueTrack: (Track) -> Unit
) {
    val track = uiState.currentTrack ?: return
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val dismissThresholdPx = with(density) { 120.dp.toPx() }
    val dragOffsetY = remember { Animatable(0f) }

    var showQueueSheet by remember { mutableStateOf(false) }
    var isFullScreenLyrics by remember(track.id) { mutableStateOf(false) }

    val hasLyrics = uiState.lyrics.isNotEmpty()
    if (!hasLyrics && isFullScreenLyrics) {
        isFullScreenLyrics = false
    }

    val palettePair = FujiColors.InitialCardPalettes[
        track.colorIndex.coerceIn(0, FujiColors.InitialCardPalettes.lastIndex)
    ]

    Box(
        modifier = Modifier
            .fillMaxSize()
            .offset { IntOffset(0, dragOffsetY.value.roundToInt().coerceAtLeast(0)) }
            .graphicsLayer {
                val progress = (dragOffsetY.value / (dismissThresholdPx * 3f)).coerceIn(0f, 1f)
                alpha = 1f - progress * 0.22f
            }
            .background(FujiColors.NightBase)
            .pointerInput(isFullScreenLyrics) {
                if (!isFullScreenLyrics) {
                    detectVerticalDragGestures(
                        onVerticalDrag = { _, dragAmount ->
                            val next = (dragOffsetY.value + dragAmount).coerceAtLeast(0f)
                            scope.launch { dragOffsetY.snapTo(next) }
                        },
                        onDragEnd = {
                            if (dragOffsetY.value > dismissThresholdPx) {
                                onBack()
                            } else {
                                scope.launch {
                                    dragOffsetY.animateTo(
                                        0f,
                                        spring(stiffness = Spring.StiffnessMediumLow)
                                    )
                                }
                            }
                        },
                        onDragCancel = {
                            scope.launch {
                                dragOffsetY.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
                            }
                        }
                    )
                }
            }
    ) {
        AmbientBlurredCoverBackdrop(
            artCachePath = track.artCachePath,
            topTint = palettePair.first,
            midTint = palettePair.second
        )

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            val isCompactHeight = maxHeight < 640.dp
            val isVeryCompactHeight = maxHeight < 540.dp
            val horizontalPad = if (maxWidth > 540.dp) 36.dp else 24.dp

            val playBtnSize = when {
                isVeryCompactHeight -> 58.dp
                isCompactHeight -> 64.dp
                else -> 68.dp
            }
            val skipBtnSize = when {
                isVeryCompactHeight -> 44.dp
                isCompactHeight -> 48.dp
                else -> 50.dp
            }
            val topBtnSize = if (isVeryCompactHeight) 40.dp else 44.dp

            val reservedForChrome = when {
                hasLyrics && isVeryCompactHeight -> 355.dp
                hasLyrics && isCompactHeight -> 400.dp
                hasLyrics -> 455.dp
                isVeryCompactHeight -> 270.dp
                isCompactHeight -> 305.dp
                else -> 345.dp
            }
            val maxArtByHeight = (maxHeight - reservedForChrome).coerceAtLeast(120.dp)
            val maxArtByWidth = (maxWidth - horizontalPad * 2) * 0.72f
            val artCap = if (hasLyrics) 236.dp else 268.dp
            val artSize = min(min(maxArtByHeight, maxArtByWidth), artCap).coerceAtLeast(120.dp)

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 540.dp)
                    .padding(horizontal = horizontalPad),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // 1:1 Symmetric Top Bar
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            top = if (isCompactHeight) 10.dp else 16.dp,
                            bottom = if (isCompactHeight) 8.dp else 14.dp
                        )
                ) {
                    GlassCircleButton(
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "返回歌单",
                        onClick = {
                            if (isFullScreenLyrics) isFullScreenLyrics = false else onBack()
                        },
                        size = topBtnSize,
                        containerColor = FujiColors.GlassFill,
                        borderColor = FujiColors.GlassBorder,
                        modifier = Modifier.align(Alignment.CenterStart)
                    )

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.align(Alignment.Center)
                    ) {
                        if (isFullScreenLyrics) {
                            Text(
                                text = track.title,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                color = FujiColors.Cream,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 200.dp)
                            )
                        }
                        if (uiState.sleepTimerOption != SleepTimerOption.OFF) {
                            val badgeText = if (uiState.sleepTimerOption == SleepTimerOption.END_OF_TRACK) {
                                "播完本曲停止"
                            } else {
                                "定时 ${formatDuration(uiState.sleepRemainingMs)}"
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                modifier = Modifier.clickable { showQueueSheet = true }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Bedtime,
                                    contentDescription = null,
                                    tint = FujiColors.Peach,
                                    modifier = Modifier.size(11.dp)
                                )
                                Text(
                                    text = badgeText,
                                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
                                    color = FujiColors.Peach
                                )
                            }
                        }
                    }

                    GlassCircleButton(
                        icon = if (track.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = if (track.isFavorite) "取消收藏" else "收藏歌曲",
                        contentColor = if (track.isFavorite) FujiColors.Peach else FujiColors.Cream,
                        size = topBtnSize,
                        containerColor = FujiColors.GlassFill,
                        borderColor = FujiColors.GlassBorder,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onToggleFavorite(track.id)
                        },
                        modifier = Modifier.align(Alignment.CenterEnd)
                    )
                }

                // Switch smoothly between Vinyl Record View and Full-Screen Immersive Lyrics View
                AnimatedContent(
                    targetState = isFullScreenLyrics && hasLyrics,
                    transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(200)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    label = "vinylLyricsToggle"
                ) { fullLyricsMode ->
                    if (fullLyricsMode) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            ScrollingLyricsSection(
                                lyrics = uiState.lyrics,
                                activeIndex = uiState.activeLyricIndex,
                                isFullScreen = true,
                                onSeekToLine = { line ->
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSeekTo((line.timeMs - uiState.lyricOffsetMs).coerceAtLeast(0L))
                                },
                                onToggleFullScreen = { isFullScreenLyrics = false },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            // Minimalist lyric timing micro-bar (-0.5s / offset / +0.5s / Back to Vinyl)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    OffsetChip("-0.5s") { onAdjustLyricOffset(-500L) }
                                    val sec = uiState.lyricOffsetMs / 1000.0
                                    val label = if (uiState.lyricOffsetMs == 0L) "同步" else "%+.1fs".format(sec)
                                    OffsetChip(
                                        text = label,
                                        highlighted = uiState.lyricOffsetMs != 0L,
                                        onClick = onResetLyricOffset
                                    )
                                    OffsetChip("+0.5s") { onAdjustLyricOffset(500L) }
                                }

                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(FujiColors.SurfaceElevated)
                                        .clickable { isFullScreenLyrics = false }
                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Album,
                                        contentDescription = "返回黑胶",
                                        tint = FujiColors.Peach,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = "黑胶",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = FujiColors.Cream
                                    )
                                }
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Spacer(modifier = Modifier.weight(if (hasLyrics) 0.30f else 0.75f))

                            VinylRecordDisc(
                                track = track,
                                size = artSize,
                                isPlaying = uiState.isPlaying
                            )

                            Spacer(modifier = Modifier.height(if (isCompactHeight) 18.dp else 28.dp))

                            Text(
                                text = track.title,
                                style = if (isCompactHeight) {
                                    MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp)
                                } else {
                                    MaterialTheme.typography.headlineMedium
                                },
                                color = FujiColors.Cream,
                                textAlign = TextAlign.Center,
                                maxLines = if (isCompactHeight) 1 else 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )
                            Spacer(modifier = Modifier.height(5.dp))
                            Text(
                                text = track.artist,
                                style = MaterialTheme.typography.bodyMedium,
                                color = FujiColors.Lavender,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )

                            if (hasLyrics) {
                                Spacer(modifier = Modifier.height(if (isCompactHeight) 10.dp else 18.dp))
                                ScrollingLyricsSection(
                                    lyrics = uiState.lyrics,
                                    activeIndex = uiState.activeLyricIndex,
                                    isFullScreen = false,
                                    onSeekToLine = { isFullScreenLyrics = true },
                                    onToggleFullScreen = { isFullScreenLyrics = true },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1.25f)
                                        .heightIn(min = if (isCompactHeight) 78.dp else 112.dp, max = 180.dp)
                                )
                            } else {
                                Spacer(modifier = Modifier.weight(0.95f))
                            }
                        }
                    }
                }

                // 1:1 Sleek Hairline Scrubber
                val durationMs = uiState.durationMs.coerceAtLeast(1L)
                var scrubOverrideFraction by remember { mutableStateOf<Float?>(null) }
                val liveFraction = (uiState.currentPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                val shownFraction = scrubOverrideFraction ?: liveFraction
                val shownPosMs = (shownFraction * durationMs).toLong()
                val remainingMs = (durationMs - shownPosMs).coerceAtLeast(0L)

                SleekProgressScrubber(
                    fraction = shownFraction,
                    onFractionChange = { scrubOverrideFraction = it },
                    onScrubFinished = { finalFrac ->
                        onSeekTo((finalFrac * durationMs).toLong())
                        scrubOverrideFraction = null
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = formatDuration(shownPosMs),
                        style = MaterialTheme.typography.labelMedium,
                        color = FujiColors.Lavender
                    )
                    Text(
                        text = "-${formatDuration(remainingMs)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = FujiColors.Lavender
                    )
                }

                Spacer(modifier = Modifier.height(if (isCompactHeight) 12.dp else 22.dp))

                // 1:1 Reference Bottom Controls Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = if (isCompactHeight) 16.dp else 28.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Box(
                        modifier = Modifier
                            .requiredSize(44.dp)
                            .clip(CircleShape)
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onTogglePlayMode()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (uiState.playMode == PlayMode.SINGLE_LOOP) {
                                Icons.Rounded.RepeatOne
                            } else {
                                Icons.Rounded.Repeat
                            },
                            contentDescription = if (uiState.playMode == PlayMode.SINGLE_LOOP) "单曲循环" else "顺序播放",
                            tint = if (uiState.playMode == PlayMode.SINGLE_LOOP) FujiColors.Peach else FujiColors.Cream.copy(alpha = 0.80f),
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    GlassCircleButton(
                        icon = Icons.Rounded.SkipPrevious,
                        contentDescription = "上一首",
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSkipPrevious()
                        },
                        size = skipBtnSize,
                        iconSize = 24.dp,
                        containerColor = FujiColors.SurfaceElevated,
                        borderColor = Color.Transparent
                    )

                    Box(
                        modifier = Modifier
                            .requiredSize(playBtnSize)
                            .clip(CircleShape)
                            .background(FujiColors.Peach)
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onTogglePlayPause()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (uiState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (uiState.isPlaying) "暂停" else "播放",
                            tint = FujiColors.NightBase,
                            modifier = Modifier.size(if (isCompactHeight) 30.dp else 32.dp)
                        )
                    }

                    GlassCircleButton(
                        icon = Icons.Rounded.SkipNext,
                        contentDescription = "下一首",
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSkipNext()
                        },
                        size = skipBtnSize,
                        iconSize = 24.dp,
                        containerColor = FujiColors.SurfaceElevated,
                        borderColor = Color.Transparent
                    )

                    Box(
                        modifier = Modifier
                            .requiredSize(44.dp)
                            .clip(CircleShape)
                            .clickable { showQueueSheet = true },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                            contentDescription = "播放列表与定时",
                            tint = if (uiState.sleepTimerOption != SleepTimerOption.OFF) FujiColors.Peach else FujiColors.Cream.copy(alpha = 0.80f),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }

    // Queue + Sleep Timer + Manual Lyrics Sheet
    if (showQueueSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showQueueSheet = false },
            sheetState = sheetState,
            containerColor = FujiColors.SurfaceCard,
            contentColor = FujiColors.Cream,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
            ) {
                // Sleep Timer Strip (perfect for flight/sleep playlists!)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bedtime,
                            contentDescription = null,
                            tint = FujiColors.Peach,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "睡眠定时关闭",
                            style = MaterialTheme.typography.titleMedium,
                            color = FujiColors.Cream
                        )
                    }
                    if (uiState.sleepTimerOption != SleepTimerOption.OFF) {
                        val remLabel = if (uiState.sleepTimerOption == SleepTimerOption.END_OF_TRACK) {
                            "本曲播完停止"
                        } else {
                            "剩余 ${formatDuration(uiState.sleepRemainingMs)}"
                        }
                        Text(
                            text = remLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = FujiColors.Peach
                        )
                    }
                }

                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(SleepTimerOption.entries) { option ->
                        val selected = uiState.sleepTimerOption == option
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(
                                    if (selected) FujiColors.Peach else FujiColors.SurfaceElevated
                                )
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectSleepTimer(option)
                                }
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = option.label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                color = if (selected) FujiColors.NightBase else FujiColors.Lavender
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "播放列表 (${uiState.currentQueue.size})",
                            style = MaterialTheme.typography.titleLarge,
                            color = FujiColors.Cream
                        )
                        Text(
                            text = if (uiState.playMode == PlayMode.SINGLE_LOOP) "单曲循环" else "顺序播放",
                            style = MaterialTheme.typography.labelMedium,
                            color = FujiColors.Peach
                        )
                    }

                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(FujiColors.SurfaceElevated)
                            .clickable {
                                showQueueSheet = false
                                onAttachLyricsRequest(track.id)
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lyrics,
                            contentDescription = "匹配本地歌词",
                            tint = FujiColors.Peach,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (hasLyrics) "更换歌词" else "匹配歌词",
                            style = MaterialTheme.typography.labelMedium,
                            color = FujiColors.Cream
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 20.dp)
                ) {
                    items(uiState.currentQueue, key = { it.id }) { item ->
                        val isCurrent = item.id == track.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (isCurrent) FujiColors.ActiveRowFill
                                    else Color.Transparent
                                )
                                .clickable {
                                    onSelectQueueTrack(item)
                                    showQueueSheet = false
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TrackArtwork(
                                track = item,
                                size = 42.dp,
                                shape = RoundedCornerShape(10.dp),
                                initialFontSize = 16.sp
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal
                                    ),
                                    color = if (isCurrent) FujiColors.Peach else FujiColors.Cream,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = item.artist,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = FujiColors.Lavender,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isCurrent) {
                                PlayingEqualizerIndicator(
                                    isPlaying = uiState.isPlaying,
                                    color = FujiColors.Peach
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OffsetChip(
    text: String,
    highlighted: Boolean = false,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (highlighted) FujiColors.Peach.copy(alpha = 0.22f) else FujiColors.SurfaceElevated)
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = if (highlighted) FujiColors.Peach else FujiColors.Lavender
        )
    }
}

@Composable
private fun ScrollingLyricsSection(
    lyrics: List<LyricLine>,
    activeIndex: Int,
    isFullScreen: Boolean,
    onSeekToLine: (LyricLine) -> Unit,
    onToggleFullScreen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()

    LaunchedEffect(activeIndex, isFullScreen) {
        if (activeIndex >= 0 && activeIndex < lyrics.size) {
            val offsetLines = if (isFullScreen) 3 else 1
            val targetIdx = (activeIndex - offsetLines).coerceAtLeast(0)
            listState.animateScrollToItem(index = targetIdx)
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithContent {
                drawContent()
                drawRect(
                    brush = Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.18f to Color.Black,
                        0.82f to Color.Black,
                        1.0f to Color.Transparent
                    ),
                    blendMode = BlendMode.DstIn
                )
            },
        contentPadding = PaddingValues(vertical = if (isFullScreen) 52.dp else 28.dp),
        verticalArrangement = Arrangement.spacedBy(if (isFullScreen) 16.dp else 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        itemsIndexed(lyrics) { index, line ->
            val isActive = index == activeIndex
            val textColor by animateColorAsState(
                targetValue = if (isActive) FujiColors.Cream else FujiColors.Cream.copy(alpha = 0.36f),
                animationSpec = tween(240),
                label = "lyricColor"
            )
            Text(
                text = line.text,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = when {
                        isFullScreen && isActive -> 20.sp
                        isFullScreen -> 16.sp
                        isActive -> 17.sp
                        else -> 14.sp
                    },
                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                    lineHeight = when {
                        isFullScreen && isActive -> 28.sp
                        isFullScreen -> 24.sp
                        isActive -> 24.sp
                        else -> 20.sp
                    }
                ),
                color = textColor,
                textAlign = TextAlign.Center,
                maxLines = if (isFullScreen) 3 else 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable {
                        if (isFullScreen) onSeekToLine(line) else onToggleFullScreen()
                    }
                    .padding(horizontal = 10.dp, vertical = 2.dp)
            )
        }
    }
}
