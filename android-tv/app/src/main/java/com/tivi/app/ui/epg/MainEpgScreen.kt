package com.tivi.app.ui.epg

import android.view.KeyEvent
import androidx.annotation.OptIn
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.tivi.app.data.model.AppTab
import com.tivi.app.data.model.Channel
import com.tivi.app.data.model.ChannelListEditMode
import com.tivi.app.data.model.EpgDesignMode
import com.tivi.app.data.model.EpgProgram
import com.tivi.app.ui.components.ChannelLogoBox
import com.tivi.app.ui.components.GlassBadge
import com.tivi.app.ui.components.GlassPanel
import com.tivi.app.ui.components.GlassProgressBar
import com.tivi.app.ui.components.PinEntryDialog
import com.tivi.app.ui.components.RemoteHintChip
import com.tivi.app.ui.components.StreamQuartBottomHintBar
import com.tivi.app.ui.components.StreamQuartTopClock
import com.tivi.app.ui.components.TextInputDialog
import com.tivi.app.ui.components.TvActionButton
import com.tivi.app.ui.components.TvGlassPillItem
import com.tivi.app.ui.input.SixKeyHandlers
import com.tivi.app.ui.input.rememberRemoteKeyDetector
import com.tivi.app.ui.input.sixKeyControls
import com.tivi.app.ui.theme.TiViColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun MainEpgScreen(
    designMode: EpgDesignMode,
    livePreviewEnabled: Boolean,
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
    onSelectTab: (AppTab) -> Unit,
    allAvailableGroups: List<String> = groups,
    hiddenGroups: Set<String> = emptySet(),
    customGroupNames: Set<String> = emptySet(),
    lockedGroups: Set<String> = emptySet(),
    isGroupLocked: (String) -> Boolean = { false },
    cleanChannelName: (Channel) -> String = { it.name },
    onUnlockGroupWithPin: (String, String) -> Boolean = { _, _ -> true },
    onCreateCustomGroup: (String, String) -> Unit = { _, _ -> },
    onDeleteCustomGroup: (String) -> Unit = {},
    onCopyChannelsToGroup: (Set<String>, String) -> Unit = { _, _ -> },
    onMoveChannelsToGroup: (Set<String>, String, String) -> Unit = { _, _, _ -> },
    onToggleGroupVisibility: (String) -> Unit = {},
    onReorderGroups: (List<String>) -> Unit = {},
    onReorderChannels: (List<String>) -> Unit = {},
    onToggleGroupLock: (String) -> Unit = {},
    onBackToFullscreen: () -> Unit = {},
    onShowToast: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    if (designMode == EpgDesignMode.APPLE_GLASS) {
        AppleGlassEpgScreen(
            groups = groups,
            selectedGroup = selectedGroup,
            channels = channels,
            selectedChannel = selectedChannel,
            programsForChannel = programsForChannel,
            currentProgramFor = currentProgramFor,
            onSelectGroup = onSelectGroup,
            onFocusChannel = onFocusChannel,
            onPlayChannel = onPlayChannel,
            onToggleFavorite = onToggleFavorite,
            modifier = modifier
        )
    } else {
        TiviMateGuideScreen(
            initialDesign = designMode,
            livePreviewEnabled = livePreviewEnabled,
            groups = groups,
            selectedGroup = selectedGroup,
            channels = channels,
            selectedChannel = selectedChannel,
            programsForChannel = programsForChannel,
            currentProgramFor = currentProgramFor,
            onSelectGroup = onSelectGroup,
            onFocusChannel = onFocusChannel,
            onPlayChannel = onPlayChannel,
            onToggleFavorite = onToggleFavorite,
            onSelectTab = onSelectTab,
            allAvailableGroups = allAvailableGroups,
            hiddenGroups = hiddenGroups,
            customGroupNames = customGroupNames,
            lockedGroups = lockedGroups,
            isGroupLocked = isGroupLocked,
            cleanChannelName = cleanChannelName,
            onUnlockGroupWithPin = onUnlockGroupWithPin,
            onCreateCustomGroup = onCreateCustomGroup,
            onDeleteCustomGroup = onDeleteCustomGroup,
            onCopyChannelsToGroup = onCopyChannelsToGroup,
            onMoveChannelsToGroup = onMoveChannelsToGroup,
            onToggleGroupVisibility = onToggleGroupVisibility,
            onReorderGroups = onReorderGroups,
            onReorderChannels = onReorderChannels,
            onToggleGroupLock = onToggleGroupLock,
            onBackToFullscreen = onBackToFullscreen,
            onShowToast = onShowToast,
            modifier = modifier
        )
    }
}

/**
 * StreamQuart-gestalteter EPG- & Live-TV-Guide mit vollständiger TiviMate-6-Tasten-Steuerung:
 * - 1x OK = Vorschaufenster, 2x OK (oder erneutes OK auf laufender Vorschau) = Vollbild
 * - OK lang = Sendermenü / Gruppenmenü (Favoriten, Gruppe erstellen, Kopieren/Verschieben, Sortieren)
 * - Links lang in Gruppen = Quick-Jump nach oben; Links lang auf Catch-up-Sender = Archiv rückwärts
 * - Zurück lang = Sofort zurück ins Vollbild-Live-TV
 */
@OptIn(UnstableApi::class)
@Composable
private fun TiviMateGuideScreen(
    initialDesign: EpgDesignMode,
    livePreviewEnabled: Boolean,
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
    onSelectTab: (AppTab) -> Unit,
    allAvailableGroups: List<String>,
    hiddenGroups: Set<String>,
    customGroupNames: Set<String>,
    lockedGroups: Set<String>,
    isGroupLocked: (String) -> Boolean,
    cleanChannelName: (Channel) -> String,
    onUnlockGroupWithPin: (String, String) -> Boolean,
    onCreateCustomGroup: (String, String) -> Unit,
    onDeleteCustomGroup: (String) -> Unit,
    onCopyChannelsToGroup: (Set<String>, String) -> Unit,
    onMoveChannelsToGroup: (Set<String>, String, String) -> Unit,
    onToggleGroupVisibility: (String) -> Unit,
    onReorderGroups: (List<String>) -> Unit,
    onReorderChannels: (List<String>) -> Unit,
    onToggleGroupLock: (String) -> Unit,
    onBackToFullscreen: () -> Unit,
    onShowToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var activeMode by remember(initialDesign) { mutableStateOf(initialDesign) }
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var focusedProgram by remember { mutableStateOf<EpgProgram?>(null) }

    // 2-stage preview -> fullscreen state + Catch-up timeline offset
    var previewChannelId by remember { mutableStateOf(selectedChannel?.id) }
    var timelineOffsetHours by remember { mutableIntStateOf(0) }

    // TiviMate interactive context menus & edit modes
    var editMode by remember { mutableStateOf(ChannelListEditMode.NONE) }
    var copySelectedIds by remember { mutableStateOf(emptySet<String>()) }
    var grabbedId by remember { mutableStateOf<String?>(null) }
    var showChannelsMenu by remember { mutableStateOf(false) }
    var showGroupsMenuFor by remember { mutableStateOf<String?>(null) }
    var showCreateGroupDialog by remember { mutableStateOf(false) }
    var showCopyTargetDrawer by remember { mutableStateOf(false) }
    var pendingPinGroup by remember { mutableStateOf<String?>(null) }

    val keyDetector = rememberRemoteKeyDetector()
    val coroutineScope = rememberCoroutineScope()

    val hasOverlayOrMode = showChannelsMenu ||
        showGroupsMenuFor != null ||
        showCreateGroupDialog ||
        showCopyTargetDrawer ||
        pendingPinGroup != null ||
        editMode != ChannelListEditMode.NONE

    // Step back cleanly: Overlays/Modes -> Expanded Menu -> Groups -> EPG-only
    androidx.activity.compose.BackHandler(enabled = hasOverlayOrMode || activeMode != initialDesign) {
        when {
            pendingPinGroup != null -> pendingPinGroup = null
            showCreateGroupDialog -> showCreateGroupDialog = false
            showCopyTargetDrawer -> showCopyTargetDrawer = false
            showChannelsMenu -> showChannelsMenu = false
            showGroupsMenuFor != null -> showGroupsMenuFor = null
            editMode != ChannelListEditMode.NONE -> {
                editMode = ChannelListEditMode.NONE
                copySelectedIds = emptySet()
                grabbedId = null
                onShowToast("Bearbeitungsmodus gespeichert & beendet")
            }
            activeMode != initialDesign -> {
                activeMode = when (activeMode) {
                    EpgDesignMode.EPG_GROUPS_SETTINGS -> EpgDesignMode.EPG_GROUPS
                    EpgDesignMode.EPG_GROUPS -> initialDesign
                    else -> initialDesign
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            nowMillis = System.currentTimeMillis()
        }
    }

    val activeChannel = selectedChannel ?: channels.firstOrNull()
    val shownProgram = focusedProgram ?: currentProgramFor(activeChannel)
    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.GERMANY) }
    val headerDateFmt = remember { SimpleDateFormat("EE., d. MMM, HH:mm", Locale.GERMANY) }

    val showGroups = activeMode == EpgDesignMode.EPG_GROUPS || activeMode == EpgDesignMode.EPG_GROUPS_SETTINGS
    val showExpandedMenu = false
    val showIconRail = false

    val epgFirstFocus = remember { FocusRequester() }
    val groupFocus = remember { FocusRequester() }
    val menuTvFocus = remember { FocusRequester() }

    val channelListState = rememberLazyListState()
    val groupListState = rememberLazyListState()

    val activeChannelIndex = remember(channels, activeChannel?.id) {
        channels.indexOfFirst { it.id == activeChannel?.id }.coerceAtLeast(0)
    }

    var isInitialGuideLaunch by remember { mutableStateOf(true) }
    LaunchedEffect(activeMode) {
        if (isInitialGuideLaunch) {
            isInitialGuideLaunch = false
            return@LaunchedEffect
        }
        when (activeMode) {
            EpgDesignMode.PLAYLIST_EPG -> {
                if (channels.isNotEmpty()) channelListState.scrollToItem(activeChannelIndex)
                delay(80)
                runCatching { epgFirstFocus.requestFocus() }
            }
            EpgDesignMode.EPG_GROUPS -> {
                val gIdx = groups.indexOfFirst { it == selectedGroup }.coerceAtLeast(0)
                if (groups.isNotEmpty()) groupListState.scrollToItem(gIdx)
                delay(80)
                runCatching { groupFocus.requestFocus() }
            }
            EpgDesignMode.EPG_GROUPS_SETTINGS -> {
                delay(80)
                runCatching { groupFocus.requestFocus() }
            }
            EpgDesignMode.APPLE_GLASS -> Unit
        }
    }

    // Half-hour timeline anchor (rounded down to current 30-min block)
    val timelineSlots = remember(nowMillis / 60_000L) {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            val min = get(Calendar.MINUTE)
            set(Calendar.MINUTE, if (min < 30) 0 else 30)
        }
        List(5) { idx -> cal.timeInMillis + idx * 30 * 60_000L }
    }
    val timelineStartMs = timelineSlots.first()
    val minutesIntoTimeline = ((nowMillis - timelineStartMs) / 60_000f).coerceIn(0f, 150f)

    // Optional real live preview ExoPlayer inside the top-left preview box
    val context = LocalContext.current
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    var previewPlayer by remember { mutableStateOf<ExoPlayer?>(null) }
    LaunchedEffect(livePreviewEnabled) {
        if (!livePreviewEnabled) {
            previewPlayer?.release()
            previewPlayer = null
            return@LaunchedEffect
        }
        delay(250L)
        if (previewPlayer == null) {
            previewPlayer = runCatching {
                val httpFactory = androidx.media3.datasource.DefaultHttpDataSource.Factory()
                    .setAllowCrossProtocolRedirects(true)
                    .setConnectTimeoutMs(12_000)
                    .setReadTimeoutMs(15_000)
                    .setUserAgent("TiVi/1.2 (Android TV)")
                val dsFactory = androidx.media3.datasource.DefaultDataSource.Factory(context, httpFactory)
                ExoPlayer.Builder(context)
                    .setMediaSourceFactory(androidx.media3.exoplayer.source.DefaultMediaSourceFactory(dsFactory))
                    .build()
                    .apply { playWhenReady = true }
            }.getOrNull()
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            previewPlayer?.release()
            previewPlayer = null
        }
    }
    // Pause preview stream when app goes to background
    DisposableEffect(lifecycleOwner, previewPlayer) {
        val player = previewPlayer
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (player == null) return@LifecycleEventObserver
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> player.pause()
                androidx.lifecycle.Lifecycle.Event.ON_START -> player.play()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    // Debounce 450ms while scrolling rapidly with TV remote to avoid spamming IPTV connections
    LaunchedEffect(previewPlayer, activeChannel?.streamUrl) {
        val player = previewPlayer
        val url = activeChannel?.streamUrl
        if (player != null && !url.isNullOrBlank()) {
            delay(450L)
            player.setMediaItem(MediaItem.fromUri(url))
            player.prepare()
            player.play()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(TiViColors.ObsidianBg)
            .sixKeyControls(
                detector = keyDetector,
                handlers = SixKeyHandlers(
                    onBackLong = {
                        onBackToFullscreen()
                        true
                    }
                )
            )
    ) {
    Row(
        modifier = Modifier.fillMaxSize()
    ) {
        // === IMG_5040 (Icon Rail) OR IMG_5041 (Expanded Sidebar with Labels & Settings) ===
        if (showIconRail || showExpandedMenu) {
            val navItems = remember {
                listOf(
                    Triple(AppTab.SEARCH, "Suchen", Icons.Rounded.Search),
                    Triple(AppTab.LIVE_TV, "TV", Icons.Rounded.Tv),
                    Triple(AppTab.MOVIES, "Filme", Icons.Rounded.Movie),
                    Triple(AppTab.SERIES, "Serien", Icons.Rounded.LiveTv)
                )
            }
            Column(
                modifier = Modifier
                    .width(if (showExpandedMenu) 195.dp else 60.dp)
                    .fillMaxHeight()
                    .background(TiViColors.CharcoalBg)
                    .padding(horizontal = if (showExpandedMenu) 14.dp else 8.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = if (showExpandedMenu) Alignment.Start else Alignment.CenterHorizontally
            ) {
                // Top Brand Logo ("tv" in rail, "TiVi" in expanded sidebar)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = if (showExpandedMenu) 8.dp else 0.dp)
                ) {
                    Text(
                        text = if (showExpandedMenu) "Ti" else "tv",
                        color = TiViColors.Accent,
                        fontSize = if (showExpandedMenu) 26.sp else 20.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    if (showExpandedMenu) {
                        Text(
                            text = "Vi",
                            color = TiViColors.TextPrimary,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Light
                        )
                    }
                }

                // Middle navigation entries
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalAlignment = if (showExpandedMenu) Alignment.Start else Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    navItems.forEach { (tab, label, icon) ->
                        SidebarNavItem(
                            icon = icon,
                            label = label,
                            expanded = showExpandedMenu,
                            selected = tab == AppTab.LIVE_TV,
                            focusRequester = if (tab == AppTab.LIVE_TV) menuTvFocus else null,
                            onMoveRight = {
                                activeMode = EpgDesignMode.EPG_GROUPS
                                runCatching { groupFocus.requestFocus() }
                            },
                            onClick = {
                                if (tab == AppTab.LIVE_TV) {
                                    activeMode = EpgDesignMode.EPG_GROUPS
                                } else {
                                    onSelectTab(tab)
                                }
                            }
                        )
                    }
                    SidebarNavItem(
                        icon = Icons.Rounded.Bookmark,
                        label = "Meine Liste",
                        expanded = showExpandedMenu,
                        selected = selectedGroup == "Favoriten",
                        onMoveRight = {
                            activeMode = EpgDesignMode.EPG_GROUPS
                            runCatching { groupFocus.requestFocus() }
                        },
                        onClick = {
                            onSelectGroup("Favoriten")
                            activeMode = EpgDesignMode.EPG_GROUPS
                        }
                    )
                }

                // Bottom Settings entry
                SidebarNavItem(
                    icon = Icons.Rounded.Settings,
                    label = "Einstellungen",
                    expanded = showExpandedMenu,
                    selected = false,
                    onMoveRight = {
                        activeMode = EpgDesignMode.EPG_GROUPS
                        runCatching { groupFocus.requestFocus() }
                    },
                    onClick = { onSelectTab(AppTab.SETTINGS) }
                )
            }
        }

        // === IMG_5040 & IMG_5041: Groups Column ===
        if (showGroups) {
            Column(
                modifier = Modifier
                    .width(220.dp)
                    .fillMaxHeight()
                    .background(TiViColors.ObsidianBg.copy(alpha = 0.96f))
                    .border(width = 1.dp, color = Color(0x14FFFFFF))
                    .padding(horizontal = 10.dp, vertical = 14.dp)
            ) {
                LazyColumn(
                    state = groupListState,
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    itemsIndexed(groups, key = { idx, g -> "${idx}_$g" }) { idx, grp ->
                        val isSelected = grp == selectedGroup
                        val isLocked = grp in lockedGroups
                        val isGrabbed = editMode == ChannelListEditMode.REORDER_GROUPS && grabbedId == grp
                        val interaction = remember { MutableInteractionSource() }
                        val focused by interaction.collectIsFocusedAsState()
                        LaunchedEffect(focused) {
                            if (focused && grp != selectedGroup && editMode != ChannelListEditMode.REORDER_GROUPS) {
                                onSelectGroup(grp)
                            }
                        }
                        val bg by animateColorAsState(
                            when {
                                isGrabbed -> TiViColors.Accent.copy(alpha = 0.30f)
                                focused -> Color(0x28E6C97A)
                                isSelected -> Color(0x20FFFFFF)
                                else -> Color.Transparent
                            },
                            tween(110),
                            label = "guideGrpBg"
                        )
                        val fg = if (focused || isSelected) TiViColors.TextPrimary else TiViColors.TextSecondary

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(bg)
                                .border(
                                    width = if (focused || isGrabbed) 1.3.dp else 0.dp,
                                    color = if (focused || isGrabbed) TiViColors.Accent else Color.Transparent,
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .then(
                                    if (isSelected || (selectedGroup !in groups && idx == 0)) {
                                        Modifier.focusRequester(groupFocus)
                                    } else Modifier
                                )
                                .sixKeyControls(
                                    detector = keyDetector,
                                    handlers = SixKeyHandlers(
                                        onUpShort = if (isGrabbed && idx > 0) {
                                            {
                                                val mutable = groups.toMutableList()
                                                val tmp = mutable[idx - 1]
                                                mutable[idx - 1] = mutable[idx]
                                                mutable[idx] = tmp
                                                onReorderGroups(mutable)
                                                true
                                            }
                                        } else null,
                                        onDownShort = if (isGrabbed && idx < groups.lastIndex) {
                                            {
                                                val mutable = groups.toMutableList()
                                                val tmp = mutable[idx + 1]
                                                mutable[idx + 1] = mutable[idx]
                                                mutable[idx] = tmp
                                                onReorderGroups(mutable)
                                                true
                                            }
                                        } else null,
                                        onLeftShort = {
                                            activeMode = EpgDesignMode.EPG_GROUPS_SETTINGS
                                            true
                                        },
                                        onLeftLong = {
                                            coroutineScope.launch {
                                                groupListState.scrollToItem(0)
                                                groups.firstOrNull()?.let(onSelectGroup)
                                                onShowToast("Zum Anfang gesprungen")
                                            }
                                            true
                                        },
                                        onRightShort = {
                                            if (isGroupLocked(grp)) {
                                                pendingPinGroup = grp
                                            } else {
                                                onSelectGroup(grp)
                                                if (initialDesign == EpgDesignMode.PLAYLIST_EPG) {
                                                    activeMode = EpgDesignMode.PLAYLIST_EPG
                                                } else {
                                                    runCatching { epgFirstFocus.requestFocus() }
                                                }
                                            }
                                            true
                                        },
                                        onOkShort = {
                                            if (editMode == ChannelListEditMode.REORDER_GROUPS) {
                                                grabbedId = if (grabbedId == grp) null else grp
                                            } else if (isGroupLocked(grp)) {
                                                pendingPinGroup = grp
                                            } else {
                                                onSelectGroup(grp)
                                                runCatching { epgFirstFocus.requestFocus() }
                                            }
                                            true
                                        },
                                        onOkLong = {
                                            showGroupsMenuFor = grp
                                            true
                                        }
                                    )
                                )
                                .clickable(
                                    interactionSource = interaction,
                                    indication = null
                                ) {
                                    if (isGroupLocked(grp)) {
                                        pendingPinGroup = grp
                                    } else {
                                        onSelectGroup(grp)
                                        runCatching { epgFirstFocus.requestFocus() }
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (focused || isSelected) {
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .height(16.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(TiViColors.Accent)
                                )
                            }
                            Text(
                                text = grp,
                                color = fg,
                                fontSize = 13.sp,
                                fontWeight = if (focused || isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (isLocked) {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = "Gesperrt",
                                    tint = TiViColors.Accent,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // === Right Main Area (Preview + Program Details on Top, Horizontal EPG Grid on Bottom) ===
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top Split: 16:9 Live Preview Window + Program Detail Info
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(186.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                // Live Video Preview Box
                val previewInteraction = remember { MutableInteractionSource() }
                val previewFocused by previewInteraction.collectIsFocusedAsState()
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            Brush.linearGradient(listOf(TiViColors.CharcoalBg, Color.Black))
                        )
                        .border(
                            width = if (previewFocused) 2.5.dp else 1.dp,
                            color = if (previewFocused) TiViColors.FocusWhite else TiViColors.GlassBorder,
                            shape = RoundedCornerShape(12.dp)
                        )
                        .clickable(
                            interactionSource = previewInteraction,
                            indication = null
                        ) { activeChannel?.let(onPlayChannel) }
                ) {
                    if (previewPlayer != null && !activeChannel?.streamUrl.isNullOrBlank()) {
                        AndroidView(
                            factory = { ctx ->
                                PlayerView(ctx).apply {
                                    player = previewPlayer
                                    useController = false
                                    isFocusable = false
                                    isFocusableInTouchMode = false
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                activeChannel?.let {
                                    ChannelLogoBox(it.logoUrl, it.name, size = 48.dp)
                                }
                                Text(
                                    text = activeChannel?.name ?: "Kein Sender",
                                    color = TiViColors.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    // Subtle LIVE corner pill
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0x99000000))
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(TiViColors.LiveDot)
                        )
                        Text("LIVE", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }

                // Program Info Area (matches IMG_5039–5041 top-right)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = shownProgram?.title ?: activeChannel?.name ?: "TiVi Live TV",
                            color = TiViColors.TextPrimary,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Column(horizontalAlignment = Alignment.End) {
                            if (activeChannel != null) {
                                Icon(
                                    imageVector = Icons.Rounded.Star,
                                    contentDescription = "Favorit",
                                    tint = if (activeChannel.isFavorite) TiViColors.StarGold else TiViColors.TextMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Text(
                                text = activeChannel?.group ?: selectedGroup,
                                color = TiViColors.TextSecondary,
                                fontSize = 12.sp,
                                maxLines = 1
                            )
                        }
                    }

                    if (shownProgram != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "${timeFmt.format(Date(shownProgram.startTimeMillis))} – ${timeFmt.format(Date(shownProgram.endTimeMillis))}",
                                color = TiViColors.TextSecondary,
                                fontSize = 13.sp
                            )
                            if (shownProgram.isLiveAt(nowMillis)) {
                                GlassProgressBar(
                                    progress = shownProgram.progressAt(nowMillis),
                                    modifier = Modifier.width(68.dp)
                                )
                                Text(
                                    text = "${shownProgram.remainingMinutesAt(nowMillis)} Min",
                                    color = TiViColors.TextSecondary,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }

                    Text(
                        text = shownProgram?.description.orEmpty().ifBlank {
                            "OK = Vollbild starten  •  ◀ = Gruppen & Menü  •  ● Rot = Favorit"
                        },
                        color = TiViColors.TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Bottom Horizontal Timeline EPG Grid (matches IMG_5039–5041)
            val channelColWidth = if (showGroups) 220.dp else 255.dp
            val slotWidth = 175.dp // 30 min = 175dp

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                // Timeline Header Row: Date/Time + Half-Hour Markers
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = headerDateFmt.format(Date(nowMillis)),
                        color = TiViColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.width(channelColWidth)
                    )
                    Row(modifier = Modifier.weight(1f)) {
                        timelineSlots.forEach { slotMs ->
                            Text(
                                text = timeFmt.format(Date(slotMs)),
                                color = TiViColors.TextSecondary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.width(slotWidth)
                            )
                        }
                    }
                }

                // Divider + "Now" vertical blue/accent line overlay
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    if (channels.isEmpty()) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "Keine Kanäle in „$selectedGroup“",
                                color = TiViColors.TextMuted,
                                fontSize = 15.sp
                            )
                            Spacer(Modifier.height(12.dp))
                            TvActionButton(
                                text = "Gruppen öffnen",
                                icon = Icons.Rounded.Apps,
                                modifier = Modifier.focusRequester(epgFirstFocus),
                                onClick = {
                                    if (!showGroups) activeMode = EpgDesignMode.EPG_GROUPS
                                    else runCatching { groupFocus.requestFocus() }
                                }
                            )
                        }
                    } else {
                        LazyColumn(
                            state = channelListState,
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                            contentPadding = PaddingValues(bottom = 8.dp)
                        ) {
                            itemsIndexed(channels, key = { idx, it -> "${idx}_${it.id}" }) { idx, ch ->
                                val isCurrentCh = ch.id == activeChannel?.id
                                val chPrograms = programsForChannel(ch)
                                val isGrabbed = editMode == ChannelListEditMode.REORDER_CHANNELS && grabbedId == ch.id
                                TiviMateEpgRow(
                                    channel = ch,
                                    displayName = cleanChannelName(ch),
                                    isActiveChannel = isCurrentCh,
                                    isPreviewing = previewChannelId == ch.id,
                                    programs = chPrograms,
                                    nowMillis = nowMillis + timelineOffsetHours * 3_600_000L,
                                    channelColWidth = channelColWidth,
                                    editMode = editMode,
                                    isCopySelected = ch.id in copySelectedIds,
                                    isGrabbed = isGrabbed,
                                    keyDetector = keyDetector,
                                    firstFocusModifier = if (idx == activeChannelIndex) Modifier.focusRequester(epgFirstFocus) else Modifier,
                                    onMoveLeftToGroups = {
                                        if (!showGroups) {
                                            activeMode = EpgDesignMode.EPG_GROUPS
                                        } else {
                                            runCatching { groupFocus.requestFocus() }
                                        }
                                    },
                                    onLeftLongCatchUp = {
                                        if (ch.hasCatchUp) {
                                            timelineOffsetHours -= 2
                                            onShowToast("Catch-up-Archiv: ${timelineOffsetHours}h")
                                        }
                                    },
                                    onFocusProgram = { prog ->
                                        if (editMode != ChannelListEditMode.REORDER_CHANNELS) {
                                            onFocusChannel(ch)
                                        }
                                        focusedProgram = prog
                                    },
                                    onOkShort = {
                                        when (editMode) {
                                            ChannelListEditMode.MANAGE_FAVORITES -> onToggleFavorite(ch)
                                            ChannelListEditMode.COPY_CHANNELS -> {
                                                copySelectedIds = if (ch.id in copySelectedIds) copySelectedIds - ch.id else copySelectedIds + ch.id
                                            }
                                            ChannelListEditMode.REORDER_CHANNELS -> {
                                                grabbedId = if (grabbedId == ch.id) null else ch.id
                                            }
                                            else -> {
                                                if (previewChannelId != ch.id) {
                                                    previewChannelId = ch.id
                                                    onFocusChannel(ch)
                                                    onShowToast("Vorschau: ${cleanChannelName(ch)} (erneut OK = Vollbild)")
                                                } else {
                                                    onPlayChannel(ch)
                                                }
                                            }
                                        }
                                    },
                                    onOkDouble = { onPlayChannel(ch) },
                                    onOkLong = { showChannelsMenu = true },
                                    onCopyRight = {
                                        if (editMode == ChannelListEditMode.COPY_CHANNELS && copySelectedIds.isNotEmpty()) {
                                            showCopyTargetDrawer = true
                                        }
                                    },
                                    onReorderStep = { dir ->
                                        val targetIdx = idx + dir
                                        if (isGrabbed && targetIdx in channels.indices) {
                                            val mutable = channels.map { it.id }.toMutableList()
                                            val tmp = mutable[targetIdx]
                                            mutable[targetIdx] = mutable[idx]
                                            mutable[idx] = tmp
                                            onReorderChannels(mutable)
                                        }
                                    },
                                    onToggleFavorite = { onToggleFavorite(ch) }
                                )
                            }
                        }
                    }

                    // Vertical current-time indicator line across the timeline area
                    val nowOffsetDp = channelColWidth + (slotWidth * (minutesIntoTimeline / 30f))
                    Box(
                        modifier = Modifier
                            .offset(x = nowOffsetDp)
                            .fillMaxHeight()
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .offset(x = (-3).dp, y = (-3).dp)
                                .clip(CircleShape)
                                .background(TiViColors.Accent)
                        )
                        Box(
                            modifier = Modifier
                                .width(1.5.dp)
                                .fillMaxHeight()
                                .background(TiViColors.Accent.copy(alpha = 0.72f))
                        )
                    }
                }
            }
        }
    }

        // Top-right StreamQuart clock & bottom-right hint bar
        StreamQuartTopClock(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 14.dp, end = 20.dp)
        )
        StreamQuartBottomHintBar(
            hint = when (editMode) {
                ChannelListEditMode.MANAGE_FAVORITES -> "OK · Favorit umschalten | Zurück · Speichern"
                ChannelListEditMode.COPY_CHANNELS -> "OK · Markieren | ▶ · Zielgruppe (${copySelectedIds.size}) | Zurück · Abbruch"
                ChannelListEditMode.REORDER_CHANNELS, ChannelListEditMode.REORDER_GROUPS -> "OK · Greifen/Ablegen | ▲▼ · Verschieben | Zurück · Fertig"
                ChannelListEditMode.NONE -> "OK · Vorschau/Vollbild | OK lang · Menü | Zurück lang · Live-TV"
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(bottom = 8.dp, end = 20.dp)
        )

        if (showChannelsMenu) {
            ChannelsMenuDrawer(
                channel = activeChannel,
                onDismiss = { showChannelsMenu = false },
                onToggleFavorite = onToggleFavorite,
                onStartManageFavorites = {
                    editMode = ChannelListEditMode.MANAGE_FAVORITES
                    onShowToast("Favoriten-Verwaltung aktiv (OK = Umschalten, Zurück = Fertig)")
                },
                onOpenCreateGroup = { showCreateGroupDialog = true },
                onStartCopyChannels = {
                    editMode = ChannelListEditMode.COPY_CHANNELS
                    copySelectedIds = emptySet()
                    onShowToast("Sender markieren (OK), dann ▶ für Zielgruppe")
                },
                onStartReorderChannels = {
                    editMode = ChannelListEditMode.REORDER_CHANNELS
                    grabbedId = channels.firstOrNull()?.id
                    onShowToast("Manuelle Sendersortierung aktiv")
                },
                onOpenSettings = { onSelectTab(AppTab.SETTINGS) }
            )
        }

        val grpForMenu = showGroupsMenuFor
        if (grpForMenu != null) {
            GroupsMenuDrawer(
                groupName = grpForMenu,
                isCustomGroup = grpForMenu in customGroupNames,
                isLocked = grpForMenu in lockedGroups,
                allGroups = allAvailableGroups,
                hiddenGroups = hiddenGroups,
                onDismiss = { showGroupsMenuFor = null },
                onDeleteGroup = onDeleteCustomGroup,
                onToggleGroupVisibility = onToggleGroupVisibility,
                onStartReorderGroups = {
                    editMode = ChannelListEditMode.REORDER_GROUPS
                    grabbedId = groups.firstOrNull()
                    onShowToast("Manuelle Gruppensortierung aktiv")
                },
                onToggleGroupLock = onToggleGroupLock
            )
        }

        if (showCopyTargetDrawer) {
            CopyChannelsTargetDrawer(
                selectedCount = copySelectedIds.size,
                targetGroups = allAvailableGroups,
                sourceGroup = selectedGroup,
                onDismiss = { showCopyTargetDrawer = false },
                onCreateGroup = {
                    showCopyTargetDrawer = false
                    showCreateGroupDialog = true
                },
                onCopyToGroup = { target ->
                    onCopyChannelsToGroup(copySelectedIds, target)
                    editMode = ChannelListEditMode.NONE
                    copySelectedIds = emptySet()
                },
                onMoveToGroup = { target ->
                    onMoveChannelsToGroup(copySelectedIds, selectedGroup, target)
                    editMode = ChannelListEditMode.NONE
                    copySelectedIds = emptySet()
                }
            )
        }

        if (showCreateGroupDialog) {
            TextInputDialog(
                title = "Neue Gruppe erstellen",
                placeholder = "Gruppenname eingeben...",
                onDismiss = { showCreateGroupDialog = false },
                onConfirm = { name ->
                    onCreateCustomGroup(name, "Alle Wiedergabelisten")
                    showCreateGroupDialog = false
                }
            )
        }

        val pinGrp = pendingPinGroup
        if (pinGrp != null) {
            PinEntryDialog(
                title = "Gruppe „$pinGrp“ gesperrt",
                onDismiss = { pendingPinGroup = null },
                onConfirmPin = { entered ->
                    if (onUnlockGroupWithPin(pinGrp, entered)) {
                        pendingPinGroup = null
                        onSelectGroup(pinGrp)
                        runCatching { epgFirstFocus.requestFocus() }
                    }
                }
            )
        }
    }
}

@Composable
private fun SidebarNavItem(
    icon: ImageVector,
    label: String,
    expanded: Boolean,
    selected: Boolean,
    focusRequester: FocusRequester? = null,
    onMoveRight: () -> Unit,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val bg by animateColorAsState(
        when {
            focused -> TiViColors.FocusWhite
            selected -> Color(0x29FFFFFF)
            else -> Color.Transparent
        },
        tween(110),
        label = "sideNavBg"
    )
    val fg = if (focused) TiViColors.FocusDarkText else if (selected) TiViColors.TextPrimary else TiViColors.TextSecondary

    Row(
        modifier = Modifier
            .then(if (expanded) Modifier.fillMaxWidth() else Modifier.size(44.dp))
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onPreviewKeyEvent { ev ->
                val n = ev.nativeKeyEvent
                if (n.action == KeyEvent.ACTION_DOWN && n.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    onMoveRight()
                    true
                } else false
            }
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = if (expanded) 12.dp else 0.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (expanded) Arrangement.Start else Arrangement.Center
    ) {
        Icon(icon, contentDescription = label, tint = fg, modifier = Modifier.size(20.dp))
        if (expanded) {
            Spacer(Modifier.width(12.dp))
            Text(
                text = label,
                color = fg,
                fontSize = 14.sp,
                fontWeight = if (focused || selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun TiviMateEpgRow(
    channel: Channel,
    displayName: String,
    isActiveChannel: Boolean,
    isPreviewing: Boolean,
    programs: List<EpgProgram>,
    nowMillis: Long,
    channelColWidth: androidx.compose.ui.unit.Dp,
    editMode: ChannelListEditMode,
    isCopySelected: Boolean,
    isGrabbed: Boolean,
    keyDetector: com.tivi.app.ui.input.RemoteKeyDetector,
    firstFocusModifier: Modifier,
    onMoveLeftToGroups: () -> Unit,
    onLeftLongCatchUp: () -> Unit,
    onFocusProgram: (EpgProgram?) -> Unit,
    onOkShort: () -> Unit,
    onOkDouble: () -> Unit,
    onOkLong: () -> Unit,
    onCopyRight: () -> Unit,
    onReorderStep: (Int) -> Unit,
    onToggleFavorite: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .then(
                if (isGrabbed) {
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(TiViColors.Accent.copy(alpha = 0.16f))
                        .border(1.3.dp, TiViColors.Accent, RoundedCornerShape(8.dp))
                } else Modifier
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Channel label cell (Number + Logo + Clean Name + Catch-up / Star / Checkbox / Play)
        Row(
            modifier = Modifier
                .width(channelColWidth)
                .fillMaxHeight()
                .padding(end = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (editMode == ChannelListEditMode.COPY_CHANNELS) {
                Icon(
                    imageVector = if (isCopySelected) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                    contentDescription = null,
                    tint = if (isCopySelected) TiViColors.Accent else TiViColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = channel.number.toString(),
                color = if (isActiveChannel) TiViColors.Accent else TiViColors.TextSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.width(28.dp)
            )
            ChannelLogoBox(
                logoUrl = channel.logoUrl,
                name = displayName,
                size = 32.dp
            )
            Text(
                text = displayName,
                color = if (isActiveChannel) TiViColors.Accent else TiViColors.TextPrimary,
                fontSize = 13.sp,
                fontWeight = if (isActiveChannel) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (channel.hasCatchUp) {
                Icon(
                    imageVector = Icons.Rounded.History,
                    contentDescription = "Catch-up",
                    tint = TiViColors.TextMuted,
                    modifier = Modifier.size(14.dp)
                )
            }
            if (editMode == ChannelListEditMode.MANAGE_FAVORITES || channel.isFavorite) {
                Icon(
                    imageVector = if (channel.isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    contentDescription = "Favorit",
                    tint = if (channel.isFavorite) TiViColors.StarGold else TiViColors.TextMuted,
                    modifier = Modifier.size(15.dp)
                )
            }
            if (isPreviewing || isActiveChannel) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = TiViColors.Accent,
                    modifier = Modifier.size(15.dp)
                )
            }
        }

        // Horizontal Program Blocks
        val visiblePrograms = remember(programs, nowMillis / 300_000L) {
            val upcoming = programs.filter { it.endTimeMillis >= nowMillis - 15 * 60_000L }
            if (upcoming.isNotEmpty()) upcoming.take(8)
            else listOf(
                EpgProgram(
                    id = "noinfo_${channel.id}",
                    channelKey = channel.tvgId,
                    title = "Keine Information",
                    startTimeMillis = nowMillis - 15 * 60_000L,
                    endTimeMillis = nowMillis + 120 * 60_000L
                )
            )
        }

        LazyRow(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            itemsIndexed(visiblePrograms, key = { _, p -> p.id }) { pIdx, prog ->
                val interaction = remember { MutableInteractionSource() }
                val focused by interaction.collectIsFocusedAsState()
                LaunchedEffect(focused) {
                    if (focused) onFocusProgram(prog)
                }

                val durationMin = ((prog.endTimeMillis - prog.startTimeMillis) / 60_000L).coerceIn(15L, 180L)
                val blockWidth = (durationMin * 5.833f).dp.coerceIn(120.dp, 380.dp)
                val isLive = prog.isLiveAt(nowMillis)

                val bg by animateColorAsState(
                    when {
                        focused -> Color(0x2EE6C97A)
                        isActiveChannel && isLive -> Color(0x40546880)
                        isLive -> Color(0x2B384A5E)
                        else -> Color(0x1E2A3746)
                    },
                    tween(110),
                    label = "tmTileBg"
                )
                val fg = if (focused) TiViColors.TextPrimary else TiViColors.TextSecondary

                Box(
                    modifier = Modifier
                        .width(blockWidth)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(8.dp))
                        .background(bg)
                        .border(
                            width = if (focused) 1.5.dp else 1.dp,
                            color = if (focused) TiViColors.Accent else Color(0x1CFFFFFF),
                            shape = RoundedCornerShape(8.dp)
                        )
                        .then(if (pIdx == 0) firstFocusModifier else Modifier)
                        .sixKeyControls(
                            detector = keyDetector,
                            handlers = SixKeyHandlers(
                                onUpShort = if (isGrabbed) {
                                    { onReorderStep(-1); true }
                                } else null,
                                onDownShort = if (isGrabbed) {
                                    { onReorderStep(1); true }
                                } else null,
                                onLeftShort = if (pIdx == 0) {
                                    { onMoveLeftToGroups(); true }
                                } else null,
                                onLeftLong = if (pIdx == 0 && channel.hasCatchUp) {
                                    { onLeftLongCatchUp(); true }
                                } else null,
                                onRightShort = if (editMode == ChannelListEditMode.COPY_CHANNELS) {
                                    { onCopyRight(); true }
                                } else null,
                                onOkShort = { onOkShort(); true },
                                onOkDouble = { onOkDouble(); true },
                                onOkLong = { onOkLong(); true }
                            )
                        )
                        .onPreviewKeyEvent { ev ->
                            val n = ev.nativeKeyEvent
                            if (n.action == KeyEvent.ACTION_DOWN && (n.keyCode == KeyEvent.KEYCODE_PROG_RED || n.keyCode == KeyEvent.KEYCODE_BOOKMARK)) {
                                onToggleFavorite()
                                true
                            } else false
                        }
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            onClick = onOkShort
                        )
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Text(
                        text = prog.title,
                        color = fg,
                        fontSize = 13.sp,
                        fontWeight = if (focused || isLive) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Classic Apple TV (tvOS) frosted-glass EPG layout.
 */
@Composable
private fun AppleGlassEpgScreen(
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
                            group.equals("Alle Kanäle", true) || group.equals("Alle Sender", true) -> Icons.Rounded.Apps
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
                                    listOf(TiViColors.AmbientGlow, TiViColors.ObsidianBg)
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
                .width(215.dp)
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
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = channel.number.toString(),
                color = labelSub,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.width(24.dp)
            )
            ChannelLogoBox(
                logoUrl = channel.logoUrl,
                name = channel.name,
                size = 30.dp,
                onLightSurface = labelFocused
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = channel.name,
                    color = labelFg,
                    fontSize = 13.sp,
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
            items(rowPrograms.take(12), key = { it.id }) { prog ->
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
