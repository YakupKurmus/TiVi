package com.tivi.app.data.model

enum class AppTab(val label: String) {
    HOME("Start"),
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
    val xtreamPassword: String = "",
    val xtreamFormat: String = "m3u8",
    val autoSyncOnStart: Boolean = true,
    val loadEpg: Boolean = true,
    val lastSyncedMillis: Long = 0L
)

enum class EpgDesignMode(val label: String, val subtitle: String) {
    PLAYLIST_EPG(
        "Playlist mit EPG",
        "Live-Vorschau + voller horizontaler EPG-Zeitplan"
    ),
    EPG_GROUPS(
        "Playlist mit EPG & Gruppen",
        "Kompakte Icon-Leiste, Gruppenliste + EPG-Zeitplan"
    ),
    EPG_GROUPS_SETTINGS(
        "EPG, Gruppen & Einstellungen",
        "Volles Seitenmenü (TV, Filme, Serien, Einstellungen), Gruppen + EPG"
    ),
    APPLE_GLASS(
        "Apple TV Milchglas (Klassisch)",
        "Schwebende Top-Navigationsleiste im tvOS-Design"
    )
}

enum class PlayerOverlayDesign(val label: String, val subtitle: String) {
    TIVIMATE_SPLIT(
        "TiviMate Overlay (1× ◀ Ohne EPG, 2× ◀ Gruppen)",
        "OK: Senderliste • 1× Links: Ohne EPG • 2× Links: Gruppen • Rechts: Info"
    ),
    APPLE_GLASS_COMPACT(
        "Apple TV Glass (Kompakt)",
        "Abgerundetes Milchglas-Panel mit kompakter Gruppenleiste"
    )
}

enum class AppColorTheme(val label: String, val subtitle: String) {
    TIVIMATE_MIDNIGHT(
        "TiviMate Midnight Blue",
        "Dunkles Schieferblau mit Eisblau-Fokus & blauen Akzenten"
    ),
    APPLE_OBSIDIAN(
        "Apple TV Obsidian Glass",
        "Tiefdunkles Milchglas mit klarem weißem Fokus"
    ),
    OLED_PURE(
        "OLED Tiefschwarz",
        "Reines Schwarz für maximalen Kontrast auf OLED-TVs"
    ),
    NORDIC_SLATE(
        "Nordic Slate",
        "Kühles Graphit mit hellblauem Cyan-Fokus"
    ),
    CINEMA_GOLD(
        "Cinema Gold",
        "Warmes Anthrazit mit warmem Gold-Akzent"
    )
}

data class DesignConfig(
    val epgDesign: EpgDesignMode = EpgDesignMode.EPG_GROUPS,
    val playerOverlay: PlayerOverlayDesign = PlayerOverlayDesign.TIVIMATE_SPLIT,
    val colorTheme: AppColorTheme = AppColorTheme.TIVIMATE_MIDNIGHT,
    val livePreviewInEpg: Boolean = true,
    val autoStartLastChannel: Boolean = false,
    val autoPlayNextEpisode: Boolean = true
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

    fun remainingMinutesAt(nowMillis: Long): Int =
        ((endTimeMillis - nowMillis) / 60_000L).coerceAtLeast(0L).toInt()
}

enum class VodType { MOVIE, SERIES }

enum class VodSortOrder(val label: String) {
    DEFAULT("Standard"),
    TITLE("Titel A–Z"),
    YEAR("Jahr"),
    RECENT("Neu"),
    RATING("Bewertung")
}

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
    val progress: Float = 0f,
    val episodes: List<Episode> = emptyList()
)

data class Episode(
    val id: String,
    val season: Int,
    val number: Int,
    val title: String,
    val durationLabel: String,
    val streamUrl: String = "",
    val progress: Float = 0f,
    val isWatched: Boolean = false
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
            RemoteButton.LEFT to RemoteAction.OPEN_CHANNEL_LIST,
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
            RemoteButton.LEFT to RemoteAction.OPEN_CHANNEL_LIST,
            RemoteButton.RIGHT to RemoteAction.SHOW_INFO_BAR,
            RemoteButton.BACK to RemoteAction.OPEN_TV_GUIDE,
            RemoteButton.MENU to RemoteAction.OPEN_SETTINGS,
            RemoteButton.COLOR_RED to RemoteAction.TOGGLE_PIP
        )
    }

    val availableActions: List<RemoteAction> = RemoteAction.entries
}
