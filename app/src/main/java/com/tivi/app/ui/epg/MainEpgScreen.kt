package com.tivi.app.ui.epg

import android.view.KeyEvent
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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tivi.app.data.model.Channel
import com.tivi.app.data.model.EpgProgram
import com.tivi.app.ui.components.GlassBadge
import com.tivi.app.ui.components.GlassPanel
import com.tivi.app.ui.components.GlassProgressBar
import com.tivi.app.ui.components.RemoteHintChip
import com.tivi.app.ui.components.TvActionButton
import com.tivi.app.ui.components.TvGlassPillItem
import com.tivi.app.ui.theme.TiViColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MainEpgScreen(
    groups: List<String>,
    selectedGroup: String,
    channels: List<Channel>,
    selectedChannel: Channel?,
    programsForChannel: (Channel) -> List<EpgProgram>,
    currentProgramFor: (Channel?) -> EpgProgram?,
    onSelectGroup: (String) -> Unit,
    onFocusChannel: (Channel) -> Unit,
    onPlayChannel: (Channel) -> Unit,
    onToggleFavorite: (Channel) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeChannel = selectedChannel ?: channels.firstOrNull()
    val activeProgram = currentProgramFor(activeChannel)
    val now = remember { System.currentTimeMillis() }
    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.GERMANY) }
    val firstChannelFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { firstChannelFocus.requestFocus() }
    }

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Left floating Apple TV frosted-glass group sidebar
            GlassPanel(
                modifier = Modifier
                    .width(210.dp)
                    .fillMaxHeight(),
                cornerRadius = 24.dp,
                backgroundColor = TiViColors.GlassSurfaceSubtle
            ) {
                LazyColumn(
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(groups) { group ->
                        val icon = when {
                            group.equals("Favoriten", true) -> Icons.Rounded.Star
                            group.equals("Alle Sender", true) -> Icons.Rounded.Apps
                            group.contains("Sport", true) -> Icons.Rounded.SportsSoccer
                            group.contains("Kino", true) || group.contains("Film", true) -> Icons.Rounded.Movie
                            group.contains("Doku", true) -> Icons.Rounded.Public
                            group.contains("Kinder", true) -> Icons.Rounded.ChildCare
                            group.contains("Deutsch", true) -> Icons.Rounded.Tv
                            else -> Icons.Rounded.LiveTv
                        }
                        TvGlassPillItem(
                            text = group,
                            selected = group == selectedGroup,
                            onClick = { onSelectGroup(group) },
                            icon = icon,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // Right content area: top preview + info card, bottom horizontal EPG guide grid
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(168.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Live preview card
                    val previewInteraction = remember { MutableInteractionSource() }
                    val previewFocused by previewInteraction.collectIsFocusedAsState()
                    val previewScale by animateFloatAsState(if (previewFocused) 1.03f else 1f, tween(150), label = "prev")
                    Box(
                        modifier = Modifier
                            .weight(1.05f)
                            .fillMaxHeight()
                            .scale(previewScale)
                            .shadow(if (previewFocused) 20.dp else 12.dp, RoundedCornerShape(22.dp))
                            .clip(RoundedCornerShape(22.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(Color(0xFF1A2838), Color(0xFF0E141B))
                                )
                            )
                            .border(
                                width = if (previewFocused) 2.5.dp else 1.dp,
                                color = if (previewFocused) TiViColors.FocusWhite else TiViColors.GlassBorder,
                                shape = RoundedCornerShape(22.dp)
                            )
                            .clickable(
                                interactionSource = previewInteraction,
                                indication = null
                            ) { activeChannel?.let(onPlayChannel) }
                            .padding(18.dp)
                    ) {
                        Row(
                            modifier = Modifier.align(Alignment.TopStart),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(TiViColors.LiveDot)
                            )
                            Text(
                                text = "LIVE VORSCHAU",
                                color = TiViColors.TextPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            activeChannel?.let { GlassBadge(it.badge) }
                        }

                        Box(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(if (previewFocused) TiViColors.FocusWhite else Color(0xCCFFFFFF)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = "Abspielen",
                                tint = TiViColors.FocusDarkText,
                                modifier = Modifier.size(30.dp)
                            )
                        }

                        Column(modifier = Modifier.align(Alignment.BottomStart)) {
                            Text(
                                text = activeChannel?.name ?: "Kein Sender ausgewählt",
                                color = TiViColors.TextPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = activeProgram?.title ?: "Mit OK im Vollbild starten",
                                color = TiViColors.TextSecondary,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Now-playing frosted glass info card
                    GlassPanel(
                        modifier = Modifier
                            .weight(1.15f)
                            .fillMaxHeight(),
                        cornerRadius = 22.dp
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = "JETZT LÄUFT",
                                    color = TiViColors.TextMuted,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = activeProgram?.title ?: activeChannel?.name.orEmpty(),
                                    color = TiViColors.TextPrimary,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (activeProgram != null) {
                                    Text(
                                        text = "${timeFmt.format(Date(activeProgram.startTimeMillis))} – ${timeFmt.format(Date(activeProgram.endTimeMillis))}",
                                        color = TiViColors.TextSecondary,
                                        fontSize = 12.sp
                                    )
                                    Spacer(Modifier.height(3.dp))
                                    GlassProgressBar(
                                        progress = activeProgram.progressAt(now),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = activeProgram?.description.orEmpty().ifBlank { "Wähle einen Sender im TV-Guide per D-Pad und drücke OK." },
                                    color = TiViColors.TextSecondary,
                                    fontSize = 12.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                TvActionButton(
                                    text = "Vollbild",
                                    icon = Icons.Rounded.PlayArrow,
                                    primary = true,
                                    onClick = { activeChannel?.let(onPlayChannel) }
                                )
                                if (activeChannel != null) {
                                    TvActionButton(
                                        text = if (activeChannel.isFavorite) "Favorit" else "Merken",
                                        icon = Icons.Rounded.Star,
                                        onClick = { onToggleFavorite(activeChannel) }
                                    )
                                }
                            }
                        }
                    }
                }

                // Bottom EPG TV-Guide timeline rows
                GlassPanel(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    cornerRadius = 22.dp,
                    backgroundColor = TiViColors.GlassSurfaceSubtle
                ) {
                    if (channels.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = "Keine Sender in „$selectedGroup“",
                                color = TiViColors.TextMuted,
                                fontSize = 15.sp
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            itemsIndexed(channels, key = { _, it -> it.id }) { idx, channel ->
                                val programs = programsForChannel(channel)
                                EpgChannelRow(
                                    channel = channel,
                                    programs = programs,
                                    timeFmt = timeFmt,
                                    nowMillis = now,
                                    initialFocusModifier = if (idx == 0) Modifier.focusRequester(firstChannelFocus) else Modifier,
                                    onFocusChannel = { onFocusChannel(channel) },
                                    onSelectChannel = { onPlayChannel(channel) },
                                    onToggleFavorite = { onToggleFavorite(channel) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Subtle remote-control footer legend for Android TV / Fire TV
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RemoteHintChip("OK", "Vollbild starten")
            RemoteHintChip("▶ / Play", "Aktuellen Sender abspielen")
            RemoteHintChip("● Rot", "Favorit")
            RemoteHintChip("≡ Menü", "Einstellungen")
            RemoteHintChip("↩ Zurück", "Navigation")
        }
    }
}

@Composable
private fun EpgChannelRow(
    channel: Channel,
    programs: List<EpgProgram>,
    timeFmt: SimpleDateFormat,
    nowMillis: Long,
    initialFocusModifier: Modifier,
    onFocusChannel: () -> Unit,
    onSelectChannel: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Channel pill label with full Apple TV white focus highlight
        val labelInteraction = remember { MutableInteractionSource() }
        val labelFocused by labelInteraction.collectIsFocusedAsState()
        LaunchedEffect(labelFocused) {
            if (labelFocused) onFocusChannel()
        }
        val labelBg by animateColorAsState(
            if (labelFocused) TiViColors.FocusWhite else Color(0x45282834),
            tween(130),
            label = "chLabelBg"
        )
        val labelFg = if (labelFocused) TiViColors.FocusDarkText else TiViColors.TextPrimary
        val labelSub = if (labelFocused) Color(0xFF4A4A55) else TiViColors.TextMuted

        Row(
            modifier = Modifier
                .width(195.dp)
                .fillMaxHeight()
                .shadow(if (labelFocused) 12.dp else 0.dp, RoundedCornerShape(14.dp))
                .clip(RoundedCornerShape(14.dp))
                .background(labelBg)
                .border(
                    width = if (labelFocused) 0.dp else 1.dp,
                    color = TiViColors.GlassBorder,
                    shape = RoundedCornerShape(14.dp)
                )
                .then(initialFocusModifier)
                .onKeyEvent { ev ->
                    val n = ev.nativeKeyEvent
                    if (n.action == KeyEvent.ACTION_DOWN && (n.keyCode == KeyEvent.KEYCODE_PROG_RED || n.keyCode == KeyEvent.KEYCODE_BOOKMARK)) {
                        onToggleFavorite()
                        true
                    } else false
                }
                .clickable(
                    interactionSource = labelInteraction,
                    indication = null,
                    onClick = onSelectChannel
                )
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = channel.number.toString(),
                color = labelSub,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.width(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = channel.name,
                    color = labelFg,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = channel.badge,
                    color = labelSub,
                    fontSize = 10.sp
                )
            }
            if (channel.isFavorite) {
                Icon(
                    imageVector = Icons.Rounded.Star,
                    contentDescription = null,
                    tint = if (labelFocused) Color(0xFFB8860B) else TiViColors.StarGold,
                    modifier = Modifier.size(14.dp)
                )
            }
        }

        // Horizontal program tiles
        val rowPrograms = programs.ifEmpty {
            listOf(
                EpgProgram(
                    id = "fallback_${channel.id}",
                    channelKey = channel.tvgId,
                    title = "${channel.name} Live",
                    startTimeMillis = nowMillis - 15 * 60_000L,
                    endTimeMillis = nowMillis + 45 * 60_000L
                )
            )
        }
        LazyRow(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(rowPrograms, key = { it.id }) { prog ->
                val tileInteraction = remember { MutableInteractionSource() }
                val focused by tileInteraction.collectIsFocusedAsState()
                LaunchedEffect(focused) {
                    if (focused) onFocusChannel()
                }
                val bg by animateColorAsState(
                    if (focused) TiViColors.FocusWhite else Color(0x3D2E2E3A),
                    tween(130),
                    label = "epgBg"
                )
                val fg = if (focused) TiViColors.FocusDarkText else TiViColors.TextPrimary
                val sub = if (focused) Color(0xFF4A4A55) else TiViColors.TextMuted
                val isLive = prog.isLiveAt(nowMillis)
                Column(
                    modifier = Modifier
                        .width(if (isLive) 280.dp else 210.dp)
                        .fillMaxHeight()
                        .shadow(if (focused) 12.dp else 0.dp, RoundedCornerShape(14.dp))
                        .clip(RoundedCornerShape(14.dp))
                        .background(bg)
                        .border(
                            width = if (focused) 0.dp else 1.dp,
                            color = if (isLive) TiViColors.GlassBorderStrong else TiViColors.GlassBorder,
                            shape = RoundedCornerShape(14.dp)
                        )
                        .onKeyEvent { ev ->
                            val n = ev.nativeKeyEvent
                            if (n.action == KeyEvent.ACTION_DOWN && (n.keyCode == KeyEvent.KEYCODE_PROG_RED || n.keyCode == KeyEvent.KEYCODE_BOOKMARK)) {
                                onToggleFavorite()
                                true
                            } else false
                        }
                        .clickable(
                            interactionSource = tileInteraction,
                            indication = null,
                            onClick = onSelectChannel
                        )
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = prog.title,
                        color = fg,
                        fontSize = 13.sp,
                        fontWeight = if (focused || isLive) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${timeFmt.format(Date(prog.startTimeMillis))} – ${timeFmt.format(Date(prog.endTimeMillis))}",
                        color = sub,
                        fontSize = 11.sp
                    )
                    if (isLive) {
                        Spacer(Modifier.height(4.dp))
                        GlassProgressBar(
                            progress = prog.progressAt(nowMillis),
                            modifier = Modifier.fillMaxWidth(),
                            onLightSurface = focused
                        )
                    }
                }
            }
        }
    }
}
