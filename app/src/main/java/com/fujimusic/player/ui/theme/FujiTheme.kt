package com.fujimusic.player.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * 1:1 Reference Obsidian & Acid-Lime Palette:
 * - Canvas: #0A0B0E (Pure deep obsidian black)
 * - Surface / Pill / Circle Button: #191B21 (Flat dark slate, borderless)
 * - Primary Accent: #D5EC52 (Vibrant chartreuse lime-yellow)
 * - Primary Ink: #FFFFFF
 * - Secondary Ink: #8E929E
 */
object FujiColors {
    val NightBase = Color(0xFF0A0B0E)
    val SurfaceCard = Color(0xFF15171D)
    val SurfaceElevated = Color(0xFF1C1E26)
    val Peach = Color(0xFFD5EC52) // Primary accent (Acid Lime-Yellow)
    val Cream = Color(0xFFFFFFFF) // Primary pure white ink
    val Lavender = Color(0xFF8E929E) // Secondary muted cool grey
    val Slate = Color(0xFF5A5E6B)
    val Indigo = Color(0xFF262934)

    val GlassFill = Color(0x28FFFFFF) // Soft translucent top buttons over ambient glow
    val GlassDarkFill = Color(0xDC242630) // Frosted floating pill on My Music
    val GlassBorder = Color(0x2EFFFFFF)
    val ActiveRowFill = Color(0x18D5EC52)
    val ActiveRowBorder = Color(0x38D5EC52)
    val TextTertiary = Color(0xFF6B6F7B)

    // Warm creamy ambient spotlight default (matches reference top glow when no cover art)
    val AmbientWarmTop = Color(0xFF9C8470)
    val AmbientWarmMid = Color(0xFF473A32)

    // Refined editorial dark/warm gradients for initial color cards (no harsh lines)
    val InitialCardPalettes: List<Pair<Color, Color>> = listOf(
        Pair(Color(0xFF8B6F5C), Color(0xFF2A211D)), // Warm Espresso / Taupe
        Pair(Color(0xFF4F667A), Color(0xFF19222C)), // Deep Slate Blue
        Pair(Color(0xFF6B5B7B), Color(0xFF211B29)), // Muted Plum
        Pair(Color(0xFF4F6E5D), Color(0xFF18241E)), // Sage Forest
        Pair(Color(0xFF8E635A), Color(0xFF2B1C19))  // Dusty Terracotta
    )
}

private val FujiDarkColorScheme = darkColorScheme(
    primary = FujiColors.Peach,
    onPrimary = FujiColors.NightBase,
    secondary = FujiColors.Slate,
    onSecondary = FujiColors.Cream,
    tertiary = FujiColors.Lavender,
    background = FujiColors.NightBase,
    onBackground = FujiColors.Cream,
    surface = FujiColors.SurfaceCard,
    onSurface = FujiColors.Cream,
    surfaceVariant = FujiColors.SurfaceElevated,
    onSurfaceVariant = FujiColors.Lavender,
    outline = FujiColors.GlassBorder
)

private val FujiTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 23.sp,
        lineHeight = 29.sp,
        letterSpacing = (-0.3).sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 15.5.sp,
        lineHeight = 21.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        lineHeight = 19.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontFeatureSettings = "tnum"
    )
)

@Composable
fun FujiMusicTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = FujiDarkColorScheme,
        typography = FujiTypography,
        content = content
    )
}
