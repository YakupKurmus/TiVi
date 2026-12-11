package com.tivi.app.ui.theme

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
 * Apple TV (tvOS) inspired dark obsidian + frosted glass palette.
 * High-contrast white elevated focus states replace heavy neon blue accents.
 */
object TiViColors {
    val ObsidianBg = Color(0xFF0A0A0D)
    val CharcoalBg = Color(0xFF15151B)
    val GlassSurface = Color(0xB322222B)        // ~70% translucent glass
    val GlassSurfaceSubtle = Color(0x6622222B)  // ~40% subtle glass tile
    val GlassOverlay = Color(0xC91C1C23)        // Player overlay frosted panel
    val GlassBorder = Color(0x2EFFFFFF)         // 1px delicate white inner border
    val GlassBorderStrong = Color(0x66FFFFFF)
    val FocusWhite = Color(0xFFFFFFFF)
    val FocusDarkText = Color(0xFF0E0E12)
    val TextPrimary = Color(0xFFF5F5F7)
    val TextSecondary = Color(0xB3EBEBF5)
    val TextMuted = Color(0x7AEBEBF5)
    val ProgressTrack = Color(0x38FFFFFF)
    val ProgressTrackOnWhite = Color(0x26000000)
    val StarGold = Color(0xFFFFD60A)
    val LiveDot = Color(0xFFFF453A)
    val StatusGreen = Color(0xFF32D74B)
}

private val TiViDarkScheme = darkColorScheme(
    primary = TiViColors.FocusWhite,
    onPrimary = TiViColors.FocusDarkText,
    background = TiViColors.ObsidianBg,
    onBackground = TiViColors.TextPrimary,
    surface = TiViColors.CharcoalBg,
    onSurface = TiViColors.TextPrimary,
    surfaceVariant = TiViColors.GlassSurface,
    onSurfaceVariant = TiViColors.TextSecondary,
    outline = TiViColors.GlassBorder
)

private val TiViTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.4).sp,
        color = TiViColors.TextPrimary
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.2).sp,
        color = TiViColors.TextPrimary
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 21.sp,
        color = TiViColors.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 19.sp,
        color = TiViColors.TextSecondary
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = TiViColors.TextMuted
    )
)

@Composable
fun TiViTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = TiViDarkScheme,
        typography = TiViTypography,
        content = content
    )
}
