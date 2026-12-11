package com.tivi.app.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tivi.app.data.SampleData
import com.tivi.app.data.model.AppTab
import com.tivi.app.data.model.Channel
import com.tivi.app.data.model.DefaultRemoteMappings
import com.tivi.app.data.model.EpgProgram
import com.tivi.app.data.model.Episode
import com.tivi.app.data.model.PlaylistConfig
import com.tivi.app.data.model.PlaylistType
import com.tivi.app.data.model.ReminderItem
import com.tivi.app.data.model.RemoteAction
import com.tivi.app.data.model.RemoteButton
import com.tivi.app.data.model.RemoteContext
import com.tivi.app.data.model.VodItem
import com.tivi.app.data.model.VodType
import com.tivi.app.data.network.XtreamClient
import com.tivi.app.data.parser.M3uParser
import com.tivi.app.data.parser.XmltvParser
import com.tivi.app.data.store.TiViPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TiViUiState(
    val activeTab: AppTab = AppTab.LIVE_TV,
    val channels: List<Channel> = emptyList(),
    val epgPrograms: List<EpgProgram> = emptyList(),
    val selectedGroup: String = "Deutschland",
    val selectedChannel: Channel? = null,
    val previousChannel: Channel? = null,
    val isPlayerFullscreen: Boolean = false,
    val playerStreamUrl: String? = null,
    val playerTitle: String = "",
    val playerSubtitle: String = "",
    val vodItems: List<VodItem> = emptyList(),
    val selectedVodGenre: String = "Alle",
    val selectedVodItem: VodItem? = null,
    val searchQuery: String = "",
    val playlistConfig: PlaylistConfig = PlaylistConfig(),
    val remoteMappings: Map<RemoteContext, Map<RemoteButton, RemoteAction>> =
        RemoteContext.entries.associateWith { DefaultRemoteMappings.defaultsFor(it) },
    val activeReminder: ReminderItem? = null,
    val statusMessage: String? = null,
    val isLoading: Boolean = false
) {
    val groups: List<String>
        get() {
            val base = listOf("Favoriten", "Alle Sender")
            val dynamic = channels.map { it.group }.distinct()
            return base + dynamic
        }

    val filteredChannels: List<Channel>
        get() = when (selectedGroup) {
            "Favoriten" -> channels.filter { it.isFavorite }
            "Alle Sender" -> channels
            else -> channels.filter { it.group == selectedGroup }
        }
}

class TiViViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = TiViPreferences(application)
    private val xtream = XtreamClient()

    private val _uiState = MutableStateFlow(
        TiViUiState(
            channels = SampleData.demoChannels,
            epgPrograms = SampleData.demoEpg(),
            selectedChannel = SampleData.demoChannels.firstOrNull(),
            vodItems = SampleData.demoVod
        )
    )
    val uiState: StateFlow<TiViUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            prefs.remoteMappingsFlow.collect { map ->
                _uiState.update { it.copy(remoteMappings = map) }
            }
        }
        viewModelScope.launch {
            prefs.favoritesFlow.collect { favs ->
                if (favs.isNotEmpty()) {
                    _uiState.update { state ->
                        state.copy(channels = state.channels.map { it.copy(isFavorite = it.id in favs) })
                    }
                }
            }
        }
        viewModelScope.launch {
            prefs.watchlistFlow.collect { watchIds ->
                if (watchIds.isNotEmpty()) {
                    _uiState.update { state ->
                        state.copy(vodItems = state.vodItems.map { it.copy(isInWatchlist = it.id in watchIds) })
                    }
                }
            }
        }
        viewModelScope.launch {
            val saved = prefs.playlistConfigFlow.first()
            _uiState.update { it.copy(playlistConfig = saved) }
            if (saved.type != PlaylistType.DEMO) {
                loadPlaylist(saved, persist = false)
            }
        }
    }

    fun selectTab(tab: AppTab) {
        _uiState.update {
            it.copy(
                activeTab = tab,
                selectedVodItem = null,
                isPlayerFullscreen = false
            )
        }
    }

    fun selectGroup(group: String) {
        _uiState.update { it.copy(selectedGroup = group) }
    }

    fun selectChannel(channel: Channel) {
        _uiState.update { state ->
            if (state.selectedChannel?.id == channel.id) state
            else state.copy(selectedChannel = channel)
        }
    }

    fun playChannel(channel: Channel, fullscreen: Boolean = true) {
        _uiState.update { state ->
            val currentProg = currentProgramFor(channel, state.epgPrograms)
            state.copy(
                previousChannel = if (state.selectedChannel?.id != channel.id) state.selectedChannel else state.previousChannel,
                selectedChannel = channel,
                isPlayerFullscreen = fullscreen,
                playerStreamUrl = channel.streamUrl,
                playerTitle = channel.name,
                playerSubtitle = currentProg?.title ?: channel.group
            )
        }
    }

    fun playChannelByNumber(number: Int): Boolean {
        val state = _uiState.value
        val match = state.filteredChannels.firstOrNull { it.number == number }
            ?: state.channels.firstOrNull { it.number == number }
            ?: return false
        playChannel(match, fullscreen = true)
        return true
    }

    fun zapChannel(delta: Int) {
        val state = _uiState.value
        val list = state.filteredChannels.ifEmpty { state.channels }
        if (list.isEmpty()) return
        val idx = list.indexOfFirst { it.id == state.selectedChannel?.id }.takeIf { it >= 0 } ?: 0
        val next = list[(idx + delta + list.size) % list.size]
        playChannel(next, fullscreen = true)
    }

    fun switchToPreviousChannel() {
        val prev = _uiState.value.previousChannel ?: return
        playChannel(prev, fullscreen = true)
    }

    fun closeFullscreenPlayer() {
        _uiState.update { it.copy(isPlayerFullscreen = false) }
    }

    fun toggleFavorite(channel: Channel) {
        viewModelScope.launch {
            val updated = _uiState.value.channels.map {
                if (it.id == channel.id) it.copy(isFavorite = !it.isFavorite) else it
            }
            val favIds = updated.filter { it.isFavorite }.map { it.id }.toSet()
            _uiState.update { state ->
                val sel = state.selectedChannel?.let { c -> updated.find { it.id == c.id } ?: c }
                state.copy(channels = updated, selectedChannel = sel)
            }
            prefs.setFavorites(favIds)
        }
    }

    fun selectVodGenre(genre: String) {
        _uiState.update { it.copy(selectedVodGenre = genre) }
    }

    fun openVodDetail(item: VodItem) {
        _uiState.update { it.copy(selectedVodItem = item) }
        val config = _uiState.value.playlistConfig
        if (item.type == VodType.SERIES && item.episodes.isEmpty() && config.type == PlaylistType.XTREAM && item.id.startsWith("ser_")) {
            viewModelScope.launch {
                runCatching {
                    val eps = xtream.loadSeriesEpisodes(config, item.id.removePrefix("ser_"))
                    _uiState.update { state ->
                        if (state.selectedVodItem?.id == item.id) {
                            state.copy(selectedVodItem = state.selectedVodItem.copy(episodes = eps))
                        } else state
                    }
                }
            }
        }
    }

    fun closeVodDetail() {
        _uiState.update { it.copy(selectedVodItem = null) }
    }

    fun playVod(item: VodItem, episode: Episode? = null) {
        val url = episode?.streamUrl?.ifBlank { item.streamUrl } ?: item.streamUrl
        if (url.isBlank()) return
        val subtitle = if (episode != null) "S${episode.season} E${episode.number} • ${episode.title}" else "${item.year} • ${item.genre}"
        _uiState.update {
            it.copy(
                isPlayerFullscreen = true,
                playerStreamUrl = url,
                playerTitle = item.title,
                playerSubtitle = subtitle
            )
        }
    }

    fun toggleWatchlist(item: VodItem) {
        viewModelScope.launch {
            val updated = _uiState.value.vodItems.map {
                if (it.id == item.id) it.copy(isInWatchlist = !it.isInWatchlist) else it
            }
            val ids = updated.filter { it.isInWatchlist }.map { it.id }.toSet()
            _uiState.update { state ->
                state.copy(
                    vodItems = updated,
                    selectedVodItem = state.selectedVodItem?.let { sel -> updated.find { it.id == sel.id } ?: sel }
                )
            }
            prefs.setWatchlist(ids)
        }
    }

    fun updateSearchQuery(q: String) {
        _uiState.update { it.copy(searchQuery = q) }
    }

    fun setReminderPreview() {
        val state = _uiState.value
        val ch = state.channels.getOrNull(1) ?: state.channels.firstOrNull() ?: return
        val prog = currentProgramFor(ch, state.epgPrograms) ?: return
        _uiState.update { it.copy(activeReminder = ReminderItem(ch, prog, minutesUntil = 2)) }
    }

    fun dismissReminder() {
        _uiState.update { it.copy(activeReminder = null) }
    }

    fun updateRemoteBinding(ctx: RemoteContext, button: RemoteButton, action: RemoteAction) {
        viewModelScope.launch {
            prefs.saveRemoteBinding(ctx, button, action)
        }
    }

    fun resetRemoteContext(ctx: RemoteContext) {
        viewModelScope.launch {
            prefs.resetRemoteContext(ctx)
        }
    }

    fun loadPlaylist(config: PlaylistConfig, persist: Boolean = true) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, statusMessage = null) }
            try {
                if (persist) prefs.savePlaylistConfig(config)
                when (config.type) {
                    PlaylistType.DEMO -> {
                        _uiState.update {
                            it.copy(
                                playlistConfig = config,
                                channels = SampleData.demoChannels,
                                epgPrograms = SampleData.demoEpg(),
                                vodItems = SampleData.demoVod,
                                selectedGroup = "Deutschland",
                                selectedChannel = SampleData.demoChannels.firstOrNull(),
                                isLoading = false,
                                statusMessage = "Demo-Inhalte geladen"
                            )
                        }
                    }
                    PlaylistType.M3U -> {
                        val raw = xtream.fetchText(config.m3uUrl.trim())
                        val parsed = M3uParser.parse(raw)
                        val epg = if (config.epgUrl.isNotBlank()) {
                            runCatching { XmltvParser.parse(xtream.fetchText(config.epgUrl.trim())) }
                                .getOrDefault(emptyList())
                        } else emptyList()
                        val firstGroup = parsed.firstOrNull()?.group ?: "Alle Sender"
                        _uiState.update {
                            it.copy(
                                playlistConfig = config,
                                channels = parsed.ifEmpty { SampleData.demoChannels },
                                epgPrograms = epg,
                                selectedGroup = firstGroup,
                                selectedChannel = parsed.firstOrNull(),
                                isLoading = false,
                                statusMessage = "${parsed.size} Sender aus M3U geladen"
                            )
                        }
                    }
                    PlaylistType.XTREAM -> {
                        val live = xtream.loadLiveChannels(config)
                        val movies = runCatching { xtream.loadVodMovies(config) }.getOrDefault(emptyList())
                        val series = runCatching { xtream.loadSeries(config) }.getOrDefault(emptyList())
                        val firstGroup = live.firstOrNull()?.group ?: "Alle Sender"
                        _uiState.update {
                            it.copy(
                                playlistConfig = config,
                                channels = live,
                                vodItems = movies + series,
                                selectedGroup = firstGroup,
                                selectedChannel = live.firstOrNull(),
                                isLoading = false,
                                statusMessage = "${live.size} Sender, ${movies.size} Filme, ${series.size} Serien geladen"
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        statusMessage = "Fehler: ${e.message ?: "Verbindung fehlgeschlagen"}"
                    )
                }
            }
        }
    }

    fun currentProgramFor(channel: Channel?, list: List<EpgProgram> = _uiState.value.epgPrograms): EpgProgram? {
        if (channel == null) return null
        val now = System.currentTimeMillis()
        val matching = list.filter {
            it.channelKey.equals(channel.tvgId, ignoreCase = true) ||
                it.channelKey.equals(channel.name, ignoreCase = true)
        }
        return matching.firstOrNull { it.isLiveAt(now) } ?: matching.firstOrNull()
    }

    fun programsFor(channel: Channel, list: List<EpgProgram> = _uiState.value.epgPrograms): List<EpgProgram> {
        return list.filter {
            it.channelKey.equals(channel.tvgId, ignoreCase = true) ||
                it.channelKey.equals(channel.name, ignoreCase = true)
        }.sortedBy { it.startTimeMillis }
    }
}
