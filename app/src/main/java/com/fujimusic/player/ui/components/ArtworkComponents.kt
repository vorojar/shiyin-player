package com.fujimusic.player.ui.components

import android.graphics.BitmapFactory
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fujimusic.player.model.Track
import com.fujimusic.player.ui.theme.FujiColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun rememberReduceMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        try {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        } catch (_: Exception) {
            false
        }
    }
}

/**
 * Displays embedded MP3 album art if present; otherwise renders a silky editorial
 * initial color card (smooth gradient + soft radial highlight, zero harsh lines).
 */
@Composable
fun TrackArtwork(
    track: Track,
    size: Dp,
    shape: Shape = RoundedCornerShape(14.dp),
    initialFontSize: TextUnit = (size.value * 0.38f).sp,
    modifier: Modifier = Modifier
) {
    val bitmap by produceState<ImageBitmap?>(initialValue = null, key1 = track.artCachePath) {
        value = withContext(Dispatchers.IO) {
            val path = track.artCachePath ?: return@withContext null
            val file = File(path)
            if (!file.exists()) return@withContext null
            try {
                BitmapFactory.decodeFile(path)?.asImageBitmap()
            } catch (_: Exception) {
                null
            }
        }
    }

    Box(
        modifier = modifier
            .requiredSize(size)
            .clip(shape),
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap!!,
                contentDescription = track.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            val pair = FujiColors.InitialCardPalettes[
                track.colorIndex.coerceIn(0, FujiColors.InitialCardPalettes.lastIndex)
            ]
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            colors = listOf(pair.first, pair.second),
                            start = Offset(0f, 0f),
                            end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.22f),
                                Color.Transparent
                            ),
                            center = Offset(this.size.width * 0.28f, this.size.height * 0.24f),
                            radius = this.size.width * 0.72f
                        ),
                        radius = this.size.width * 0.72f,
                        center = Offset(this.size.width * 0.28f, this.size.height * 0.24f)
                    )
                }

                Text(
                    text = track.initialChar,
                    color = Color.White.copy(alpha = 0.92f),
                    fontSize = initialFontSize,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Physically grounded Vinyl Record Disc with top-mounted classic curved tonearm.
 * - Pivot bearing sits firmly ABOVE the spinning vinyl (never clipped by the disc shadow).
 * - Playing: tonearm swings smoothly down so the headshell rests on the outer black grooves (~0.83r).
 * - Paused: tonearm rotates counter-clockwise (-26°) completely clear off the vinyl rim (~1.22r).
 */
@Composable
fun VinylRecordDisc(
    track: Track,
    size: Dp,
    isPlaying: Boolean,
    modifier: Modifier = Modifier
) {
    val reduceMotion = rememberReduceMotion()
    val rotation = remember(track.id) { Animatable(0f) }
    val tonearmAngle by animateFloatAsState(
        targetValue = if (isPlaying) 0f else -26f,
        animationSpec = tween(
            durationMillis = if (reduceMotion) 0 else 460,
            easing = FastOutSlowInEasing
        ),
        label = "tonearmAngle"
    )

    LaunchedEffect(track.id, isPlaying, reduceMotion) {
        if (isPlaying && !reduceMotion) {
            while (true) {
                val start = rotation.value % 360f
                rotation.snapTo(start)
                rotation.animateTo(
                    targetValue = start + 360f,
                    animationSpec = tween(durationMillis = 22_000, easing = LinearEasing)
                )
            }
        }
    }

    val topArmClearance = (size * 0.22f).coerceIn(34.dp, 56.dp)
    val labelSize = size * 0.63f

    // Outer Box reserves clean space above the vinyl for the fixed pivot bearing (unclipped)
    Box(
        modifier = modifier
            .width(size)
            .height(size + topArmClearance),
        contentAlignment = Alignment.BottomCenter
    ) {
        // Circular vinyl disc with its own shadow (so the tonearm above is never clipped)
        Box(
            modifier = Modifier
                .requiredSize(size)
                .shadow(
                    elevation = 30.dp,
                    shape = CircleShape,
                    ambientColor = Color.Black,
                    spotColor = Color.Black
                )
                .clip(CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { rotationZ = rotation.value },
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val radius = this.size.minDimension / 2f
                    val center = Offset(this.size.width / 2f, this.size.height / 2f)

                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFF1A1C23),
                                Color(0xFF0E0F13),
                                Color(0xFF16181F),
                                Color(0xFF090A0D)
                            ),
                            center = center,
                            radius = radius
                        ),
                        radius = radius,
                        center = center
                    )

                    val innerFrac = 0.65f
                    val outerFrac = 0.96f
                    val grooveCount = 16
                    for (i in 0 until grooveCount) {
                        val t = i.toFloat() / (grooveCount - 1).toFloat()
                        val r = radius * (innerFrac + (outerFrac - innerFrac) * t)
                        val alpha = if (i % 3 == 0) 0.085f else 0.04f
                        drawCircle(
                            color = Color.White.copy(alpha = alpha),
                            radius = r,
                            center = center,
                            style = Stroke(width = 0.8.dp.toPx())
                        )
                    }

                    drawCircle(
                        color = Color.White.copy(alpha = 0.14f),
                        radius = radius - 0.75.dp.toPx(),
                        center = center,
                        style = Stroke(width = 1.2.dp.toPx())
                    )
                }

                Box(
                    modifier = Modifier
                        .requiredSize(labelSize)
                        .clip(CircleShape)
                        .border(2.5.dp, Color(0xFF0B0C0F), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    TrackArtwork(
                        track = track,
                        size = labelSize,
                        shape = CircleShape,
                        initialFontSize = (labelSize.value * 0.38f).sp
                    )
                }

                Box(
                    modifier = Modifier
                        .requiredSize((size.value * 0.052f).coerceIn(10f, 14f).dp)
                        .clip(CircleShape)
                        .background(Color(0xFF0A0B0E))
                        .border(1.2.dp, Color.White.copy(alpha = 0.26f), CircleShape)
                )
            }

            // Fixed studio specular sheen (stays stationary while vinyl spins underneath)
            Canvas(modifier = Modifier.fillMaxSize()) {
                val radius = this.size.minDimension / 2f
                val center = Offset(this.size.width / 2f, this.size.height / 2f)
                drawCircle(
                    brush = Brush.sweepGradient(
                        colorStops = arrayOf(
                            0.00f to Color.Transparent,
                            0.08f to Color.White.copy(alpha = 0.13f),
                            0.16f to Color.Transparent,
                            0.50f to Color.Transparent,
                            0.58f to Color.White.copy(alpha = 0.10f),
                            0.66f to Color.Transparent,
                            1.00f to Color.Transparent
                        ),
                        center = center
                    ),
                    radius = radius,
                    center = center
                )
            }
        }

        // Top-mounted classic curved tonearm (physically anchored above the vinyl disc)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = this.size.width
            val h = this.size.height
            val discR = w / 2f
            val topClearPx = h - w
            val cx = w / 2f
            val cy = topClearPx + discR

            // Pivot firmly mounted above the top edge of the vinyl
            val pivot = Offset(cx, topClearPx * 0.36f)
            val elbow = Offset(cx + discR * 0.34f, pivot.y + discR * 0.46f)
            // Playing position: rests cleanly in the middle of the outer black grooves (~0.83r)
            val headCenter = Offset(cx + discR * 0.66f, cy - discR * 0.50f)
            val armWidth = (w * 0.022f).coerceIn(3.6.dp.toPx(), 5.2.dp.toPx())
            val baseOuterR = (topClearPx * 0.34f).coerceIn(11.dp.toPx(), 16.dp.toPx())

            // Rotating curved tonearm + headshell around the fixed top pivot
            rotate(degrees = tonearmAngle, pivot = pivot) {
                val armPath = Path().apply {
                    moveTo(pivot.x, pivot.y)
                    quadraticTo(elbow.x, elbow.y, headCenter.x, headCenter.y)
                }
                val shadowPath = Path().apply {
                    moveTo(pivot.x + 2.dp.toPx(), pivot.y + 5.dp.toPx())
                    quadraticTo(
                        elbow.x + 2.dp.toPx(),
                        elbow.y + 5.dp.toPx(),
                        headCenter.x + 2.dp.toPx(),
                        headCenter.y + 5.dp.toPx()
                    )
                }

                // Soft drop shadow
                drawPath(
                    path = shadowPath,
                    color = Color.Black.copy(alpha = 0.45f),
                    style = Stroke(
                        width = armWidth * 1.35f,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )

                // Brushed silver-white tonearm shaft
                drawPath(
                    path = armPath,
                    brush = Brush.linearGradient(
                        colors = listOf(Color(0xFFF5F7FA), Color(0xFFC2C7D0), Color(0xFFEDF0F5)),
                        start = pivot,
                        end = headCenter
                    ),
                    style = Stroke(
                        width = armWidth,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )

                // Sleek rectangular headshell aligned along the arm tip
                val headW = w * 0.115f
                val headH = w * 0.056f
                rotate(degrees = 24f, pivot = headCenter) {
                    drawRoundRect(
                        color = Color.Black.copy(alpha = 0.48f),
                        topLeft = Offset(
                            headCenter.x - headW * 0.38f + 2.dp.toPx(),
                            headCenter.y - headH / 2f + 4.dp.toPx()
                        ),
                        size = Size(headW, headH),
                        cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                    )
                    drawRoundRect(
                        brush = Brush.linearGradient(
                            colors = listOf(Color(0xFFF6F8FB), Color(0xFFD0D5DE)),
                            start = Offset(headCenter.x - headW * 0.38f, headCenter.y - headH / 2f),
                            end = Offset(headCenter.x + headW * 0.62f, headCenter.y + headH / 2f)
                        ),
                        topLeft = Offset(headCenter.x - headW * 0.38f, headCenter.y - headH / 2f),
                        size = Size(headW, headH),
                        cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                    )
                    // Fine cartridge detail line on headshell
                    val lineX = headCenter.x + headW * 0.30f
                    drawLine(
                        color = Color(0xFF8E929E),
                        start = Offset(lineX, headCenter.y - headH * 0.28f),
                        end = Offset(lineX, headCenter.y + headH * 0.28f),
                        strokeWidth = 1.2.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    // Subtle status micro-dot (glows acid-lime when playing)
                    drawCircle(
                        color = if (isPlaying) FujiColors.Peach else Color(0xFF6B6F7B),
                        radius = 2.dp.toPx(),
                        center = Offset(headCenter.x - headW * 0.12f, headCenter.y)
                    )
                }
            }

            // Fixed concentric pivot bearing drawn on top so the arm visibly hinges inside it
            drawCircle(
                color = Color.Black.copy(alpha = 0.38f),
                radius = baseOuterR * 1.18f,
                center = pivot + Offset(0f, 2.dp.toPx())
            )
            drawCircle(
                color = Color(0xFF262932),
                radius = baseOuterR,
                center = pivot
            )
            drawCircle(
                color = Color(0xFFF2F4F8),
                radius = baseOuterR * 0.62f,
                center = pivot
            )
            drawCircle(
                color = Color(0xFF8E929E),
                radius = baseOuterR * 0.24f,
                center = pivot
            )
        }
    }
}

/**
 * 1:1 Reference Now Playing ambient backdrop:
 * Lush warm blurred halo in the top 48% melting smoothly into pure #0A0B0E obsidian black.
 */
@Composable
fun AmbientBlurredCoverBackdrop(
    artCachePath: String?,
    topTint: Color = FujiColors.AmbientWarmTop,
    midTint: Color = FujiColors.AmbientWarmMid,
    modifier: Modifier = Modifier
) {
    val blurredArt by produceState<ImageBitmap?>(initialValue = null, key1 = artCachePath) {
        value = withContext(Dispatchers.IO) {
            val path = artCachePath ?: return@withContext null
            val file = File(path)
            if (!file.exists()) return@withContext null
            try {
                val opts = BitmapFactory.Options().apply { inSampleSize = 8 }
                BitmapFactory.decodeFile(path, opts)?.asImageBitmap()
            } catch (_: Exception) {
                null
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(FujiColors.NightBase)
    ) {
        if (blurredArt != null) {
            val blurMod = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Modifier.fillMaxSize().blur(56.dp)
            } else {
                Modifier.fillMaxSize()
            }
            Image(
                bitmap = blurredArt!!,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = blurMod.alpha(0.75f)
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.00f to FujiColors.NightBase.copy(alpha = 0.22f),
                                0.34f to FujiColors.NightBase.copy(alpha = 0.48f),
                                0.54f to FujiColors.NightBase.copy(alpha = 0.92f),
                                0.64f to FujiColors.NightBase,
                                1.00f to FujiColors.NightBase
                            )
                        )
                    )
            )
        } else {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                drawRect(
                    brush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.00f to topTint.copy(alpha = 0.62f),
                            0.24f to midTint.copy(alpha = 0.56f),
                            0.46f to FujiColors.NightBase.copy(alpha = 0.94f),
                            0.56f to FujiColors.NightBase,
                            1.00f to FujiColors.NightBase
                        )
                    )
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            topTint.copy(alpha = 0.36f),
                            Color.Transparent
                        ),
                        center = Offset(w * 0.5f, h * 0.24f),
                        radius = w * 0.85f
                    ),
                    radius = w * 0.85f,
                    center = Offset(w * 0.5f, h * 0.24f)
                )
            }
        }
    }
}

/**
 * 1:1 Reference ultra-sleek hairline progress scrubber:
 * 3dp smooth line + clean 12dp glowing chartreuse dot thumb.
 */
@Composable
fun SleekProgressScrubber(
    fraction: Float,
    onFractionChange: (Float) -> Unit,
    onScrubFinished: (Float) -> Unit,
    modifier: Modifier = Modifier,
    activeColor: Color = FujiColors.Peach,
    inactiveColor: Color = Color(0xFF2A2C34)
) {
    var widthPx by remember { mutableFloatStateOf(1f) }
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(fraction) }
    val displayFraction = (if (isDragging) dragFraction else fraction).coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(28.dp)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val target = (offset.x / widthPx).coerceIn(0f, 1f)
                    onFractionChange(target)
                    onScrubFinished(target)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        dragFraction = (offset.x / widthPx).coerceIn(0f, 1f)
                        onFractionChange(dragFraction)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        dragFraction = (change.position.x / widthPx).coerceIn(0f, 1f)
                        onFractionChange(dragFraction)
                    },
                    onDragEnd = {
                        isDragging = false
                        onScrubFinished(dragFraction)
                    },
                    onDragCancel = {
                        isDragging = false
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
        ) {
            val centerY = size.height / 2f
            val trackHeight = 3.dp.toPx()
            val thumbRadius = (if (isDragging) 7.5.dp else 5.8.dp).toPx()
            val usableW = (size.width - thumbRadius * 2).coerceAtLeast(1f)
            val thumbX = thumbRadius + usableW * displayFraction

            drawLine(
                color = inactiveColor,
                start = Offset(thumbRadius, centerY),
                end = Offset(size.width - thumbRadius, centerY),
                strokeWidth = trackHeight,
                cap = StrokeCap.Round
            )

            drawLine(
                color = activeColor,
                start = Offset(thumbRadius, centerY),
                end = Offset(thumbX, centerY),
                strokeWidth = trackHeight,
                cap = StrokeCap.Round
            )

            drawCircle(
                color = activeColor.copy(alpha = 0.25f),
                radius = thumbRadius * 1.75f,
                center = Offset(thumbX, centerY)
            )

            drawCircle(
                color = activeColor,
                radius = thumbRadius,
                center = Offset(thumbX, centerY)
            )
        }
    }
}

@Composable
fun PlayingEqualizerIndicator(
    isPlaying: Boolean,
    color: Color = FujiColors.Peach,
    modifier: Modifier = Modifier
) {
    val reduceMotion = rememberReduceMotion()
    val animateBars = isPlaying && !reduceMotion

    val transition = rememberInfiniteTransition(label = "eq")
    val bar1 by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(420, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "b1"
    )
    val bar2 by transition.animateFloat(
        initialValue = 0.95f,
        targetValue = 0.30f,
        animationSpec = infiniteRepeatable(
            animation = tween(520, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "b2"
    )
    val bar3 by transition.animateFloat(
        initialValue = 0.40f,
        targetValue = 0.88f,
        animationSpec = infiniteRepeatable(
            animation = tween(360, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "b3"
    )

    val heights = when {
        animateBars -> listOf(bar1, bar2, bar3)
        isPlaying -> listOf(0.55f, 0.92f, 0.65f)
        else -> listOf(0.32f, 0.55f, 0.32f)
    }

    Row(
        modifier = modifier.height(15.dp),
        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        heights.forEach { frac ->
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height((15f * frac).dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(color)
            )
        }
    }
}

@Composable
fun GlassCircleButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    iconSize: Dp = 20.dp,
    containerColor: Color = FujiColors.GlassFill,
    contentColor: Color = FujiColors.Cream,
    borderColor: Color = Color.Transparent
) {
    val borderMod = if (borderColor != Color.Transparent) {
        Modifier.border(width = 0.75.dp, color = borderColor, shape = CircleShape)
    } else {
        Modifier
    }
    Box(
        modifier = modifier
            .requiredSize(size)
            .clip(CircleShape)
            .background(containerColor)
            .then(borderMod)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = contentColor,
            modifier = Modifier.size(iconSize)
        )
    }
}

fun formatDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "%d:%02d".format(min, sec)
}
