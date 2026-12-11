package com.tivi.app.ui.player

import android.view.KeyEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.tivi.app.data.model.Channel
import com.tivi.app.data.model.DefaultRemoteMappings
import com.tivi.app.data.model.EpgProgram
import com.tivi.app.data.model.ReminderItem
import com.tivi.app.data.model.RemoteAction
import com.tivi.app.data.model.RemoteButton
import com.tivi.app.ui.components.GlassBadge
import com.tivi.app.ui.components.GlassPanel
import com.tivi.app.ui.components.GlassProgressBar
import com.tivi.app.ui.components.LiveClockText
import com.tivi.app.ui.components.TvActionButton
import com.tivi.app.ui.theme.TiViColors
import kotlinx.coroutines.delay

@Composable
fun LivePlayerScreen(
    streamUrl: String,
    title: String,
    subtitle: String,
    groups: List<String>,
    selectedGroup: String,
    channels: List<Channel>,
    selectedChannel: Channel?,
    currentProgramFor: (Channel?) -> EpgProgram?,
    playerKeyMap: Map<RemoteButton, RemoteAction>,
    activeReminder: ReminderItem?,
    onSelectGroup: (String) -> Unit,
    onPlayChannel: (Channel) -> Unit,
    onZapChannel: (Int) -> Unit,
    onPreviousChannel: () -> Unit,
    onToggleFavorite: (Channel) -> Unit,
    onOpenSettings: () -> Unit,
    onEnterPip: () -> Unit,
    onDismissReminder: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var showChannelList by remember { mutableStateOf(false) }
    var showInfoBar by remember { mutableStateOf(true) }
    var showQuickMenu by remember { mutableStateOf(false) }
    val rootFocus = remember { FocusRequester() }

    val exoPlayer = remember {
        ExoPlayer.Builder(context).build().apply {
            playWhenReady = true
        }
    }

    LaunchedEffect(streamUrl) {
        exoPlayer.setMediaItem(MediaItem.fromUri(streamUrl))
        exoPlayer.prepare()
        exoPlayer.play()
        showInfoBar = true
    }

    LaunchedEffect(showInfoBar, streamUrl) {
        if (showInfoBar) {
            delay(4_500L)
            showInfoBar = false
        }
    }

    LaunchedEffect(Unit) {
        runCatching { rootFocus.requestFocus() }
    }

    DisposableEffect(Unit) {
        onDispose { exoPlayer.release() }
    }

    fun executeAction(action: RemoteAction) {
        when (action) {
            RemoteAction.OPEN_CHANNEL_LIST -> {
                showChannelList = !showChannelList
                showQuickMenu = false
            }
            RemoteAction.OPEN_QUICK_MENU -> {
                showQuickMenu = !showQuickMenu
                showChannelList = false
            }
            RemoteAction.ZAP_CHANNEL -> onZapChannel(1)
            RemoteAction.PREVIOUS_CHANNEL -> onPreviousChannel()
            RemoteAction.SHOW_INFO_BAR -> showInfoBar = !showInfoBar
            RemoteAction.OPEN_TV_GUIDE -> onClose()
            RemoteAction.OPEN_SETTINGS -> onOpenSettings()
            RemoteAction.TOGGLE_FAVORITE -> selectedChannel?.let(onToggleFavorite)
            RemoteAction.TOGGLE_PIP -> onEnterPip()
            RemoteAction.NONE -> Unit
        }
    }

    val effectiveMap = if (playerKeyMap.isNotEmpty()) playerKeyMap else DefaultRemoteMappings.defaultsFor(com.tivi.app.data.model.RemoteContext.PLAYER)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocus)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                val native = keyEvent.nativeKeyEvent
                if (native.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                if (showChannelList) {
                    if (native.keyCode == KeyEvent.KEYCODE_BACK) {
                        showChannelList = false
                        return@onPreviewKeyEvent true
                    }
                    return@onPreviewKeyEvent false
                }
                when (native.keyCode) {
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                        val btn = if (native.isLongPress) RemoteButton.OK_LONG else RemoteButton.OK
                        executeAction(effectiveMap[btn] ?: RemoteAction.OPEN_CHANNEL_LIST)
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_UP -> {
                        onZapChannel(-1)
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                        onZapChannel(1)
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        executeAction(effectiveMap[RemoteButton.LEFT] ?: RemoteAction.PREVIOUS_CHANNEL)
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        executeAction(effectiveMap[RemoteButton.RIGHT] ?: RemoteAction.SHOW_INFO_BAR)
                        true
                    }
                    KeyEvent.KEYCODE_MENU -> {
                        executeAction(effectiveMap[RemoteButton.MENU] ?: RemoteAction.OPEN_QUICK_MENU)
                        true
                    }
                    KeyEvent.KEYCODE_PROG_RED -> {
                        executeAction(effectiveMap[RemoteButton.COLOR_RED] ?: RemoteAction.TOGGLE_FAVORITE)
                        true
                    }
                    KeyEvent.KEYCODE_BACK -> {
                        if (showQuickMenu) {
                            showQuickMenu = false
                        } else {
                            executeAction(effectiveMap[RemoteButton.BACK] ?: RemoteAction.OPEN_TV_GUIDE)
                        }
                        true
                    }
                    else -> false
                }
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                showChannelList = !showChannelList
                showInfoBar = true
            }
    ) {
        // Full-screen Media3 Video Surface
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        // Detached floating Apple TV frosted-glass channel list overlay (left side)
        AnimatedVisibility(
            visible = showChannelList,
            enter = fadeIn(tween(180)) + slideInHorizontally { -it / 3 },
            exit = fadeOut(tween(160)) + slideOutHorizontally { -it / 3 },
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 24.dp, top = 24.dp, bottom = 24.dp)
        ) {
            PlayerChannelListGlassOverlay(
                groups = groups,
                selectedGroup = selectedGroup,
                channels = channels,
                activeChannel = selectedChannel,
                currentProgramFor = currentProgramFor,
                onSelectGroup = onSelectGroup,
                onSelectChannel = { ch ->
                    onPlayChannel(ch)
                    showChannelList = false
                }
            )
        }

        // Bottom minimal floating Apple TV info bar
        AnimatedVisibility(
            visible = showInfoBar && !showChannelList,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(240)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 28.dp, vertical = 24.dp)
        ) {
            GlassPanel(
                modifier = Modifier.fillMaxWidth(0.72f),
                cornerRadius = 22.dp,
                backgroundColor = TiViColors.GlassOverlay
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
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
                                text = title,
                                color = TiViColors.TextPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            selectedChannel?.let { GlassBadge(it.badge) }
                        }
                        if (subtitle.isNotBlank()) {
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = subtitle,
                                color = TiViColors.TextSecondary,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(Modifier.width(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TvActionButton(
                            text = "Senderliste",
                            onClick = { showChannelList = true }
                        )
                        TvActionButton(
                            text = "PiP",
                            icon = Icons.Rounded.PictureInPictureAlt,
                            onClick = onEnterPip
                        )
                        TvActionButton(
                            text = "Schließen",
                            icon = Icons.Rounded.Close,
                            onClick = onClose
                        )
                    }
                }
            }
        }

        // Quick menu overlay
        AnimatedVisibility(
            visible = showQuickMenu,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(150)),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(28.dp)
        ) {
            GlassPanel(
                modifier = Modifier.width(260.dp),
                cornerRadius = 22.dp,
                backgroundColor = TiViColors.GlassOverlay
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TvActionButton(
                        text = if (selectedChannel?.isFavorite == true) "Favorit entfernen" else "Zu Favoriten",
                        icon = Icons.Rounded.Star,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            selectedChannel?.let(onToggleFavorite)
                            showQuickMenu = false
                        }
                    )
                    TvActionButton(
                        text = "Bild-in-Bild",
                        icon = Icons.Rounded.PictureInPictureAlt,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            showQuickMenu = false
                            onEnterPip()
                        }
                    )
                    TvActionButton(
                        text = "Einstellungen",
                        icon = Icons.Rounded.Settings,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            showQuickMenu = false
                            onOpenSettings()
                        }
                    )
                }
            }
        }

        // Floating Apple TV Reminder popup card (top right)
        if (activeReminder != null) {
            GlassPanel(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(28.dp)
                    .width(320.dp),
                cornerRadius = 22.dp,
                backgroundColor = TiViColors.GlassOverlay,
                borderColor = TiViColors.GlassBorderStrong
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Rounded.Notifications, null, tint = TiViColors.TextPrimary, modifier = Modifier.size(16.dp))
                            Text("Erinnerung", color = TiViColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                        GlassBadge(activeReminder.channel.name)
                    }
                    Text(
                        text = activeReminder.program.title,
                        color = TiViColors.TextPrimary,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Startet in ${activeReminder.minutesUntil} Min.",
                        color = TiViColors.TextSecondary,
                        fontSize = 13.sp
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TvActionButton(
                            text = "Umschalten",
                            primary = true,
                            onClick = {
                                onPlayChannel(activeReminder.channel)
                                onDismissReminder()
                            }
                        )
                        TvActionButton(
                            text = "Schließen",
                            onClick = onDismissReminder
                        )
                    }
                }
            }
        }

        // Minimal translucent clock in bottom-right corner
        LiveClockText(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(24.dp)
        )
    }
}

@Composable
private fun PlayerChannelListGlassOverlay(
    groups: List<String>,
    selectedGroup: String,
    channels: List<Channel>,
    activeChannel: Channel?,
    currentProgramFor: (Channel?) -> EpgProgram?,
    onSelectGroup: (String) -> Unit,
    onSelectChannel: (Channel) -> Unit
) {
    val now = remember { System.currentTimeMillis() }

    GlassPanel(
        modifier = Modifier
            .width(460.dp)
            .fillMaxHeight(),
        cornerRadius = 28.dp,
        backgroundColor = TiViColors.GlassOverlay,
        borderColor = TiViColors.GlassBorderStrong
    ) {
        Row(modifier = Modifier.fillMaxSize()) {
            // Far-left narrow frosted group icon rail
            LazyColumn(
                modifier = Modifier
                    .width(74.dp)
                    .fillMaxHeight()
                    .background(Color(0x2EFFFFFF))
                    .padding(vertical = 14.dp, horizontal = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                items(groups) { grp ->
                    val selected = grp == selectedGroup
                    var focused by remember { mutableStateOf(false) }
                    val bg by animateColorAsState(
                        when {
                            focused || selected -> TiViColors.FocusWhite
                            else -> Color.Transparent
                        },
                        tween(120),
                        label = "railBg"
                    )
                    val fg = if (focused || selected) TiViColors.FocusDarkText else TiViColors.TextSecondary
                    val icon = when {
                        grp.equals("Favoriten", true) -> Icons.Rounded.Star
                        grp.equals("Alle Sender", true) -> Icons.Rounded.Apps
                        grp.contains("Sport", true) -> Icons.Rounded.SportsSoccer
                        grp.contains("Kino", true) || grp.contains("Film", true) -> Icons.Rounded.Movie
                        grp.contains("Doku", true) -> Icons.Rounded.Public
                        grp.contains("Kinder", true) -> Icons.Rounded.ChildCare
                        else -> Icons.Rounded.Tv
                    }
                    Column(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(bg)
                            .onFocusChanged { focused = it.isFocused }
                            .focusable()
                            .clickable { onSelectGroup(grp) },
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(icon, contentDescription = grp, tint = fg, modifier = Modifier.size(20.dp))
                        Text(
                            text = grp.take(6),
                            color = fg,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }

            // Channel list column
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(16.dp)
            ) {
                Text(
                    text = selectedGroup,
                    color = TiViColors.TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "${channels.size} Kanäle",
                    color = TiViColors.TextMuted,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(12.dp))

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(bottom = 12.dp)
                ) {
                    items(channels, key = { it.id }) { ch ->
                        val isPlaying = ch.id == activeChannel?.id
                        val prog = currentProgramFor(ch)
                        var focused by remember { mutableStateOf(false) }
                        val highlighted = focused || isPlaying
                        val bg by animateColorAsState(
                            if (highlighted) TiViColors.FocusWhite else Color.Transparent,
                            tween(120),
                            label = "chRowBg"
                        )
                        val fg = if (highlighted) TiViColors.FocusDarkText else TiViColors.TextPrimary
                        val sub = if (highlighted) Color(0xFF42424C) else TiViColors.TextSecondary

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .shadow(if (highlighted) 10.dp else 0.dp, RoundedCornerShape(14.dp))
                                .clip(RoundedCornerShape(14.dp))
                                .background(bg)
                                .onFocusChanged { focused = it.isFocused }
                                .focusable()
                                .clickable { onSelectChannel(ch) }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = ch.number.toString(),
                                    color = sub,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.width(22.dp)
                                )
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (highlighted) Color(0x14000000) else Color(0x26FFFFFF)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.LiveTv,
                                        contentDescription = null,
                                        tint = fg,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = ch.name,
                                        color = fg,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = prog?.title ?: ch.group,
                                        color = sub,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (prog != null) {
                                Spacer(Modifier.height(6.dp))
                                GlassProgressBar(
                                    progress = prog.progressAt(now),
                                    modifier = Modifier.fillMaxWidth(),
                                    onLightSurface = highlighted
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
