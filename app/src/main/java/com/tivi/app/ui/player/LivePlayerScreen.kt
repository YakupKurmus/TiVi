package com.tivi.app.ui.player

import android.app.Activity
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.tivi.app.data.model.Channel
import com.tivi.app.data.model.DefaultRemoteMappings
import com.tivi.app.data.model.EpgProgram
import com.tivi.app.data.model.ReminderItem
import com.tivi.app.data.model.RemoteAction
import com.tivi.app.data.model.RemoteButton
import com.tivi.app.data.model.RemoteContext
import com.tivi.app.ui.components.GlassBadge
import com.tivi.app.ui.components.GlassPanel
import com.tivi.app.ui.components.GlassProgressBar
import com.tivi.app.ui.components.LiveClockText
import com.tivi.app.ui.components.RemoteHintChip
import com.tivi.app.ui.components.TvActionButton
import com.tivi.app.ui.theme.TiViColors
import kotlinx.coroutines.delay

@OptIn(UnstableApi::class)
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
    onPlayChannelNumber: (Int) -> Boolean,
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
    var isPlaying by remember { mutableStateOf(true) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var isVodSeekable by remember { mutableStateOf(false) }
    var digitBuffer by remember { mutableStateOf("") }
    var statusBanner by remember { mutableStateOf<String?>(null) }

    // Long-press OK tracking for Android TV & Fire TV remotes
    var okDownTime by remember { mutableLongStateOf(0L) }
    var okLongHandled by remember { mutableStateOf(false) }

    val rootFocus = remember { FocusRequester() }
    val quickMenuFocus = remember { FocusRequester() }
    val reminderFocus = remember { FocusRequester() }

    val exoPlayer = remember {
        ExoPlayer.Builder(context).build().apply {
            playWhenReady = true
        }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    // Keep screen awake during playback on Android TV / Fire TV
    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    LaunchedEffect(streamUrl) {
        exoPlayer.setMediaItem(MediaItem.fromUri(streamUrl))
        exoPlayer.prepare()
        exoPlayer.play()
        showInfoBar = true
    }

    // Update playback position & seekable state periodically for VOD info bar
    LaunchedEffect(exoPlayer, showInfoBar, isPlaying) {
        while (true) {
            isVodSeekable = exoPlayer.isCurrentMediaItemSeekable && !exoPlayer.isCurrentMediaItemLive
            positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            durationMs = exoPlayer.duration.coerceAtLeast(0L)
            delay(500L)
        }
    }

    // Auto-hide info bar when playing (stay visible when paused)
    LaunchedEffect(showInfoBar, streamUrl, isPlaying) {
        if (showInfoBar && isPlaying) {
            delay(4_500L)
            showInfoBar = false
        }
    }

    // Auto-hide short status banner (e.g., favorite toggled / channel not found)
    LaunchedEffect(statusBanner) {
        if (statusBanner != null) {
            delay(2_200L)
            statusBanner = null
        }
    }

    // Numeric remote direct-channel-number commit after 1.4s pause
    LaunchedEffect(digitBuffer) {
        if (digitBuffer.isNotEmpty()) {
            delay(1_400L)
            val num = digitBuffer.toIntOrNull()
            digitBuffer = ""
            if (num != null && !onPlayChannelNumber(num)) {
                statusBanner = "Kanal $num nicht gefunden"
            }
        }
    }

    // Focus management: focus active overlay, or restore focus to root player
    val hasInteractiveOverlay = showChannelList || showQuickMenu || activeReminder != null
    LaunchedEffect(showChannelList, showQuickMenu, activeReminder) {
        delay(60)
        when {
            showQuickMenu -> runCatching { quickMenuFocus.requestFocus() }
            activeReminder != null && !showChannelList -> runCatching { reminderFocus.requestFocus() }
            !hasInteractiveOverlay -> runCatching { rootFocus.requestFocus() }
        }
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
            RemoteAction.TOGGLE_FAVORITE -> {
                selectedChannel?.let {
                    onToggleFavorite(it)
                    statusBanner = if (it.isFavorite) "Aus Favoriten entfernt" else "Zu Favoriten hinzugefügt"
                }
            }
            RemoteAction.TOGGLE_PIP -> onEnterPip()
            RemoteAction.NONE -> Unit
        }
    }

    val effectiveMap = if (playerKeyMap.isNotEmpty()) {
        playerKeyMap
    } else {
        DefaultRemoteMappings.defaultsFor(RemoteContext.PLAYER)
    }

    fun handleBackPress() {
        when {
            showChannelList -> showChannelList = false
            showQuickMenu -> showQuickMenu = false
            activeReminder != null -> onDismissReminder()
            else -> executeAction(effectiveMap[RemoteButton.BACK] ?: RemoteAction.OPEN_TV_GUIDE)
        }
    }

    BackHandler { handleBackPress() }

    fun digitFromKeyCode(code: Int): Char? = when (code) {
        KeyEvent.KEYCODE_0, KeyEvent.KEYCODE_NUMPAD_0 -> '0'
        KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_NUMPAD_1 -> '1'
        KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_NUMPAD_2 -> '2'
        KeyEvent.KEYCODE_3, KeyEvent.KEYCODE_NUMPAD_3 -> '3'
        KeyEvent.KEYCODE_4, KeyEvent.KEYCODE_NUMPAD_4 -> '4'
        KeyEvent.KEYCODE_5, KeyEvent.KEYCODE_NUMPAD_5 -> '5'
        KeyEvent.KEYCODE_6, KeyEvent.KEYCODE_NUMPAD_6 -> '6'
        KeyEvent.KEYCODE_7, KeyEvent.KEYCODE_NUMPAD_7 -> '7'
        KeyEvent.KEYCODE_8, KeyEvent.KEYCODE_NUMPAD_8 -> '8'
        KeyEvent.KEYCODE_9, KeyEvent.KEYCODE_NUMPAD_9 -> '9'
        else -> null
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocus)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                val native = keyEvent.nativeKeyEvent
                val code = native.keyCode

                // When an interactive overlay is open, let D-Pad/OK pass through to its buttons/lists
                if (hasInteractiveOverlay) {
                    if (native.action == KeyEvent.ACTION_DOWN) {
                        when (code) {
                            KeyEvent.KEYCODE_BACK -> {
                                handleBackPress()
                                return@onPreviewKeyEvent true
                            }
                            KeyEvent.KEYCODE_MENU -> {
                                if (showQuickMenu) {
                                    showQuickMenu = false
                                    return@onPreviewKeyEvent true
                                }
                            }
                        }
                    }
                    return@onPreviewKeyEvent false
                }

                // Short vs Long press detection on OK / DPAD_CENTER (Fire TV & Android TV)
                if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER) {
                    when (native.action) {
                        KeyEvent.ACTION_DOWN -> {
                            if (native.repeatCount == 0) {
                                okDownTime = native.eventTime
                                okLongHandled = false
                            } else if (!okLongHandled && (native.isLongPress || native.repeatCount >= 6 || (native.eventTime - okDownTime) >= 450L)) {
                                okLongHandled = true
                                executeAction(effectiveMap[RemoteButton.OK_LONG] ?: RemoteAction.OPEN_QUICK_MENU)
                            }
                            return@onPreviewKeyEvent true
                        }
                        KeyEvent.ACTION_UP -> {
                            if (!okLongHandled) {
                                if (digitBuffer.isNotEmpty()) {
                                    val num = digitBuffer.toIntOrNull()
                                    digitBuffer = ""
                                    if (num != null && !onPlayChannelNumber(num)) {
                                        statusBanner = "Kanal $num nicht gefunden"
                                    }
                                } else {
                                    executeAction(effectiveMap[RemoteButton.OK] ?: RemoteAction.OPEN_CHANNEL_LIST)
                                }
                            }
                            okLongHandled = false
                            return@onPreviewKeyEvent true
                        }
                    }
                }

                if (native.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false

                // Direct numeric channel entry (0-9) on TV remotes with keypad
                digitFromKeyCode(code)?.let { d ->
                    if (digitBuffer.length < 4) digitBuffer += d
                    return@onPreviewKeyEvent true
                }

                when (code) {
                    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_PAGE_UP -> {
                        if (isVodSeekable && code == KeyEvent.KEYCODE_DPAD_UP) {
                            showInfoBar = true
                        } else {
                            onZapChannel(-1)
                        }
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_PAGE_DOWN -> {
                        if (isVodSeekable && code == KeyEvent.KEYCODE_DPAD_DOWN) {
                            showInfoBar = true
                        } else {
                            onZapChannel(1)
                        }
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        if (isVodSeekable) {
                            exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L))
                            showInfoBar = true
                        } else {
                            executeAction(effectiveMap[RemoteButton.LEFT] ?: RemoteAction.PREVIOUS_CHANNEL)
                        }
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        if (isVodSeekable) {
                            exoPlayer.seekTo(exoPlayer.currentPosition + 10_000L)
                            showInfoBar = true
                        } else {
                            executeAction(effectiveMap[RemoteButton.RIGHT] ?: RemoteAction.SHOW_INFO_BAR)
                        }
                        true
                    }
                    // Dedicated Fire TV & Android TV media buttons
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                        when (code) {
                            KeyEvent.KEYCODE_MEDIA_PLAY -> exoPlayer.play()
                            KeyEvent.KEYCODE_MEDIA_PAUSE -> exoPlayer.pause()
                            else -> if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                        }
                        showInfoBar = true
                        true
                    }
                    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, KeyEvent.KEYCODE_MEDIA_NEXT -> {
                        if (isVodSeekable) exoPlayer.seekTo(exoPlayer.currentPosition + 30_000L) else onZapChannel(1)
                        showInfoBar = true
                        true
                    }
                    KeyEvent.KEYCODE_MEDIA_REWIND, KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                        if (isVodSeekable) exoPlayer.seekTo((exoPlayer.currentPosition - 30_000L).coerceAtLeast(0L)) else onZapChannel(-1)
                        showInfoBar = true
                        true
                    }
                    KeyEvent.KEYCODE_INFO -> {
                        showInfoBar = !showInfoBar
                        true
                    }
                    KeyEvent.KEYCODE_GUIDE, KeyEvent.KEYCODE_TV -> {
                        onClose()
                        true
                    }
                    KeyEvent.KEYCODE_LAST_CHANNEL -> {
                        onPreviousChannel()
                        true
                    }
                    KeyEvent.KEYCODE_MENU -> {
                        executeAction(effectiveMap[RemoteButton.MENU] ?: RemoteAction.OPEN_QUICK_MENU)
                        true
                    }
                    KeyEvent.KEYCODE_PROG_RED, KeyEvent.KEYCODE_BOOKMARK -> {
                        executeAction(effectiveMap[RemoteButton.COLOR_RED] ?: RemoteAction.TOGGLE_FAVORITE)
                        true
                    }
                    KeyEvent.KEYCODE_PROG_GREEN -> {
                        showChannelList = true
                        true
                    }
                    KeyEvent.KEYCODE_PROG_YELLOW -> {
                        onPreviousChannel()
                        true
                    }
                    KeyEvent.KEYCODE_PROG_BLUE -> {
                        onEnterPip()
                        true
                    }
                    KeyEvent.KEYCODE_BACK -> {
                        handleBackPress()
                        true
                    }
                    else -> false
                }
            }
    ) {
        // Full-screen Media3 Video Surface
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                    isFocusable = false
                    isFocusableInTouchMode = false
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        // Detached floating Apple TV frosted-glass channel list overlay (left side, overscan-safe)
        AnimatedVisibility(
            visible = showChannelList,
            enter = fadeIn(tween(180)) + slideInHorizontally { -it / 3 },
            exit = fadeOut(tween(160)) + slideOutHorizontally { -it / 3 },
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 42.dp, top = 27.dp, bottom = 27.dp)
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

        // Bottom minimal floating Apple TV info bar (overscan-safe, pure remote hints)
        AnimatedVisibility(
            visible = (showInfoBar || !isPlaying) && !showChannelList && !showQuickMenu,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(240)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 48.dp, vertical = 27.dp)
        ) {
            GlassPanel(
                modifier = Modifier.fillMaxWidth(0.76f),
                cornerRadius = 22.dp,
                backgroundColor = TiViColors.GlassOverlay
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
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
                                        .background(if (isPlaying) TiViColors.LiveDot else Color(0xFFFFD60A))
                                )
                                Text(
                                    text = title,
                                    color = TiViColors.TextPrimary,
                                    fontSize = 19.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                selectedChannel?.let {
                                    GlassBadge("#${it.number}")
                                    GlassBadge(it.badge)
                                }
                                if (!isPlaying) {
                                    GlassBadge("PAUSIERT")
                                }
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

                        if (isVodSeekable && durationMs > 0L) {
                            Text(
                                text = "${formatMs(positionMs)} / ${formatMs(durationMs)}",
                                color = TiViColors.TextSecondary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    if (isVodSeekable && durationMs > 0L) {
                        GlassProgressBar(
                            progress = (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isVodSeekable) {
                            RemoteHintChip("◀ ▶", "±10 Sek.")
                            RemoteHintChip("RW / FF", "±30 Sek.")
                            RemoteHintChip("Play/Pause", if (isPlaying) "Pause" else "Weiter")
                            RemoteHintChip("OK lang", "Menü")
                            RemoteHintChip("↩", "Beenden")
                        } else {
                            RemoteHintChip("OK", "Senderliste")
                            RemoteHintChip("OK lang", "Schnellmenü")
                            RemoteHintChip("▲ ▼", "Sender")
                            RemoteHintChip("◀", "Vorheriger")
                            RemoteHintChip("● Rot", "Favorit")
                            RemoteHintChip("↩", "TV-Guide")
                        }
                    }
                }
            }
        }

        // Quick menu overlay (D-Pad focusable, overscan-safe)
        AnimatedVisibility(
            visible = showQuickMenu,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(150)),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(horizontal = 48.dp, vertical = 27.dp)
        ) {
            GlassPanel(
                modifier = Modifier.width(275.dp),
                cornerRadius = 22.dp,
                backgroundColor = TiViColors.GlassOverlay,
                borderColor = TiViColors.GlassBorderStrong
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "SCHNELLMENÜ",
                        color = TiViColors.TextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                    TvActionButton(
                        text = "Senderliste",
                        icon = Icons.AutoMirrored.Rounded.List,
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(quickMenuFocus),
                        onClick = {
                            showQuickMenu = false
                            showChannelList = true
                        }
                    )
                    TvActionButton(
                        text = if (isPlaying) "Pausieren" else "Fortsetzen",
                        icon = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                            showQuickMenu = false
                        }
                    )
                    if (selectedChannel != null) {
                        TvActionButton(
                            text = if (selectedChannel.isFavorite) "Favorit entfernen" else "Zu Favoriten",
                            icon = Icons.Rounded.Star,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                onToggleFavorite(selectedChannel)
                                showQuickMenu = false
                            }
                        )
                    }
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
                    TvActionButton(
                        text = "TV-Guide / Beenden",
                        icon = Icons.Rounded.Close,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            showQuickMenu = false
                            onClose()
                        }
                    )
                }
            }
        }

        // Numeric channel-entry OSD (top right, overscan-safe)
        if (digitBuffer.isNotEmpty()) {
            GlassPanel(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(horizontal = 48.dp, vertical = 27.dp),
                cornerRadius = 18.dp,
                backgroundColor = TiViColors.GlassOverlay,
                borderColor = TiViColors.GlassBorderStrong
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("KANAL", color = TiViColors.TextMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text(digitBuffer, color = TiViColors.FocusWhite, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Short status toast banner (top center, overscan-safe)
        AnimatedVisibility(
            visible = statusBanner != null,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(200)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 27.dp)
        ) {
            GlassPanel(
                cornerRadius = 50.dp,
                backgroundColor = TiViColors.GlassOverlay,
                borderColor = TiViColors.GlassBorderStrong
            ) {
                Text(
                    text = statusBanner.orEmpty(),
                    color = TiViColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                )
            }
        }

        // Floating Apple TV Reminder popup card (top right, overscan-safe, auto-focused)
        if (activeReminder != null) {
            GlassPanel(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(horizontal = 48.dp, vertical = 27.dp)
                    .width(330.dp),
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
                            modifier = Modifier.focusRequester(reminderFocus),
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

        // Minimal translucent clock in bottom-right corner (overscan-safe)
        LiveClockText(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(horizontal = 48.dp, vertical = 27.dp)
        )
    }
}

private fun formatMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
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
    val listState = rememberLazyListState()
    val activeFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        val idx = channels.indexOfFirst { it.id == activeChannel?.id }.coerceAtLeast(0)
        if (channels.isNotEmpty()) {
            listState.scrollToItem(idx)
            delay(80)
            runCatching { activeFocus.requestFocus() }
        }
    }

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
                    val grpInteraction = remember { MutableInteractionSource() }
                    val focused by grpInteraction.collectIsFocusedAsState()
                    val bg by animateColorAsState(
                        when {
                            focused -> TiViColors.FocusWhite
                            selected -> Color(0x40FFFFFF)
                            else -> Color.Transparent
                        },
                        tween(120),
                        label = "railBg"
                    )
                    val fg = if (focused) TiViColors.FocusDarkText else if (selected) TiViColors.TextPrimary else TiViColors.TextSecondary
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
                            .clickable(
                                interactionSource = grpInteraction,
                                indication = null
                            ) { onSelectGroup(grp) },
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
                    text = "${channels.size} Kanäle  •  ◀ Gruppe  •  OK Abspielen",
                    color = TiViColors.TextMuted,
                    fontSize = 11.sp
                )
                Spacer(Modifier.height(12.dp))

                LazyColumn(
                    state = listState,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(bottom = 12.dp)
                ) {
                    items(channels, key = { it.id }) { ch ->
                        val isPlayingCh = ch.id == activeChannel?.id
                        val prog = currentProgramFor(ch)
                        val rowInteraction = remember { MutableInteractionSource() }
                        val focused by rowInteraction.collectIsFocusedAsState()
                        val bg by animateColorAsState(
                            when {
                                focused -> TiViColors.FocusWhite
                                isPlayingCh -> Color(0x36FFFFFF)
                                else -> Color.Transparent
                            },
                            tween(120),
                            label = "chRowBg"
                        )
                        val fg = if (focused) TiViColors.FocusDarkText else TiViColors.TextPrimary
                        val sub = if (focused) Color(0xFF42424C) else TiViColors.TextSecondary

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .shadow(if (focused) 10.dp else 0.dp, RoundedCornerShape(14.dp))
                                .clip(RoundedCornerShape(14.dp))
                                .background(bg)
                                .then(
                                    if (isPlayingCh || (activeChannel == null && ch == channels.firstOrNull())) {
                                        Modifier.focusRequester(activeFocus)
                                    } else {
                                        Modifier
                                    }
                                )
                                .clickable(
                                    interactionSource = rowInteraction,
                                    indication = null
                                ) { onSelectChannel(ch) }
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
                                    modifier = Modifier.width(24.dp)
                                )
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (focused) Color(0x14000000) else Color(0x26FFFFFF)),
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
                                if (ch.isFavorite) {
                                    Icon(
                                        imageVector = Icons.Rounded.Star,
                                        contentDescription = null,
                                        tint = if (focused) Color(0xFFB8860B) else TiViColors.StarGold,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                            if (prog != null) {
                                Spacer(Modifier.height(6.dp))
                                GlassProgressBar(
                                    progress = prog.progressAt(now),
                                    modifier = Modifier.fillMaxWidth(),
                                    onLightSurface = focused
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
