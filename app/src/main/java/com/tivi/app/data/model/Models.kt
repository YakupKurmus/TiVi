package com.tivi.app.data.model

enum class AppTab(val label: String) {
    LIVE_TV("Live TV"),
    MOVIES("Filme"),
    SERIES("Serien"),
    SEARCH("Suche"),
    SETTINGS("Einstellungen")
}

enum class PlaylistType(val label: String, val subtitle: String) {
    M3U("M3U-Wiedergabeliste", "URL oder lokale Datei"),
    XTREAM("Xtream Codes-Login", "Server-Adresse, Benutzername & Passwort"),
    DEMO("Demo-Inhalte", "Sofort testen ohne eigene Playlist")
}

data class PlaylistConfig(
    val type: PlaylistType = PlaylistType.DEMO,
    val name: String = "TiVi Demo",
    val m3uUrl: String = "",
    val epgUrl: String = "",
    val xtreamHost: String = "",
    val xtreamUsername: String = "",
    val xtreamPassword: String = ""
)

data class Channel(
    val id: String,
    val number: Int,
    val name: String,
    val group: String,
    val streamUrl: String,
    val logoUrl: String = "",
    val tvgId: String = "",
    val badge: String = "HD",
    val isFavorite: Boolean = false
)

data class EpgProgram(
    val id: String,
    val channelKey: String,
    val title: String,
    val description: String = "",
    val category: String = "",
    val startTimeMillis: Long,
    val endTimeMillis: Long
) {
    fun progressAt(nowMillis: Long): Float {
        val total = (endTimeMillis - startTimeMillis).coerceAtLeast(1L)
        return ((nowMillis - startTimeMillis).toFloat() / total.toFloat()).coerceIn(0f, 1f)
    }

    fun isLiveAt(nowMillis: Long): Boolean = nowMillis in startTimeMillis..endTimeMillis
}

enum class VodType { MOVIE, SERIES }

data class VodItem(
    val id: String,
    val title: String,
    val type: VodType,
    val genre: String,
    val year: String,
    val rating: String,
    val quality: String = "4K HDR",
    val durationOrSeasons: String,
    val synopsis: String,
    val posterUrl: String = "",
    val backdropUrl: String = "",
    val streamUrl: String = "",
    val accentHex: Long = 0xFF2B2D38,
    val isInWatchlist: Boolean = false,
    val episodes: List<Episode> = emptyList()
)

data class Episode(
    val id: String,
    val season: Int,
    val number: Int,
    val title: String,
    val durationLabel: String,
    val streamUrl: String = "",
    val progress: Float = 0f
)

data class ReminderItem(
    val channel: Channel,
    val program: EpgProgram,
    val minutesUntil: Int = 2
)

enum class RemoteContext(val label: String) {
    PLAYER("Player"),
    TV_GUIDE("TV-Guide"),
    GENERAL("Allgemein")
}

enum class RemoteButton(val label: String, val badge: String) {
    OK("OK", "OK"),
    OK_LONG("OK (lang gedrückt)", "OK…"),
    UP_DOWN("Hoch / Runter", "▲▼"),
    LEFT("Links", "◀"),
    RIGHT("Rechts", "▶"),
    BACK("Zurück", "↩"),
    MENU("Menü", "≡"),
    COLOR_RED("Farbtaste Rot", "●")
}

enum class RemoteAction(val label: String) {
    OPEN_CHANNEL_LIST("Senderliste öffnen"),
    OPEN_QUICK_MENU("Schnellmenü öffnen"),
    ZAP_CHANNEL("Sender wechseln"),
    PREVIOUS_CHANNEL("Vorheriger Sender"),
    SHOW_INFO_BAR("Info-Leiste anzeigen"),
    OPEN_TV_GUIDE("TV-Guide öffnen"),
    OPEN_SETTINGS("Einstellungen öffnen"),
    TOGGLE_FAVORITE("Zu Favoriten"),
    TOGGLE_PIP("Bild-in-Bild"),
    NONE("Keine Aktion")
}

object DefaultRemoteMappings {
    fun defaultsFor(context: RemoteContext): Map<RemoteButton, RemoteAction> = when (context) {
        RemoteContext.PLAYER -> mapOf(
            RemoteButton.OK to RemoteAction.OPEN_CHANNEL_LIST,
            RemoteButton.OK_LONG to RemoteAction.OPEN_QUICK_MENU,
            RemoteButton.UP_DOWN to RemoteAction.ZAP_CHANNEL,
            RemoteButton.LEFT to RemoteAction.PREVIOUS_CHANNEL,
            RemoteButton.RIGHT to RemoteAction.SHOW_INFO_BAR,
            RemoteButton.BACK to RemoteAction.OPEN_TV_GUIDE,
            RemoteButton.MENU to RemoteAction.OPEN_SETTINGS,
            RemoteButton.COLOR_RED to RemoteAction.TOGGLE_FAVORITE
        )
        RemoteContext.TV_GUIDE -> mapOf(
            RemoteButton.OK to RemoteAction.ZAP_CHANNEL,
            RemoteButton.OK_LONG to RemoteAction.OPEN_QUICK_MENU,
            RemoteButton.UP_DOWN to RemoteAction.ZAP_CHANNEL,
            RemoteButton.LEFT to RemoteAction.OPEN_CHANNEL_LIST,
            RemoteButton.RIGHT to RemoteAction.SHOW_INFO_BAR,
            RemoteButton.BACK to RemoteAction.OPEN_SETTINGS,
            RemoteButton.MENU to RemoteAction.OPEN_SETTINGS,
            RemoteButton.COLOR_RED to RemoteAction.TOGGLE_FAVORITE
        )
        RemoteContext.GENERAL -> mapOf(
            RemoteButton.OK to RemoteAction.OPEN_CHANNEL_LIST,
            RemoteButton.OK_LONG to RemoteAction.OPEN_QUICK_MENU,
            RemoteButton.UP_DOWN to RemoteAction.ZAP_CHANNEL,
            RemoteButton.LEFT to RemoteAction.PREVIOUS_CHANNEL,
            RemoteButton.RIGHT to RemoteAction.SHOW_INFO_BAR,
            RemoteButton.BACK to RemoteAction.OPEN_TV_GUIDE,
            RemoteButton.MENU to RemoteAction.OPEN_SETTINGS,
            RemoteButton.COLOR_RED to RemoteAction.TOGGLE_PIP
        )
    }

    val availableActions: List<RemoteAction> = RemoteAction.entries
}
