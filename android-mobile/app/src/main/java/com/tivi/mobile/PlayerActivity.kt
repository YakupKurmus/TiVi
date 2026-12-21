package com.tivi.mobile

import android.app.PictureInPictureParams
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Color
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.util.VLCVideoLayout

data class TrackOption(val id: Int, val name: String, val selected: Boolean)

class PlayerActivity : ComponentActivity() {
    private var mediaSession: MediaSession? = null

    private var exoPlayer: ExoPlayer? = null
    private var libVlc: LibVLC? = null
    private var vlcPlayer: MediaPlayer? = null

    private val currentIndexState = mutableIntStateOf(0)
    private val isPlayingState = mutableStateOf(false)
    private val isBufferingState = mutableStateOf(true)
    private val errorState = mutableStateOf<String?>(null)
    private val positionMsState = mutableLongStateOf(0L)
    private val durationMsState = mutableLongStateOf(0L)
    private val fillModeState = mutableStateOf(false)
    private val inPipState = mutableStateOf(false)

    private var payload: PlaybackPayload? = null
    private var useExo: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemBars()

        val p = PlaybackPayloadStore.current
        if (p == null) {
            finish()
            return
        }
        payload = p
        useExo = p.playerEngine == "apple"
        currentIndexState.intValue = p.currentIndex

        setupMediaSession()
        initEngine()
        loadCurrentItem(seekSeconds = p.startPosition)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                finish()
            }
        })

        setContent {
            MobilePlayerScreen()
        }
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    private fun setupMediaSession() {
        mediaSession = MediaSession(this, "TiViMobileSession").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() { resumePlayback() }
                override fun onPause() { pausePlayback() }
                override fun onSkipToNext() { switchIndex(1) }
                override fun onSkipToPrevious() { switchIndex(-1) }
                override fun onSeekTo(pos: Long) { seekToMs(pos) }
            })
            isActive = true
        }
    }

    private fun updateMediaSession(title: String, subtitle: String, playing: Boolean) {
        val session = mediaSession ?: return
        session.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, subtitle)
                .build()
        )
        val actions = PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS or
            PlaybackState.ACTION_SEEK_TO
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(actions)
                .setState(
                    if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                    positionMsState.longValue,
                    1.0f
                )
                .build()
        )
        MediaPlaybackService.start(this, title, subtitle)
    }

    private fun initEngine() {
        if (useExo) {
            exoPlayer = ExoPlayer.Builder(this).build().apply {
                addListener(object : Player.Listener {
                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        isPlayingState.value = isPlaying
                        val item = activeItem()
                        updateMediaSession(cleanTitle(item.title), item.subtitle, isPlaying)
                    }

                    override fun onPlaybackStateChanged(playbackState: Int) {
                        isBufferingState.value = playbackState == Player.STATE_BUFFERING
                        if (playbackState == Player.STATE_ENDED && !activeItem().isLive) {
                            switchIndex(1)
                        }
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        errorState.value = error.localizedMessage ?: "Wiedergabefehler"
                        isBufferingState.value = false
                    }
                })
            }
        } else {
            libVlc = LibVLC(
                this,
                arrayListOf(
                    "--no-drop-late-frames",
                    "--no-skip-frames",
                    "--network-caching=1500",
                    "--live-caching=1500"
                )
            )
            vlcPlayer = MediaPlayer(libVlc).apply {
                setEventListener { ev ->
                    runOnUiThread {
                        when (ev.type) {
                            MediaPlayer.Event.Opening, MediaPlayer.Event.Buffering -> {
                                isBufferingState.value = ev.buffering < 99f
                            }
                            MediaPlayer.Event.Playing -> {
                                isBufferingState.value = false
                                isPlayingState.value = true
                                errorState.value = null
                                val item = activeItem()
                                updateMediaSession(cleanTitle(item.title), item.subtitle, true)
                            }
                            MediaPlayer.Event.Paused -> {
                                isPlayingState.value = false
                                val item = activeItem()
                                updateMediaSession(cleanTitle(item.title), item.subtitle, false)
                            }
                            MediaPlayer.Event.EncounteredError -> {
                                errorState.value = "Stream konnte nicht geladen werden"
                                isBufferingState.value = false
                                isPlayingState.value = false
                            }
                            MediaPlayer.Event.EndReached -> {
                                if (!activeItem().isLive) switchIndex(1)
                            }
                            MediaPlayer.Event.TimeChanged -> {
                                positionMsState.longValue = time.coerceAtLeast(0L)
                                durationMsState.longValue = length.coerceAtLeast(0L)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun activeItem(): QueueItem {
        val p = payload!!
        val idx = currentIndexState.intValue
        if (idx in p.queue.indices) return p.queue[idx]
        return QueueItem(
            url = p.url,
            title = p.title,
            subtitle = p.subtitle,
            group = "Live TV",
            logo = "",
            isFavorite = false,
            isLive = p.isLive,
            itemId = "",
            episodeId = "",
            startPosition = p.startPosition
        )
    }

    private fun loadCurrentItem(seekSeconds: Double = 0.0) {
        val item = activeItem()
        errorState.value = null
        isBufferingState.value = true
        positionMsState.longValue = 0L
        durationMsState.longValue = 0L
        updateMediaSession(cleanTitle(item.title), item.subtitle, true)

        if (useExo) {
            val player = exoPlayer ?: return
            player.setMediaItem(MediaItem.fromUri(Uri.parse(item.url)))
            player.prepare()
            if (seekSeconds > 1 && !item.isLive) {
                player.seekTo((seekSeconds * 1000).toLong())
            }
            player.playWhenReady = true
        } else {
            val vlc = libVlc ?: return
            val mp = vlcPlayer ?: return
            val media = Media(vlc, Uri.parse(item.url)).apply {
                setHWDecoderEnabled(true, false)
            }
            mp.media = media
            media.release()
            mp.play()
            if (seekSeconds > 1 && !item.isLive) {
                mp.time = (seekSeconds * 1000).toLong()
            }
        }
    }

    private fun switchIndex(delta: Int) {
        val q = payload?.queue ?: return
        if (q.size <= 1) return
        val next = (currentIndexState.intValue + delta + q.size) % q.size
        currentIndexState.intValue = next
        loadCurrentItem(0.0)
    }

    private fun selectIndex(idx: Int) {
        val q = payload?.queue ?: return
        if (idx !in q.indices) return
        currentIndexState.intValue = idx
        loadCurrentItem(0.0)
    }

    private fun resumePlayback() {
        if (useExo) exoPlayer?.play() else vlcPlayer?.play()
    }

    private fun pausePlayback() {
        if (useExo) exoPlayer?.pause() else vlcPlayer?.pause()
    }

    private fun togglePlayPause() {
        if (isPlayingState.value) pausePlayback() else resumePlayback()
    }

    private fun seekToMs(ms: Long) {
        val target = ms.coerceAtLeast(0L)
        if (useExo) exoPlayer?.seekTo(target) else vlcPlayer?.time = target
        positionMsState.longValue = target
    }

    private fun jumpBy(deltaMs: Long) {
        val cur = if (useExo) exoPlayer?.currentPosition ?: 0L else vlcPlayer?.time ?: 0L
        seekToMs(cur + deltaMs)
    }

    private fun enterPip() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
                .build()
            enterPictureInPictureMode(params)
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPipState.value = isInPictureInPictureMode
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (isPlayingState.value && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            enterPip()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        MediaPlaybackService.stop(this)
        mediaSession?.isActive = false
        mediaSession?.release()
        mediaSession = null
        exoPlayer?.release()
        exoPlayer = null
        vlcPlayer?.stop()
        vlcPlayer?.detachViews()
        vlcPlayer?.release()
        vlcPlayer = null
        libVlc?.release()
        libVlc = null
    }

    private fun cleanTitle(raw: String): String {
        var s = raw.trim()
        if (s.startsWith("#")) {
            val idx = s.indexOf(' ')
            if (idx > 1 && s.substring(1, idx).all { it.isDigit() }) {
                s = s.substring(idx + 1).trim()
            }
        }
        val colon = s.indexOf(':')
        if (colon >= 0) {
            val after = s.substring(colon + 1).trim()
            if (after.isNotEmpty()) s = after
        }
        return s.ifEmpty { raw }
    }

    private fun formatMs(ms: Long): String {
        val totalSec = (ms / 1000).coerceAtLeast(0)
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
    }

    @OptIn(UnstableApi::class)
    @Composable
    private fun MobilePlayerScreen() {
        val p = payload ?: return
        val curIdx by currentIndexState
        val item = activeItem()
        val isPlaying by isPlayingState
        val isBuffering by isBufferingState
        val errMsg by errorState
        val posMs by positionMsState
        val durMs by durationMsState
        val fillMode by fillModeState
        val inPip by inPipState

        var showControls by remember { mutableStateOf(true) }
        var showPlaylist by remember { mutableStateOf(false) }
        var showTrackDialog by remember { mutableStateOf<String?>(null) }

        // Poll ExoPlayer position every 500ms
        LaunchedEffect(useExo, isPlaying) {
            if (useExo) {
                while (true) {
                    exoPlayer?.let {
                        positionMsState.longValue = it.currentPosition.coerceAtLeast(0L)
                        durationMsState.longValue = it.duration.takeIf { d -> d != C.TIME_UNSET } ?: 0L
                    }
                    delay(500)
                }
            }
        }

        // Auto-hide controls
        LaunchedEffect(showControls, isPlaying, showPlaylist) {
            if (showControls && isPlaying && !showPlaylist) {
                delay(4000)
                showControls = false
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ComposeColor.Black)
                .pointerInput(p.queue.size) {
                    detectTapGestures(onTap = {
                        if (!showPlaylist) showControls = !showControls
                    })
                }
                .pointerInput(p.queue.size) {
                    var totalDragY = 0f
                    detectVerticalDragGestures(
                        onDragStart = { totalDragY = 0f },
                        onVerticalDrag = { _, dragAmount -> totalDragY += dragAmount },
                        onDragEnd = {
                            if (totalDragY < -90f && p.queue.size > 1) {
                                showPlaylist = true
                            }
                        }
                    )
                }
                .pointerInput(p.queue.size) {
                    var totalDragX = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { totalDragX = 0f },
                        onHorizontalDrag = { _, dragAmount -> totalDragX += dragAmount },
                        onDragEnd = {
                            if (p.queue.size > 1 && !showPlaylist) {
                                if (totalDragX < -100f) switchIndex(1)
                                else if (totalDragX > 100f) switchIndex(-1)
                            }
                        }
                    )
                }
        ) {
            // Video Surface
            if (useExo) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            useController = false
                            player = exoPlayer
                            resizeMode = if (fillMode) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
                        }
                    },
                    update = { view ->
                        view.resizeMode = if (fillMode) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                AndroidView(
                    factory = { ctx ->
                        VLCVideoLayout(ctx).also { layout ->
                            vlcPlayer?.attachViews(layout, null, false, false)
                        }
                    },
                    update = {
                        vlcPlayer?.scale = if (fillMode) 0f else 0f
                        vlcPlayer?.aspectRatio = if (fillMode) "16:9" else null
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }

            if (isBuffering && !inPip) {
                CircularProgressIndicator(
                    color = ComposeColor.White,
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            if (errMsg != null && !inPip) {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(20.dp))
                        .background(ComposeColor(0xCC161618))
                        .border(1.dp, ComposeColor.White.copy(alpha = 0.15f), RoundedCornerShape(20.dp))
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(errMsg ?: "", color = ComposeColor.White, fontSize = 14.sp)
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { loadCurrentItem(0.0) }) {
                        Text("Erneut versuchen")
                    }
                }
            }

            // Controls Overlay
            AnimatedVisibility(
                visible = showControls && !showPlaylist && !inPip,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    ComposeColor.Black.copy(alpha = 0.65f),
                                    ComposeColor.Transparent,
                                    ComposeColor.Black.copy(alpha = 0.78f)
                                )
                            )
                        )
                        .systemBarsPadding()
                ) {
                    // Top bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { finish() },
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(ComposeColor.White.copy(alpha = 0.15f))
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Zurück", tint = ComposeColor.White)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = cleanTitle(item.title),
                                color = ComposeColor.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (item.subtitle.isNotEmpty()) {
                                Text(
                                    text = item.subtitle,
                                    color = ComposeColor.White.copy(alpha = 0.7f),
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            IconButton(
                                onClick = { enterPip() },
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(ComposeColor.White.copy(alpha = 0.15f))
                            ) {
                                Icon(Icons.Default.PictureInPictureAlt, contentDescription = "PiP", tint = ComposeColor.White)
                            }
                            Spacer(Modifier.width(8.dp))
                        }
                        IconButton(
                            onClick = {
                                val isLand = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
                                requestedOrientation = if (isLand) ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                            },
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(ComposeColor.White.copy(alpha = 0.15f))
                        ) {
                            Icon(Icons.Default.ScreenRotation, contentDescription = "Drehen", tint = ComposeColor.White)
                        }
                        if (p.queue.size > 1) {
                            Spacer(Modifier.width(8.dp))
                            IconButton(
                                onClick = { showPlaylist = true },
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(ComposeColor.White.copy(alpha = 0.15f))
                            ) {
                                Icon(Icons.AutoMirrored.Filled.List, contentDescription = "Senderliste", tint = ComposeColor.White)
                            }
                        }
                    }

                    // Center transport controls
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        if (p.queue.size > 1) {
                            IconButton(onClick = { switchIndex(-1) }) {
                                Icon(Icons.Default.SkipPrevious, contentDescription = "Vorheriger", tint = ComposeColor.White, modifier = Modifier.size(34.dp))
                            }
                        }
                        if (!item.isLive) {
                            IconButton(onClick = { jumpBy(-10_000L) }) {
                                Icon(Icons.Default.Replay10, contentDescription = "-10s", tint = ComposeColor.White, modifier = Modifier.size(32.dp))
                            }
                        }
                        IconButton(
                            onClick = { togglePlayPause() },
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(ComposeColor.White.copy(alpha = 0.22f))
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = "Play/Pause",
                                tint = ComposeColor.White,
                                modifier = Modifier.size(36.dp)
                            )
                        }
                        if (!item.isLive) {
                            IconButton(onClick = { jumpBy(10_000L) }) {
                                Icon(Icons.Default.Forward10, contentDescription = "+10s", tint = ComposeColor.White, modifier = Modifier.size(32.dp))
                            }
                        }
                        if (p.queue.size > 1) {
                            IconButton(onClick = { switchIndex(1) }) {
                                Icon(Icons.Default.SkipNext, contentDescription = "Nächster", tint = ComposeColor.White, modifier = Modifier.size(34.dp))
                            }
                        }
                    }

                    // Bottom bar (Seekbar + Aspect + Tracks)
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        if (!item.isLive && durMs > 0L) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(formatMs(posMs), color = ComposeColor.White.copy(alpha = 0.8f), fontSize = 12.sp)
                                Slider(
                                    value = (posMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f),
                                    onValueChange = { frac -> seekToMs((frac * durMs).toLong()) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(horizontal = 8.dp),
                                    colors = SliderDefaults.colors(thumbColor = ComposeColor.White, activeTrackColor = ComposeColor.White)
                                )
                                Text(formatMs(durMs), color = ComposeColor.White.copy(alpha = 0.8f), fontSize = 12.sp)
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilterChip(
                                selected = fillMode,
                                onClick = { fillModeState.value = !fillMode },
                                label = { Text(if (fillMode) "Füllen" else "Anpassen", fontSize = 12.sp) },
                                leadingIcon = { Icon(Icons.Default.AspectRatio, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            )
                            FilterChip(
                                selected = false,
                                onClick = { showTrackDialog = "audio" },
                                label = { Text("Tonspur", fontSize = 12.sp) },
                                leadingIcon = { Icon(Icons.Default.Audiotrack, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            )
                            FilterChip(
                                selected = false,
                                onClick = { showTrackDialog = "sub" },
                                label = { Text("Untertitel", fontSize = 12.sp) },
                                leadingIcon = { Icon(Icons.Default.Subtitles, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            )
                        }
                    }
                }
            }

            // Frosted-Glass Playlist Overlay (Swipe Up)
            AnimatedVisibility(
                visible = showPlaylist && !inPip,
                enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
            ) {
                GlassPlaylistOverlay(
                    queue = p.queue,
                    currentIndex = curIdx,
                    onSelect = { idx ->
                        showPlaylist = false
                        selectIndex(idx)
                    },
                    onClose = { showPlaylist = false }
                )
            }

            // Audio / Subtitle Track Picker Dialog
            if (showTrackDialog != null) {
                val isAudio = showTrackDialog == "audio"
                val tracks = remember(showTrackDialog) { readTracks(isAudio) }
                AlertDialog(
                    onDismissRequest = { showTrackDialog = null },
                    title = { Text(if (isAudio) "Tonspur wählen" else "Untertitel wählen") },
                    text = {
                        Column {
                            if (!isAudio) {
                                TextButton(onClick = {
                                    disableSubtitles()
                                    showTrackDialog = null
                                }) { Text("Aus") }
                            }
                            if (tracks.isEmpty()) {
                                Text("Keine Spuren verfügbar.")
                            } else {
                                tracks.forEach { tr ->
                                    TextButton(onClick = {
                                        selectTrack(isAudio, tr.id)
                                        showTrackDialog = null
                                    }) {
                                        Text("${if (tr.selected) "✓ " else ""}${tr.name}")
                                    }
                                }
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showTrackDialog = null }) { Text("Schließen") }
                    }
                )
            }
        }
    }

    private fun readTracks(isAudio: Boolean): List<TrackOption> {
        if (useExo) {
            val player = exoPlayer ?: return emptyList()
            val trackType = if (isAudio) C.TRACK_TYPE_AUDIO else C.TRACK_TYPE_TEXT
            val list = mutableListOf<TrackOption>()
            player.currentTracks.groups.forEachIndexed { gIdx, group ->
                if (group.type == trackType) {
                    for (i in 0 until group.length) {
                        val fmt = group.getTrackFormat(i)
                        val label = listOfNotNull(fmt.label, fmt.language).joinToString(" · ").ifBlank { "Spur ${list.size + 1}" }
                        list.add(TrackOption(gIdx * 100 + i, label, group.isTrackSelected(i)))
                    }
                }
            }
            return list
        } else {
            val mp = vlcPlayer ?: return emptyList()
            val raw = if (isAudio) mp.audioTracks else mp.spuTracks
            val active = if (isAudio) mp.audioTrack else mp.spuTrack
            return raw?.filter { it.id >= 0 }?.map {
                TrackOption(it.id, it.name ?: "Spur ${it.id}", it.id == active)
            } ?: emptyList()
        }
    }

    @OptIn(UnstableApi::class)
    private fun selectTrack(isAudio: Boolean, id: Int) {
        if (useExo) {
            val player = exoPlayer ?: return
            val gIdx = id / 100
            val tIdx = id % 100
            val groups = player.currentTracks.groups
            if (gIdx in groups.indices) {
                val mediaGroup = groups[gIdx].mediaTrackGroup
                player.trackSelectionParameters = player.trackSelectionParameters
                    .buildUpon()
                    .setOverrideForType(TrackSelectionOverride(mediaGroup, tIdx))
                    .build()
            }
        } else {
            val mp = vlcPlayer ?: return
            if (isAudio) mp.audioTrack = id else mp.spuTrack = id
        }
    }

    private fun disableSubtitles() {
        if (useExo) {
            val player = exoPlayer ?: return
            player.trackSelectionParameters = player.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .build()
        } else {
            vlcPlayer?.spuTrack = -1
        }
    }

    @Composable
    private fun GlassPlaylistOverlay(
        queue: List<QueueItem>,
        currentIndex: Int,
        onSelect: (Int) -> Unit,
        onClose: () -> Unit
    ) {
        val availableGroups = remember(queue) {
            val seen = linkedSetOf("Alle", "Favoriten")
            queue.forEach { if (it.group.isNotBlank()) seen.add(it.group) }
            seen.toList()
        }
        var selectedGroup by remember(currentIndex, availableGroups) {
            val curGrp = queue.getOrNull(currentIndex)?.group.orEmpty()
            mutableStateOf(if (curGrp.isNotEmpty() && availableGroups.contains(curGrp)) curGrp else "Alle")
        }
        var groupExpanded by remember { mutableStateOf(false) }
        var searchQuery by remember { mutableStateOf("") }

        val filteredIndices = remember(queue, selectedGroup, searchQuery) {
            val q = searchQuery.trim().lowercase()
            queue.indices.filter { idx ->
                val item = queue[idx]
                val grpOk = when (selectedGroup) {
                    "Alle" -> true
                    "Favoriten" -> item.isFavorite
                    else -> item.group == selectedGroup
                }
                if (!grpOk) return@filter false
                if (q.isEmpty()) return@filter true
                cleanTitle(item.title).lowercase().contains(q) || item.subtitle.lowercase().contains(q)
            }
        }

        val listState = rememberLazyListState()
        LaunchedEffect(filteredIndices, currentIndex) {
            val pos = filteredIndices.indexOf(currentIndex)
            if (pos >= 0) {
                listState.scrollToItem((pos - 2).coerceAtLeast(0))
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ComposeColor.Black.copy(alpha = 0.45f))
                .clickable(onClick = onClose)
                .systemBarsPadding()
                .padding(10.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(26.dp))
                    .background(ComposeColor(0xD9161618))
                    .border(1.dp, ComposeColor.White.copy(alpha = 0.18f), RoundedCornerShape(26.dp))
                    .clickable(enabled = false) {}
                    .padding(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Senderliste", color = ComposeColor.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(ComposeColor.White.copy(alpha = 0.14f))
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Schließen", tint = ComposeColor.White, modifier = Modifier.size(16.dp))
                    }
                }
                Spacer(Modifier.height(10.dp))

                // Group Dropdown
                Box {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(ComposeColor.White.copy(alpha = 0.12f))
                            .border(0.75.dp, ComposeColor.White.copy(alpha = 0.18f), RoundedCornerShape(14.dp))
                            .clickable { groupExpanded = true }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Gruppe: $selectedGroup", color = ComposeColor.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Icon(Icons.Default.UnfoldMore, contentDescription = null, tint = ComposeColor.White.copy(alpha = 0.75f), modifier = Modifier.size(18.dp))
                    }
                    DropdownMenu(expanded = groupExpanded, onDismissRequest = { groupExpanded = false }) {
                        availableGroups.forEach { grp ->
                            DropdownMenuItem(
                                text = { Text("${if (grp == selectedGroup) "✓ " else ""}$grp") },
                                onClick = {
                                    selectedGroup = grp
                                    groupExpanded = false
                                }
                            )
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Sender filtern…", color = ComposeColor.White.copy(alpha = 0.5f), fontSize = 14.sp) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = ComposeColor.White.copy(alpha = 0.6f)) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = ComposeColor.White,
                        unfocusedTextColor = ComposeColor.White,
                        focusedBorderColor = ComposeColor.White.copy(alpha = 0.35f),
                        unfocusedBorderColor = ComposeColor.White.copy(alpha = 0.16f)
                    )
                )

                Spacer(Modifier.height(10.dp))

                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    itemsIndexed(filteredIndices, key = { _, qIdx -> qIdx }) { _, qIdx ->
                        val ch = queue[qIdx]
                        val title = cleanTitle(ch.title)
                        val isCur = qIdx == currentIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (isCur) ComposeColor.White.copy(alpha = 0.16f) else ComposeColor.Transparent)
                                .clickable { onSelect(qIdx) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(ComposeColor.White.copy(alpha = 0.10f))
                                    .border(0.75.dp, ComposeColor.White.copy(alpha = 0.15f), RoundedCornerShape(10.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (ch.logo.isNotBlank()) {
                                    AsyncImage(
                                        model = ch.logo,
                                        contentDescription = null,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.size(34.dp)
                                    )
                                } else {
                                    Text(
                                        text = title.take(2).uppercase(),
                                        color = ComposeColor.White.copy(alpha = 0.75f),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = title,
                                    color = ComposeColor.White,
                                    fontWeight = if (isCur) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val sub = listOf(ch.subtitle, ch.group).filter { it.isNotBlank() }.joinToString(" · ")
                                if (sub.isNotEmpty()) {
                                    Text(
                                        text = sub,
                                        color = ComposeColor.White.copy(alpha = 0.6f),
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (isCur) {
                                Text(
                                    text = if (ch.isLive) " ● LIVE " else " ▶ ",
                                    color = ComposeColor.Black,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(ComposeColor.White)
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
