package com.tivi.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import com.tivi.app.data.model.AppTab
import com.tivi.app.ui.theme.TiViColors
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun GlassAmbientBackground(content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier = Modifier
            .background(
                Brush.radialGradient(
                    colors = listOf(TiViColors.AmbientGlow, TiViColors.ObsidianBg),
                    radius = 1200f
                )
            ),
        content = content
    )
}

@Composable
fun ChannelLogoBox(
    logoUrl: String,
    name: String,
    size: Dp = 36.dp,
    onLightSurface: Boolean = false
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(8.dp))
            .background(if (onLightSurface) Color(0x18000000) else Color(0x28FFFFFF)),
        contentAlignment = Alignment.Center
    ) {
        if (logoUrl.isNotBlank()) {
            AsyncImage(
                model = logoUrl,
                contentDescription = name,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size(size - 4.dp)
                    .padding(2.dp)
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.LiveTv,
                contentDescription = null,
                tint = if (onLightSurface) TiViColors.FocusDarkText else TiViColors.TextPrimary,
                modifier = Modifier.size(size * 0.55f)
            )
        }
    }
}

@Composable
fun GlassPanel(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    backgroundColor: Color = TiViColors.GlassSurface,
    borderColor: Color = TiViColors.GlassBorder,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .shadow(elevation = 16.dp, shape = shape, clip = false)
            .clip(shape)
            .background(backgroundColor)
            .border(width = 1.dp, color = borderColor, shape = shape),
        content = content
    )
}

@Composable
fun TvGlassPillItem(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    shape: Shape = RoundedCornerShape(14.dp),
    onFocused: (() -> Unit)? = null
) {
    // Single FocusNode via clickable's MutableInteractionSource (prevents double D-Pad stops on TV)
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    LaunchedEffect(focused) {
        if (focused) onFocused?.invoke()
    }

    val scale by animateFloatAsState(if (focused) 1.04f else 1f, tween(140), label = "pillScale")
    val bgColor by animateColorAsState(
        when {
            focused -> TiViColors.FocusWhite
            selected -> Color(0x38FFFFFF)
            else -> Color.Transparent
        },
        tween(140),
        label = "pillBg"
    )
    val contentColor = if (focused) TiViColors.FocusDarkText else if (selected) TiViColors.TextPrimary else TiViColors.TextSecondary

    Row(
        modifier = modifier
            .scale(scale)
            .shadow(if (focused) 14.dp else 0.dp, shape)
            .clip(shape)
            .background(bgColor)
            .border(
                width = if (focused) 0.dp else if (selected) 1.dp else 0.dp,
                color = if (selected && !focused) TiViColors.GlassBorder else Color.Transparent,
                shape = shape
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(10.dp))
        }
        Text(
            text = text,
            color = contentColor,
            fontSize = 14.sp,
            fontWeight = if (focused || selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
fun TvActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    primary: Boolean = false
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (focused) 1.06f else 1f, tween(130), label = "btnScale")
    val bg by animateColorAsState(
        when {
            focused -> TiViColors.FocusWhite
            primary -> Color(0xCCFFFFFF)
            else -> TiViColors.GlassSurfaceSubtle
        },
        tween(130),
        label = "btnBg"
    )
    val fg = if (focused || primary) TiViColors.FocusDarkText else TiViColors.TextPrimary

    Row(
        modifier = modifier
            .scale(scale)
            .shadow(if (focused) 16.dp else 0.dp, CircleShape)
            .clip(CircleShape)
            .background(bg)
            .border(
                width = if (focused) 2.dp else if (primary) 0.dp else 1.dp,
                color = if (focused) TiViColors.FocusWhite else TiViColors.GlassBorder,
                shape = CircleShape
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 20.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = fg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
fun GlassProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    onLightSurface: Boolean = false
) {
    val track = if (onLightSurface) TiViColors.ProgressTrackOnWhite else TiViColors.ProgressTrack
    val fill = if (onLightSurface) TiViColors.FocusDarkText else TiViColors.FocusWhite
    Box(
        modifier = modifier
            .height(3.dp)
            .clip(CircleShape)
            .background(track)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .height(3.dp)
                .clip(CircleShape)
                .background(fill)
        )
    }
}

@Composable
fun GlassBadge(
    text: String,
    modifier: Modifier = Modifier,
    onLightSurface: Boolean = false
) {
    val bg = if (onLightSurface) Color(0x1A000000) else Color(0x26FFFFFF)
    val fg = if (onLightSurface) TiViColors.FocusDarkText else TiViColors.TextPrimary
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .padding(horizontal = 7.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = fg, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun RemoteHintChip(keyLabel: String, actionLabel: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0x2EFFFFFF))
                .padding(horizontal = 7.dp, vertical = 2.dp)
        ) {
            Text(keyLabel, color = TiViColors.TextPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
        Text(actionLabel, color = TiViColors.TextSecondary, fontSize = 11.sp)
    }
}

@Composable
fun TopPillNavBar(
    activeTab: AppTab,
    onSelectTab: (AppTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Brand mark
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(TiViColors.FocusWhite),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tv,
                    contentDescription = null,
                    tint = TiViColors.FocusDarkText,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = "TiVi",
                color = TiViColors.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        // Centered Apple TV segmented floating glass pill bar
        GlassPanel(
            cornerRadius = 50.dp,
            backgroundColor = TiViColors.GlassSurfaceSubtle
        ) {
            Row(
                modifier = Modifier.padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppTab.entries.forEach { tab ->
                    val icon = when (tab) {
                        AppTab.HOME -> Icons.Rounded.Home
                        AppTab.LIVE_TV -> Icons.Rounded.LiveTv
                        AppTab.MOVIES -> Icons.Rounded.Movie
                        AppTab.SERIES -> Icons.Rounded.Tv
                        AppTab.SEARCH -> Icons.Rounded.Search
                        AppTab.SETTINGS -> Icons.Rounded.Settings
                    }
                    TvGlassPillItem(
                        text = tab.label,
                        selected = tab == activeTab,
                        onClick = { onSelectTab(tab) },
                        icon = icon,
                        shape = CircleShape
                    )
                }
            }
        }

        LiveClockText()
    }
}

@Composable
fun LiveClockText(modifier: Modifier = Modifier) {
    val formatter = remember { SimpleDateFormat("HH:mm", Locale.GERMANY) }
    var timeText by remember { mutableStateOf(formatter.format(Date())) }
    LaunchedEffect(Unit) {
        while (true) {
            timeText = formatter.format(Date())
            delay(15_000L)
        }
    }
    Text(
        text = timeText,
        color = TiViColors.TextSecondary,
        fontSize = 15.sp,
        fontWeight = FontWeight.Medium,
        modifier = modifier
    )
}
