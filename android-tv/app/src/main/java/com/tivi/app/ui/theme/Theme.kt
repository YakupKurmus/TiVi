package com.tivi.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.tivi.app.data.model.AppColorTheme

data class TiViPalette(
    val obsidianBg: Color,
    val ambientGlow: Color,
    val charcoalBg: Color,
    val glassSurface: Color,
    val glassSurfaceSubtle: Color,
    val glassOverlay: Color,
    val glassBorder: Color,
    val glassBorderStrong: Color,
    val focusWhite: Color,
    val focusDarkText: Color,
    val accent: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val progressTrack: Color,
    val progressTrackOnWhite: Color,
    val starGold: Color,
    val liveDot: Color,
    val statusGreen: Color
)

private val AppleObsidianPalette = TiViPalette(
    obsidianBg = Color(0xFF0A0A0D),
    ambientGlow = Color(0xFF1C1C26),
    charcoalBg = Color(0xFF15151B),
    glassSurface = Color(0xB322222B),
    glassSurfaceSubtle = Color(0x6622222B),
    glassOverlay = Color(0xCC1C1C23),
    glassBorder = Color(0x2EFFFFFF),
    glassBorderStrong = Color(0x66FFFFFF),
    focusWhite = Color(0xFFFFFFFF),
    focusDarkText = Color(0xFF0E0E12),
    accent = Color(0xFF64B5F6),
    textPrimary = Color(0xFFF5F5F7),
    textSecondary = Color(0xB3EBEBF5),
    textMuted = Color(0x7AEBEBF5),
    progressTrack = Color(0x38FFFFFF),
    progressTrackOnWhite = Color(0x26000000),
    starGold = Color(0xFFFFD60A),
    liveDot = Color(0xFFFF453A),
    statusGreen = Color(0xFF32D74B)
)

private val TiviMateMidnightPalette = TiViPalette(
    obsidianBg = Color(0xFF0D141D),
    ambientGlow = Color(0xFF182534),
    charcoalBg = Color(0xFF131D29),
    glassSurface = Color(0xCC1A2736),
    glassSurfaceSubtle = Color(0x9916222F),
    glassOverlay = Color(0xD9101A25),
    glassBorder = Color(0x2B9EC5FE),
    glassBorderStrong = Color(0x66BBD6FA),
    focusWhite = Color(0xFFD6E4F7),       // Crisp light-ice TiviMate focus highlight
    focusDarkText = Color(0xFF0D1520),
    accent = Color(0xFF4FA8FF),           // Signature TiviMate active-channel / EPG blue
    textPrimary = Color(0xFFF3F7FC),
    textSecondary = Color(0xB8DCE7F5),
    textMuted = Color(0x80B0C4DE),
    progressTrack = Color(0x38DCE7F5),
    progressTrackOnWhite = Color(0x300D1520),
    starGold = Color(0xFFFFD60A),
    liveDot = Color(0xFFFF453A),
    statusGreen = Color(0xFF32D74B)
)

private val OledPurePalette = AppleObsidianPalette.copy(
    obsidianBg = Color(0xFF000000),
    ambientGlow = Color(0xFF09090D),
    charcoalBg = Color(0xFF0A0A0E),
    glassSurface = Color(0xCC111116),
    glassSurfaceSubtle = Color(0x8A0E0E13),
    glassOverlay = Color(0xD907070A),
    accent = Color(0xFFFFFFFF)
)

private val NordicSlatePalette = TiviMateMidnightPalette.copy(
    obsidianBg = Color(0xFF10161B),
    ambientGlow = Color(0xFF1B2A33),
    charcoalBg = Color(0xFF162027),
    glassSurface = Color(0xCC1E2C36),
    glassSurfaceSubtle = Color(0x99192630),
    focusWhite = Color(0xFFCCF5FA),
    focusDarkText = Color(0xFF0A181F),
    accent = Color(0xFF38D9F5)
)

private val CinemaGoldPalette = AppleObsidianPalette.copy(
    obsidianBg = Color(0xFF110E0B),
    ambientGlow = Color(0xFF261E14),
    charcoalBg = Color(0xFF1A1510),
    glassSurface = Color(0xCC241E17),
    glassSurfaceSubtle = Color(0x991E1912),
    glassOverlay = Color(0xD918130E),
    focusWhite = Color(0xFFFFE7B3),
    focusDarkText = Color(0xFF18120A),
    accent = Color(0xFFFFC145)
)

private val StreamQuartGoldPalette = TiViPalette(
    obsidianBg = Color(0xFF0A0F16),
    ambientGlow = Color(0xFF131D29),
    charcoalBg = Color(0xFF111822),
    glassSurface = Color(0xD9151F2B),
    glassSurfaceSubtle = Color(0xA6121B26),
    glassOverlay = Color(0xEB0E151E),
    glassBorder = Color(0x2EFFFFFF),
    glassBorderStrong = Color(0xFFE6C97A),
    focusWhite = Color(0xFFF3F6FA),
    focusDarkText = Color(0xFF0D1117),
    accent = Color(0xFFE6C97A),
    textPrimary = Color(0xFFF5F7FA),
    textSecondary = Color(0xB8DCE3EC),
    textMuted = Color(0x809AA8BA),
    progressTrack = Color(0x38DCE7F5),
    progressTrackOnWhite = Color(0x300D1117),
    starGold = Color(0xFFE6C97A),
    liveDot = Color(0xFFFF453A),
    statusGreen = Color(0xFF32D74B)
)

fun paletteFor(theme: AppColorTheme): TiViPalette = when (theme) {
    AppColorTheme.STREAMQUART_GOLD -> StreamQuartGoldPalette
    AppColorTheme.TIVIMATE_MIDNIGHT -> TiviMateMidnightPalette
    AppColorTheme.APPLE_OBSIDIAN -> AppleObsidianPalette
    AppColorTheme.OLED_PURE -> OledPurePalette
    AppColorTheme.NORDIC_SLATE -> NordicSlatePalette
    AppColorTheme.CINEMA_GOLD -> CinemaGoldPalette
}

/**
 * Reactive color facade backed by Compose State so changing the selected color theme
 * immediately updates every screen and overlay.
 */
object TiViColors {
    var activePalette by mutableStateOf(StreamQuartGoldPalette)

    val ObsidianBg: Color get() = activePalette.obsidianBg
    val AmbientGlow: Color get() = activePalette.ambientGlow
    val CharcoalBg: Color get() = activePalette.charcoalBg
    val GlassSurface: Color get() = activePalette.glassSurface
    val GlassSurfaceSubtle: Color get() = activePalette.glassSurfaceSubtle
    val GlassOverlay: Color get() = activePalette.glassOverlay
    val GlassBorder: Color get() = activePalette.glassBorder
    val GlassBorderStrong: Color get() = activePalette.glassBorderStrong
    val FocusWhite: Color get() = activePalette.focusWhite
    val FocusDarkText: Color get() = activePalette.focusDarkText
    val Accent: Color get() = activePalette.accent
    val TextPrimary: Color get() = activePalette.textPrimary
    val TextSecondary: Color get() = activePalette.textSecondary
    val TextMuted: Color get() = activePalette.textMuted
    val ProgressTrack: Color get() = activePalette.progressTrack
    val ProgressTrackOnWhite: Color get() = activePalette.progressTrackOnWhite
    val StarGold: Color get() = activePalette.starGold
    val LiveDot: Color get() = activePalette.liveDot
    val StatusGreen: Color get() = activePalette.statusGreen
}

@Composable
fun TiViTheme(
    colorTheme: AppColorTheme = AppColorTheme.TIVIMATE_MIDNIGHT,
    content: @Composable () -> Unit
) {
    val palette = paletteFor(colorTheme)
    TiViColors.activePalette = palette

    val scheme = darkColorScheme(
        primary = palette.focusWhite,
        onPrimary = palette.focusDarkText,
        secondary = palette.accent,
        background = palette.obsidianBg,
        onBackground = palette.textPrimary,
        surface = palette.charcoalBg,
        onSurface = palette.textPrimary,
        surfaceVariant = palette.glassSurface,
        onSurfaceVariant = palette.textSecondary,
        outline = palette.glassBorder
    )

    val typography = Typography(
        headlineLarge = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.SemiBold,
            fontSize = 30.sp,
            lineHeight = 36.sp,
            letterSpacing = (-0.4).sp,
            color = palette.textPrimary
        ),
        headlineMedium = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.SemiBold,
            fontSize = 22.sp,
            lineHeight = 28.sp,
            letterSpacing = (-0.2).sp,
            color = palette.textPrimary
        ),
        titleMedium = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.SemiBold,
            fontSize = 16.sp,
            lineHeight = 21.sp,
            color = palette.textPrimary
        ),
        bodyMedium = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Normal,
            fontSize = 14.sp,
            lineHeight = 19.sp,
            color = palette.textSecondary
        ),
        labelMedium = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            color = palette.textMuted
        )
    )

    MaterialTheme(
        colorScheme = scheme,
        typography = typography,
        content = content
    )
}
