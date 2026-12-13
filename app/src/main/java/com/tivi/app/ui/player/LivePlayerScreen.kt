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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import android.os.Build
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import com.tivi.app.data.model.Channel
import com.tivi.app.data.model.DefaultRemoteMappings
import com.tivi.app.data.model.EpgProgram
import com.tivi.app.data.model.PlayerOverlayDesign
import com.tivi.app.data.model.ReminderItem
import com.tivi.app.data.model.RemoteAction
import com.tivi.app.data.model.RemoteButton
import com.tivi.app.data.model.RemoteContext
import com.tivi.app.ui.components.ChannelLogoBox
import com.tivi.app.ui.components.GlassBadge
import com.tivi.app.ui.components.GlassPanel
import com.tivi.app.ui.components.GlassProgressBar
import com.tivi.app.ui.components.LiveClockText
import com.tivi.app.ui.components.RemoteHintChip
import com.tivi.app.ui.components.TvActionButton
import com.tivi.app.ui.theme.TiViColors
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class OverlayStage {
    NONE,
    /** IMG_5037: 1x D-Pad LEFT -> Channels + EPG Schedule + Top-right Program Detail Card over Live TV */
    CHANNELS_EPG,
    /** IMG_5038: 2x D-Pad LEFT -> Groups + Channels over Live TV */
    GROUPS_CHANNELS
}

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
    overlayDesign: PlayerOverlayDesign,
    currentProgramFor: (Channel?) -> EpgProgram?,
    programsForChannel: (Channel) -> List<EpgProgram>,
    playerKeyMap: Map<RemoteButton, RemoteAction>,
    activeReminder: ReminderItem?,
    onSelectGroup: (String) -> Unit,
    onPlayChannel: (Channel) -> Unit,
    onPlayChannelNumber: (Int) -> Boolean,
    onZapChannel: (Int) -> Unit,
    onPreviousChannel: () -> Unit,
    onToggleFavorite: (Channel) -> Unit,
    onSyncPlaylist: () -> Unit,
    onOpenSettings: () -> Unit,
    onEnterPip: () -> Unit,
    onDismissReminder: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var overlayStage by remember { mutableStateOf(OverlayStage.NONE) }
    var showInfoBar by remember { mutableStateOf(true) }
    var showQuickMenu by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(true) }
    var playerError by remember { mutableStateOf<String?>(null) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var isVodSeekable by remember { mutableStateOf(false) }
    var digitBuffer by remember { mutableStateOf("") }
    var statusBanner by remember { mutableStateOf<String?>(null) }
    var wasPlayingBeforeStop by remember { mutableStateOf(true) }

    // Long-press OK tracking for Android TV & Fire TV remotes
    var okDownTime by remember { mutableLongStateOf(0L) }
    var okLongHandled by remember { mutableStateOf(false) }

    val rootFocus = remember { FocusRequester() }
    val quickMenuFocus = remember { FocusRequester() }
    val reminderFocus = remember { FocusRequester() }
    val errorRetryFocus = remember { FocusRequester() }

    val exoPlayer = remember {
        val httpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
            .setUserAgent("TiVi/1.2 (Android TV)")
        val dataSourceFactory = DefaultDataSource.Factory(context, httpFactory)
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .build()
            .apply {
                playWhenReady = true
            }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (playing) playerError = null
            }

            override fun onPlayerError(error: PlaybackException) {
                isPlaying = false
                playerError = error.localizedMessage?.take(120) ?: "Stream konnte nicht geladen werden (${error.errorCodeName})"
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    // Pause stream if app moves to background (unless in Picture-in-Picture mode)
    DisposableEffect(lifecycleOwner, exoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            val activity = context as? Activity
            val inPip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && (activity?.isInPictureInPictureMode == true)
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    if (!inPip) {
                        wasPlayingBeforeStop = exoPlayer.isPlaying
                        exoPlayer.pause()
                    }
                }
                Lifecycle.Event.ON_START -> {
                    if (wasPlayingBeforeStop && playerError == null) {
                        exoPlayer.play()
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Keep screen awake during playback on Android TV / Fire TV
    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    LaunchedEffect(streamUrl) {
        playerError = null
        exoPlayer.setMediaItem(MediaItem.fromUri(streamUrl))
        exoPlayer.prepare()
        exoPlayer.play()
        showInfoBar = true
    }

    LaunchedEffect(exoPlayer, showInfoBar, isPlaying) {
        while (true) {
            isVodSeekable = exoPlayer.isCurrentMediaItemSeekable && !exoPlayer.isCurrentMediaItemLive
            positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            durationMs = exoPlayer.duration.coerceAtLeast(0L)
            delay(500L)
        }
    }

    LaunchedEffect(showInfoBar, streamUrl, isPlaying) {
        if (showInfoBar && isPlaying) {
            delay(4_500L)
            showInfoBar = false
        }
    }

    LaunchedEffect(statusBanner) {
        if (statusBanner != null) {
            delay(2_200L)
            statusBanner = null
        }
    }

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

    val showChannelList = overlayStage != OverlayStage.NONE
    val hasInteractiveOverlay = showChannelList || showQuickMenu || activeReminder != null || playerError != null

    LaunchedEffect(overlayStage, showQuickMenu, activeReminder, playerError) {
        delay(60)
        when {
            showQuickMenu -> runCatching { quickMenuFocus.requestFocus() }
            playerError != null && !showChannelList -> runCatching { errorRetryFocus.requestFocus() }
            activeReminder != null && !showChannelList -> runCatching { reminderFocus.requestFocus() }
            !hasInteractiveOverlay -> runCatching { rootFocus.requestFocus() }
        }
    }

    fun executeAction(action: RemoteAction) {
        when (action) {
            RemoteAction.OPEN_CHANNEL_LIST -> {
                overlayStage = if (overlayStage == OverlayStage.NONE) OverlayStage.CHANNELS_EPG else OverlayStage.NONE
                showQuickMenu = false
            }
            RemoteAction.OPEN_QUICK_MENU -> {
                showQuickMenu = !showQuickMenu
                overlayStage = OverlayStage.NONE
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
            overlayStage == OverlayStage.GROUPS_CHANNELS -> overlayStage = OverlayStage.CHANNELS_EPG
            overlayStage == OverlayStage.CHANNELS_EPG -> overlayStage = OverlayStage.NONE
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

                // When an interactive overlay is open, let its inner D-Pad handlers run; only intercept Back / Menu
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

                // Short vs Long press detection on OK / DPAD_CENTER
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
                            // 1x D-Pad LEFT opens IMG_5037 (Channels + EPG overlay); respects custom remote remapping
                            val leftAction = effectiveMap[RemoteButton.LEFT] ?: RemoteAction.OPEN_CHANNEL_LIST
                            if (leftAction == RemoteAction.OPEN_CHANNEL_LIST) {
                                overlayStage = OverlayStage.CHANNELS_EPG
                                showQuickMenu = false
                            } else {
                                executeAction(leftAction)
                            }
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
                        overlayStage = OverlayStage.CHANNELS_EPG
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

        // Stream playback error banner with TV remote recovery actions
        if (playerError != null && !showChannelList && !showQuickMenu) {
            GlassPanel(
                modifier = Modifier
                    .align(Alignment.Center)
                    .width(440.dp),
                cornerRadius = 24.dp,
                backgroundColor = TiViColors.GlassOverlay,
                borderColor = TiViColors.GlassBorderStrong
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Wiedergabefehler",
                        color = TiViColors.TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = playerError.orEmpty(),
                        color = TiViColors.TextSecondary,
                        fontSize = 13.sp,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TvActionButton(
                            text = "Erneut versuchen",
                            icon = Icons.Rounded.Refresh,
                            primary = true,
                            modifier = Modifier.focusRequester(errorRetryFocus),
                            onClick = {
                                playerError = null
                                exoPlayer.setMediaItem(MediaItem.fromUri(streamUrl))
                                exoPlayer.prepare()
                                exoPlayer.play()
                            }
                        )
                        TvActionButton(
                            text = "Nächster",
                            onClick = {
                                playerError = null
                                onZapChannel(1)
                            }
                        )
                        TvActionButton(
                            text = "Zurück",
                            onClick = onClose
                        )
                    }
                }
            }
        }

        // Overlay Designs: TiviMate Split (IMG_5037 on 1x LEFT & IMG_5038 on 2x LEFT) or Apple TV Compact
        if (overlayDesign == PlayerOverlayDesign.TIVIMATE_SPLIT) {
            AnimatedVisibility(
                visible = overlayStage != OverlayStage.NONE,
                enter = fadeIn(tween(170)) + slideInHorizontally { -it / 5 },
                exit = fadeOut(tween(150)) + slideOutHorizontally { -it / 5 },
                modifier = Modifier.fillMaxSize()
            ) {
                TiviMatePlayerOverlay(
                    stage = overlayStage,
                    groups = groups,
                    selectedGroup = selectedGroup,
                    channels = channels,
                    activeChannel = selectedChannel,
                    currentProgramFor = currentProgramFor,
                    programsForChannel = programsForChannel,
                    onStageChange = { overlayStage = it },
                    onSelectGroup = onSelectGroup,
                    onSelectChannel = { ch ->
                        if (ch.id == selectedChannel?.id) {
                            overlayStage = OverlayStage.NONE
                        } else {
                            onPlayChannel(ch)
                        }
                    },
                    onToggleFavorite = { ch ->
                        onToggleFavorite(ch)
                        statusBanner = if (ch.isFavorite) "Aus Favoriten entfernt" else "Zu Favoriten hinzugefügt"
                    }
                )
            }
        } else {
            AnimatedVisibility(
                visible = overlayStage != OverlayStage.NONE,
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
                        overlayStage = OverlayStage.NONE
                    }
                )
            }
        }

        // Bottom minimal floating info bar (overscan-safe, pure remote hints)
        AnimatedVisibility(
            visible = (showInfoBar || !isPlaying) && !showChannelList && !showQuickMenu,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(240)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 48.dp, vertical = 27.dp)
        ) {
            GlassPanel(
                modifier = Modifier.fillMaxWidth(0.80f),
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
                            RemoteHintChip("1× ◀", "Sender & EPG")
                            RemoteHintChip("2× ◀", "Gruppen")
                            RemoteHintChip("▲ ▼", "Sender")
                            RemoteHintChip("OK lang", "Menü")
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
                modifier = Modifier.width(290.dp),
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
                        text = "Senderliste & EPG (1× ◀)",
                        icon = Icons.AutoMirrored.Rounded.List,
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(quickMenuFocus),
                        onClick = {
                            showQuickMenu = false
                            overlayStage = OverlayStage.CHANNELS_EPG
                        }
                    )
                    TvActionButton(
                        text = "Gruppen (2× ◀)",
                        icon = Icons.Rounded.Apps,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            showQuickMenu = false
                            overlayStage = OverlayStage.GROUPS_CHANNELS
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
                        text = "Playlist synchronisieren",
                        icon = Icons.Rounded.Refresh,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            showQuickMenu = false
                            statusBanner = "Synchronisiere komplette Playlist…"
                            onSyncPlaylist()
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

        // Numeric channel-entry OSD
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

        // Status toast banner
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

        // Reminder popup card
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

        // Minimal translucent clock in bottom-right corner when no full-screen overlay covers it
        if (!showChannelList) {
            LiveClockText(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(horizontal = 48.dp, vertical = 27.dp)
            )
        }
    }
}

/**
 * TiviMate-inspired translucent player overlay directly matching:
 * - IMG_5037 (stage = CHANNELS_EPG, opened via 1x D-Pad LEFT):
 *   Left column = Channels with logo, number, current program & progress;
 *   Middle column = Vertical EPG schedule for the focused channel;
 *   Top-right floating glass card = Focused program title, time range, progress, remaining minutes & description.
 * - IMG_5038 (stage = GROUPS_CHANNELS, opened via 2x D-Pad LEFT):
 *   Far-left column = Groups list (Favoriten, Alle Kanäle, ...);
 *   Middle-left column = Channel list for the selected group;
 *   Right half = Unobstructed Live TV video.
 */
@Composable
private fun TiviMatePlayerOverlay(
    stage: OverlayStage,
    groups: List<String>,
    selectedGroup: String,
    channels: List<Channel>,
    activeChannel: Channel?,
    currentProgramFor: (Channel?) -> EpgProgram?,
    programsForChannel: (Channel) -> List<EpgProgram>,
    onStageChange: (OverlayStage) -> Unit,
    onSelectGroup: (String) -> Unit,
    onSelectChannel: (Channel) -> Unit,
    onToggleFavorite: (Channel) -> Unit
) {
    val now = remember { System.currentTimeMillis() }
    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.GERMANY) }

    var previewChannel by remember(activeChannel?.id, selectedGroup) {
        mutableStateOf(
            channels.firstOrNull { it.id == activeChannel?.id } ?: channels.firstOrNull()
        )
    }
    val previewPrograms = remember(previewChannel?.id) {
        previewChannel?.let(programsForChannel).orEmpty()
    }
    var focusedProgram by remember(previewChannel?.id) {
        mutableStateOf(currentProgramFor(previewChannel) ?: previewPrograms.firstOrNull())
    }

    val channelListState = rememberLazyListState()
    val groupListState = rememberLazyListState()
    val epgListState = rememberLazyListState()

    val channelFocusRequester = remember { FocusRequester() }
    val groupFocusRequester = remember { FocusRequester() }
    val epgFocusRequester = remember { FocusRequester() }

    LaunchedEffect(stage, selectedGroup) {
        if (stage == OverlayStage.CHANNELS_EPG) {
            if (channels.isNotEmpty()) {
                val idx = channels.indexOfFirst { it.id == (previewChannel?.id ?: activeChannel?.id) }.coerceAtLeast(0)
                channelListState.scrollToItem(idx)
            }
            delay(80)
            runCatching { channelFocusRequester.requestFocus() }
        } else if (stage == OverlayStage.GROUPS_CHANNELS) {
            val gIdx = groups.indexOfFirst { it == selectedGroup }.coerceAtLeast(0)
            if (groups.isNotEmpty()) {
                groupListState.scrollToItem(gIdx)
            }
            delay(80)
            runCatching { groupFocusRequester.requestFocus() }
        }
    }

    // Subtle dark left-to-right scrim keeping live TV visible on the right
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.horizontalGradient(
                    colorStops = if (stage == OverlayStage.GROUPS_CHANNELS) {
                        arrayOf(
                            0.0f to TiViColors.ObsidianBg.copy(alpha = 0.94f),
                            0.55f to TiViColors.ObsidianBg.copy(alpha = 0.80f),
                            0.62f to Color.Transparent
                        )
                    } else {
                        arrayOf(
                            0.0f to TiViColors.ObsidianBg.copy(alpha = 0.90f),
                            0.36f to TiViColors.ObsidianBg.copy(alpha = 0.80f),
                            0.68f to TiViColors.ObsidianBg.copy(alpha = 0.42f),
                            1.0f to Color.Transparent
                        )
                    }
                )
            )
            .padding(horizontal = 28.dp, vertical = 20.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            // === IMG_5038: Far-left Groups Column (shown on 2x LEFT) ===
            if (stage == OverlayStage.GROUPS_CHANNELS) {
                Column(
                    modifier = Modifier
                        .width(245.dp)
                        .fillMaxHeight()
                        .padding(end = 10.dp)
                ) {
                    LazyColumn(
                        state = groupListState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        itemsIndexed(groups, key = { i, g -> "${i}_$g" }) { idx, grp ->
                            val isSelected = grp == selectedGroup
                            val interaction = remember { MutableInteractionSource() }
                            val focused by interaction.collectIsFocusedAsState()
                            LaunchedEffect(focused) {
                                if (focused && grp != selectedGroup) {
                                    onSelectGroup(grp)
                                }
                            }
                            val bg by animateColorAsState(
                                when {
                                    focused -> TiViColors.FocusWhite
                                    isSelected -> Color(0x36FFFFFF)
                                    else -> Color.Transparent
                                },
                                tween(110),
                                label = "tmGrpBg"
                            )
                            val fg = if (focused) TiViColors.FocusDarkText else TiViColors.TextPrimary

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(bg)
                                    .then(
                                        if (isSelected || (selectedGroup !in groups && idx == 0)) {
                                            Modifier.focusRequester(groupFocusRequester)
                                        } else Modifier
                                    )
                                    .onPreviewKeyEvent { ev ->
                                        val n = ev.nativeKeyEvent
                                        if (n.action == KeyEvent.ACTION_DOWN) {
                                            when (n.keyCode) {
                                                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                                    onSelectGroup(grp)
                                                    onStageChange(OverlayStage.CHANNELS_EPG)
                                                    true
                                                }
                                                KeyEvent.KEYCODE_DPAD_LEFT -> {
                                                    onStageChange(OverlayStage.NONE)
                                                    true
                                                }
                                                else -> false
                                            }
                                        } else false
                                    }
                                    .clickable(
                                        interactionSource = interaction,
                                        indication = null
                                    ) {
                                        onSelectGroup(grp)
                                        onStageChange(OverlayStage.CHANNELS_EPG)
                                    }
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = grp,
                                    color = fg,
                                    fontSize = 14.sp,
                                    fontWeight = if (focused || isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // === Channel List Column (shown in BOTH IMG_5037 and IMG_5038) ===
            Column(
                modifier = Modifier
                    .width(310.dp)
                    .fillMaxHeight()
                    .background(Color(0x38000000), RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = selectedGroup,
                        color = TiViColors.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "${channels.size}",
                        color = TiViColors.TextMuted,
                        fontSize = 12.sp
                    )
                }

                Spacer(Modifier.height(4.dp))

                if (channels.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("Keine Kanäle in „$selectedGroup“", color = TiViColors.TextMuted, fontSize = 14.sp)
                        Spacer(Modifier.height(12.dp))
                        TvActionButton(
                            text = "Gruppen öffnen",
                            icon = Icons.Rounded.Apps,
                            modifier = Modifier
                                .then(if (stage == OverlayStage.CHANNELS_EPG) Modifier.focusRequester(channelFocusRequester) else Modifier)
                                .onPreviewKeyEvent { ev ->
                                    val n = ev.nativeKeyEvent
                                    if (n.action == KeyEvent.ACTION_DOWN && n.keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                                        onStageChange(OverlayStage.GROUPS_CHANNELS)
                                        true
                                    } else false
                                },
                            onClick = { onStageChange(OverlayStage.GROUPS_CHANNELS) }
                        )
                    }
                } else {
                    val focusTargetIdx = channels.indexOfFirst { it.id == (previewChannel?.id ?: activeChannel?.id) }
                        .coerceAtLeast(0)

                    LazyColumn(
                        state = channelListState,
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                        contentPadding = PaddingValues(bottom = 12.dp)
                    ) {
                        itemsIndexed(channels, key = { _, it -> it.id }) { idx, ch ->
                            val isPlayingCh = ch.id == activeChannel?.id
                            val prog = currentProgramFor(ch)
                            val rowInteraction = remember { MutableInteractionSource() }
                            val focused by rowInteraction.collectIsFocusedAsState()

                            LaunchedEffect(focused) {
                                if (focused) {
                                    previewChannel = ch
                                    focusedProgram = currentProgramFor(ch) ?: programsForChannel(ch).firstOrNull()
                                }
                            }

                            val bg by animateColorAsState(
                                when {
                                    focused -> TiViColors.FocusWhite
                                    isPlayingCh -> Color(0x28FFFFFF)
                                    else -> Color.Transparent
                                },
                                tween(110),
                                label = "tmChBg"
                            )
                            val fg = if (focused) TiViColors.FocusDarkText else TiViColors.TextPrimary
                            val sub = if (focused) Color(0xFF3A4452) else TiViColors.TextSecondary

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(bg)
                                    .then(
                                        if (stage == OverlayStage.CHANNELS_EPG && idx == focusTargetIdx) {
                                            Modifier.focusRequester(channelFocusRequester)
                                        } else Modifier
                                    )
                                    .onPreviewKeyEvent { ev ->
                                        val n = ev.nativeKeyEvent
                                        if (n.action == KeyEvent.ACTION_DOWN) {
                                            when (n.keyCode) {
                                                KeyEvent.KEYCODE_DPAD_LEFT -> {
                                                    // 2nd LEFT press opens Groups + Channels (IMG_5038)
                                                    onStageChange(OverlayStage.GROUPS_CHANNELS)
                                                    true
                                                }
                                                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                                    if (stage == OverlayStage.CHANNELS_EPG && previewPrograms.isNotEmpty()) {
                                                        runCatching { epgFocusRequester.requestFocus() }
                                                        true
                                                    } else false
                                                }
                                                KeyEvent.KEYCODE_PROG_RED, KeyEvent.KEYCODE_BOOKMARK -> {
                                                    onToggleFavorite(ch)
                                                    true
                                                }
                                                else -> false
                                            }
                                        } else false
                                    }
                                    .clickable(
                                        interactionSource = rowInteraction,
                                        indication = null
                                    ) {
                                        if (stage == OverlayStage.GROUPS_CHANNELS) {
                                            previewChannel = ch
                                            onStageChange(OverlayStage.CHANNELS_EPG)
                                        } else {
                                            onSelectChannel(ch)
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    ChannelLogoBox(
                                        logoUrl = ch.logoUrl,
                                        name = ch.name,
                                        size = 38.dp,
                                        onLightSurface = focused
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Text(
                                                text = "${ch.number} ${ch.name}",
                                                color = fg,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (ch.isFavorite) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Star,
                                                    contentDescription = null,
                                                    tint = if (focused) Color(0xFFB8860B) else TiViColors.StarGold,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = prog?.title ?: "Keine Information",
                                            color = sub,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        GlassProgressBar(
                                            progress = prog?.progressAt(now) ?: 0f,
                                            modifier = Modifier.fillMaxWidth(),
                                            onLightSurface = focused
                                        )
                                    }
                                    if (isPlayingCh) {
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
                                            contentDescription = "Läuft",
                                            tint = if (focused) TiViColors.FocusDarkText else TiViColors.Accent,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // === IMG_5037: Middle EPG Schedule Column + Top-Right Program Detail Card ===
            if (stage == OverlayStage.CHANNELS_EPG) {
                val shownChannel = previewChannel ?: activeChannel

                // Middle column: vertical EPG schedule for focused channel
                Column(
                    modifier = Modifier
                        .width(305.dp)
                        .fillMaxHeight()
                        .padding(start = 14.dp, top = 8.dp, bottom = 8.dp)
                ) {
                    if (shownChannel != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(bottom = 12.dp)
                        ) {
                            ChannelLogoBox(
                                logoUrl = shownChannel.logoUrl,
                                name = shownChannel.name,
                                size = 38.dp
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${shownChannel.number} ${shownChannel.name}",
                                    color = TiViColors.TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = shownChannel.group,
                                    color = TiViColors.TextSecondary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    if (previewPrograms.isEmpty()) {
                        Text(
                            text = "Keine EPG-Informationen für diesen Kanal",
                            color = TiViColors.TextMuted,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    } else {
                        val liveIdx = previewPrograms.indexOfFirst { it.isLiveAt(now) }.coerceAtLeast(0)
                        LaunchedEffect(previewChannel?.id, liveIdx) {
                            epgListState.scrollToItem((liveIdx - 2).coerceAtLeast(0))
                        }
                        LazyColumn(
                            state = epgListState,
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            itemsIndexed(previewPrograms, key = { _, p -> p.id }) { idx, prog ->
                                val isLive = prog.isLiveAt(now)
                                val epInteraction = remember { MutableInteractionSource() }
                                val epFocused by epInteraction.collectIsFocusedAsState()
                                LaunchedEffect(epFocused) {
                                    if (epFocused) focusedProgram = prog
                                }
                                val epBg by animateColorAsState(
                                    if (epFocused) TiViColors.FocusWhite else Color.Transparent,
                                    tween(100),
                                    label = "epRowBg"
                                )
                                val timeColor = when {
                                    epFocused -> TiViColors.FocusDarkText
                                    isLive -> TiViColors.Accent
                                    else -> TiViColors.TextSecondary
                                }
                                val titleColor = when {
                                    epFocused -> TiViColors.FocusDarkText
                                    isLive -> TiViColors.Accent
                                    else -> TiViColors.TextPrimary
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(epBg)
                                        .then(if (idx == liveIdx) Modifier.focusRequester(epgFocusRequester) else Modifier)
                                        .onPreviewKeyEvent { ev ->
                                            val n = ev.nativeKeyEvent
                                            if (n.action == KeyEvent.ACTION_DOWN && n.keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                                                runCatching { channelFocusRequester.requestFocus() }
                                                true
                                            } else false
                                        }
                                        .clickable(
                                            interactionSource = epInteraction,
                                            indication = null
                                        ) {
                                            shownChannel?.let(onSelectChannel)
                                        }
                                        .padding(horizontal = 10.dp, vertical = 7.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = timeFmt.format(Date(prog.startTimeMillis)),
                                        color = timeColor,
                                        fontSize = 13.sp,
                                        fontWeight = if (isLive || epFocused) FontWeight.Bold else FontWeight.Medium
                                    )
                                    Text(
                                        text = prog.title,
                                        color = titleColor,
                                        fontSize = 14.sp,
                                        fontWeight = if (isLive || epFocused) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }

                // Right floating Program Detail Card (matches top-right glass card in IMG_5037)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(start = 12.dp, top = 8.dp)
                ) {
                    val cardProg = focusedProgram ?: currentProgramFor(shownChannel)
                    if (cardProg != null) {
                        GlassPanel(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .fillMaxWidth(0.95f),
                            cornerRadius = 16.dp,
                            backgroundColor = TiViColors.GlassOverlay,
                            borderColor = TiViColors.GlassBorder
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = cardProg.title,
                                    color = TiViColors.TextPrimary,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = "${timeFmt.format(Date(cardProg.startTimeMillis))} – ${timeFmt.format(Date(cardProg.endTimeMillis))}",
                                        color = TiViColors.TextSecondary,
                                        fontSize = 13.sp
                                    )
                                    if (cardProg.isLiveAt(now)) {
                                        GlassProgressBar(
                                            progress = cardProg.progressAt(now),
                                            modifier = Modifier.width(64.dp)
                                        )
                                        Text(
                                            text = "${cardProg.remainingMinutesAt(now)} Min",
                                            color = TiViColors.TextSecondary,
                                            fontSize = 13.sp
                                        )
                                    }
                                }
                                if (cardProg.description.isNotBlank()) {
                                    Text(
                                        text = cardProg.description,
                                        color = TiViColors.TextSecondary,
                                        fontSize = 13.sp,
                                        lineHeight = 19.sp,
                                        maxLines = 6,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    // Bottom-right remote hint pill
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .clip(RoundedCornerShape(50.dp))
                            .background(Color(0x990B1118))
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        RemoteHintChip("◀", "Gruppen")
                        RemoteHintChip("▶", "EPG")
                        RemoteHintChip("OK", "Abspielen")
                        RemoteHintChip("↩", "Schließen")
                    }
                }
            }
        }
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
                        grp.equals("Alle Kanäle", true) || grp.equals("Alle Sender", true) -> Icons.Rounded.Apps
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
                                    } else Modifier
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
                                    modifier = Modifier.width(26.dp)
                                )
                                ChannelLogoBox(
                                    logoUrl = ch.logoUrl,
                                    name = ch.name,
                                    size = 34.dp,
                                    onLightSurface = focused
                                )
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
