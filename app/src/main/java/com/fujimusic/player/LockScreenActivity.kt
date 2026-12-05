package com.fujimusic.player

import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.fujimusic.player.data.MusicRepository
import com.fujimusic.player.model.LyricLine
import com.fujimusic.player.model.Track
import com.fujimusic.player.player.PlaybackService
import com.fujimusic.player.ui.theme.FujiColors
import com.fujimusic.player.ui.theme.FujiMusicTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class LockScreenActivity : ComponentActivity() {

    companion object {
        @Volatile
        var isVisible: Boolean = false
    }

    private var unlockReceiver: BroadcastReceiver? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        }

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )

        // Automatically finish when user unlocks via fingerprint/face/PIN so next lock always re-launches cleanly
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == Intent.ACTION_USER_PRESENT) {
                    finish()
                }
            }
        }
        unlockReceiver = receiver
        ContextCompat.registerReceiver(
            this,
            receiver,
            IntentFilter(Intent.ACTION_USER_PRESENT),
            ContextCompat.RECEIVER_EXPORTED
        )

        setContent {
            FujiMusicTheme {
                LockScreenPlayerContent(
                    onUnlockDismiss = { dismissLockScreen() }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        isVisible = true
        getSystemService(NotificationManager::class.java)
            ?.cancel(PlaybackService.LOCK_SCREEN_NOTIF_ID)
        val km = getSystemService(KeyguardManager::class.java)
        if (km != null && !km.isKeyguardLocked) {
            finish()
        }
    }

    override fun onPause() {
        isVisible = false
        super.onPause()
    }

    override fun onDestroy() {
        isVisible = false
        unlockReceiver?.let { runCatching { unregisterReceiver(it) } }
        unlockReceiver = null
        super.onDestroy()
    }

    private fun dismissLockScreen() {
        val km = getSystemService(KeyguardManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && km != null && km.isKeyguardLocked) {
            km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() {
                    finish()
                }

                override fun onDismissError() {
                    finish()
                }
            })
        } else {
            finish()
        }
    }
}

@Composable
private fun LockScreenPlayerContent(onUnlockDismiss: () -> Unit) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val repository = remember { MusicRepository(context) }

    var controller by remember { mutableStateOf<MediaController?>(null) }
    var tracks by remember { mutableStateOf<List<Track>>(emptyList()) }
    var currentTrack by remember { mutableStateOf<Track?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    var lyrics by remember { mutableStateOf<List<LyricLine>>(emptyList()) }
    var activeLyricText by remember { mutableStateOf<String?>(null) }
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val unlockThresholdPx = with(density) { 110.dp.toPx() }
    val dragOffsetX = remember { Animatable(0f) }

    // Live clock updater
    LaunchedEffect(Unit) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(1000L)
        }
    }

    // Load saved library & connect to PlaybackService
    DisposableEffect(context) {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()

        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val id = mediaItem?.mediaId ?: return
                currentTrack = tracks.find { it.id == id } ?: currentTrack
            }
        }

        scope.launch {
            tracks = repository.loadLibrary()
            controller?.currentMediaItem?.mediaId?.let { id ->
                currentTrack = tracks.find { it.id == id }
            }
        }

        future.addListener(
            {
                try {
                    val c = future.get()
                    controller = c
                    isPlaying = c.isPlaying
                    c.addListener(listener)
                    val id = c.currentMediaItem?.mediaId
                    if (id != null) {
                        currentTrack = tracks.find { it.id == id }
                    }
                } catch (_: Exception) {
                }
            },
            ContextCompat.getMainExecutor(context)
        )

        onDispose {
            controller?.removeListener(listener)
            MediaController.releaseFuture(future)
        }
    }

    // Load lyrics for current track
    LaunchedEffect(currentTrack?.id) {
        val t = currentTrack
        if (t == null) {
            lyrics = emptyList()
            activeLyricText = null
        } else {
            lyrics = repository.loadLyricsForTrack(t)
        }
    }

    // Sync active lyric line while playing
    LaunchedEffect(lyrics, isPlaying, controller) {
        val t = currentTrack ?: return@LaunchedEffect
        val offsetMs = repository.loadLyricOffsetMs(t.id)
        while (lyrics.isNotEmpty()) {
            val pos = (controller?.currentPosition ?: 0L) + offsetMs
            var lineText: String? = null
            for (line in lyrics) {
                if (line.timeMs <= pos + 120L) {
                    lineText = line.text
                } else {
                    break
                }
            }
            activeLyricText = lineText
            delay(250L)
        }
    }

    val coverBitmap by produceState<ImageBitmap?>(initialValue = null, key1 = currentTrack?.artCachePath) {
        value = withContext(Dispatchers.IO) {
            val path = currentTrack?.artCachePath ?: return@withContext null
            val file = File(path)
            if (!file.exists()) return@withContext null
            runCatching { BitmapFactory.decodeFile(path)?.asImageBitmap() }.getOrNull()
        }
    }

    val timeText = remember(nowMillis / 60_000L) {
        SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(nowMillis))
    }
    val dateText = remember(nowMillis / 60_000L) {
        SimpleDateFormat("M月d日 EEEE", Locale.CHINA).format(Date(nowMillis))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(FujiColors.NightBase)
            .offset { IntOffset(dragOffsetX.value.roundToInt().coerceAtLeast(0), 0) }
            .graphicsLayer {
                val p = (dragOffsetX.value / (unlockThresholdPx * 2.4f)).coerceIn(0f, 1f)
                alpha = 1f - p * 0.55f
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onHorizontalDrag = { _, dragAmount ->
                        val next = (dragOffsetX.value + dragAmount).coerceAtLeast(0f)
                        scope.launch { dragOffsetX.snapTo(next) }
                    },
                    onDragEnd = {
                        if (dragOffsetX.value > unlockThresholdPx) {
                            onUnlockDismiss()
                        } else {
                            scope.launch {
                                dragOffsetX.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
                            }
                        }
                    },
                    onDragCancel = {
                        scope.launch {
                            dragOffsetX.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
                        }
                    }
                )
            }
    ) {
        // Full-bleed album cover background fading gracefully into pure obsidian black
        if (coverBitmap != null) {
            Image(
                bitmap = coverBitmap!!,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.00f to Color.Black.copy(alpha = 0.42f),
                                0.35f to Color.Black.copy(alpha = 0.22f),
                                0.64f to FujiColors.NightBase.copy(alpha = 0.86f),
                                0.80f to FujiColors.NightBase,
                                1.00f to FujiColors.NightBase
                            )
                        )
                    )
            )
        } else {
            val pair = FujiColors.InitialCardPalettes[
                (currentTrack?.colorIndex ?: 0).coerceIn(0, FujiColors.InitialCardPalettes.lastIndex)
            ]
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.00f to pair.first.copy(alpha = 0.72f),
                                0.45f to pair.second.copy(alpha = 0.88f),
                                0.78f to FujiColors.NightBase,
                                1.00f to FujiColors.NightBase
                            )
                        )
                    )
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 28.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Upper-left Clock, Date, Track Title, Artist & current lyric line
            Column(modifier = Modifier.padding(top = 24.dp)) {
                Text(
                    text = timeText,
                    color = Color.White,
                    fontSize = 58.sp,
                    fontWeight = FontWeight.Light,
                    letterSpacing = (-1.5).sp
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = dateText,
                    color = Color.White.copy(alpha = 0.86f),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Normal
                )

                Spacer(modifier = Modifier.height(22.dp))

                Text(
                    text = currentTrack?.title ?: "拾音",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = currentTrack?.artist ?: "",
                    color = Color.White.copy(alpha = 0.74f),
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (!activeLyricText.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = activeLyricText!!,
                        color = FujiColors.Peach.copy(alpha = 0.94f),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Bottom 4 minimalist outlined control circles + Swipe to Unlock hint
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LockOutlineControlButton(
                        icon = Icons.Rounded.SkipPrevious,
                        contentDescription = "上一首",
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            controller?.let { c ->
                                if (c.hasPreviousMediaItem()) c.seekToPreviousMediaItem()
                                else if (c.mediaItemCount > 0) c.seekTo(c.mediaItemCount - 1, 0L)
                                c.play()
                            }
                        }
                    )

                    LockOutlineControlButton(
                        icon = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "暂停" else "播放",
                        size = 58.dp,
                        iconSize = 28.dp,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            controller?.let { c ->
                                if (c.isPlaying) c.pause() else c.play()
                            }
                        }
                    )

                    LockOutlineControlButton(
                        icon = Icons.Rounded.SkipNext,
                        contentDescription = "下一首",
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            controller?.let { c ->
                                if (c.hasNextMediaItem()) c.seekToNextMediaItem()
                                else if (c.mediaItemCount > 0) c.seekTo(0, 0L)
                                c.play()
                            }
                        }
                    )

                    val isFav = currentTrack?.isFavorite == true
                    LockOutlineControlButton(
                        icon = if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = if (isFav) "取消收藏" else "收藏",
                        tint = if (isFav) FujiColors.Peach else Color.White,
                        borderColor = if (isFav) FujiColors.Peach.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.72f),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            val target = currentTrack ?: return@LockOutlineControlButton
                            scope.launch {
                                val updated = tracks.map {
                                    if (it.id == target.id) it.copy(isFavorite = !it.isFavorite) else it
                                }
                                tracks = updated
                                currentTrack = target.copy(isFavorite = !target.isFavorite)
                                repository.saveLibrary(updated)
                            }
                        }
                    )
                }

                Spacer(modifier = Modifier.height(32.dp))

                Text(
                    text = ">>> 滑动解锁",
                    color = Color.White.copy(alpha = 0.66f),
                    fontSize = 14.sp,
                    letterSpacing = 1.sp,
                    modifier = Modifier
                        .clickable { onUnlockDismiss() }
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun LockOutlineControlButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    size: androidx.compose.ui.unit.Dp = 52.dp,
    iconSize: androidx.compose.ui.unit.Dp = 24.dp,
    tint: Color = Color.White,
    borderColor: Color = Color.White.copy(alpha = 0.72f)
) {
    Box(
        modifier = Modifier
            .requiredSize(size)
            .clip(CircleShape)
            .border(width = 1.2.dp, color = borderColor, shape = CircleShape)
            .background(Color.Black.copy(alpha = 0.22f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize)
        )
    }
}
