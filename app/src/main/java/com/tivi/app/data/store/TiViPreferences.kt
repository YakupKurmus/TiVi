package com.tivi.app.data.store

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.tivi.app.data.model.AppColorTheme
import com.tivi.app.data.model.DefaultRemoteMappings
import com.tivi.app.data.model.DesignConfig
import com.tivi.app.data.model.EpgDesignMode
import com.tivi.app.data.model.PlayerOverlayDesign
import com.tivi.app.data.model.PlaylistConfig
import com.tivi.app.data.model.PlaylistType
import com.tivi.app.data.model.RemoteAction
import com.tivi.app.data.model.RemoteButton
import com.tivi.app.data.model.RemoteContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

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

        val FAVORITE_CHANNELS = stringSetPreferencesKey("favorite_channels")
        val WATCHLIST_IDS = stringSetPreferencesKey("watchlist_ids")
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
            AppColorTheme.valueOf(prefs[Keys.COLOR_THEME] ?: AppColorTheme.TIVIMATE_MIDNIGHT.name)
        }.getOrDefault(AppColorTheme.TIVIMATE_MIDNIGHT)
        DesignConfig(
            epgDesign = epgDesign,
            playerOverlay = playerOverlay,
            colorTheme = colorTheme,
            livePreviewInEpg = prefs[Keys.LIVE_PREVIEW_EPG] ?: true
        )
    }

    val favoritesFlow: Flow<Set<String>> = context.tiviDataStore.data.map { prefs ->
        prefs[Keys.FAVORITE_CHANNELS] ?: emptySet()
    }

    val watchlistFlow: Flow<Set<String>> = context.tiviDataStore.data.map { prefs ->
        prefs[Keys.WATCHLIST_IDS] ?: emptySet()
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
        }
    }

    suspend fun setFavorites(ids: Set<String>) {
        context.tiviDataStore.edit { it[Keys.FAVORITE_CHANNELS] = ids }
    }

    suspend fun setWatchlist(ids: Set<String>) {
        context.tiviDataStore.edit { it[Keys.WATCHLIST_IDS] = ids }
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
}
