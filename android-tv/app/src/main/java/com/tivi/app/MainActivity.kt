package com.tivi.app

import android.app.PictureInPictureParams
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.unit.dp
import com.tivi.app.data.model.AppTab
import com.tivi.app.data.model.EpgDesignMode
import com.tivi.app.data.model.RemoteContext
import com.tivi.app.data.model.VodType
import com.tivi.app.ui.components.GlassAmbientBackground
import com.tivi.app.ui.components.StreamQuartLeftRail
import com.tivi.app.ui.components.StreamQuartToastBar
import com.tivi.app.ui.epg.MainEpgScreen
import com.tivi.app.ui.home.HomeDashboardScreen
import com.tivi.app.ui.player.LivePlayerScreen
import com.tivi.app.ui.search.SearchScreen
import com.tivi.app.ui.settings.SettingsScreen
import com.tivi.app.ui.theme.TiViTheme
import com.tivi.app.ui.vod.VodCatalogScreen
import com.tivi.app.ui.vod.VodDetailScreen
import com.tivi.app.viewmodel.TiViViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: TiViViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val crashFile = java.io.File(filesDir, "last_crash.txt")
        val previousCrash = runCatching {
            if (crashFile.exists()) crashFile.readText().take(4000) else null
        }.getOrNull()

        setContent {
            val state by viewModel.uiState.collectAsState()
            var lastBackPressMs by remember { mutableLongStateOf(0L) }
            var crashText by remember { androidx.compose.runtime.mutableStateOf(previousCrash) }

            TiViTheme(colorTheme = state.designConfig.colorTheme) {
                val activeCrash = crashText
                if (!activeCrash.isNullOrBlank()) {
                    com.tivi.app.ui.components.GlassAmbientBackground {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(32.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            androidx.compose.material3.Text(
                                text = "TiVi Fehlerbericht (letzter Absturz)",
                                color = com.tivi.app.ui.theme.TiViColors.Accent,
                                fontSize = androidx.compose.ui.unit.TextUnit(22f, androidx.compose.ui.unit.TextUnitType.Sp),
                                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                            )
                            androidx.compose.material3.Text(
                                text = activeCrash,
                                color = com.tivi.app.ui.theme.TiViColors.TextPrimary,
                                fontSize = androidx.compose.ui.unit.TextUnit(13f, androidx.compose.ui.unit.TextUnitType.Sp),
                                modifier = Modifier.weight(1f)
                            )
                            com.tivi.app.ui.components.TvActionButton(
                                text = "Schließen & App starten",
                                onClick = {
                                    runCatching { crashFile.delete() }
                                    crashText = null
                                },
                                primary = true
                            )
                        }
                    }
                    return@TiViTheme
                }
                val activeStreamUrl = state.playerStreamUrl
                if (state.isPlayerFullscreen && !activeStreamUrl.isNullOrBlank()) {
                    LivePlayerScreen(
                        streamUrl = activeStreamUrl,
                        title = state.playerTitle,
                        subtitle = state.playerSubtitle,
                        isVod = state.isCurrentPlaybackVod,
                        startPosition = state.playerStartPosition,
                        groups = state.groups,
                        selectedGroup = state.selectedGroup,
                        channels = state.filteredChannels,
                        recentChannels = state.recentChannels,
                        selectedChannel = if (state.isCurrentPlaybackVod) null else state.selectedChannel,
                        overlayDesign = state.designConfig.playerOverlay,
                        currentProgramFor = { viewModel.currentProgramFor(it, state.epgByChannel) },
                        programsForChannel = { viewModel.programsFor(it, state.epgByChannel) },
                        playerKeyMap = state.remoteMappings[RemoteContext.PLAYER].orEmpty(),
                        activeReminder = state.activeReminder,
                        onSelectGroup = viewModel::selectGroup,
                        onPlayChannel = { viewModel.playChannel(it, fullscreen = true) },
                        onPlayChannelNumber = viewModel::playChannelByNumber,
                        onZapChannel = viewModel::zapChannel,
                        onPreviousChannel = viewModel::switchToPreviousChannel,
                        onToggleFavorite = viewModel::toggleFavorite,
                        hasPrevVod = state.isCurrentPlaybackVod && viewModel.canStepVod(-1),
                        hasNextVod = state.isCurrentPlaybackVod && viewModel.canStepVod(1),
                        onStepVod = viewModel::stepVod,
                        onVodProgress = viewModel::updateVodProgress,
                        onVodEnded = viewModel::onVodPlaybackEnded,
                        onSyncPlaylist = viewModel::syncPlaylist,
                        onOpenSettings = {
                            viewModel.closeFullscreenPlayer()
                            viewModel.selectTab(AppTab.SETTINGS)
                        },
                        onEnterPip = ::enterPipMode,
                        onDismissReminder = viewModel::dismissReminder,
                        onClose = viewModel::closeFullscreenPlayer,
                        historyEntries = state.historyEntries,
                        cleanChannelName = viewModel::cleanChannelName,
                        onRecordHistory = viewModel::recordHistoryIfEligible,
                        onOpenSearch = {
                            viewModel.closeFullscreenPlayer()
                            viewModel.selectTab(AppTab.SEARCH)
                        },
                        onJumpToGroups = {
                            viewModel.closeFullscreenPlayer()
                            viewModel.selectTab(AppTab.LIVE_TV)
                        },
                        onShowToast = viewModel::showToast
                    )
                } else {
                    // Remote Back behavior: Detail -> Live TV -> Double-Back to exit
                    BackHandler {
                        when {
                            state.selectedVodItem != null -> viewModel.closeVodDetail()
                            state.activeTab != AppTab.LIVE_TV -> viewModel.selectTab(AppTab.LIVE_TV)
                            else -> {
                                val now = System.currentTimeMillis()
                                if (now - lastBackPressMs < 2_000L) {
                                    finish()
                                } else {
                                    lastBackPressMs = now
                                    Toast.makeText(
                                        this@MainActivity,
                                        "Nochmal Zurück drücken zum Beenden",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        }
                    }

                    val isImmersiveTiviMateGuide =
                        state.activeTab == AppTab.LIVE_TV &&
                            state.selectedVodItem == null &&
                            state.designConfig.epgDesign != EpgDesignMode.APPLE_GLASS
                    val isStreamQuartVod =
                        (state.activeTab == AppTab.MOVIES || state.activeTab == AppTab.SERIES) &&
                            state.selectedVodItem == null

                    val liveTvFocusRequester = remember { FocusRequester() }
                    LaunchedEffect(Unit) {
                        kotlinx.coroutines.delay(100)
                        runCatching { liveTvFocusRequester.requestFocus() }
                    }

                    val sidebarGroups = remember(state.activeTab, state.groups, state.vodItems) {
                        when (state.activeTab) {
                            AppTab.LIVE_TV -> state.groups
                            AppTab.MOVIES, AppTab.SERIES -> {
                                val vType = if (state.activeTab == AppTab.SERIES) VodType.SERIES else VodType.MOVIE
                                val core = listOf("Action", "Komödie", "Drama", "Thriller", "Dokumentation")
                                val present = state.vodItems
                                    .filter { it.type == vType }
                                    .map { it.genre }
                                    .filter { it.isNotBlank() }
                                    .distinct()
                                val extras = core.filter { c -> present.none { it.equals(c, ignoreCase = true) } }
                                listOf("Alle", "Merkliste") + present + extras
                            }
                            else -> emptyList()
                        }
                    }
                    val sidebarSelectedGroup = when (state.activeTab) {
                        AppTab.LIVE_TV -> state.selectedGroup
                        AppTab.MOVIES, AppTab.SERIES -> state.selectedVodGenre
                        else -> ""
                    }
                    val onSelectSidebarGroup: (String) -> Unit = { grp ->
                        when (state.activeTab) {
                            AppTab.LIVE_TV -> viewModel.selectGroup(grp)
                            AppTab.MOVIES, AppTab.SERIES -> viewModel.selectVodGenre(grp)
                            else -> Unit
                        }
                    }

                    GlassAmbientBackground {
                        Row(modifier = Modifier.fillMaxSize()) {
                            if (state.selectedVodItem == null) {
                                StreamQuartLeftRail(
                                    activeTab = state.activeTab,
                                    onSelectTab = viewModel::selectTab,
                                    focusRequester = liveTvFocusRequester,
                                    groups = sidebarGroups,
                                    selectedGroup = sidebarSelectedGroup,
                                    onSelectGroup = onSelectSidebarGroup
                                )
                            }
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxSize()
                                    .onPreviewKeyEvent { keyEvent ->
                                        val native = keyEvent.nativeKeyEvent
                                        if (native.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                                        when (native.keyCode) {
                                            KeyEvent.KEYCODE_MENU -> {
                                                viewModel.selectTab(
                                                    if (state.activeTab == AppTab.SETTINGS) AppTab.LIVE_TV else AppTab.SETTINGS
                                                )
                                                true
                                            }
                                            KeyEvent.KEYCODE_SEARCH -> {
                                                viewModel.selectTab(AppTab.SEARCH)
                                                true
                                            }
                                            KeyEvent.KEYCODE_GUIDE, KeyEvent.KEYCODE_TV -> {
                                                viewModel.selectTab(AppTab.LIVE_TV)
                                                true
                                            }
                                            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY -> {
                                                if (state.activeTab == AppTab.LIVE_TV && state.selectedVodItem == null) {
                                                    val target = state.selectedChannel ?: state.filteredChannels.firstOrNull()
                                                    if (target != null) {
                                                        viewModel.playChannel(target, fullscreen = true)
                                                        return@onPreviewKeyEvent true
                                                    }
                                                }
                                                false
                                            }
                                            else -> false
                                        }
                                    }
                                    .padding(
                                        horizontal = when {
                                            isStreamQuartVod -> 0.dp
                                            isImmersiveTiviMateGuide -> 20.dp
                                            else -> 36.dp
                                        },
                                        vertical = when {
                                            isStreamQuartVod -> 0.dp
                                            isImmersiveTiviMateGuide -> 14.dp
                                            else -> 24.dp
                                        }
                                    ),
                                verticalArrangement = Arrangement.spacedBy(0.dp)
                            ) {
                                Box(modifier = Modifier.weight(1f)) {
                                val currentVod = state.selectedVodItem
                                if (currentVod != null) {
                                    VodDetailScreen(
                                        item = currentVod,
                                        isLoadingEpisodes = state.isLoadingEpisodes,
                                        autoPlayNextEpisode = state.designConfig.autoPlayNextEpisode,
                                        onToggleAutoNext = {
                                            viewModel.updateDesignConfig { it.copy(autoPlayNextEpisode = !it.autoPlayNextEpisode) }
                                        },
                                        onToggleEpisodeWatched = { ep -> viewModel.toggleEpisodeWatched(ep.id) },
                                        onBack = viewModel::closeVodDetail,
                                        onPlay = { ep -> viewModel.playVod(currentVod, ep) },
                                        onToggleWatchlist = { viewModel.toggleWatchlist(currentVod) }
                                    )
                                } else {
                                    when (state.activeTab) {
                                        AppTab.HOME -> HomeDashboardScreen(
                                            channels = state.channels,
                                            vodItems = state.vodItems,
                                            recentChannels = state.recentChannels,
                                            recentVodItems = state.recentVodItems,
                                            currentProgramFor = { viewModel.currentProgramFor(it, state.epgByChannel) },
                                            onPlayChannel = { viewModel.playChannel(it, fullscreen = true) },
                                            onOpenVod = viewModel::openVodDetail,
                                            onToggleWatchlist = viewModel::toggleWatchlist
                                        )
                                        AppTab.LIVE_TV -> MainEpgScreen(
                                            designMode = state.designConfig.epgDesign,
                                            livePreviewEnabled = state.designConfig.livePreviewInEpg,
                                            groups = state.groups,
                                            selectedGroup = state.selectedGroup,
                                            channels = state.filteredChannels,
                                            selectedChannel = state.selectedChannel,
                                            programsForChannel = { viewModel.programsFor(it, state.epgByChannel) },
                                            currentProgramFor = { viewModel.currentProgramFor(it, state.epgByChannel) },
                                            onSelectGroup = viewModel::selectGroup,
                                            onFocusChannel = viewModel::selectChannel,
                                            onPlayChannel = { viewModel.playChannel(it, fullscreen = true) },
                                            onToggleFavorite = viewModel::toggleFavorite,
                                            onSelectTab = viewModel::selectTab,
                                            allAvailableGroups = state.allAvailableGroups,
                                            hiddenGroups = state.hiddenGroups,
                                            customGroupNames = state.customGroups.map { it.name }.toSet(),
                                            lockedGroups = state.parentalControl.lockedGroups,
                                            isGroupLocked = viewModel::isGroupLocked,
                                            cleanChannelName = viewModel::cleanChannelName,
                                            onUnlockGroupWithPin = viewModel::unlockGroupWithPin,
                                            onCreateCustomGroup = viewModel::createCustomGroup,
                                            onDeleteCustomGroup = viewModel::deleteCustomGroup,
                                            onCopyChannelsToGroup = viewModel::copyChannelsToGroup,
                                            onMoveChannelsToGroup = viewModel::moveChannelsToGroup,
                                            onToggleGroupVisibility = viewModel::toggleGroupVisibility,
                                            onReorderGroups = viewModel::reorderGroups,
                                            onReorderChannels = viewModel::reorderChannels,
                                            onToggleGroupLock = viewModel::toggleGroupLock,
                                            onBackToFullscreen = {
                                                val target = state.selectedChannel ?: state.filteredChannels.firstOrNull()
                                                if (target != null) viewModel.playChannel(target, fullscreen = true)
                                            },
                                            onShowToast = viewModel::showToast
                                        )
                                        AppTab.MOVIES -> VodCatalogScreen(
                                            vodType = VodType.MOVIE,
                                            allItems = state.vodItems,
                                            selectedGenre = state.selectedVodGenre,
                                            sortOrder = state.vodSortOrder,
                                            onSelectGenre = viewModel::selectVodGenre,
                                            onSelectSortOrder = viewModel::selectVodSortOrder,
                                            onOpenDetail = viewModel::openVodDetail,
                                            onToggleWatchlist = viewModel::toggleWatchlist
                                        )
                                        AppTab.SERIES -> VodCatalogScreen(
                                            vodType = VodType.SERIES,
                                            allItems = state.vodItems,
                                            selectedGenre = state.selectedVodGenre,
                                            sortOrder = state.vodSortOrder,
                                            onSelectGenre = viewModel::selectVodGenre,
                                            onSelectSortOrder = viewModel::selectVodSortOrder,
                                            onOpenDetail = viewModel::openVodDetail,
                                            onToggleWatchlist = viewModel::toggleWatchlist
                                        )
                                        AppTab.SEARCH -> SearchScreen(
                                            query = state.searchQuery,
                                            channels = state.channels,
                                            vodItems = state.vodItems,
                                            onQueryChange = viewModel::updateSearchQuery,
                                            onPlayChannel = { viewModel.playChannel(it, fullscreen = true) },
                                            onOpenVod = viewModel::openVodDetail
                                        )
                                        AppTab.SETTINGS -> SettingsScreen(
                                            playlistConfig = state.playlistConfig,
                                            designConfig = state.designConfig,
                                            channelCount = state.channels.size,
                                            groupCount = (state.groups.size - 2).coerceAtLeast(0),
                                            vodCount = state.vodItems.size,
                                            epgCount = state.epgPrograms.size,
                                            isLoading = state.isLoading,
                                            loadingProgress = state.loadingProgress,
                                            statusMessage = state.statusMessage,
                                            backupMessage = state.backupMessage,
                                            remoteMappings = state.remoteMappings,
                                            onLoadPlaylist = viewModel::loadPlaylist,
                                            onSyncPlaylist = viewModel::syncPlaylist,
                                            onUpdateDesign = viewModel::updateDesignConfig,
                                            onUpdateRemoteBinding = viewModel::updateRemoteBinding,
                                            onResetRemoteContext = viewModel::resetRemoteContext,
                                            onExportBackup = viewModel::exportBackupToFile,
                                            onImportBackup = viewModel::importBackupFromFile,
                                            onClearHistory = viewModel::clearWatchHistory,
                                            onClearFavorites = viewModel::clearAllFavorites,
                                            onPreviewReminder = {
                                                viewModel.setReminderPreview()
                                                state.selectedChannel?.let {
                                                    viewModel.playChannel(it, fullscreen = true)
                                                }
                                            },
                                            parentalControl = state.parentalControl,
                                            nameCleaner = state.nameCleaner,
                                            availableGroups = state.allAvailableGroups,
                                            onUpdateParentalControl = viewModel::updateParentalControl,
                                            onToggleGroupLock = viewModel::toggleGroupLock,
                                            onUpdateNameCleaner = viewModel::updateNameCleaner,
                                            onShowToast = viewModel::showToast
                                        )
                                    }
                                }
                            }
                        }
                        }
                        StreamQuartToastBar(
                            message = state.toastMessage,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 32.dp)
                        )
                    }
                }
            }
        }
    }

    private fun enterPipMode() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                val params = PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9))
                    .build()
                enterPictureInPictureMode(params)
            }
        }
    }
}
