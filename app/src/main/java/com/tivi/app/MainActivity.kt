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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.unit.dp
import com.tivi.app.data.model.AppTab
import com.tivi.app.data.model.RemoteContext
import com.tivi.app.data.model.VodType
import com.tivi.app.ui.components.GlassAmbientBackground
import com.tivi.app.ui.components.TopPillNavBar
import com.tivi.app.ui.epg.MainEpgScreen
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
        setContent {
            TiViTheme {
                val state by viewModel.uiState.collectAsState()
                var lastBackPressMs by remember { mutableLongStateOf(0L) }

                if (state.isPlayerFullscreen && !state.playerStreamUrl.isNullOrBlank()) {
                    LivePlayerScreen(
                        streamUrl = state.playerStreamUrl!!,
                        title = state.playerTitle,
                        subtitle = state.playerSubtitle,
                        groups = state.groups,
                        selectedGroup = state.selectedGroup,
                        channels = state.filteredChannels,
                        selectedChannel = state.selectedChannel,
                        currentProgramFor = { viewModel.currentProgramFor(it, state.epgPrograms) },
                        playerKeyMap = state.remoteMappings[RemoteContext.PLAYER].orEmpty(),
                        activeReminder = state.activeReminder,
                        onSelectGroup = viewModel::selectGroup,
                        onPlayChannel = { viewModel.playChannel(it, fullscreen = true) },
                        onPlayChannelNumber = viewModel::playChannelByNumber,
                        onZapChannel = viewModel::zapChannel,
                        onPreviousChannel = viewModel::switchToPreviousChannel,
                        onToggleFavorite = viewModel::toggleFavorite,
                        onOpenSettings = { viewModel.selectTab(AppTab.SETTINGS) },
                        onEnterPip = ::enterPipMode,
                        onDismissReminder = viewModel::dismissReminder,
                        onClose = viewModel::closeFullscreenPlayer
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

                    GlassAmbientBackground {
                        // 5% TV overscan-safe padding (48dp horizontal, 27dp vertical) for Android TV & Fire TV
                        Column(
                            modifier = Modifier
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
                                .padding(horizontal = 48.dp, vertical = 27.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            TopPillNavBar(
                                activeTab = state.activeTab,
                                onSelectTab = viewModel::selectTab
                            )

                            Box(modifier = Modifier.weight(1f)) {
                                if (state.selectedVodItem != null) {
                                    VodDetailScreen(
                                        item = state.selectedVodItem!!,
                                        onBack = viewModel::closeVodDetail,
                                        onPlay = { ep -> viewModel.playVod(state.selectedVodItem!!, ep) },
                                        onToggleWatchlist = { viewModel.toggleWatchlist(state.selectedVodItem!!) }
                                    )
                                } else {
                                    when (state.activeTab) {
                                        AppTab.LIVE_TV -> MainEpgScreen(
                                            groups = state.groups,
                                            selectedGroup = state.selectedGroup,
                                            channels = state.filteredChannels,
                                            selectedChannel = state.selectedChannel,
                                            programsForChannel = { viewModel.programsFor(it, state.epgPrograms) },
                                            currentProgramFor = { viewModel.currentProgramFor(it, state.epgPrograms) },
                                            onSelectGroup = viewModel::selectGroup,
                                            onFocusChannel = viewModel::selectChannel,
                                            onPlayChannel = { viewModel.playChannel(it, fullscreen = true) },
                                            onToggleFavorite = viewModel::toggleFavorite
                                        )
                                        AppTab.MOVIES -> VodCatalogScreen(
                                            vodType = VodType.MOVIE,
                                            allItems = state.vodItems,
                                            selectedGenre = state.selectedVodGenre,
                                            onSelectGenre = viewModel::selectVodGenre,
                                            onOpenDetail = viewModel::openVodDetail
                                        )
                                        AppTab.SERIES -> VodCatalogScreen(
                                            vodType = VodType.SERIES,
                                            allItems = state.vodItems,
                                            selectedGenre = state.selectedVodGenre,
                                            onSelectGenre = viewModel::selectVodGenre,
                                            onOpenDetail = viewModel::openVodDetail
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
                                            isLoading = state.isLoading,
                                            statusMessage = state.statusMessage,
                                            remoteMappings = state.remoteMappings,
                                            onLoadPlaylist = viewModel::loadPlaylist,
                                            onUpdateRemoteBinding = viewModel::updateRemoteBinding,
                                            onResetRemoteContext = viewModel::resetRemoteContext,
                                            onPreviewReminder = {
                                                viewModel.setReminderPreview()
                                                state.selectedChannel?.let {
                                                    viewModel.playChannel(it, fullscreen = true)
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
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
