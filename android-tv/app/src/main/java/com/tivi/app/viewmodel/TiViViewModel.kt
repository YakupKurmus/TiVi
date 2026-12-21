package com.tivi.app.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tivi.app.data.SampleData
import com.tivi.app.data.model.AppTab
import com.tivi.app.data.model.Channel
import com.tivi.app.data.model.ChannelNameCleanerConfig
import com.tivi.app.data.model.CustomGroup
import com.tivi.app.data.model.DefaultRemoteMappings
import com.tivi.app.data.model.DesignConfig
import com.tivi.app.data.model.EpgProgram
import com.tivi.app.data.model.Episode
import com.tivi.app.data.model.HistoryEntry
import com.tivi.app.data.model.ParentalControlConfig
import com.tivi.app.data.model.PlaylistConfig
import com.tivi.app.data.model.PlaylistType
import com.tivi.app.data.model.ReminderItem
import com.tivi.app.data.model.RemoteAction
import com.tivi.app.data.model.RemoteButton
import com.tivi.app.data.model.RemoteContext
import com.tivi.app.data.model.VodItem
import com.tivi.app.data.model.VodSortOrder
import com.tivi.app.data.model.VodType
import com.tivi.app.data.network.XtreamClient
import com.tivi.app.data.store.PlaylistCacheStore
import com.tivi.app.data.store.TiViPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class TiViUiState(
    val activeTab: AppTab = AppTab.LIVE_TV,
    val channels: List<Channel> = emptyList(),
    val filteredChannels: List<Channel> = emptyList(),
    val recentChannels: List<Channel> = emptyList(),
    val groups: List<String> = listOf("Favoriten", "Alle Kanäle"),
    val allAvailableGroups: List<String> = listOf("Favoriten", "Alle Kanäle"),
    val customGroups: List<CustomGroup> = emptyList(),
    val hiddenGroups: Set<String> = emptySet(),
    val groupOrder: List<String> = emptyList(),
    val channelOrder: List<String> = emptyList(),
    val historyEntries: List<HistoryEntry> = emptyList(),
    val parentalControl: ParentalControlConfig = ParentalControlConfig(),
    val unlockedGroups: Set<String> = emptySet(),
    val nameCleaner: ChannelNameCleanerConfig = ChannelNameCleanerConfig(),
    val epgPrograms: List<EpgProgram> = emptyList(),
    val epgByChannel: Map<String, List<EpgProgram>> = emptyMap(),
    val selectedGroup: String = "Deutschland",
    val selectedChannel: Channel? = null,
    val previousChannel: Channel? = null,
    val isPlayerFullscreen: Boolean = false,
    val isCurrentPlaybackVod: Boolean = false,
    val playingVodItem: VodItem? = null,
    val playingEpisode: Episode? = null,
    val playerStartPosition: Float = 0f,
    val playerStreamUrl: String? = null,
    val playerTitle: String = "",
    val playerSubtitle: String = "",
    val vodItems: List<VodItem> = emptyList(),
    val recentVodItems: List<VodItem> = emptyList(),
    val vodProgressMap: Map<String, Float> = emptyMap(),
    val watchedEpisodeIds: Set<String> = emptySet(),
    val selectedVodGenre: String = "Alle",
    val vodSortOrder: VodSortOrder = VodSortOrder.DEFAULT,
    val selectedVodItem: VodItem? = null,
    val isLoadingEpisodes: Boolean = false,
    val searchQuery: String = "",
    val playlistConfig: PlaylistConfig = PlaylistConfig(),
    val designConfig: DesignConfig = DesignConfig(),
    val remoteMappings: Map<RemoteContext, Map<RemoteButton, RemoteAction>> =
        RemoteContext.entries.associateWith { DefaultRemoteMappings.defaultsFor(it) },
    val activeReminder: ReminderItem? = null,
    val toastMessage: String? = null,
    val statusMessage: String? = null,
    val backupMessage: String? = null,
    val loadingProgress: String? = null,
    val isLoading: Boolean = false
)

class TiViViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = TiViPreferences(application)
    private val playlistCache = PlaylistCacheStore(application)
    private val xtream = XtreamClient()
    private var loadJob: Job? = null
    private var autoStartHandled = false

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
                _uiState.update { state ->
                    recomputeGroupsAndFilter(state.copy(designConfig = design))
                }
            }
        }
        viewModelScope.launch {
            prefs.parentalControlFlow.collect { pc ->
                _uiState.update { it.copy(parentalControl = pc) }
            }
        }
        viewModelScope.launch {
            prefs.nameCleanerFlow.collect { nc ->
                _uiState.update { it.copy(nameCleaner = nc) }
            }
        }
        viewModelScope.launch {
            prefs.customGroupsFlow.collect { cg ->
                _uiState.update { state ->
                    recomputeGroupsAndFilter(state.copy(customGroups = cg))
                }
            }
        }
        viewModelScope.launch {
            prefs.hiddenGroupsFlow.collect { hg ->
                _uiState.update { state ->
                    recomputeGroupsAndFilter(state.copy(hiddenGroups = hg))
                }
            }
        }
        viewModelScope.launch {
            prefs.groupOrderFlow.collect { go ->
                _uiState.update { state ->
                    recomputeGroupsAndFilter(state.copy(groupOrder = go))
                }
            }
        }
        viewModelScope.launch {
            prefs.channelOrderFlow.collect { co ->
                _uiState.update { state ->
                    recomputeGroupsAndFilter(state.copy(channelOrder = co))
                }
            }
        }
        viewModelScope.launch {
            prefs.historyFlow.collect { hist ->
                _uiState.update { it.copy(historyEntries = hist) }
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
                _uiState.update { state ->
                    val updated = state.vodItems.map { it.copy(isInWatchlist = it.id in watchIds) }
                    state.copy(
                        vodItems = updated,
                        selectedVodItem = state.selectedVodItem?.let { sel -> sel.copy(isInWatchlist = sel.id in watchIds) }
                    )
                }
            }
        }
        viewModelScope.launch {
            prefs.vodProgressFlow.collect { progMap ->
                _uiState.update { state ->
                    val updated = state.vodItems.map { item ->
                        item.copy(
                            progress = progMap[item.id] ?: item.progress,
                            episodes = item.episodes.map { ep ->
                                val epProg = progMap["ep_${ep.id}"] ?: ep.progress
                                ep.copy(progress = epProg)
                            }
                        )
                    }
                    val sel = state.selectedVodItem?.let { s ->
                        s.copy(
                            progress = progMap[s.id] ?: s.progress,
                            episodes = s.episodes.map { ep ->
                                ep.copy(progress = progMap["ep_${ep.id}"] ?: ep.progress)
                            }
                        )
                    }
                    state.copy(vodProgressMap = progMap, vodItems = updated, selectedVodItem = sel)
                }
            }
        }
        viewModelScope.launch {
            prefs.watchedEpisodesFlow.collect { watchedIds ->
                _uiState.update { state ->
                    val updated = state.vodItems.map { item ->
                        if (item.episodes.isEmpty()) item
                        else item.copy(episodes = item.episodes.map { ep -> ep.copy(isWatched = ep.id in watchedIds) })
                    }
                    val sel = state.selectedVodItem?.let { s ->
                        s.copy(episodes = s.episodes.map { ep -> ep.copy(isWatched = ep.id in watchedIds) })
                    }
                    state.copy(watchedEpisodeIds = watchedIds, vodItems = updated, selectedVodItem = sel)
                }
            }
        }
        viewModelScope.launch {
            prefs.recentChannelIdsFlow.collect { ids ->
                _uiState.update { state ->
                    val byId = state.channels.associateBy { it.id }
                    state.copy(recentChannels = ids.mapNotNull { byId[it] })
                }
            }
        }
        viewModelScope.launch {
            prefs.recentVodIdsFlow.collect { ids ->
                _uiState.update { state ->
                    val byId = state.vodItems.associateBy { it.id }
                    state.copy(recentVodItems = ids.mapNotNull { byId[it] })
                }
            }
        }
        viewModelScope.launch {
            val saved = prefs.playlistConfigFlow.first()
            val design = prefs.designConfigFlow.first()
            val lastChId = prefs.lastChannelIdFlow.first()
            _uiState.update { it.copy(playlistConfig = saved, designConfig = design) }

            val cached = withContext(Dispatchers.IO) { playlistCache.load(saved) }
            if (cached != null) {
                val favIds = prefs.favoritesFlow.first()
                val watchIds = prefs.watchlistFlow.first()
                val progMap = prefs.vodProgressFlow.first()
                val cachedChannels = withContext(Dispatchers.Default) {
                    cached.channels.map { it.copy(isFavorite = it.id in favIds) }
                }
                val cachedVod = withContext(Dispatchers.Default) {
                    cached.vodItems.map {
                        it.copy(
                            isInWatchlist = it.id in watchIds,
                            progress = progMap[it.id] ?: it.progress
                        )
                    }
                }
                val indexedEpg = withContext(Dispatchers.Default) { indexEpg(cached.epgPrograms) }
                val targetChannel = cachedChannels.firstOrNull { it.id == lastChId } ?: cachedChannels.firstOrNull()
                _uiState.update { state ->
                    val nextState = state.copy(
                        playlistConfig = saved,
                        channels = cachedChannels,
                        vodItems = if (cachedVod.isNotEmpty()) cachedVod else state.vodItems,
                        epgPrograms = cached.epgPrograms,
                        epgByChannel = indexedEpg,
                        selectedGroup = targetChannel?.group ?: state.selectedGroup,
                        selectedChannel = targetChannel
                    )
                    recomputeGroupsAndFilter(nextState)
                }
                if (design.autoStartLastChannel && !autoStartHandled && targetChannel != null) {
                    autoStartHandled = true
                    playChannel(targetChannel, fullscreen = true)
                }
                // Only refresh silently in background if cache is older than 12 hours and autoSyncOnStart is on
                val ageMs = System.currentTimeMillis() - cached.savedAtMillis
                if (saved.type != PlaylistType.DEMO && saved.autoSyncOnStart && ageMs > 12 * 3_600_000L) {
                    loadPlaylist(saved, persist = false, silentBackground = true)
                }
            } else if (saved.type != PlaylistType.DEMO && saved.autoSyncOnStart) {
                loadPlaylist(saved, persist = false)
            } else if (design.autoStartLastChannel && !autoStartHandled) {
                autoStartHandled = true
                val target = _uiState.value.channels.firstOrNull { it.id == lastChId } ?: _uiState.value.channels.firstOrNull()
                if (target != null) playChannel(target, fullscreen = true)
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
            val updatedRecent = (listOf(channel) + state.recentChannels.filter { it.id != channel.id }).take(14)
            state.copy(
                previousChannel = if (state.selectedChannel?.id != channel.id) state.selectedChannel else state.previousChannel,
                selectedChannel = channel,
                recentChannels = updatedRecent,
                isPlayerFullscreen = fullscreen,
                isCurrentPlaybackVod = false,
                playingVodItem = null,
                playingEpisode = null,
                playerStartPosition = 0f,
                playerStreamUrl = channel.streamUrl,
                playerTitle = channel.name,
                playerSubtitle = currentProg?.title ?: channel.group
            )
        }
        viewModelScope.launch {
            prefs.recordChannelWatched(channel.id)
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
        _uiState.update {
            it.copy(
                isPlayerFullscreen = false,
                isCurrentPlaybackVod = false,
                playingVodItem = null,
                playingEpisode = null,
                playerStartPosition = 0f
            )
        }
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

    fun selectVodSortOrder(order: VodSortOrder) {
        _uiState.update { it.copy(vodSortOrder = order) }
    }

    fun openVodDetail(item: VodItem) {
        val stateNow = _uiState.value
        val config = stateNow.playlistConfig
        val watched = stateNow.watchedEpisodeIds
        val progMap = stateNow.vodProgressMap
        val hydrated = item.copy(
            progress = progMap[item.id] ?: item.progress,
            episodes = item.episodes.map { ep ->
                ep.copy(
                    isWatched = ep.id in watched || ep.isWatched,
                    progress = progMap["ep_${ep.id}"] ?: ep.progress
                )
            }
        )
        val needsEpisodes = hydrated.type == VodType.SERIES && hydrated.episodes.isEmpty() && config.type == PlaylistType.XTREAM && hydrated.id.startsWith("ser_")
        _uiState.update { it.copy(selectedVodItem = hydrated, isLoadingEpisodes = needsEpisodes) }
        if (needsEpisodes) {
            viewModelScope.launch {
                val eps = runCatching {
                    xtream.loadSeriesEpisodes(config, hydrated.id.removePrefix("ser_"))
                }.getOrDefault(emptyList()).map { ep ->
                    ep.copy(
                        isWatched = ep.id in _uiState.value.watchedEpisodeIds,
                        progress = _uiState.value.vodProgressMap["ep_${ep.id}"] ?: 0f
                    )
                }
                _uiState.update { state ->
                    if (state.selectedVodItem?.id == hydrated.id) {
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
        val progMap = _uiState.value.vodProgressMap
        val savedProg = if (episode != null) {
            progMap["ep_${episode.id}"] ?: episode.progress
        } else {
            progMap[item.id] ?: item.progress
        }
        val resumePos = if (savedProg in 0.02f..0.94f) savedProg else 0f
        val subtitle = if (episode != null) "S${episode.season} E${episode.number} • ${episode.title}" else "${item.year} • ${item.genre}"
        _uiState.update { state ->
            val updatedRecentVod = (listOf(item) + state.recentVodItems.filter { it.id != item.id }).take(20)
            state.copy(
                isPlayerFullscreen = true,
                isCurrentPlaybackVod = true,
                playingVodItem = item,
                playingEpisode = episode,
                playerStartPosition = resumePos,
                recentVodItems = updatedRecentVod,
                playerStreamUrl = url,
                playerTitle = item.title,
                playerSubtitle = subtitle
            )
        }
        viewModelScope.launch {
            prefs.recordVodWatched(item.id)
        }
    }

    fun updateVodProgress(progress: Float) {
        val state = _uiState.value
        val item = state.playingVodItem ?: return
        val ep = state.playingEpisode
        val clamped = progress.coerceIn(0f, 1f)
        viewModelScope.launch {
            prefs.saveVodProgress(item.id, clamped)
            if (ep != null) {
                prefs.saveVodProgress("ep_${ep.id}", clamped)
                if (clamped >= 0.95f && ep.id !in state.watchedEpisodeIds) {
                    prefs.setWatchedEpisodes(state.watchedEpisodeIds + ep.id)
                }
            }
        }
    }

    fun canStepVod(delta: Int): Boolean {
        val state = _uiState.value
        val item = state.playingVodItem ?: return false
        val ep = state.playingEpisode
        return if (ep != null) {
            val baseItem = state.selectedVodItem?.takeIf { it.id == item.id } ?: item
            val allEps = baseItem.episodes
            val idx = allEps.indexOfFirst { it.id == ep.id }
            idx >= 0 && (idx + delta) in allEps.indices
        } else {
            val movies = state.vodItems.filter { it.type == VodType.MOVIE && it.streamUrl.isNotBlank() }
            val idx = movies.indexOfFirst { it.id == item.id }
            idx >= 0 && (idx + delta) in movies.indices
        }
    }

    fun stepVod(delta: Int): Boolean {
        val state = _uiState.value
        val item = state.playingVodItem ?: return false
        val ep = state.playingEpisode
        if (ep != null) {
            val baseItem = state.selectedVodItem?.takeIf { it.id == item.id } ?: item
            val allEps = baseItem.episodes
            val idx = allEps.indexOfFirst { it.id == ep.id }
            val targetEp = if (idx >= 0) allEps.getOrNull(idx + delta) else null
            if (targetEp != null) {
                playVod(baseItem, targetEp)
                return true
            }
            return false
        } else {
            val movies = state.vodItems.filter { it.type == VodType.MOVIE && it.streamUrl.isNotBlank() }
            val idx = movies.indexOfFirst { it.id == item.id }
            val targetMovie = if (idx >= 0) movies.getOrNull(idx + delta) else null
            if (targetMovie != null) {
                _uiState.update { it.copy(selectedVodItem = targetMovie) }
                playVod(targetMovie, null)
                return true
            }
            return false
        }
    }

    fun onVodPlaybackEnded() {
        val state = _uiState.value
        val item = state.playingVodItem ?: return
        val ep = state.playingEpisode
        viewModelScope.launch {
            prefs.saveVodProgress(item.id, 1f)
            if (ep != null) {
                prefs.saveVodProgress("ep_${ep.id}", 1f)
                if (ep.id !in state.watchedEpisodeIds) {
                    prefs.setWatchedEpisodes(state.watchedEpisodeIds + ep.id)
                }
            }
        }
        if (ep != null && state.designConfig.autoPlayNextEpisode) {
            stepVod(1)
        }
    }

    fun toggleEpisodeWatched(episodeId: String) {
        if (episodeId.isBlank()) return
        val current = _uiState.value.watchedEpisodeIds
        val next = if (episodeId in current) current - episodeId else current + episodeId
        viewModelScope.launch {
            prefs.setWatchedEpisodes(next)
        }
    }

    fun clearWatchHistory() {
        viewModelScope.launch {
            prefs.clearWatchHistory()
            _uiState.update {
                it.copy(
                    recentChannels = emptyList(),
                    recentVodItems = emptyList(),
                    vodProgressMap = emptyMap(),
                    watchedEpisodeIds = emptySet(),
                    backupMessage = "Wiedergabeverlauf & Fortschritte gelöscht."
                )
            }
        }
    }

    fun clearAllFavorites() {
        viewModelScope.launch {
            prefs.setFavorites(emptySet())
            prefs.setWatchlist(emptySet())
            _uiState.update { state ->
                val ch = state.channels.map { it.copy(isFavorite = false) }
                val vod = state.vodItems.map { it.copy(isInWatchlist = false) }
                state.copy(
                    channels = ch,
                    filteredChannels = filterChannels(ch, state.selectedGroup),
                    vodItems = vod,
                    backupMessage = "Favoriten & Merkliste zurückgesetzt."
                )
            }
        }
    }

    private fun backupFile(): File {
        val dir = getApplication<Application>().getExternalFilesDir(null) ?: getApplication<Application>().filesDir
        return File(dir, "tivi-backup.json")
    }

    fun exportBackupToFile() {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val json = prefs.exportBackupJson()
                    val file = backupFile()
                    file.writeText(json, Charsets.UTF_8)
                    file.absolutePath
                }
            }
            _uiState.update {
                it.copy(
                    backupMessage = result.fold(
                        onSuccess = { path -> "JSON-Backup gespeichert: $path" },
                        onFailure = { e -> "Backup fehlgeschlagen: ${e.message}" }
                    )
                )
            }
        }
    }

    fun importBackupFromFile() {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val file = backupFile()
                    if (!file.exists()) throw IllegalStateException("Keine Backup-Datei unter ${file.absolutePath} gefunden.")
                    val raw = file.readText(Charsets.UTF_8)
                    if (!prefs.importBackupJson(raw)) throw IllegalStateException("Ungültiges JSON-Backup.")
                    prefs.playlistConfigFlow.first()
                }
            }
            result.fold(
                onSuccess = { cfg ->
                    _uiState.update { it.copy(playlistConfig = cfg, backupMessage = "Backup erfolgreich importiert – lade Playlist…") }
                    loadPlaylist(cfg, persist = false)
                },
                onFailure = { e ->
                    _uiState.update { it.copy(backupMessage = "Import: ${e.message}") }
                }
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
    fun loadPlaylist(config: PlaylistConfig, persist: Boolean = true, silentBackground: Boolean = false) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            if (!silentBackground) {
                _uiState.update {
                    it.copy(
                        isLoading = true,
                        statusMessage = null,
                        loadingProgress = "Verbinde mit Playlist-Quelle…"
                    )
                }
            }
            try {
                val favIds = prefs.favoritesFlow.first()
                val watchIds = prefs.watchlistFlow.first()
                val syncedAt = System.currentTimeMillis()
                val updatedConfig = config.copy(lastSyncedMillis = syncedAt)
                if (persist) prefs.savePlaylistConfig(updatedConfig)

                when (config.type) {
                    PlaylistType.DEMO -> {
                        withContext(Dispatchers.IO) { playlistCache.clear() }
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
                        withContext(Dispatchers.IO) {
                            playlistCache.save(finalConfig, parsed, emptyList(), epg)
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

                        val progMap = _uiState.value.vodProgressMap
                        val allVod = withContext(Dispatchers.Default) {
                            (movies + series).map {
                                it.copy(
                                    isInWatchlist = it.id in watchIds,
                                    progress = progMap[it.id] ?: 0f
                                )
                            }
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
                        withContext(Dispatchers.IO) {
                            playlistCache.save(updatedConfig, live, allVod, epg)
                        }
                    }
                }
                if (!persist && !autoStartHandled && _uiState.value.designConfig.autoStartLastChannel) {
                    autoStartHandled = true
                    val lastId = prefs.lastChannelIdFlow.first()
                    val target = _uiState.value.channels.firstOrNull { it.id == lastId } ?: _uiState.value.channels.firstOrNull()
                    if (target != null) playChannel(target, fullscreen = true)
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

    private var toastJob: Job? = null

    fun showToast(message: String) {
        toastJob?.cancel()
        _uiState.update { it.copy(toastMessage = message) }
        toastJob = viewModelScope.launch {
            delay(2_600L)
            _uiState.update { if (it.toastMessage == message) it.copy(toastMessage = null) else it }
        }
    }

    fun clearToast() {
        toastJob?.cancel()
        _uiState.update { it.copy(toastMessage = null) }
    }

    fun cleanChannelName(channel: Channel): String =
        _uiState.value.nameCleaner.clean(channel.name)

    fun isGroupLocked(groupName: String): Boolean {
        val pc = _uiState.value.parentalControl
        if (!pc.enabled) return false
        return groupName in pc.lockedGroups && groupName !in _uiState.value.unlockedGroups
    }

    fun unlockGroupWithPin(groupName: String, enteredPin: String): Boolean {
        val pc = _uiState.value.parentalControl
        return if (enteredPin == pc.pin) {
            _uiState.update { it.copy(unlockedGroups = it.unlockedGroups + groupName) }
            showToast("Gruppe \"$groupName\" entsperrt")
            true
        } else {
            showToast("Falsche PIN")
            false
        }
    }

    fun updateParentalControl(config: ParentalControlConfig) {
        viewModelScope.launch {
            prefs.saveParentalControl(config)
            _uiState.update { it.copy(parentalControl = config) }
        }
    }

    fun toggleGroupLock(groupName: String) {
        val pc = _uiState.value.parentalControl
        val nextLocked = if (groupName in pc.lockedGroups) pc.lockedGroups - groupName else pc.lockedGroups + groupName
        val updated = pc.copy(enabled = true, lockedGroups = nextLocked)
        updateParentalControl(updated)
        showToast(if (groupName in nextLocked) "Sperre für \"$groupName\" aktiviert" else "Sperre für \"$groupName\" aufgehoben")
    }

    fun updateNameCleaner(config: ChannelNameCleanerConfig) {
        viewModelScope.launch {
            prefs.saveNameCleaner(config)
            _uiState.update { it.copy(nameCleaner = config) }
            showToast("Sendernamen-Editor gespeichert")
        }
    }

    fun recordHistoryIfEligible(channel: Channel, watchDurationSeconds: Int) {
        val state = _uiState.value
        val minSec = state.designConfig.historyMinWatchSeconds
        if (!channel.hasCatchUp || watchDurationSeconds < minSec) return

        val now = System.currentTimeMillis()
        val cutoff = now - state.designConfig.historyRetentionDays * 86_400_000L
        val progTitle = currentProgramFor(channel)?.title ?: channel.name
        val entry = HistoryEntry(
            channelId = channel.id,
            channelName = cleanChannelName(channel),
            channelNumber = channel.number,
            channelLogoUrl = channel.logoUrl,
            programTitle = progTitle,
            watchedAtMillis = now,
            watchDurationSeconds = watchDurationSeconds,
            hasCatchUp = channel.hasCatchUp
        )
        val nextList = (listOf(entry) + state.historyEntries.filter {
            it.watchedAtMillis >= cutoff && !(it.channelId == channel.id && it.programTitle == progTitle)
        }).take(100)
        viewModelScope.launch {
            prefs.saveHistory(nextList)
            _uiState.update { it.copy(historyEntries = nextList) }
        }
    }

    fun createCustomGroup(name: String, scope: String = "Alle Wiedergabelisten") {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val existing = _uiState.value.customGroups
        if (existing.any { it.name.equals(trimmed, ignoreCase = true) }) {
            showToast("Gruppe \"$trimmed\" existiert bereits")
            return
        }
        val next = existing + CustomGroup(
            id = "cg_${System.currentTimeMillis()}",
            name = trimmed,
            playlistScope = scope,
            channelIds = emptyList()
        )
        viewModelScope.launch {
            prefs.saveCustomGroups(next)
            _uiState.update { recomputeGroupsAndFilter(it.copy(customGroups = next)) }
            showToast("Gruppe \"$trimmed\" erstellt")
        }
    }

    fun deleteCustomGroup(groupName: String) {
        val next = _uiState.value.customGroups.filterNot { it.name == groupName }
        viewModelScope.launch {
            prefs.saveCustomGroups(next)
            _uiState.update { state ->
                val nextSelected = if (state.selectedGroup == groupName) {
                    state.groups.firstOrNull { it != groupName } ?: "Alle Kanäle"
                } else state.selectedGroup
                recomputeGroupsAndFilter(state.copy(customGroups = next, selectedGroup = nextSelected))
            }
            showToast("Gruppe \"$groupName\" gelöscht")
        }
    }

    fun copyChannelsToGroup(channelIds: Set<String>, targetGroupName: String) {
        if (channelIds.isEmpty()) return
        val custom = _uiState.value.customGroups.toMutableList()
        val idx = custom.indexOfFirst { it.name == targetGroupName }
        if (idx >= 0) {
            val g = custom[idx]
            val merged = (g.channelIds + channelIds).distinct()
            custom[idx] = g.copy(channelIds = merged)
        } else {
            custom.add(
                CustomGroup(
                    id = "cg_${System.currentTimeMillis()}",
                    name = targetGroupName,
                    channelIds = channelIds.toList()
                )
            )
        }
        viewModelScope.launch {
            prefs.saveCustomGroups(custom)
            _uiState.update { recomputeGroupsAndFilter(it.copy(customGroups = custom)) }
            showToast("${channelIds.size} Sender nach \"$targetGroupName\" kopiert")
        }
    }

    fun moveChannelsToGroup(channelIds: Set<String>, sourceGroupName: String, targetGroupName: String) {
        if (channelIds.isEmpty()) return
        val custom = _uiState.value.customGroups.map { g ->
            when (g.name) {
                sourceGroupName -> g.copy(channelIds = g.channelIds.filterNot { it in channelIds })
                targetGroupName -> g.copy(channelIds = (g.channelIds + channelIds).distinct())
                else -> g
            }
        }
        viewModelScope.launch {
            prefs.saveCustomGroups(custom)
            _uiState.update { recomputeGroupsAndFilter(it.copy(customGroups = custom)) }
            showToast("${channelIds.size} Sender verschoben")
        }
    }

    fun toggleGroupVisibility(groupName: String) {
        val current = _uiState.value.hiddenGroups
        val next = if (groupName in current) current - groupName else current + groupName
        viewModelScope.launch {
            prefs.saveHiddenGroups(next)
            _uiState.update { recomputeGroupsAndFilter(it.copy(hiddenGroups = next)) }
            showToast(if (groupName in next) "\"$groupName\" ausgeblendet" else "\"$groupName\" eingeblendet")
        }
    }

    fun reorderGroups(newOrder: List<String>) {
        viewModelScope.launch {
            prefs.saveGroupOrder(newOrder)
            _uiState.update { recomputeGroupsAndFilter(it.copy(groupOrder = newOrder)) }
        }
    }

    fun reorderChannels(newOrderIds: List<String>) {
        viewModelScope.launch {
            prefs.saveChannelOrder(newOrderIds)
            _uiState.update { recomputeGroupsAndFilter(it.copy(channelOrder = newOrderIds)) }
        }
    }

    private fun recomputeGroupsAndFilter(state: TiViUiState): TiViUiState {
        val rawDynamic = buildGroups(state.channels).filterNot { it == "Favoriten" || it == "Alle Kanäle" }
        val customNames = state.customGroups.map { it.name }
        val combinedDynamic = (customNames + rawDynamic).distinct()

        val orderedDynamic = if (state.groupOrder.isEmpty()) {
            combinedDynamic
        } else {
            val rank = state.groupOrder.withIndex().associate { it.value to it.index }
            combinedDynamic.sortedBy { rank[it] ?: Int.MAX_VALUE }
        }

        val allAvail = buildList {
            if (!state.designConfig.hideFavoritesGroup) add("Favoriten")
            if (!state.designConfig.hideAllChannelsGroup) add("Alle Kanäle")
            addAll(orderedDynamic)
        }.distinct()
        val visibleGroups = allAvail.filterNot { it in state.hiddenGroups }
            .ifEmpty { listOf("Alle Kanäle") }

        val activeGroup = if (state.selectedGroup in visibleGroups) state.selectedGroup else visibleGroups.first()
        val baseFiltered = filterChannelsForState(state.channels, state.customGroups, activeGroup)
        val orderedFiltered = if (state.channelOrder.isEmpty()) {
            baseFiltered
        } else {
            val chRank = state.channelOrder.withIndex().associate { it.value to it.index }
            baseFiltered.sortedBy { chRank[it.id] ?: Int.MAX_VALUE }
        }
        return state.copy(
            allAvailableGroups = allAvail,
            groups = visibleGroups,
            selectedGroup = activeGroup,
            filteredChannels = orderedFiltered
        )
    }

    companion object {
        private fun filterChannelsForState(
            channels: List<Channel>,
            customGroups: List<CustomGroup>,
            group: String
        ): List<Channel> {
            val cg = customGroups.firstOrNull { it.name == group }
            if (cg != null) {
                val idSet = cg.channelIds.toSet()
                return channels.filter { it.id in idSet }
            }
            return filterChannels(channels, group)
        }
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
