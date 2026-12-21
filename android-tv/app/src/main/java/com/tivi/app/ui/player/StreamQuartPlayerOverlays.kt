package com.tivi.app.ui.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tivi.app.data.model.Channel
import com.tivi.app.data.model.ChannelOverlayMode
import com.tivi.app.data.model.EpgProgram
import com.tivi.app.data.model.HistoryEntry
import com.tivi.app.ui.components.ChannelLogoBox
import com.tivi.app.ui.components.GlassProgressBar
import com.tivi.app.ui.components.StreamQuartBottomHintBar
import com.tivi.app.ui.components.StreamQuartTopClock
import com.tivi.app.ui.epg.DrawerMenuRow
import com.tivi.app.ui.epg.StreamQuartRightDrawer
import com.tivi.app.ui.input.RemoteKeyDetector
import com.tivi.app.ui.input.SixKeyHandlers
import com.tivi.app.ui.input.sixKeyControls
import com.tivi.app.ui.theme.TiViColors
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Zustand A (RECHTS lang): Schwebende Programminfo-Box oben rechts über dem Vollbild-Video.
 */
@Composable
fun StreamQuartProgramInfoBox(
    channel: Channel?,
    program: EpgProgram?,
    cleanName: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.GERMANY) }
    val now = System.currentTimeMillis()
    Box(
        modifier = modifier
            .width(380.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xE80E151E))
            .border(1.2.dp, TiViColors.Accent.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
            .clickable(onClick = onDismiss)
            .padding(18.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                channel?.let {
                    ChannelLogoBox(it.logoUrl, cleanName, size = 34.dp)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = program?.title ?: cleanName,
                        color = TiViColors.TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (program != null) {
                        Text(
                            text = "${timeFmt.format(Date(program.startTimeMillis))} – ${timeFmt.format(Date(program.endTimeMillis))}  •  Noch ${program.remainingMinutesAt(now)} Min",
                            color = TiViColors.Accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
            if (program != null && program.isLiveAt(now)) {
                GlassProgressBar(progress = program.progressAt(now), modifier = Modifier.fillMaxWidth())
            }
            Text(
                text = program?.description.orEmpty().ifBlank { "Keine Programminformationen verfügbar." },
                color = TiViColors.TextSecondary,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                maxLines = 5,
                overflow = TextOverflow.Ellipsis
            )
            StreamQuartBottomHintBar("Zurück · Schließen")
        }
    }
}

/**
 * Zustand B (OK kurz): StreamQuart Info- & Kontrollpanel mit Recent Channels, Catch-up-Scrubber und runder Aktionsleiste.
 */
@Composable
fun StreamQuartInfoControlPanel(
    channel: Channel?,
    cleanName: String,
    currentProgram: EpgProgram?,
    nextProgram: EpgProgram?,
    recentChannels: List<Channel>,
    currentProgramFor: (Channel) -> EpgProgram?,
    cleanChannelName: (Channel) -> String,
    isPlaying: Boolean,
    isCatchUp: Boolean,
    isVod: Boolean,
    videoResolutionLabel: String,
    audioLabel: String,
    subtitleLabel: String,
    audioSyncMs: Int,
    aspectRatioLabel: String,
    sleepTimerLabel: String,
    keyDetector: RemoteKeyDetector,
    onSwitchChannel: (Channel) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekStep: (Long) -> Unit,
    onReturnToLive: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenChannelList: () -> Unit,
    onOpenHistory: () -> Unit,
    onToggleMultiview: () -> Unit,
    onEnterPip: () -> Unit,
    onOpenAudioTracks: () -> Unit,
    onCycleAudioSync: () -> Unit,
    onOpenSubtitleTracks: () -> Unit,
    onCycleAspectRatio: () -> Unit,
    onCycleSleepTimer: () -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenExternalPlayer: () -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.GERMANY) }
    val now = System.currentTimeMillis()
    val firstActionFocus = remember { FocusRequester() }
    val favActionFocus = remember { FocusRequester() }
    val firstRecentFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { firstActionFocus.requestFocus() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0x99000000), Color.Transparent, Color(0xCC0A0F16), Color(0xF50A0F16))
                )
            )
            .sixKeyControls(
                detector = keyDetector,
                handlers = SixKeyHandlers(
                    onBackShort = { onDismiss(); true }
                )
            )
    ) {
        // Top header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(horizontal = 32.dp, vertical = 20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = channel?.let { "${it.group}  •  $cleanName" } ?: cleanName,
                color = TiViColors.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium
            )
            StreamQuartTopClock()
        }

        // Bottom OSD stack
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(horizontal = 32.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Program metadata + Logo
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                channel?.let {
                    ChannelLogoBox(it.logoUrl, cleanName, size = 54.dp)
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = currentProgram?.title ?: cleanName,
                        color = TiViColors.TextPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (currentProgram != null) {
                            Text(
                                text = "${timeFmt.format(Date(currentProgram.startTimeMillis))} – ${timeFmt.format(Date(currentProgram.endTimeMillis))}",
                                color = TiViColors.TextSecondary,
                                fontSize = 13.sp
                            )
                            GlassProgressBar(progress = currentProgram.progressAt(now), modifier = Modifier.width(120.dp))
                            Text(
                                text = "${currentProgram.remainingMinutesAt(now)} Min",
                                color = TiViColors.TextSecondary,
                                fontSize = 13.sp
                            )
                        }
                        Text(
                            text = "${channel?.number ?: ""} | $cleanName",
                            color = TiViColors.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        OsdBadge(channel?.badge ?: "HD")
                        OsdBadge(videoResolutionLabel)
                        if (isCatchUp) OsdBadge("CATCH-UP", highlight = true)
                    }
                    if (nextProgram != null) {
                        Text(
                            text = "Danach ${timeFmt.format(Date(nextProgram.startTimeMillis))}  ${nextProgram.title}",
                            color = TiViColors.TextMuted,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Catch-up / VOD Scrubber Bar
            if (isCatchUp || isVod) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0x28FFFFFF))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    CircleIconAction(
                        icon = Icons.Rounded.SkipPrevious,
                        label = "-30s",
                        onClick = { onSeekStep(-30_000L) },
                        keyDetector = keyDetector,
                        onLeftLong = { onSeekStep(-120_000L); true }
                    )
                    CircleIconAction(
                        icon = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        label = if (isPlaying) "Pause" else "Play",
                        onClick = onTogglePlayPause,
                        keyDetector = keyDetector
                    )
                    CircleIconAction(
                        icon = Icons.Rounded.SkipNext,
                        label = "+30s",
                        onClick = { onSeekStep(30_000L) },
                        keyDetector = keyDetector,
                        onRightLong = { onSeekStep(120_000L); true }
                    )
                    if (isCatchUp) {
                        CircleIconAction(
                            icon = Icons.Rounded.RadioButtonChecked,
                            label = "LIVE",
                            onClick = onReturnToLive,
                            keyDetector = keyDetector
                        )
                    }
                }
            }

            // Recent Channels Horizontal Cards (StreamQuart style)
            if (recentChannels.isNotEmpty() && !isVod) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(vertical = 2.dp)
                ) {
                    itemsIndexed(recentChannels, key = { _, ch -> ch.id }) { idx, rc ->
                        val rcProg = currentProgramFor(rc)
                        val rcInteraction = remember { MutableInteractionSource() }
                        val rcFocused by rcInteraction.collectIsFocusedAsState()
                        Column(
                            modifier = Modifier
                                .width(146.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (rcFocused) Color(0x30E6C97A) else Color(0xCC131B24))
                                .border(
                                    width = if (rcFocused) 1.5.dp else 0.8.dp,
                                    color = if (rcFocused) TiViColors.Accent else Color(0x28FFFFFF),
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .then(if (idx == 0) Modifier.focusRequester(firstRecentFocus) else Modifier)
                                .focusable(interactionSource = rcInteraction)
                                .clickable(interactionSource = rcInteraction, indication = null) {
                                    onSwitchChannel(rc)
                                }
                                .padding(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ChannelLogoBox(rc.logoUrl, cleanChannelName(rc), size = 34.dp)
                            Text(
                                text = rcProg?.title ?: cleanChannelName(rc),
                                color = TiViColors.TextPrimary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (rcProg != null && rcProg.isLiveAt(now)) {
                                GlassProgressBar(progress = rcProg.progressAt(now), modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
            }

            // Bottom Circular Action Icons (StreamQuart + TiviMate cyclic jump to Favorite Star)
            data class ActionSpec(
                val icon: ImageVector,
                val label: String,
                val active: Boolean = false,
                val isFirst: Boolean = false,
                val isFav: Boolean = false,
                val onClick: () -> Unit
            )
            val actions = listOf(
                ActionSpec(Icons.Rounded.Search, "Suchen", isFirst = true, onClick = onOpenSearch),
                ActionSpec(Icons.AutoMirrored.Rounded.List, "Senderliste", onClick = onOpenChannelList),
                ActionSpec(Icons.Rounded.History, "Verlauf", onClick = onOpenHistory),
                ActionSpec(Icons.Rounded.GridView, "Multi-View", onClick = onToggleMultiview),
                ActionSpec(Icons.Rounded.PictureInPictureAlt, "Bild-in-Bild", onClick = onEnterPip),
                ActionSpec(Icons.Rounded.Videocam, videoResolutionLabel, onClick = {}),
                ActionSpec(Icons.Rounded.Audiotrack, audioLabel, onClick = onOpenAudioTracks),
                ActionSpec(Icons.Rounded.Speed, "$audioSyncMs ms", onClick = onCycleAudioSync),
                ActionSpec(Icons.Rounded.Subtitles, subtitleLabel, onClick = onOpenSubtitleTracks),
                ActionSpec(Icons.Rounded.AspectRatio, aspectRatioLabel, onClick = onCycleAspectRatio),
                ActionSpec(Icons.Rounded.Timer, sleepTimerLabel, onClick = onCycleSleepTimer),
                ActionSpec(Icons.AutoMirrored.Rounded.OpenInNew, "Extern", onClick = onOpenExternalPlayer),
                ActionSpec(Icons.Rounded.Settings, "Einstellungen", onClick = onOpenSettings),
                ActionSpec(
                    icon = if (channel?.isFavorite == true) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    label = "Favorit",
                    active = channel?.isFavorite == true,
                    isFav = true,
                    onClick = onToggleFavorite
                )
            )

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(horizontal = 4.dp)
            ) {
                itemsIndexed(actions, key = { idx, a -> "${idx}_${a.label}" }) { _, act ->
                    val mod = when {
                        act.isFirst -> Modifier.focusRequester(firstActionFocus)
                        act.isFav -> Modifier.focusRequester(favActionFocus)
                        else -> Modifier
                    }
                    CircleIconAction(
                        icon = act.icon,
                        label = act.label,
                        active = act.active,
                        onClick = act.onClick,
                        keyDetector = keyDetector,
                        onLeftShort = if (act.isFirst) {
                            { runCatching { favActionFocus.requestFocus() }; true }
                        } else null,
                        modifier = mod
                    )
                }
            }
        }
    }
}

@Composable
private fun OsdBadge(text: String, highlight: Boolean = false) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(if (highlight) TiViColors.Accent else Color(0x2EFFFFFF))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            color = if (highlight) TiViColors.FocusDarkText else TiViColors.TextPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun CircleIconAction(
    icon: ImageVector,
    label: String,
    active: Boolean = false,
    keyDetector: RemoteKeyDetector,
    onLeftShort: (() -> Boolean)? = null,
    onLeftLong: (() -> Boolean)? = null,
    onRightLong: (() -> Boolean)? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val bg by animateColorAsState(
        when {
            focused -> Color(0x38E6C97A)
            active -> Color(0x28E6C97A)
            else -> Color(0x24FFFFFF)
        },
        tween(120),
        label = "circleBg"
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier.width(74.dp)
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(CircleShape)
                .background(bg)
                .border(
                    width = if (focused) 1.6.dp else 0.8.dp,
                    color = if (focused) TiViColors.Accent else Color(0x30FFFFFF),
                    shape = CircleShape
                )
                .sixKeyControls(
                    detector = keyDetector,
                    handlers = SixKeyHandlers(
                        onLeftShort = onLeftShort,
                        onLeftLong = onLeftLong,
                        onRightLong = onRightLong,
                        onOkShort = { onClick(); true }
                    )
                )
                .focusable(interactionSource = interaction)
                .clickable(interactionSource = interaction, indication = null, onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (focused || active) TiViColors.Accent else TiViColors.TextPrimary,
                modifier = Modifier.size(21.dp)
            )
        }
        Text(
            text = label,
            color = if (focused) TiViColors.TextPrimary else TiViColors.TextSecondary,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Zustand D (LINKS kurz = Overlay-Modus, LINKS lang = Vorschau-Modus) inkl. Catch-up-Spalten (Sendungen + Tage).
 */
@Composable
fun StreamQuartChannelOverlayColumns(
    mode: ChannelOverlayMode,
    groups: List<String>,
    selectedGroup: String,
    channels: List<Channel>,
    selectedChannel: Channel?,
    programsForChannel: (Channel) -> List<EpgProgram>,
    cleanChannelName: (Channel) -> String,
    keyDetector: RemoteKeyDetector,
    onSelectGroup: (String) -> Unit,
    onPreviewChannel: (Channel) -> Unit,
    onPlayChannelFullscreen: (Channel) -> Unit,
    onPlayCatchUpProgram: (Channel, EpgProgram) -> Unit,
    onDismiss: () -> Unit
) {
    var showGroupsCol by remember { mutableStateOf(false) }
    var catchUpChannel by remember { mutableStateOf<Channel?>(null) }
    var showDaysCol by remember { mutableStateOf(false) }
    var selectedDayOffset by remember { mutableIntStateOf(0) } // 0 = today, -1 = yesterday, ...
    var previewedId by remember { mutableStateOf(selectedChannel?.id) }

    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.GERMANY) }
    val dayFmt = remember { SimpleDateFormat("EE d. MMM", Locale.GERMANY) }
    val channelFocus = remember { FocusRequester() }
    val groupFocus = remember { FocusRequester() }
    val programFocus = remember { FocusRequester() }
    val dayFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) { runCatching { channelFocus.requestFocus() } }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (mode == ChannelOverlayMode.PREVIEW) Color(0xCC0A0F16) else Color(0x55000000))
            .sixKeyControls(
                detector = keyDetector,
                handlers = SixKeyHandlers(
                    onBackShort = {
                        when {
                            showDaysCol -> showDaysCol = false
                            catchUpChannel != null -> catchUpChannel = null
                            showGroupsCol -> showGroupsCol = false
                            else -> onDismiss()
                        }
                        true
                    }
                )
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .background(Color(0xEB0E151E))
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Optional Groups Column (opened via LINKS from channel list)
            if (showGroupsCol) {
                Column(modifier = Modifier.width(200.dp).fillMaxHeight()) {
                    Text("Gruppen", color = TiViColors.Accent, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 10.dp))
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        itemsIndexed(groups, key = { _, g -> g }) { idx, grp ->
                            val interaction = remember { MutableInteractionSource() }
                            val focused by interaction.collectIsFocusedAsState()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (focused) Color(0x28E6C97A) else Color.Transparent)
                                    .border(if (focused) 1.2.dp else 0.dp, if (focused) TiViColors.Accent else Color.Transparent, RoundedCornerShape(8.dp))
                                    .then(if (grp == selectedGroup || idx == 0) Modifier.focusRequester(groupFocus) else Modifier)
                                    .sixKeyControls(
                                        detector = keyDetector,
                                        handlers = SixKeyHandlers(
                                            onRightShort = {
                                                onSelectGroup(grp)
                                                showGroupsCol = false
                                                true
                                            },
                                            onOkShort = {
                                                onSelectGroup(grp)
                                                showGroupsCol = false
                                                true
                                            }
                                        )
                                    )
                                    .focusable(interactionSource = interaction)
                                    .clickable(interactionSource = interaction, indication = null) {
                                        onSelectGroup(grp)
                                        showGroupsCol = false
                                    }
                                    .padding(horizontal = 10.dp, vertical = 9.dp)
                            ) {
                                Text(grp, color = if (focused || grp == selectedGroup) TiViColors.TextPrimary else TiViColors.TextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }

            // Channels Column
            Column(modifier = Modifier.width(280.dp).fillMaxHeight()) {
                Text(selectedGroup, color = TiViColors.TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 10.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    itemsIndexed(channels, key = { _, c -> c.id }) { idx, ch ->
                        val interaction = remember { MutableInteractionSource() }
                        val focused by interaction.collectIsFocusedAsState()
                        val active = ch.id == selectedChannel?.id
                        val prog = programsForChannel(ch).firstOrNull()
                        val cName = cleanChannelName(ch)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (focused) TiViColors.FocusWhite else if (active) Color(0x20FFFFFF) else Color.Transparent)
                                .then(if (active || (selectedChannel == null && idx == 0)) Modifier.focusRequester(channelFocus) else Modifier)
                                .sixKeyControls(
                                    detector = keyDetector,
                                    handlers = SixKeyHandlers(
                                        onLeftShort = { showGroupsCol = true; true },
                                        onRightShort = if (ch.hasCatchUp) {
                                            {
                                                catchUpChannel = ch
                                                selectedDayOffset = 0
                                                true
                                            }
                                        } else null,
                                        onOkShort = {
                                            if (mode == ChannelOverlayMode.OVERLAY) {
                                                onPlayChannelFullscreen(ch)
                                            } else {
                                                if (previewedId != ch.id) {
                                                    previewedId = ch.id
                                                    onPreviewChannel(ch)
                                                } else {
                                                    onPlayChannelFullscreen(ch)
                                                }
                                            }
                                            true
                                        },
                                        onOkDouble = {
                                            onPlayChannelFullscreen(ch)
                                            true
                                        }
                                    )
                                )
                                .focusable(interactionSource = interaction)
                                .clickable(interactionSource = interaction, indication = null) {
                                    onPlayChannelFullscreen(ch)
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ChannelLogoBox(ch.logoUrl, cName, size = 32.dp, onLightSurface = focused)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${ch.number}  $cName",
                                    color = if (focused) TiViColors.FocusDarkText else TiViColors.TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (prog != null) {
                                    Text(
                                        text = prog.title,
                                        color = if (focused) TiViColors.FocusDarkText.copy(alpha = 0.75f) else TiViColors.Accent,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (ch.hasCatchUp) {
                                Icon(
                                    imageVector = Icons.Rounded.History,
                                    contentDescription = "Catch-up",
                                    tint = if (focused) TiViColors.FocusDarkText else TiViColors.TextMuted,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Catch-up Program List Column (opened with RECHTS on Catch-up channel)
            val cuCh = catchUpChannel
            if (cuCh != null) {
                LaunchedEffect(cuCh.id) { runCatching { programFocus.requestFocus() } }
                val programs = programsForChannel(cuCh)
                Column(modifier = Modifier.width(270.dp).fillMaxHeight()) {
                    Text(
                        text = "${cleanChannelName(cuCh)} • Sendungen",
                        color = TiViColors.Accent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        itemsIndexed(programs, key = { idx, p -> "${idx}_${p.id}" }) { idx, prog ->
                            val interaction = remember { MutableInteractionSource() }
                            val focused by interaction.collectIsFocusedAsState()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (focused) Color(0x28E6C97A) else Color.Transparent)
                                    .border(if (focused) 1.2.dp else 0.dp, if (focused) TiViColors.Accent else Color.Transparent, RoundedCornerShape(8.dp))
                                    .then(if (idx == 0) Modifier.focusRequester(programFocus) else Modifier)
                                    .sixKeyControls(
                                        detector = keyDetector,
                                        handlers = SixKeyHandlers(
                                            onLeftShort = {
                                                catchUpChannel = null
                                                showDaysCol = false
                                                true
                                            },
                                            onRightShort = { showDaysCol = true; true },
                                            onOkShort = {
                                                if (mode == ChannelOverlayMode.OVERLAY) {
                                                    onPlayCatchUpProgram(cuCh, prog)
                                                } else {
                                                    onPreviewChannel(cuCh)
                                                }
                                                true
                                            },
                                            onOkDouble = { onPlayCatchUpProgram(cuCh, prog); true }
                                        )
                                    )
                                    .focusable(interactionSource = interaction)
                                    .clickable(interactionSource = interaction, indication = null) {
                                        onPlayCatchUpProgram(cuCh, prog)
                                    }
                                    .padding(horizontal = 10.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(timeFmt.format(Date(prog.startTimeMillis)), color = TiViColors.TextMuted, fontSize = 12.sp)
                                Text(prog.title, color = if (focused) TiViColors.TextPrimary else TiViColors.TextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            // Catch-up Days Column (opened with RECHTS from Program List)
            if (cuCh != null && showDaysCol) {
                LaunchedEffect(Unit) { runCatching { dayFocus.requestFocus() } }
                val days = remember {
                    List(7) { offset ->
                        val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -offset) }
                        offset to dayFmt.format(cal.time)
                    }
                }
                Column(modifier = Modifier.width(140.dp).fillMaxHeight()) {
                    Text("Tage", color = TiViColors.Accent, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 10.dp))
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        itemsIndexed(days, key = { _, d -> d.first }) { idx, (offset, label) ->
                            val interaction = remember { MutableInteractionSource() }
                            val focused by interaction.collectIsFocusedAsState()
                            LaunchedEffect(focused) {
                                if (focused) selectedDayOffset = -offset
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (focused) Color(0x28E6C97A) else if (selectedDayOffset == -offset) Color(0x1EFFFFFF) else Color.Transparent)
                                    .border(if (focused) 1.2.dp else 0.dp, if (focused) TiViColors.Accent else Color.Transparent, RoundedCornerShape(8.dp))
                                    .then(if (idx == 0) Modifier.focusRequester(dayFocus) else Modifier)
                                    .sixKeyControls(
                                        detector = keyDetector,
                                        handlers = SixKeyHandlers(
                                            onLeftShort = { showDaysCol = false; true }
                                        )
                                    )
                                    .focusable(interactionSource = interaction)
                                    .padding(horizontal = 10.dp, vertical = 9.dp)
                            ) {
                                Text(label, color = if (focused) TiViColors.TextPrimary else TiViColors.TextSecondary, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Zustand E (HOCH lang im Player): Verlaufsliste (History Overlay) für Catch-up-Sender (>= 10s / 7 Tage).
 */
@Composable
fun StreamQuartHistoryOverlay(
    historyEntries: List<HistoryEntry>,
    onSelectEntry: (HistoryEntry) -> Unit,
    onDismiss: () -> Unit
) {
    val timeFmt = remember { SimpleDateFormat("EE HH:mm", Locale.GERMANY) }
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }

    StreamQuartRightDrawer(
        title = "Verlauf (History)",
        subtitle = "Catch-up-Sender (≥ 10 Sek., 7 Tage)",
        onDismiss = onDismiss
    ) {
        if (historyEntries.isEmpty()) {
            Text(
                text = "Noch keine Verlaufs-Einträge vorhanden.",
                color = TiViColors.TextMuted,
                fontSize = 14.sp
            )
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                itemsIndexed(historyEntries, key = { idx, e -> "${idx}_${e.channelId}_${e.watchedAtMillis}" }) { idx, entry ->
                    DrawerMenuRow(
                        icon = Icons.Rounded.History,
                        label = "${entry.channelNumber} · ${entry.channelName}",
                        trailing = timeFmt.format(Date(entry.watchedAtMillis)),
                        onClick = {
                            onSelectEntry(entry)
                            onDismiss()
                        },
                        modifier = if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier
                    )
                }
            }
        }
    }
}

/**
 * StreamQuart Slide-Over Drawer für Tonspuren & Untertitelspuren (analog Screenshot 21.00.48).
 */
@Composable
fun StreamQuartTrackDrawer(
    title: String,
    options: List<Pair<String, Boolean>>,
    onSelectIndex: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }

    StreamQuartRightDrawer(
        title = title,
        onDismiss = onDismiss
    ) {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(options, key = { idx, o -> "${idx}_${o.first}" }) { idx, (label, isSelected) ->
                DrawerMenuRow(
                    icon = if (isSelected) Icons.Rounded.Check else Icons.Rounded.LiveTv,
                    label = label,
                    selected = isSelected,
                    trailing = if (isSelected) "Aktiv" else null,
                    onClick = {
                        onSelectIndex(idx)
                        onDismiss()
                    },
                    modifier = if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier
                )
            }
        }
    }
}
