package com.tivi.app.data.store

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.tivi.app.data.model.DefaultRemoteMappings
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
            xtreamPassword = prefs[Keys.XTREAM_PASS].orEmpty()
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
