package com.tivi.app.data.store

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.tivi.app.data.model.AppColorTheme
import com.tivi.app.data.model.ChannelNameCleanerConfig
import com.tivi.app.data.model.CustomGroup
import com.tivi.app.data.model.DefaultRemoteMappings
import com.tivi.app.data.model.DesignConfig
import com.tivi.app.data.model.EpgDesignMode
import com.tivi.app.data.model.HistoryEntry
import com.tivi.app.data.model.ParentalControlConfig
import com.tivi.app.data.model.PlayerOverlayDesign
import com.tivi.app.data.model.PlaylistConfig
import com.tivi.app.data.model.PlaylistType
import com.tivi.app.data.model.RemoteAction
import com.tivi.app.data.model.RemoteButton
import com.tivi.app.data.model.RemoteContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.tiviDataStore by preferencesDataStore(name = "tivi_settings")

class TiViPreferences(private val context: Context) {

    private object Keys {
        val PLAYLIST_TYPE = stringPreferencesKey("playlist_type")
        val PLAYLIST_NAME = stringPreferencesKey("playlist_name")
        val M3U_URL = stringPreferencesKey("m3u_url")
        val EPG_URL = stringPreferencesKey("epg_url")
        val XTREAM_HOST = stringPreferencesKey("xtream_host")
        val XTREAM_USER = stringPreferencesKey("xtream_user")
        val XTREAM_PASS = stringPreferencesKey("xtream_pass")
        val XTREAM_FORMAT = stringPreferencesKey("xtream_format")
        val AUTO_SYNC = booleanPreferencesKey("auto_sync_on_start")
        val LOAD_EPG = booleanPreferencesKey("load_epg")
        val LAST_SYNCED_MS = longPreferencesKey("last_synced_ms")

        val EPG_DESIGN = stringPreferencesKey("epg_design")
        val PLAYER_OVERLAY = stringPreferencesKey("player_overlay")
        val COLOR_THEME = stringPreferencesKey("color_theme")
        val LIVE_PREVIEW_EPG = booleanPreferencesKey("live_preview_epg")
        val AUTO_START_LAST_CH = booleanPreferencesKey("auto_start_last_channel")
        val AUTO_PLAY_NEXT_EP = booleanPreferencesKey("auto_play_next_episode")
        val HIDE_FAV_GROUP = booleanPreferencesKey("hide_favorites_group")
        val HIDE_ALL_GROUP = booleanPreferencesKey("hide_all_channels_group")
        val RECENT_CH_LIMIT = intPreferencesKey("recent_channels_limit")
        val HISTORY_MIN_SEC = intPreferencesKey("history_min_watch_seconds")
        val HISTORY_RETENTION_DAYS = intPreferencesKey("history_retention_days")

        val PARENTAL_ENABLED = booleanPreferencesKey("parental_enabled")
        val PARENTAL_PIN = stringPreferencesKey("parental_pin")
        val PARENTAL_LOCKED_GROUPS = stringSetPreferencesKey("parental_locked_groups")

        val NAME_CLEANER_ENABLED = booleanPreferencesKey("name_cleaner_enabled")
        val NAME_CLEANER_PREFIXES = stringPreferencesKey("name_cleaner_prefixes")
        val NAME_CLEANER_SUFFIXES = stringPreferencesKey("name_cleaner_suffixes")

        val CUSTOM_GROUPS_JSON = stringPreferencesKey("custom_groups_json")
        val HIDDEN_GROUPS = stringSetPreferencesKey("hidden_groups")
        val GROUP_ORDER_CSV = stringPreferencesKey("group_order_csv")
        val CHANNEL_ORDER_CSV = stringPreferencesKey("channel_order_csv")
        val HISTORY_JSON = stringPreferencesKey("history_json")

        val FAVORITE_CHANNELS = stringSetPreferencesKey("favorite_channels")
        val WATCHLIST_IDS = stringSetPreferencesKey("watchlist_ids")
        val WATCHED_EPISODES = stringSetPreferencesKey("watched_episodes")
        val LAST_CHANNEL_ID = stringPreferencesKey("last_channel_id")
        val RECENT_CHANNELS_CSV = stringPreferencesKey("recent_channels_csv")
        val RECENT_VOD_CSV = stringPreferencesKey("recent_vod_csv")
        val VOD_PROGRESS_JSON = stringPreferencesKey("vod_progress_json")
        val REMOTE_PREFIX = "remote_"
    }

    val playlistConfigFlow: Flow<PlaylistConfig> = context.tiviDataStore.data.map { prefs ->
        val type = runCatching {
            PlaylistType.valueOf(prefs[Keys.PLAYLIST_TYPE] ?: PlaylistType.DEMO.name)
        }.getOrDefault(PlaylistType.DEMO)
        PlaylistConfig(
            type = type,
            name = prefs[Keys.PLAYLIST_NAME] ?: "TiVi Demo",
            m3uUrl = prefs[Keys.M3U_URL].orEmpty(),
            epgUrl = prefs[Keys.EPG_URL].orEmpty(),
            xtreamHost = prefs[Keys.XTREAM_HOST].orEmpty(),
            xtreamUsername = prefs[Keys.XTREAM_USER].orEmpty(),
            xtreamPassword = prefs[Keys.XTREAM_PASS].orEmpty(),
            xtreamFormat = prefs[Keys.XTREAM_FORMAT] ?: "m3u8",
            autoSyncOnStart = prefs[Keys.AUTO_SYNC] ?: true,
            loadEpg = prefs[Keys.LOAD_EPG] ?: true,
            lastSyncedMillis = prefs[Keys.LAST_SYNCED_MS] ?: 0L
        )
    }

    val designConfigFlow: Flow<DesignConfig> = context.tiviDataStore.data.map { prefs ->
        val epgDesign = runCatching {
            EpgDesignMode.valueOf(prefs[Keys.EPG_DESIGN] ?: EpgDesignMode.EPG_GROUPS.name)
        }.getOrDefault(EpgDesignMode.EPG_GROUPS)
        val playerOverlay = runCatching {
            PlayerOverlayDesign.valueOf(prefs[Keys.PLAYER_OVERLAY] ?: PlayerOverlayDesign.TIVIMATE_SPLIT.name)
        }.getOrDefault(PlayerOverlayDesign.TIVIMATE_SPLIT)
        val colorTheme = runCatching {
            AppColorTheme.valueOf(prefs[Keys.COLOR_THEME] ?: AppColorTheme.STREAMQUART_GOLD.name)
        }.getOrDefault(AppColorTheme.STREAMQUART_GOLD)
        DesignConfig(
            epgDesign = epgDesign,
            playerOverlay = playerOverlay,
            colorTheme = colorTheme,
            livePreviewInEpg = prefs[Keys.LIVE_PREVIEW_EPG] ?: true,
            autoStartLastChannel = prefs[Keys.AUTO_START_LAST_CH] ?: false,
            autoPlayNextEpisode = prefs[Keys.AUTO_PLAY_NEXT_EP] ?: true,
            hideFavoritesGroup = prefs[Keys.HIDE_FAV_GROUP] ?: false,
            hideAllChannelsGroup = prefs[Keys.HIDE_ALL_GROUP] ?: false,
            recentChannelsLimit = prefs[Keys.RECENT_CH_LIMIT] ?: 10,
            historyMinWatchSeconds = prefs[Keys.HISTORY_MIN_SEC] ?: 10,
            historyRetentionDays = prefs[Keys.HISTORY_RETENTION_DAYS] ?: 7
        )
    }

    val parentalControlFlow: Flow<ParentalControlConfig> = context.tiviDataStore.data.map { prefs ->
        ParentalControlConfig(
            enabled = prefs[Keys.PARENTAL_ENABLED] ?: false,
            pin = prefs[Keys.PARENTAL_PIN]?.takeIf { it.isNotBlank() } ?: "0000",
            lockedGroups = prefs[Keys.PARENTAL_LOCKED_GROUPS] ?: emptySet()
        )
    }

    val nameCleanerFlow: Flow<ChannelNameCleanerConfig> = context.tiviDataStore.data.map { prefs ->
        ChannelNameCleanerConfig(
            enabled = prefs[Keys.NAME_CLEANER_ENABLED] ?: false,
            prefixesToRemove = prefs[Keys.NAME_CLEANER_PREFIXES].orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() },
            suffixesToRemove = prefs[Keys.NAME_CLEANER_SUFFIXES].orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }
        )
    }

    val customGroupsFlow: Flow<List<CustomGroup>> = context.tiviDataStore.data.map { prefs ->
        parseCustomGroupsJson(prefs[Keys.CUSTOM_GROUPS_JSON].orEmpty())
    }

    val hiddenGroupsFlow: Flow<Set<String>> = context.tiviDataStore.data.map { prefs ->
        prefs[Keys.HIDDEN_GROUPS] ?: emptySet()
    }

    val groupOrderFlow: Flow<List<String>> = context.tiviDataStore.data.map { prefs ->
        prefs[Keys.GROUP_ORDER_CSV].orEmpty().split("||").filter { it.isNotBlank() }
    }

    val channelOrderFlow: Flow<List<String>> = context.tiviDataStore.data.map { prefs ->
        prefs[Keys.CHANNEL_ORDER_CSV].orEmpty().split(',').filter { it.isNotBlank() }
    }

    val historyFlow: Flow<List<HistoryEntry>> = context.tiviDataStore.data.map { prefs ->
        parseHistoryJson(prefs[Keys.HISTORY_JSON].orEmpty())
    }

    val favoritesFlow: Flow<Set<String>> = context.tiviDataStore.data.map { prefs ->
        prefs[Keys.FAVORITE_CHANNELS] ?: emptySet()
    }

    val watchlistFlow: Flow<Set<String>> = context.tiviDataStore.data.map { prefs ->
        prefs[Keys.WATCHLIST_IDS] ?: emptySet()
    }

    val watchedEpisodesFlow: Flow<Set<String>> = context.tiviDataStore.data.map { prefs ->
        prefs[Keys.WATCHED_EPISODES] ?: emptySet()
    }

    val lastChannelIdFlow: Flow<String> = context.tiviDataStore.data.map { prefs ->
        prefs[Keys.LAST_CHANNEL_ID].orEmpty()
    }

    val recentChannelIdsFlow: Flow<List<String>> = context.tiviDataStore.data.map { prefs ->
        prefs[Keys.RECENT_CHANNELS_CSV].orEmpty().split(',').filter { it.isNotBlank() }
    }

    val recentVodIdsFlow: Flow<List<String>> = context.tiviDataStore.data.map { prefs ->
        prefs[Keys.RECENT_VOD_CSV].orEmpty().split(',').filter { it.isNotBlank() }
    }

    val vodProgressFlow: Flow<Map<String, Float>> = context.tiviDataStore.data.map { prefs ->
        parseProgressJson(prefs[Keys.VOD_PROGRESS_JSON].orEmpty())
    }

    val remoteMappingsFlow: Flow<Map<RemoteContext, Map<RemoteButton, RemoteAction>>> =
        context.tiviDataStore.data.map { prefs ->
            RemoteContext.entries.associateWith { ctx ->
                val defaults = DefaultRemoteMappings.defaultsFor(ctx)
                RemoteButton.entries.associateWith { btn ->
                    val key = stringPreferencesKey("${Keys.REMOTE_PREFIX}${ctx.name}_${btn.name}")
                    val raw = prefs[key]
                    runCatching { RemoteAction.valueOf(raw!!) }.getOrElse { defaults[btn] ?: RemoteAction.NONE }
                }
            }
        }

    suspend fun savePlaylistConfig(config: PlaylistConfig) {
        context.tiviDataStore.edit { prefs ->
            prefs[Keys.PLAYLIST_TYPE] = config.type.name
            prefs[Keys.PLAYLIST_NAME] = config.name
            prefs[Keys.M3U_URL] = config.m3uUrl
            prefs[Keys.EPG_URL] = config.epgUrl
            prefs[Keys.XTREAM_HOST] = config.xtreamHost
            prefs[Keys.XTREAM_USER] = config.xtreamUsername
            prefs[Keys.XTREAM_PASS] = config.xtreamPassword
            prefs[Keys.XTREAM_FORMAT] = config.xtreamFormat
            prefs[Keys.AUTO_SYNC] = config.autoSyncOnStart
            prefs[Keys.LOAD_EPG] = config.loadEpg
            prefs[Keys.LAST_SYNCED_MS] = config.lastSyncedMillis
        }
    }

    suspend fun saveDesignConfig(config: DesignConfig) {
        context.tiviDataStore.edit { prefs ->
            prefs[Keys.EPG_DESIGN] = config.epgDesign.name
            prefs[Keys.PLAYER_OVERLAY] = config.playerOverlay.name
            prefs[Keys.COLOR_THEME] = config.colorTheme.name
            prefs[Keys.LIVE_PREVIEW_EPG] = config.livePreviewInEpg
            prefs[Keys.AUTO_START_LAST_CH] = config.autoStartLastChannel
            prefs[Keys.AUTO_PLAY_NEXT_EP] = config.autoPlayNextEpisode
            prefs[Keys.HIDE_FAV_GROUP] = config.hideFavoritesGroup
            prefs[Keys.HIDE_ALL_GROUP] = config.hideAllChannelsGroup
            prefs[Keys.RECENT_CH_LIMIT] = config.recentChannelsLimit
            prefs[Keys.HISTORY_MIN_SEC] = config.historyMinWatchSeconds
            prefs[Keys.HISTORY_RETENTION_DAYS] = config.historyRetentionDays
        }
    }

    suspend fun saveParentalControl(config: ParentalControlConfig) {
        context.tiviDataStore.edit { prefs ->
            prefs[Keys.PARENTAL_ENABLED] = config.enabled
            prefs[Keys.PARENTAL_PIN] = config.pin
            prefs[Keys.PARENTAL_LOCKED_GROUPS] = config.lockedGroups
        }
    }

    suspend fun saveNameCleaner(config: ChannelNameCleanerConfig) {
        context.tiviDataStore.edit { prefs ->
            prefs[Keys.NAME_CLEANER_ENABLED] = config.enabled
            prefs[Keys.NAME_CLEANER_PREFIXES] = config.prefixesToRemove.joinToString(", ")
            prefs[Keys.NAME_CLEANER_SUFFIXES] = config.suffixesToRemove.joinToString(", ")
        }
    }

    suspend fun saveCustomGroups(groups: List<CustomGroup>) {
        val arr = JSONArray()
        groups.forEach { g ->
            arr.put(JSONObject().apply {
                put("id", g.id)
                put("name", g.name)
                put("scope", g.playlistScope)
                put("channelIds", JSONArray(g.channelIds))
            })
        }
        context.tiviDataStore.edit { it[Keys.CUSTOM_GROUPS_JSON] = arr.toString() }
    }

    suspend fun saveHiddenGroups(hidden: Set<String>) {
        context.tiviDataStore.edit { it[Keys.HIDDEN_GROUPS] = hidden }
    }

    suspend fun saveGroupOrder(order: List<String>) {
        context.tiviDataStore.edit { it[Keys.GROUP_ORDER_CSV] = order.joinToString("||") }
    }

    suspend fun saveChannelOrder(order: List<String>) {
        context.tiviDataStore.edit { it[Keys.CHANNEL_ORDER_CSV] = order.joinToString(",") }
    }

    suspend fun saveHistory(entries: List<HistoryEntry>) {
        val arr = JSONArray()
        entries.take(200).forEach { e ->
            arr.put(JSONObject().apply {
                put("channelId", e.channelId)
                put("channelName", e.channelName)
                put("channelNumber", e.channelNumber)
                put("channelLogoUrl", e.channelLogoUrl)
                put("programTitle", e.programTitle)
                put("watchedAtMillis", e.watchedAtMillis)
                put("watchDurationSeconds", e.watchDurationSeconds)
                put("hasCatchUp", e.hasCatchUp)
            })
        }
        context.tiviDataStore.edit { it[Keys.HISTORY_JSON] = arr.toString() }
    }

    suspend fun setFavorites(ids: Set<String>) {
        context.tiviDataStore.edit { it[Keys.FAVORITE_CHANNELS] = ids }
    }

    suspend fun setWatchlist(ids: Set<String>) {
        context.tiviDataStore.edit { it[Keys.WATCHLIST_IDS] = ids }
    }

    suspend fun recordChannelWatched(channelId: String) {
        if (channelId.isBlank()) return
        context.tiviDataStore.edit { prefs ->
            prefs[Keys.LAST_CHANNEL_ID] = channelId
            val prev = prefs[Keys.RECENT_CHANNELS_CSV].orEmpty().split(',').filter { it.isNotBlank() && it != channelId }
            prefs[Keys.RECENT_CHANNELS_CSV] = (listOf(channelId) + prev).take(16).joinToString(",")
        }
    }

    suspend fun recordVodWatched(vodId: String) {
        if (vodId.isBlank()) return
        context.tiviDataStore.edit { prefs ->
            val prev = prefs[Keys.RECENT_VOD_CSV].orEmpty().split(',').filter { it.isNotBlank() && it != vodId }
            prefs[Keys.RECENT_VOD_CSV] = (listOf(vodId) + prev).take(24).joinToString(",")
        }
    }

    suspend fun saveVodProgress(itemId: String, progress: Float) {
        if (itemId.isBlank()) return
        val clamped = progress.coerceIn(0f, 1f)
        context.tiviDataStore.edit { prefs ->
            val map = parseProgressJson(prefs[Keys.VOD_PROGRESS_JSON].orEmpty()).toMutableMap()
            map[itemId] = clamped
            val obj = JSONObject()
            map.entries.take(500).forEach { (k, v) -> obj.put(k, v.toDouble()) }
            prefs[Keys.VOD_PROGRESS_JSON] = obj.toString()
        }
    }

    suspend fun setWatchedEpisodes(ids: Set<String>) {
        context.tiviDataStore.edit { it[Keys.WATCHED_EPISODES] = ids }
    }

    suspend fun clearWatchHistory() {
        context.tiviDataStore.edit { prefs ->
            prefs.remove(Keys.RECENT_CHANNELS_CSV)
            prefs.remove(Keys.RECENT_VOD_CSV)
            prefs.remove(Keys.VOD_PROGRESS_JSON)
            prefs.remove(Keys.WATCHED_EPISODES)
        }
    }

    suspend fun saveRemoteBinding(ctx: RemoteContext, button: RemoteButton, action: RemoteAction) {
        val key = stringPreferencesKey("${Keys.REMOTE_PREFIX}${ctx.name}_${button.name}")
        context.tiviDataStore.edit { it[key] = action.name }
    }

    suspend fun resetRemoteContext(ctx: RemoteContext) {
        context.tiviDataStore.edit { prefs ->
            RemoteButton.entries.forEach { btn ->
                prefs.remove(stringPreferencesKey("${Keys.REMOTE_PREFIX}${ctx.name}_${btn.name}"))
            }
        }
    }

    suspend fun exportBackupJson(): String {
        val pl = playlistConfigFlow.first()
        val ds = designConfigFlow.first()
        val favs = favoritesFlow.first()
        val wl = watchlistFlow.first()
        val watched = watchedEpisodesFlow.first()
        val prog = vodProgressFlow.first()
        val lastCh = lastChannelIdFlow.first()

        val root = JSONObject()
        root.put("app", "TiVi")
        root.put("version", "1.7.0")
        root.put("platform", "android-tv")
        root.put("exportedAt", System.currentTimeMillis())

        val playlistObj = JSONObject().apply {
            put("type", pl.type.name.lowercase())
            put("name", pl.name)
            put("m3uUrl", pl.m3uUrl)
            put("epgUrl", pl.epgUrl)
            put("xtreamHost", pl.xtreamHost)
            put("xtreamUser", pl.xtreamUsername)
            put("xtreamPass", pl.xtreamPassword)
            put("xtreamFormat", pl.xtreamFormat)
            put("autoSyncOnStart", pl.autoSyncOnStart)
            put("loadEpg", pl.loadEpg)
        }
        val designObj = JSONObject().apply {
            put("epgDesign", ds.epgDesign.name)
            put("playerOverlay", ds.playerOverlay.name)
            put("colorTheme", ds.colorTheme.name)
            put("livePreviewInEpg", ds.livePreviewInEpg)
            put("autoStartLastChannel", ds.autoStartLastChannel)
            put("autoPlayNextEpisode", ds.autoPlayNextEpisode)
        }
        val progObj = JSONObject()
        prog.forEach { (k, v) -> progObj.put(k, v.toDouble()) }

        root.put("androidTv", JSONObject().apply {
            put("playlist", playlistObj)
            put("design", designObj)
            put("favorites", JSONArray(favs.toList()))
            put("watchlist", JSONArray(wl.toList()))
            put("watchedEpisodes", JSONArray(watched.toList()))
            put("vodProgress", progObj)
            put("lastChannelId", lastCh)
        })

        // Also write Desktop/iOS-compatible `data` block so backups work cross-platform
        root.put("data", JSONObject().apply {
            put("tivi_playlist", playlistObj.toString())
            put("tivi_favs", JSONArray(favs.toList()).toString())
            put("tivi_watchlist", JSONArray(wl.toList()).toString())
            put("tivi_last_channel", lastCh)
        })
        return root.toString(2)
    }

    suspend fun importBackupJson(rawJson: String): Boolean {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return false
        val tv = root.optJSONObject("androidTv")
        val webData = root.optJSONObject("data")

        if (tv == null && webData == null) return false

        context.tiviDataStore.edit { prefs ->
            val plObj = tv?.optJSONObject("playlist")
                ?: webData?.optString("tivi_playlist")?.takeIf { it.isNotBlank() }?.let { runCatching { JSONObject(it) }.getOrNull() }
            if (plObj != null) {
                val typeRaw = plObj.optString("type", "demo").uppercase()
                val pType = runCatching { PlaylistType.valueOf(typeRaw) }.getOrDefault(PlaylistType.DEMO)
                prefs[Keys.PLAYLIST_TYPE] = pType.name
                prefs[Keys.PLAYLIST_NAME] = plObj.optString("name", "TiVi Playlist")
                prefs[Keys.M3U_URL] = plObj.optString("m3uUrl", "")
                prefs[Keys.EPG_URL] = plObj.optString("epgUrl", "")
                prefs[Keys.XTREAM_HOST] = plObj.optString("xtreamHost", "")
                prefs[Keys.XTREAM_USER] = plObj.optString("xtreamUser", plObj.optString("xtreamUsername", ""))
                prefs[Keys.XTREAM_PASS] = plObj.optString("xtreamPass", plObj.optString("xtreamPassword", ""))
                prefs[Keys.XTREAM_FORMAT] = plObj.optString("xtreamFormat", "m3u8")
                prefs[Keys.AUTO_SYNC] = plObj.optBoolean("autoSyncOnStart", true)
                prefs[Keys.LOAD_EPG] = plObj.optBoolean("loadEpg", true)
            }

            tv?.optJSONObject("design")?.let { ds ->
                runCatching { EpgDesignMode.valueOf(ds.optString("epgDesign")) }.getOrNull()?.let { prefs[Keys.EPG_DESIGN] = it.name }
                runCatching { PlayerOverlayDesign.valueOf(ds.optString("playerOverlay")) }.getOrNull()?.let { prefs[Keys.PLAYER_OVERLAY] = it.name }
                runCatching { AppColorTheme.valueOf(ds.optString("colorTheme")) }.getOrNull()?.let { prefs[Keys.COLOR_THEME] = it.name }
                prefs[Keys.LIVE_PREVIEW_EPG] = ds.optBoolean("livePreviewInEpg", true)
                prefs[Keys.AUTO_START_LAST_CH] = ds.optBoolean("autoStartLastChannel", false)
                prefs[Keys.AUTO_PLAY_NEXT_EP] = ds.optBoolean("autoPlayNextEpisode", true)
            }

            val favArr = tv?.optJSONArray("favorites")
                ?: webData?.optString("tivi_favs")?.takeIf { it.isNotBlank() }?.let { runCatching { JSONArray(it) }.getOrNull() }
            if (favArr != null) {
                prefs[Keys.FAVORITE_CHANNELS] = jsonArrayToSet(favArr)
            }

            val wlArr = tv?.optJSONArray("watchlist")
                ?: webData?.optString("tivi_watchlist")?.takeIf { it.isNotBlank() }?.let { runCatching { JSONArray(it) }.getOrNull() }
            if (wlArr != null) {
                prefs[Keys.WATCHLIST_IDS] = jsonArrayToSet(wlArr)
            }

            tv?.optJSONArray("watchedEpisodes")?.let {
                prefs[Keys.WATCHED_EPISODES] = jsonArrayToSet(it)
            }
            tv?.optJSONObject("vodProgress")?.let {
                prefs[Keys.VOD_PROGRESS_JSON] = it.toString()
            }
            val lastCh = tv?.optString("lastChannelId").orEmpty().ifBlank { webData?.optString("tivi_last_channel").orEmpty() }
            if (lastCh.isNotBlank()) prefs[Keys.LAST_CHANNEL_ID] = lastCh
        }
        return true
    }

    companion object {
        private fun parseProgressJson(raw: String): Map<String, Float> {
            if (raw.isBlank()) return emptyMap()
            return runCatching {
                val obj = JSONObject(raw)
                val map = HashMap<String, Float>()
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = obj.optDouble(k, 0.0).toFloat()
                    if (v > 0f) map[k] = v.coerceIn(0f, 1f)
                }
                map
            }.getOrDefault(emptyMap())
        }

        private fun jsonArrayToSet(arr: JSONArray): Set<String> {
            val set = LinkedHashSet<String>()
            for (i in 0 until arr.length()) {
                val s = arr.optString(i)
                if (s.isNotBlank()) set.add(s)
            }
            return set
        }

        private fun parseCustomGroupsJson(raw: String): List<CustomGroup> {
            if (raw.isBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val chArr = obj.optJSONArray("channelIds") ?: JSONArray()
                        val ids = buildList {
                            for (j in 0 until chArr.length()) {
                                val cid = chArr.optString(j)
                                if (cid.isNotBlank()) add(cid)
                            }
                        }
                        add(
                            CustomGroup(
                                id = obj.optString("id"),
                                name = obj.optString("name"),
                                playlistScope = obj.optString("scope", "Alle Wiedergabelisten"),
                                channelIds = ids
                            )
                        )
                    }
                }
            }.getOrDefault(emptyList())
        }

        private fun parseHistoryJson(raw: String): List<HistoryEntry> {
            if (raw.isBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        add(
                            HistoryEntry(
                                channelId = obj.optString("channelId"),
                                channelName = obj.optString("channelName"),
                                channelNumber = obj.optInt("channelNumber", 0),
                                channelLogoUrl = obj.optString("channelLogoUrl"),
                                programTitle = obj.optString("programTitle"),
                                watchedAtMillis = obj.optLong("watchedAtMillis", 0L),
                                watchDurationSeconds = obj.optInt("watchDurationSeconds", 0),
                                hasCatchUp = obj.optBoolean("hasCatchUp", true)
                            )
                        )
                    }
                }
            }.getOrDefault(emptyList())
        }
    }
}
