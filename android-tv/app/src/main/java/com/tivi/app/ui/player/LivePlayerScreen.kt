package com.tivi.app.ui.player

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.tivi.app.data.model.Channel
import com.tivi.app.data.model.ChannelOverlayMode
import com.tivi.app.data.model.DefaultRemoteMappings
import com.tivi.app.data.model.EpgProgram
import com.tivi.app.data.model.HistoryEntry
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
import com.tivi.app.ui.input.SixKeyHandlers
import com.tivi.app.ui.input.rememberRemoteKeyDetector
import com.tivi.app.ui.theme.TiViColors
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

private enum class OverlayStage {
    NONE,
    /** 1x D-Pad LEFT -> Compact Channel List without EPG over Live TV */
    CHANNELS_ONLY,
    /** OK / Expand -> Channels + EPG Schedule + Top-right Program Detail Card (IMG_5037) */
    CHANNELS_EPG,
    /** 2x D-Pad LEFT -> Groups + Channels over Live TV (IMG_5038) */
    GROUPS_CHANNELS
}

private data class TrackOption(
    val label: String,
    val group: Tracks.Group?,
    val trackIndex: Int
)

private fun openExternalVlcPlayer(context: Context, url: String, title: String): Boolean {
    return runCatching {
        val uri = Uri.parse(url)
        val vlcIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "video/*")
            setPackage("org.videolan.vlc")
            putExtra("title", title)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (vlcIntent.resolveActivity(context.packageManager) != null) {
            context.startActivity(vlcIntent)
        } else {
            val generic = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "video/*")
                putExtra("title", title)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(generic)
        }
        true
    }.getOrDefault(false)
}

@OptIn(UnstableApi::class)
@Composable
fun LivePlayerScreen(
    streamUrl: String,
    title: String,
    subtitle: String,
    isVod: Boolean = false,
    startPosition: Float = 0f,
    hasPrevVod: Boolean = false,
    hasNextVod: Boolean = false,
    groups: List<String>,
    selectedGroup: String,
    channels: List<Channel>,
    recentChannels: List<Channel> = emptyList(),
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
    onStepVod: (Int) -> Boolean = { false },
    onVodProgress: (Float) -> Unit = {},
    onVodEnded: () -> Unit = {},
    onSyncPlaylist: () -> Unit,
    onOpenSettings: () -> Unit,
    onEnterPip: () -> Unit,
    onDismissReminder: () -> Unit,
    onClose: () -> Unit,
    historyEntries: List<HistoryEntry> = emptyList(),
    cleanChannelName: (Channel) -> String = { it.name },
    onRecordHistory: (Channel, Int) -> Unit = { _, _ -> },
    onOpenSearch: () -> Unit = {},
    onJumpToGroups: () -> Unit = {},
    onShowToast: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentStreamUrlState by rememberUpdatedState(streamUrl)
    val currentIsVodState by rememberUpdatedState(isVod)
    val currentOnVodEnded by rememberUpdatedState(onVodEnded)
    val currentOnVodProgress by rememberUpdatedState(onVodProgress)

    var overlayStage by remember { mutableStateOf(OverlayStage.NONE) }
    var showInfoBar by remember { mutableStateOf(true) }
    var showTransportBar by remember { mutableStateOf(false) }
    var showQuickMenu by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(true) }
    var isMuted by remember { mutableStateOf(false) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var playerError by remember { mutableStateOf<String?>(null) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var isVodSeekable by remember { mutableStateOf(isVod) }
    var digitBuffer by remember { mutableStateOf("") }
    var statusBanner by remember { mutableStateOf<String?>(null) }
    var wasPlayingBeforeStop by remember { mutableStateOf(true) }
    var resizeMode by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var triedMp4Fallback by remember(streamUrl) { mutableStateOf(false) }
    var didSeekToStart by remember(streamUrl) { mutableStateOf(false) }
    var lastReportedPct by remember(streamUrl) { mutableFloatStateOf(0f) }

    // StreamQuart / TiviMate 6-key overlay states
    var showStreamQuartControlPanel by remember { mutableStateOf(false) }
    var showProgramInfoBox by remember { mutableStateOf(false) }
    var channelOverlayMode by remember { mutableStateOf(ChannelOverlayMode.NONE) }
    var showHistoryOverlay by remember { mutableStateOf(false) }
    var showAudioDrawer by remember { mutableStateOf(false) }
    var showSubtitleDrawer by remember { mutableStateOf(false) }
    var audioSyncMs by remember { mutableIntStateOf(0) }
    var sleepTimerMinutes by remember { mutableIntStateOf(0) }
    var isCatchUpPlayback by remember(streamUrl) { mutableStateOf(false) }
    val keyDetector = rememberRemoteKeyDetector()

    // Record channel in History if watched >= 10s (and has Catch-up)
    LaunchedEffect(selectedChannel?.id, isVod) {
        val ch = selectedChannel
        if (ch != null && !isVod) {
            delay(10_000L)
            onRecordHistory(ch, 10)
        }
    }

    var audioOptions by remember { mutableStateOf<List<TrackOption>>(emptyList()) }
    var activeAudioLabel by remember { mutableStateOf("Standard") }
    var subtitleOptions by remember { mutableStateOf<List<TrackOption>>(emptyList()) }
    var activeSubtitleLabel by remember { mutableStateOf("Aus") }

    // Long-press OK tracking for Android TV & Fire TV remotes
    var okDownTime by remember { mutableLongStateOf(0L) }
    var okLongHandled by remember { mutableStateOf(false) }

    val rootFocus = remember { FocusRequester() }
    val transportPlayFocus = remember { FocusRequester() }
    val quickMenuFocus = remember { FocusRequester() }
    val reminderFocus = remember { FocusRequester() }
    val errorRetryFocus = remember { FocusRequester() }

    val exoPlayer = remember {
        val httpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(20_000)
            .setReadTimeoutMs(30_000)
            .setUserAgent("VLC/3.0.20 LibVLC/3.0.20")
        val dataSourceFactory = DefaultDataSource.Factory(context, httpFactory)
        val renderersFactory = DefaultRenderersFactory(context)
            .setEnableDecoderFallback(true)
        ExoPlayer.Builder(context, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .build()
            .apply {
                playWhenReady = true
            }
    }

    fun refreshTracks(tracks: Tracks) {
        val aud = mutableListOf<TrackOption>()
        var selAud = "Standard"
        val subs = mutableListOf(TrackOption("Aus", null, -1))
        var selSub = "Aus"
        val textDisabled = exoPlayer.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)

        for (group in tracks.groups) {
            if (group.type == C.TRACK_TYPE_AUDIO) {
                for (i in 0 until group.length) {
                    val fmt = group.getTrackFormat(i)
                    val lbl = listOfNotNull(
                        fmt.label?.takeIf { it.isNotBlank() },
                        fmt.language?.takeIf { it.isNotBlank() && it != "und" }?.uppercase(),
                        fmt.sampleMimeType?.substringAfter('/')?.uppercase()
                    ).distinct().joinToString(" · ").ifBlank { "Spur ${aud.size + 1}" }
                    aud.add(TrackOption(lbl, group, i))
                    if (group.isTrackSelected(i)) selAud = lbl
                }
            } else if (group.type == C.TRACK_TYPE_TEXT) {
                for (i in 0 until group.length) {
                    val fmt = group.getTrackFormat(i)
                    val lbl = listOfNotNull(
                        fmt.label?.takeIf { it.isNotBlank() },
                        fmt.language?.takeIf { it.isNotBlank() && it != "und" }?.uppercase()
                    ).distinct().joinToString(" · ").ifBlank { "Untertitel ${subs.size}" }
                    subs.add(TrackOption(lbl, group, i))
                    if (!textDisabled && group.isTrackSelected(i)) selSub = lbl
                }
            }
        }
        audioOptions = aud
        activeAudioLabel = selAud
        subtitleOptions = subs
        activeSubtitleLabel = if (textDisabled) "Aus" else selSub
    }

    fun cycleAudioTrack() {
        if (audioOptions.size <= 1) {
            statusBanner = "Tonspur: $activeAudioLabel"
            return
        }
        val curIdx = audioOptions.indexOfFirst { it.label == activeAudioLabel }.coerceAtLeast(0)
        val next = audioOptions[(curIdx + 1) % audioOptions.size]
        val grp = next.group ?: return
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
            .addOverride(TrackSelectionOverride(grp.mediaTrackGroup, next.trackIndex))
            .build()
        activeAudioLabel = next.label
        statusBanner = "Tonspur: ${next.label}"
    }

    fun cycleSubtitleTrack() {
        if (subtitleOptions.size <= 1) {
            statusBanner = "Keine Untertitel im Stream gefunden"
            return
        }
        val curIdx = subtitleOptions.indexOfFirst { it.label == activeSubtitleLabel }.coerceAtLeast(0)
        val next = subtitleOptions[(curIdx + 1) % subtitleOptions.size]
        if (next.group == null) {
            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                .buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .build()
            activeSubtitleLabel = "Aus"
            statusBanner = "Untertitel: Aus"
        } else {
            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                .buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .addOverride(TrackSelectionOverride(next.group.mediaTrackGroup, next.trackIndex))
                .build()
            activeSubtitleLabel = next.label
            statusBanner = "Untertitel: ${next.label}"
        }
    }

    fun cycleResizeMode() {
        resizeMode = when (resizeMode) {
            AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        }
        val label = when (resizeMode) {
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "Zoom (Vollbild)"
            AspectRatioFrameLayout.RESIZE_MODE_FILL -> "Strecken (16:9)"
            else -> "Einpassen (Original)"
        }
        statusBanner = "Bildformat: $label"
    }

    val resizeLabel = when (resizeMode) {
        AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "Zoom"
        AspectRatioFrameLayout.RESIZE_MODE_FILL -> "Strecken"
        else -> "Einpassen"
    }

    fun toggleMute() {
        isMuted = !isMuted
        exoPlayer.volume = if (isMuted) 0f else 1f
        statusBanner = if (isMuted) "Ton: Stummgeschaltet" else "Ton: Aktiviert"
    }

    fun cyclePlaybackSpeed() {
        val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
        val idx = speeds.indexOfFirst { abs(it - playbackSpeed) < 0.01f }.coerceAtLeast(0)
        val next = speeds[(idx + 1) % speeds.size]
        playbackSpeed = next
        exoPlayer.setPlaybackSpeed(next)
        statusBanner = "Geschwindigkeit: ${next}×"
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (playing) playerError = null
            }

            override fun onTracksChanged(tracks: Tracks) {
                refreshTracks(tracks)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED && currentIsVodState) {
                    currentOnVodEnded()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val rawUrl = currentStreamUrlState
                val canFallbackToMp4 = !triedMp4Fallback &&
                    Regex("""\.(mkv|avi|flv|wmv|ts)(\?.*)?$""", RegexOption.IGNORE_CASE).containsMatchIn(rawUrl)
                if (canFallbackToMp4) {
                    triedMp4Fallback = true
                    val mp4Url = rawUrl.replace(
                        Regex("""\.(mkv|avi|flv|wmv|ts)(\?.*)?$""", RegexOption.IGNORE_CASE),
                        ".mp4$2"
                    )
                    statusBanner = "Wechsle Container auf MP4…"
                    playerError = null
                    exoPlayer.setMediaItem(MediaItem.fromUri(mp4Url))
                    exoPlayer.prepare()
                    exoPlayer.play()
                    return
                }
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
        triedMp4Fallback = false
        didSeekToStart = false
        lastReportedPct = 0f
        exoPlayer.setMediaItem(MediaItem.fromUri(streamUrl))
        exoPlayer.prepare()
        exoPlayer.play()
        showInfoBar = true
    }

    LaunchedEffect(exoPlayer, streamUrl, startPosition, isVod) {
        while (true) {
            isVodSeekable = isVod || (exoPlayer.isCurrentMediaItemSeekable && !exoPlayer.isCurrentMediaItemLive)
            positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            durationMs = exoPlayer.duration.coerceAtLeast(0L)
            if (isVod && !didSeekToStart && startPosition in 0.02f..0.94f && durationMs > 5_000L) {
                didSeekToStart = true
                exoPlayer.seekTo((durationMs * startPosition).toLong())
            }
            if (isVod && durationMs > 5_000L && positionMs > 0L) {
                val pct = (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                if (abs(pct - lastReportedPct) >= 0.02f) {
                    lastReportedPct = pct
                    currentOnVodProgress(pct)
                }
            }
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
        if (digitBuffer.isNotEmpty() && !isVod) {
            delay(1_400L)
            val num = digitBuffer.toIntOrNull()
            digitBuffer = ""
            if (num != null && !onPlayChannelNumber(num)) {
                statusBanner = "Kanal $num nicht gefunden"
            }
        }
    }

    val showChannelList = !isVod && overlayStage != OverlayStage.NONE
    val hasInteractiveOverlay = showChannelList || showQuickMenu || showTransportBar || activeReminder != null || playerError != null

    LaunchedEffect(overlayStage, showQuickMenu, showTransportBar, activeReminder, playerError) {
        delay(60)
        when {
            showQuickMenu -> runCatching { quickMenuFocus.requestFocus() }
            showTransportBar -> runCatching { transportPlayFocus.requestFocus() }
            playerError != null && !showChannelList -> runCatching { errorRetryFocus.requestFocus() }
            activeReminder != null && !showChannelList -> runCatching { reminderFocus.requestFocus() }
            !hasInteractiveOverlay -> runCatching { rootFocus.requestFocus() }
        }
    }

    fun executeAction(action: RemoteAction) {
        if (isVod) {
            when (action) {
                RemoteAction.OPEN_CHANNEL_LIST -> {
                    if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                    showInfoBar = true
                }
                RemoteAction.OPEN_QUICK_MENU -> showQuickMenu = !showQuickMenu
                RemoteAction.SHOW_INFO_BAR -> showTransportBar = !showTransportBar
                RemoteAction.OPEN_TV_GUIDE -> onClose()
                RemoteAction.OPEN_SETTINGS -> onOpenSettings()
                RemoteAction.TOGGLE_PIP -> onEnterPip()
                else -> showInfoBar = true
            }
            return
        }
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
            showAudioDrawer -> showAudioDrawer = false
            showSubtitleDrawer -> showSubtitleDrawer = false
            showHistoryOverlay -> showHistoryOverlay = false
            channelOverlayMode != ChannelOverlayMode.NONE -> channelOverlayMode = ChannelOverlayMode.NONE
            showStreamQuartControlPanel -> showStreamQuartControlPanel = false
            showProgramInfoBox -> showProgramInfoBox = false
            overlayStage == OverlayStage.GROUPS_CHANNELS -> overlayStage = OverlayStage.CHANNELS_ONLY
            overlayStage == OverlayStage.CHANNELS_EPG || overlayStage == OverlayStage.CHANNELS_ONLY -> overlayStage = OverlayStage.NONE
            showQuickMenu -> showQuickMenu = false
            showTransportBar -> showTransportBar = false
            activeReminder != null -> onDismissReminder()
            isVod -> onClose()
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

                // When an interactive overlay is open, let its inner D-Pad handlers run; only intercept Back / Menu / Up-to-close-transport
                if (hasInteractiveOverlay) {
                    if (native.action == KeyEvent.ACTION_DOWN) {
                        when (code) {
                            KeyEvent.KEYCODE_BACK -> {
                                handleBackPress()
                                return@onPreviewKeyEvent true
                            }
                            KeyEvent.KEYCODE_DPAD_UP -> {
                                if (showTransportBar && !showQuickMenu) {
                                    showTransportBar = false
                                    return@onPreviewKeyEvent true
                                }
                            }
                            KeyEvent.KEYCODE_MENU -> {
                                if (showQuickMenu) {
                                    showQuickMenu = false
                                    return@onPreviewKeyEvent true
                                } else if (showTransportBar) {
                                    showTransportBar = false
                                    showQuickMenu = true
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
                                if (!isVod && digitBuffer.isNotEmpty()) {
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

                if (!isVod) {
                    digitFromKeyCode(code)?.let { d ->
                        if (digitBuffer.length < 4) digitBuffer += d
                        return@onPreviewKeyEvent true
                    }
                }

                when (code) {
                    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_PAGE_UP -> {
                        if (isVod) {
                            showTransportBar = true
                        } else {
                            onZapChannel(-1)
                        }
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_PAGE_DOWN -> {
                        if (isVod) {
                            showTransportBar = true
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
                            // 1x D-Pad LEFT opens compact channel list without EPG (2x LEFT opens Groups)
                            val leftAction = effectiveMap[RemoteButton.LEFT] ?: RemoteAction.OPEN_CHANNEL_LIST
                            if (leftAction == RemoteAction.OPEN_CHANNEL_LIST) {
                                overlayStage = OverlayStage.CHANNELS_ONLY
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
                    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                        if (isVodSeekable) exoPlayer.seekTo(exoPlayer.currentPosition + 30_000L) else onZapChannel(1)
                        showInfoBar = true
                        true
                    }
                    KeyEvent.KEYCODE_MEDIA_REWIND -> {
                        if (isVodSeekable) exoPlayer.seekTo((exoPlayer.currentPosition - 30_000L).coerceAtLeast(0L)) else onZapChannel(-1)
                        showInfoBar = true
                        true
                    }
                    KeyEvent.KEYCODE_MEDIA_NEXT -> {
                        if (isVod) {
                            if (!onStepVod(1) && isVodSeekable) {
                                exoPlayer.seekTo(exoPlayer.currentPosition + 30_000L)
                            }
                        } else {
                            onZapChannel(1)
                        }
                        showInfoBar = true
                        true
                    }
                    KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                        if (isVod) {
                            if (!onStepVod(-1) && isVodSeekable) {
                                exoPlayer.seekTo((exoPlayer.currentPosition - 30_000L).coerceAtLeast(0L))
                            }
                        } else {
                            onZapChannel(-1)
                        }
                        showInfoBar = true
                        true
                    }
                    KeyEvent.KEYCODE_VOLUME_MUTE, KeyEvent.KEYCODE_MUTE -> {
                        toggleMute()
                        true
                    }
                    KeyEvent.KEYCODE_MEDIA_AUDIO_TRACK -> {
                        cycleAudioTrack()
                        true
                    }
                    KeyEvent.KEYCODE_CAPTIONS -> {
                        cycleSubtitleTrack()
                        true
                    }
                    KeyEvent.KEYCODE_INFO -> {
                        if (isVod) showTransportBar = !showTransportBar else showInfoBar = !showInfoBar
                        true
                    }
                    KeyEvent.KEYCODE_GUIDE, KeyEvent.KEYCODE_TV -> {
                        onClose()
                        true
                    }
                    KeyEvent.KEYCODE_LAST_CHANNEL -> {
                        if (!isVod) onPreviousChannel()
                        true
                    }
                    KeyEvent.KEYCODE_MENU -> {
                        showTransportBar = false
                        showQuickMenu = !showQuickMenu
                        overlayStage = OverlayStage.NONE
                        true
                    }
                    KeyEvent.KEYCODE_PROG_RED, KeyEvent.KEYCODE_BOOKMARK -> {
                        if (!isVod) executeAction(effectiveMap[RemoteButton.COLOR_RED] ?: RemoteAction.TOGGLE_FAVORITE)
                        else cycleAudioTrack()
                        true
                    }
                    KeyEvent.KEYCODE_PROG_GREEN -> {
                        if (!isVod) overlayStage = OverlayStage.CHANNELS_EPG else cycleSubtitleTrack()
                        true
                    }
                    KeyEvent.KEYCODE_PROG_YELLOW -> {
                        if (!isVod) onPreviousChannel() else cycleResizeMode()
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
        // Full-screen Media3 Video Surface with dynamic resizeMode (Fit / Zoom / Fill)
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    isFocusable = false
                    isFocusableInTouchMode = false
                }
            },
            update = { view ->
                if (view.resizeMode != resizeMode) {
                    view.resizeMode = resizeMode
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        // Stream playback error banner with TV remote recovery + External VLC launch
        if (playerError != null && !showChannelList && !showQuickMenu) {
            GlassPanel(
                modifier = Modifier
                    .align(Alignment.Center)
                    .width(520.dp),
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
                                triedMp4Fallback = false
                                exoPlayer.setMediaItem(MediaItem.fromUri(streamUrl))
                                exoPlayer.prepare()
                                exoPlayer.play()
                            }
                        )
                        TvActionButton(
                            text = "In VLC öffnen",
                            icon = Icons.AutoMirrored.Rounded.OpenInNew,
                            onClick = {
                                if (!openExternalVlcPlayer(context, streamUrl, title)) {
                                    statusBanner = "Kein externer Video-Player (VLC) installiert"
                                }
                            }
                        )
                        if (!isVod) {
                            TvActionButton(
                                text = "Nächster",
                                onClick = {
                                    playerError = null
                                    onZapChannel(1)
                                }
                            )
                        }
                        TvActionButton(
                            text = "Zurück",
                            onClick = onClose
                        )
                    }
                }
            }
        }

        // Overlay Designs: TiviMate Split (1x LEFT = Channels only, OK = Channels+EPG, 2x LEFT = Groups) or Apple TV Compact
        if (!isVod) {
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
        }

        // StreamQuart Program Info Box (RECHTS lang in Zustand A)
        if (!isVod && showProgramInfoBox) {
            val ch = selectedChannel
            StreamQuartProgramInfoBox(
                channel = ch,
                program = currentProgramFor(ch),
                cleanName = ch?.let(cleanChannelName) ?: title,
                onDismiss = { showProgramInfoBox = false },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 28.dp, end = 32.dp)
            )
        }

        // StreamQuart Info- & Kontrollpanel (OK kurz in Zustand A -> Zustand B)
        if (showStreamQuartControlPanel) {
            val ch = selectedChannel
            val curProg = currentProgramFor(ch)
            val progs = ch?.let(programsForChannel).orEmpty()
            val nextProg = curProg?.let { cp -> progs.firstOrNull { it.startTimeMillis >= cp.endTimeMillis } }
            val fmtSize = exoPlayer.videoSize
            val resLabel = if (fmtSize.width > 0 && fmtSize.height > 0) "${fmtSize.width}×${fmtSize.height}" else "HD"
            StreamQuartInfoControlPanel(
                channel = ch,
                cleanName = ch?.let(cleanChannelName) ?: title,
                currentProgram = curProg,
                nextProgram = nextProg,
                recentChannels = recentChannels,
                currentProgramFor = { currentProgramFor(it) },
                cleanChannelName = cleanChannelName,
                isPlaying = isPlaying,
                isCatchUp = isCatchUpPlayback,
                isVod = isVod,
                videoResolutionLabel = resLabel,
                audioLabel = activeAudioLabel,
                subtitleLabel = activeSubtitleLabel,
                audioSyncMs = audioSyncMs,
                aspectRatioLabel = resizeLabel,
                sleepTimerLabel = if (sleepTimerMinutes > 0) "${sleepTimerMinutes}m" else "Aus",
                keyDetector = keyDetector,
                onSwitchChannel = { target ->
                    isCatchUpPlayback = false
                    showStreamQuartControlPanel = false
                    onPlayChannel(target)
                },
                onTogglePlayPause = { if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() },
                onSeekStep = { delta ->
                    exoPlayer.seekTo((exoPlayer.currentPosition + delta).coerceAtLeast(0L))
                },
                onReturnToLive = {
                    isCatchUpPlayback = false
                    selectedChannel?.let(onPlayChannel)
                    showStreamQuartControlPanel = false
                },
                onOpenSearch = {
                    showStreamQuartControlPanel = false
                    onOpenSearch()
                },
                onOpenChannelList = {
                    showStreamQuartControlPanel = false
                    channelOverlayMode = ChannelOverlayMode.OVERLAY
                },
                onOpenHistory = {
                    showStreamQuartControlPanel = false
                    showHistoryOverlay = true
                },
                onToggleMultiview = { onShowToast("Multi-View: Kanal ${ch?.let(cleanChannelName) ?: title} vorgemerkt") },
                onEnterPip = {
                    showStreamQuartControlPanel = false
                    onEnterPip()
                },
                onOpenAudioTracks = {
                    showStreamQuartControlPanel = false
                    showAudioDrawer = true
                },
                onCycleAudioSync = {
                    audioSyncMs = when (audioSyncMs) {
                        0 -> 150
                        150 -> 300
                        300 -> -150
                        else -> 0
                    }
                    onShowToast("Audio-Sync: $audioSyncMs ms")
                },
                onOpenSubtitleTracks = {
                    showStreamQuartControlPanel = false
                    showSubtitleDrawer = true
                },
                onCycleAspectRatio = { cycleResizeMode() },
                onCycleSleepTimer = {
                    sleepTimerMinutes = when (sleepTimerMinutes) {
                        0 -> 30
                        30 -> 60
                        60 -> 90
                        else -> 0
                    }
                    onShowToast(if (sleepTimerMinutes > 0) "Sleep-Timer: $sleepTimerMinutes Min" else "Sleep-Timer: Aus")
                },
                onToggleFavorite = { ch?.let(onToggleFavorite) },
                onOpenExternalPlayer = {
                    if (!openExternalVlcPlayer(context, streamUrl, title)) {
                        onShowToast("Kein externer Video-Player gefunden")
                    }
                },
                onOpenSettings = {
                    showStreamQuartControlPanel = false
                    onOpenSettings()
                },
                onDismiss = { showStreamQuartControlPanel = false }
            )
        }

        // Zustand D: Senderliste (Overlay-Modus & Vorschau-Modus) inkl. Catch-up-Spalten
        if (!isVod && channelOverlayMode != ChannelOverlayMode.NONE) {
            StreamQuartChannelOverlayColumns(
                mode = channelOverlayMode,
                groups = groups,
                selectedGroup = selectedGroup,
                channels = channels,
                selectedChannel = selectedChannel,
                programsForChannel = programsForChannel,
                cleanChannelName = cleanChannelName,
                keyDetector = keyDetector,
                onSelectGroup = onSelectGroup,
                onPreviewChannel = { ch ->
                    onPlayChannel(ch)
                },
                onPlayChannelFullscreen = { ch ->
                    isCatchUpPlayback = false
                    channelOverlayMode = ChannelOverlayMode.NONE
                    onPlayChannel(ch)
                },
                onPlayCatchUpProgram = { ch, prog ->
                    isCatchUpPlayback = true
                    channelOverlayMode = ChannelOverlayMode.NONE
                    onPlayChannel(ch)
                    onShowToast("Catch-up gestartet: ${prog.title}")
                },
                onDismiss = { channelOverlayMode = ChannelOverlayMode.NONE }
            )
        }

        // Zustand E: Verlaufsliste (HOCH lang in Zustand A)
        if (!isVod && showHistoryOverlay) {
            StreamQuartHistoryOverlay(
                historyEntries = historyEntries,
                onSelectEntry = { entry ->
                    val target = channels.firstOrNull { it.id == entry.channelId }
                    if (target != null) {
                        onPlayChannel(target)
                    } else {
                        onShowToast("Sender „${entry.channelName}“ nicht in aktueller Liste")
                    }
                },
                onDismiss = { showHistoryOverlay = false }
            )
        }

        // StreamQuart Slide-Over Drawer für Tonspuren & Untertitel
        if (showAudioDrawer) {
            StreamQuartTrackDrawer(
                title = "Tonspuren",
                options = audioOptions.map { it.label to (it.label == activeAudioLabel) },
                onSelectIndex = { idx ->
                    audioOptions.getOrNull(idx)?.let { opt ->
                        val builder = exoPlayer.trackSelectionParameters.buildUpon()
                        if (opt.group != null) {
                            builder.setOverrideForType(TrackSelectionOverride(opt.group.mediaTrackGroup, opt.trackIndex))
                        }
                        exoPlayer.trackSelectionParameters = builder.build()
                        activeAudioLabel = opt.label
                    }
                },
                onDismiss = { showAudioDrawer = false }
            )
        }
        if (showSubtitleDrawer) {
            StreamQuartTrackDrawer(
                title = "Untertitelspuren",
                options = subtitleOptions.map { it.label to (it.label == activeSubtitleLabel) },
                onSelectIndex = { idx ->
                    subtitleOptions.getOrNull(idx)?.let { opt ->
                        val builder = exoPlayer.trackSelectionParameters.buildUpon()
                        if (opt.group == null) {
                            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                        } else {
                            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                            builder.setOverrideForType(TrackSelectionOverride(opt.group.mediaTrackGroup, opt.trackIndex))
                        }
                        exoPlayer.trackSelectionParameters = builder.build()
                        activeSubtitleLabel = opt.label
                    }
                },
                onDismiss = { showSubtitleDrawer = false }
            )
        }

        // Interactive D-Pad VOD Transport Control Bar (shown on DPAD_UP / DPAD_DOWN / INFO in VOD)
        AnimatedVisibility(
            visible = isVod && showTransportBar && !showQuickMenu,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(180)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 42.dp, vertical = 27.dp)
        ) {
            GlassPanel(
                modifier = Modifier.fillMaxWidth(0.92f),
                cornerRadius = 22.dp,
                backgroundColor = TiViColors.GlassOverlay,
                borderColor = TiViColors.GlassBorderStrong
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
                            Text(
                                text = title,
                                color = TiViColors.TextPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (subtitle.isNotBlank()) {
                                Text(
                                    text = subtitle,
                                    color = TiViColors.TextSecondary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (durationMs > 0L) {
                            Text(
                                text = "${formatMs(positionMs)} / ${formatMs(durationMs)}",
                                color = TiViColors.TextSecondary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    if (durationMs > 0L) {
                        GlassProgressBar(
                            progress = (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (hasPrevVod) {
                            TvActionButton(
                                text = "Vorherige",
                                icon = Icons.Rounded.SkipPrevious,
                                onClick = { onStepVod(-1) }
                            )
                        }
                        TvActionButton(
                            text = "-30s",
                            icon = Icons.Rounded.FastRewind,
                            onClick = { exoPlayer.seekTo((exoPlayer.currentPosition - 30_000L).coerceAtLeast(0L)) }
                        )
                        TvActionButton(
                            text = "-10s",
                            icon = Icons.Rounded.FastRewind,
                            onClick = { exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)) }
                        )
                        TvActionButton(
                            text = if (isPlaying) "Pause" else "Wiedergeben",
                            icon = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            primary = true,
                            modifier = Modifier.focusRequester(transportPlayFocus),
                            onClick = { if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() }
                        )
                        TvActionButton(
                            text = "+10s",
                            icon = Icons.Rounded.FastForward,
                            onClick = { exoPlayer.seekTo(exoPlayer.currentPosition + 10_000L) }
                        )
                        TvActionButton(
                            text = "+30s",
                            icon = Icons.Rounded.FastForward,
                            onClick = { exoPlayer.seekTo(exoPlayer.currentPosition + 30_000L) }
                        )
                        if (hasNextVod) {
                            TvActionButton(
                                text = "Nächste",
                                icon = Icons.Rounded.SkipNext,
                                onClick = { onStepVod(1) }
                            )
                        }
                        TvActionButton(
                            text = if (isMuted) "Stumm" else "Ton",
                            icon = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                            onClick = { toggleMute() }
                        )
                        TvActionButton(
                            text = "${playbackSpeed}×",
                            icon = Icons.Rounded.Speed,
                            onClick = { cyclePlaybackSpeed() }
                        )
                        TvActionButton(
                            text = "Menü",
                            icon = Icons.Rounded.Settings,
                            onClick = {
                                showTransportBar = false
                                showQuickMenu = true
                            }
                        )
                        TvActionButton(
                            text = "Zurück",
                            icon = Icons.Rounded.Close,
                            onClick = onClose
                        )
                    }
                }
            }
        }

        // Bottom minimal floating info bar (overscan-safe, pure remote hints + VOD timeline / Live recent channels)
        AnimatedVisibility(
            visible = (showInfoBar || !isPlaying) && !showChannelList && !showQuickMenu && !showTransportBar,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(240)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 48.dp, vertical = 27.dp)
        ) {
            GlassPanel(
                modifier = Modifier.fillMaxWidth(0.84f),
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
                                if (!isVod) {
                                    selectedChannel?.let {
                                        GlassBadge("#${it.number}")
                                        GlassBadge(it.badge)
                                    }
                                } else {
                                    GlassBadge("VOD")
                                    GlassBadge(resizeLabel)
                                }
                                if (!isPlaying) {
                                    GlassBadge("PAUSIERT")
                                }
                                if (isMuted) {
                                    GlassBadge("STUMM")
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
                    } else if (!isVod && selectedChannel != null) {
                        val liveProg = currentProgramFor(selectedChannel)
                        if (liveProg != null) {
                            GlassProgressBar(
                                progress = liveProg.progressAt(System.currentTimeMillis()),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    if (!isVod && recentChannels.size > 1) {
                        val prevNames = recentChannels.filter { it.id != selectedChannel?.id }.take(4).joinToString("  •  ") { it.name }
                        if (prevNames.isNotBlank()) {
                            Text(
                                text = "Zuletzt gesehen: $prevNames",
                                color = TiViColors.TextMuted,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isVodSeekable) {
                            RemoteHintChip("OK", if (isPlaying) "Pause" else "Weiter")
                            RemoteHintChip("◀ ▶", "±10 Sek.")
                            RemoteHintChip("▲ ▼", "Player-Buttons")
                            RemoteHintChip("OK lang / ≡", "Ton, UT & Zoom")
                            RemoteHintChip("↩", "Beenden")
                        } else {
                            RemoteHintChip("OK", "Sender & EPG")
                            RemoteHintChip("1× ◀", "Senderliste")
                            RemoteHintChip("2× ◀", "Gruppen")
                            RemoteHintChip("▶", "Info")
                            RemoteHintChip("▲ ▼", "Sender")
                            RemoteHintChip("OK lang", "Menü")
                        }
                    }
                }
            }
        }

        // Quick menu overlay (D-Pad focusable, overscan-safe, includes Play/Pause, Prev/Next, Mute, Audio, Subtitles, Speed, Zoom & VLC!)
        AnimatedVisibility(
            visible = showQuickMenu,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(150)),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(horizontal = 48.dp, vertical = 27.dp)
        ) {
            GlassPanel(
                modifier = Modifier.width(335.dp),
                cornerRadius = 22.dp,
                backgroundColor = TiViColors.GlassOverlay,
                borderColor = TiViColors.GlassBorderStrong
            ) {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (isVod) "VOD-PLAYER MENÜ" else "SCHNELLMENÜ",
                        color = TiViColors.TextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                    TvActionButton(
                        text = if (isPlaying) "Pausieren" else "Fortsetzen",
                        icon = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(quickMenuFocus),
                        onClick = {
                            if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                            showQuickMenu = false
                        }
                    )
                    if (isVod) {
                        if (hasPrevVod) {
                            TvActionButton(
                                text = "Vorherige Folge / Titel",
                                icon = Icons.Rounded.SkipPrevious,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    showQuickMenu = false
                                    onStepVod(-1)
                                }
                            )
                        }
                        if (hasNextVod) {
                            TvActionButton(
                                text = "Nächste Folge / Titel",
                                icon = Icons.Rounded.SkipNext,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    showQuickMenu = false
                                    onStepVod(1)
                                }
                            )
                        }
                        TvActionButton(
                            text = "Geschwindigkeit: ${playbackSpeed}×",
                            icon = Icons.Rounded.Speed,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { cyclePlaybackSpeed() }
                        )
                    } else {
                        TvActionButton(
                            text = "Vorheriger Sender",
                            icon = Icons.Rounded.SkipPrevious,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                showQuickMenu = false
                                onZapChannel(-1)
                            }
                        )
                        TvActionButton(
                            text = "Nächster Sender",
                            icon = Icons.Rounded.SkipNext,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                showQuickMenu = false
                                onZapChannel(1)
                            }
                        )
                    }
                    TvActionButton(
                        text = if (isMuted) "Ton: Stummgeschaltet" else "Ton: Aktiviert",
                        icon = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { toggleMute() }
                    )
                    TvActionButton(
                        text = "Tonspur: $activeAudioLabel",
                        icon = Icons.Rounded.Audiotrack,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { cycleAudioTrack() }
                    )
                    TvActionButton(
                        text = "Untertitel: $activeSubtitleLabel",
                        icon = Icons.Rounded.Subtitles,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { cycleSubtitleTrack() }
                    )
                    TvActionButton(
                        text = "Bildformat: $resizeLabel",
                        icon = Icons.Rounded.AspectRatio,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { cycleResizeMode() }
                    )
                    TvActionButton(
                        text = "In VLC / Extern öffnen",
                        icon = Icons.AutoMirrored.Rounded.OpenInNew,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            showQuickMenu = false
                            if (!openExternalVlcPlayer(context, streamUrl, title)) {
                                statusBanner = "Kein externer Player (VLC) installiert"
                            }
                        }
                    )
                    if (!isVod) {
                        TvActionButton(
                            text = "Senderliste & EPG (OK)",
                            icon = Icons.AutoMirrored.Rounded.List,
                            modifier = Modifier.fillMaxWidth(),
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
                        text = if (isVod) "Wiedergabe beenden" else "TV-Guide / Beenden",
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
        if (!isVod && digitBuffer.isNotEmpty()) {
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
        if (stage == OverlayStage.CHANNELS_EPG || stage == OverlayStage.CHANNELS_ONLY) {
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
                    colorStops = when (stage) {
                        OverlayStage.GROUPS_CHANNELS -> arrayOf(
                            0.0f to TiViColors.ObsidianBg.copy(alpha = 0.94f),
                            0.55f to TiViColors.ObsidianBg.copy(alpha = 0.80f),
                            0.62f to Color.Transparent
                        )
                        OverlayStage.CHANNELS_ONLY -> arrayOf(
                            0.0f to TiViColors.ObsidianBg.copy(alpha = 0.90f),
                            0.32f to TiViColors.ObsidianBg.copy(alpha = 0.72f),
                            0.42f to Color.Transparent
                        )
                        else -> arrayOf(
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
                                                    onStageChange(OverlayStage.CHANNELS_ONLY)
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
                                        onStageChange(OverlayStage.CHANNELS_ONLY)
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

            // === Channel List Column (shown in CHANNELS_ONLY, CHANNELS_EPG and GROUPS_CHANNELS) ===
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
                                .then(
                                    if (stage == OverlayStage.CHANNELS_EPG || stage == OverlayStage.CHANNELS_ONLY) {
                                        Modifier.focusRequester(channelFocusRequester)
                                    } else Modifier
                                )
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
                                        if ((stage == OverlayStage.CHANNELS_EPG || stage == OverlayStage.CHANNELS_ONLY) && idx == focusTargetIdx) {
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
                                                    if (stage == OverlayStage.CHANNELS_ONLY) {
                                                        onStageChange(OverlayStage.CHANNELS_EPG)
                                                        true
                                                    } else if (stage == OverlayStage.CHANNELS_EPG && previewPrograms.isNotEmpty()) {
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
                                            onStageChange(OverlayStage.CHANNELS_ONLY)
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
