package com.tivi.app.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tivi.app.data.SampleData
import com.tivi.app.data.model.AppTab
import com.tivi.app.data.model.Channel
import com.tivi.app.data.model.DefaultRemoteMappings
import com.tivi.app.data.model.DesignConfig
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
import com.tivi.app.data.store.TiViPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class TiViUiState(
    val activeTab: AppTab = AppTab.LIVE_TV,
    val channels: List<Channel> = emptyList(),
    val filteredChannels: List<Channel> = emptyList(),
    val groups: List<String> = listOf("Favoriten", "Alle Kanäle"),
    val epgPrograms: List<EpgProgram> = emptyList(),
    val epgByChannel: Map<String, List<EpgProgram>> = emptyMap(),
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
    val isLoadingEpisodes: Boolean = false,
    val searchQuery: String = "",
    val playlistConfig: PlaylistConfig = PlaylistConfig(),
    val designConfig: DesignConfig = DesignConfig(),
    val remoteMappings: Map<RemoteContext, Map<RemoteButton, RemoteAction>> =
        RemoteContext.entries.associateWith { DefaultRemoteMappings.defaultsFor(it) },
    val activeReminder: ReminderItem? = null,
    val statusMessage: String? = null,
    val loadingProgress: String? = null,
    val isLoading: Boolean = false
)

class TiViViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = TiViPreferences(application)
    private val xtream = XtreamClient()
    private var loadJob: Job? = null

    private val initialChannels = SampleData.demoChannels
    private val initialEpg = SampleData.demoEpg()

    private val _uiState = MutableStateFlow(
        TiViUiState(
            channels = initialChannels,
            filteredChannels = filterChannels(initialChannels, "Deutschland"),
            groups = buildGroups(initialChannels),
            epgPrograms = initialEpg,
            epgByChannel = indexEpg(initialEpg),
            selectedChannel = initialChannels.firstOrNull(),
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
            prefs.designConfigFlow.collect { design ->
                _uiState.update { it.copy(designConfig = design) }
            }
        }
        viewModelScope.launch {
            prefs.favoritesFlow.collect { favs ->
                val cur = _uiState.value
                if (favs.isEmpty() && cur.channels.none { it.isFavorite }) return@collect
                val updated = withContext(Dispatchers.Default) {
                    cur.channels.map { it.copy(isFavorite = it.id in favs) }
                }
                val filtered = withContext(Dispatchers.Default) {
                    filterChannels(updated, _uiState.value.selectedGroup)
                }
                _uiState.update { state ->
                    val sel = state.selectedChannel?.let { c -> updated.find { it.id == c.id } ?: c }
                    state.copy(channels = updated, filteredChannels = filtered, selectedChannel = sel)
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
            if (saved.type != PlaylistType.DEMO && saved.autoSyncOnStart) {
                loadPlaylist(saved, persist = false)
            }
        }
    }

    fun selectTab(tab: AppTab) {
        _uiState.update {
            it.copy(
                activeTab = tab,
                selectedVodItem = null,
                isLoadingEpisodes = false,
                isPlayerFullscreen = false
            )
        }
    }

    fun selectGroup(group: String) {
        val current = _uiState.value
        if (current.selectedGroup == group) return
        val filtered = filterChannels(current.channels, group)
        _uiState.update { it.copy(selectedGroup = group, filteredChannels = filtered) }
    }

    fun selectChannel(channel: Channel) {
        _uiState.update { state ->
            if (state.selectedChannel?.id == channel.id) state
            else state.copy(selectedChannel = channel)
        }
    }

    fun playChannel(channel: Channel, fullscreen: Boolean = true) {
        _uiState.update { state ->
            val currentProg = currentProgramFor(channel, state.epgByChannel)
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
            val stateSnap = _uiState.value
            val (updated, filtered, favIds) = withContext(Dispatchers.Default) {
                val upd = stateSnap.channels.map {
                    if (it.id == channel.id) it.copy(isFavorite = !it.isFavorite) else it
                }
                val filt = filterChannels(upd, stateSnap.selectedGroup)
                val ids = upd.filter { it.isFavorite }.map { it.id }.toSet()
                Triple(upd, filt, ids)
            }
            _uiState.update { state ->
                val sel = state.selectedChannel?.let { c -> updated.find { it.id == c.id } ?: c }
                state.copy(channels = updated, filteredChannels = filtered, selectedChannel = sel)
            }
            prefs.setFavorites(favIds)
        }
    }

    fun selectVodGenre(genre: String) {
        _uiState.update { it.copy(selectedVodGenre = genre) }
    }

    fun openVodDetail(item: VodItem) {
        val config = _uiState.value.playlistConfig
        val needsEpisodes = item.type == VodType.SERIES && item.episodes.isEmpty() && config.type == PlaylistType.XTREAM && item.id.startsWith("ser_")
        _uiState.update { it.copy(selectedVodItem = item, isLoadingEpisodes = needsEpisodes) }
        if (needsEpisodes) {
            viewModelScope.launch {
                val eps = runCatching {
                    xtream.loadSeriesEpisodes(config, item.id.removePrefix("ser_"))
                }.getOrDefault(emptyList())
                _uiState.update { state ->
                    if (state.selectedVodItem?.id == item.id) {
                        state.copy(
                            selectedVodItem = state.selectedVodItem.copy(episodes = eps),
                            isLoadingEpisodes = false
                        )
                    } else state
                }
            }
        }
    }

    fun closeVodDetail() {
        _uiState.update { it.copy(selectedVodItem = null, isLoadingEpisodes = false) }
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
        val prog = currentProgramFor(ch, state.epgByChannel) ?: return
        _uiState.update { it.copy(activeReminder = ReminderItem(ch, prog, minutesUntil = 2)) }
    }

    fun dismissReminder() {
        _uiState.update { it.copy(activeReminder = null) }
    }

    fun updateDesignConfig(transform: (DesignConfig) -> DesignConfig) {
        val updated = transform(_uiState.value.designConfig)
        _uiState.update { it.copy(designConfig = updated) }
        viewModelScope.launch {
            prefs.saveDesignConfig(updated)
        }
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

    /**
     * Synchronisiert / aktualisiert die gesamte aktive Playlist inkl. aller Kanäle, Filme, Serien & EPG.
     */
    fun syncPlaylist() {
        val cfg = _uiState.value.playlistConfig
        loadPlaylist(cfg, persist = true)
    }

    /**
     * Lädt beim Anlegen, Bearbeiten oder Synchronisieren IMMER die gesamte Playlist ohne Limit.
     */
    fun loadPlaylist(config: PlaylistConfig, persist: Boolean = true) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    statusMessage = null,
                    loadingProgress = "Verbinde mit Playlist-Quelle…"
                )
            }
            try {
                val favIds = prefs.favoritesFlow.first()
                val watchIds = prefs.watchlistFlow.first()
                val syncedAt = System.currentTimeMillis()
                val updatedConfig = config.copy(lastSyncedMillis = syncedAt)
                if (persist) prefs.savePlaylistConfig(updatedConfig)

                when (config.type) {
                    PlaylistType.DEMO -> {
                        val demoCh = SampleData.demoChannels.map { it.copy(isFavorite = it.id in favIds || it.isFavorite) }
                        val demoEpg = SampleData.demoEpg()
                        val demoVod = SampleData.demoVod.map { it.copy(isInWatchlist = it.id in watchIds || it.isInWatchlist) }
                        _uiState.update {
                            it.copy(
                                playlistConfig = updatedConfig,
                                channels = demoCh,
                                filteredChannels = filterChannels(demoCh, "Deutschland"),
                                groups = buildGroups(demoCh),
                                epgPrograms = demoEpg,
                                epgByChannel = indexEpg(demoEpg),
                                vodItems = demoVod,
                                selectedGroup = "Deutschland",
                                selectedChannel = demoCh.firstOrNull(),
                                isLoading = false,
                                loadingProgress = null,
                                statusMessage = "Demo-Inhalte komplett geladen (${demoCh.size} Sender)"
                            )
                        }
                    }

                    PlaylistType.M3U -> {
                        val url = config.m3uUrl.trim()
                        if (url.isBlank()) throw IllegalArgumentException("Bitte gib eine gültige M3U-URL ein.")
                        _uiState.update { it.copy(loadingProgress = "Lade komplette M3U-Wiedergabeliste…") }
                        val parseResult = xtream.loadM3uPlaylist(url)
                        val parsed = withContext(Dispatchers.Default) {
                            parseResult.channels.map { it.copy(isFavorite = it.id in favIds) }
                        }
                        if (parsed.isEmpty()) throw IllegalStateException("Keine Sender in der M3U gefunden.")

                        val effectiveEpgUrl = config.epgUrl.trim().ifBlank { parseResult.detectedEpgUrl.orEmpty() }
                        val epg = if (config.loadEpg && effectiveEpgUrl.isNotBlank()) {
                            _uiState.update { it.copy(loadingProgress = "${parsed.size} Sender geladen • Lade EPG…") }
                            val keys = withContext(Dispatchers.Default) { buildChannelKeySet(parsed) }
                            runCatching { xtream.loadXmltvEpg(effectiveEpgUrl, keys) }.getOrDefault(emptyList())
                        } else emptyList()

                        val finalConfig = updatedConfig.copy(epgUrl = effectiveEpgUrl)
                        if (persist && effectiveEpgUrl != updatedConfig.epgUrl) {
                            prefs.savePlaylistConfig(finalConfig)
                        }

                        val newGroups = withContext(Dispatchers.Default) { buildGroups(parsed) }
                        val indexedEpg = withContext(Dispatchers.Default) { indexEpg(epg) }
                        val prevGroup = _uiState.value.selectedGroup
                        val nextGroup = if (prevGroup in newGroups) prevGroup else (parsed.firstOrNull()?.group ?: "Alle Kanäle")
                        val filtered = withContext(Dispatchers.Default) { filterChannels(parsed, nextGroup) }

                        _uiState.update {
                            it.copy(
                                playlistConfig = finalConfig,
                                channels = parsed,
                                filteredChannels = filtered,
                                groups = newGroups,
                                epgPrograms = epg,
                                epgByChannel = indexedEpg,
                                selectedGroup = nextGroup,
                                selectedChannel = filtered.firstOrNull() ?: parsed.firstOrNull(),
                                isLoading = false,
                                loadingProgress = null,
                                statusMessage = "${parsed.size} Sender in ${newGroups.size - 2} Gruppen" +
                                    if (epg.isNotEmpty()) " & ${epg.size} EPG-Einträge komplett geladen" else " komplett geladen"
                            )
                        }
                    }

                    PlaylistType.XTREAM -> {
                        if (config.xtreamHost.isBlank() || config.xtreamUsername.isBlank()) {
                            throw IllegalArgumentException("Bitte Server-URL, Benutzername und Passwort eingeben.")
                        }
                        _uiState.update { it.copy(loadingProgress = "Lade alle Live-Sender (Xtream)…") }
                        val live = withContext(Dispatchers.Default) {
                            xtream.loadLiveChannels(config).map { it.copy(isFavorite = it.id in favIds) }
                        }
                        if (live.isEmpty()) throw IllegalStateException("Keine Live-Sender vom Xtream-Server erhalten (Login prüfen).")

                        _uiState.update { it.copy(loadingProgress = "${live.size} Sender geladen • Lade alle Filme…") }
                        val movies = runCatching { xtream.loadVodMovies(config) }.getOrDefault(emptyList())

                        _uiState.update { it.copy(loadingProgress = "${live.size} Sender, ${movies.size} Filme • Lade alle Serien…") }
                        val series = runCatching { xtream.loadSeries(config) }.getOrDefault(emptyList())

                        val allVod = withContext(Dispatchers.Default) {
                            (movies + series).map { it.copy(isInWatchlist = it.id in watchIds) }
                        }

                        val epgUrl = config.epgUrl.trim().ifBlank { xtream.xtreamXmltvUrl(config) }
                        val epg = if (config.loadEpg && epgUrl.isNotBlank()) {
                            _uiState.update { it.copy(loadingProgress = "${live.size} Sender, ${allVod.size} VOD • Lade EPG…") }
                            val keys = withContext(Dispatchers.Default) { buildChannelKeySet(live) }
                            runCatching { xtream.loadXmltvEpg(epgUrl, keys) }.getOrDefault(emptyList())
                        } else emptyList()

                        val newGroups = withContext(Dispatchers.Default) { buildGroups(live) }
                        val indexedEpg = withContext(Dispatchers.Default) { indexEpg(epg) }
                        val prevGroup = _uiState.value.selectedGroup
                        val nextGroup = if (prevGroup in newGroups) prevGroup else (live.firstOrNull()?.group ?: "Alle Kanäle")
                        val filtered = withContext(Dispatchers.Default) { filterChannels(live, nextGroup) }

                        _uiState.update {
                            it.copy(
                                playlistConfig = updatedConfig,
                                channels = live,
                                filteredChannels = filtered,
                                groups = newGroups,
                                epgPrograms = epg,
                                epgByChannel = indexedEpg,
                                vodItems = allVod,
                                selectedGroup = nextGroup,
                                selectedChannel = filtered.firstOrNull() ?: live.firstOrNull(),
                                isLoading = false,
                                loadingProgress = null,
                                statusMessage = "${live.size} Sender, ${movies.size} Filme, ${series.size} Serien" +
                                    if (epg.isNotEmpty()) " & ${epg.size} EPG-Einträge geladen" else " komplett geladen"
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        loadingProgress = null,
                        statusMessage = "Fehler: ${e.message ?: "Verbindung fehlgeschlagen"}"
                    )
                }
            }
        }
    }

    fun currentProgramFor(
        channel: Channel?,
        epgMap: Map<String, List<EpgProgram>> = _uiState.value.epgByChannel
    ): EpgProgram? {
        if (channel == null) return null
        val list = programsFor(channel, epgMap)
        if (list.isEmpty()) return null
        val now = System.currentTimeMillis()
        return list.firstOrNull { it.isLiveAt(now) }
            ?: list.firstOrNull { it.endTimeMillis >= now }
            ?: list.firstOrNull()
    }

    fun programsFor(
        channel: Channel,
        epgMap: Map<String, List<EpgProgram>> = _uiState.value.epgByChannel
    ): List<EpgProgram> {
        val byTvg = channel.tvgId.takeIf { it.isNotBlank() }?.lowercase()?.let { epgMap[it] }
        if (!byTvg.isNullOrEmpty()) return byTvg
        return epgMap[channel.name.lowercase()].orEmpty()
    }

    companion object {
        private fun filterChannels(channels: List<Channel>, group: String): List<Channel> = when (group) {
            "Favoriten" -> channels.filter { it.isFavorite }
            "Alle Kanäle", "Alle Sender" -> channels
            else -> channels.filter { it.group == group }
        }

        private fun buildGroups(channels: List<Channel>): List<String> {
            val base = listOf("Favoriten", "Alle Kanäle")
            val dynamic = LinkedHashSet<String>()
            for (ch in channels) {
                dynamic.add(ch.group)
            }
            return base + dynamic
        }

        private fun buildChannelKeySet(channels: List<Channel>): Set<String> {
            val keys = HashSet<String>(channels.size * 2)
            for (ch in channels) {
                if (ch.tvgId.isNotBlank()) keys.add(ch.tvgId.lowercase())
                if (ch.name.isNotBlank()) keys.add(ch.name.lowercase())
            }
            return keys
        }

        private fun indexEpg(programs: List<EpgProgram>): Map<String, List<EpgProgram>> {
            if (programs.isEmpty()) return emptyMap()
            val map = HashMap<String, MutableList<EpgProgram>>()
            for (p in programs) {
                val key = p.channelKey.lowercase()
                map.getOrPut(key) { ArrayList() }.add(p)
            }
            map.values.forEach { list -> list.sortBy { it.startTimeMillis } }
            return map
        }
    }
}
