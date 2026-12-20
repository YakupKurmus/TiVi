package com.tivi.app.data

import com.tivi.app.data.model.Channel
import com.tivi.app.data.model.EpgProgram
import com.tivi.app.data.model.Episode
import com.tivi.app.data.model.VodItem
import com.tivi.app.data.model.VodType

object SampleData {

    // Public legal HLS/MP4 test streams so playback works immediately out of the box
    private const val STREAM_BIG_BUCK = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8"
    private const val STREAM_SINTEL = "https://bitdash-a.akamaihd.net/content/sintel/hls/playlist.m3u8"
    private const val STREAM_TEARS = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/TearsOfSteel.mp4"
    private const val STREAM_ELEPHANT = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ElephantsDream.mp4"

    val demoChannels: List<Channel> = listOf(
        Channel("ard", 1, "ARD HD", "Deutschland", STREAM_BIG_BUCK, tvgId = "ard", badge = "HD", isFavorite = true),
        Channel("zdf", 2, "ZDF HD", "Deutschland", STREAM_SINTEL, tvgId = "zdf", badge = "HD", isFavorite = true),
        Channel("rtl", 3, "RTL HD", "Deutschland", STREAM_BIG_BUCK, tvgId = "rtl", badge = "HD"),
        Channel("pro7", 4, "ProSieben HD", "Deutschland", STREAM_SINTEL, tvgId = "pro7", badge = "HD"),
        Channel("sat1", 5, "Sat.1 HD", "Deutschland", STREAM_TEARS, tvgId = "sat1", badge = "HD"),
        Channel("vox", 6, "VOX HD", "Deutschland", STREAM_ELEPHANT, tvgId = "vox", badge = "HD"),
        Channel("sport1", 7, "Sport Live 4K", "Sport", STREAM_BIG_BUCK, tvgId = "sport1", badge = "4K", isFavorite = true),
        Channel("arena", 8, "Arena HD", "Sport", STREAM_SINTEL, tvgId = "arena", badge = "HD"),
        Channel("kino1", 9, "Kino Premiere", "Kino", STREAM_TEARS, tvgId = "kino1", badge = "4K"),
        Channel("kino2", 10, "Kino Classic", "Kino", STREAM_ELEPHANT, tvgId = "kino2", badge = "HD"),
        Channel("doku1", 11, "Welt Doku HD", "Doku", STREAM_SINTEL, tvgId = "doku1", badge = "HD"),
        Channel("kids1", 12, "Junior TV", "Kinder", STREAM_BIG_BUCK, tvgId = "kids1", badge = "HD")
    )

    fun demoEpg(nowMillis: Long = System.currentTimeMillis()): List<EpgProgram> {
        val hour = 3_600_000L
        val slotStart = (nowMillis / (30 * 60_000L)) * (30 * 60_000L) - 15 * 60_000L

        val titlesByKey = mapOf(
            "ard" to listOf("Sportschau Live", "Tagesthemen", "Weltspiegel"),
            "zdf" to listOf("Der Bergdoktor", "heute journal", "Aspekte"),
            "rtl" to listOf("Wer wird Millionär?", "RTL Direkt", "Stern TV"),
            "pro7" to listOf("The Voice of Germany", "Galileo Spezial", "Spätnachrichten"),
            "sat1" to listOf("Navy CIS", "Navy CIS: L.A.", "akte."),
            "vox" to listOf("Das perfekte Dinner", "Goodbye Deutschland", "Prominent!"),
            "sport1" to listOf("Fußball Live: Topspiel", "Analyse & Highlights", "Sport News"),
            "arena" to listOf("Champions Magazin", "Motorsport kompakt", "Tennis Masters"),
            "kino1" to listOf("Der Horizont", "Die Schatten", "Nachtflug"),
            "kino2" to listOf("Verlorene Zeit", "Fluchtpunkt", "Das Echo"),
            "doku1" to listOf("Geheimnisse der Tiefsee", "Unser Planet", "Weltraum 4K"),
            "kids1" to listOf("Abenteuerwald", "Kleine Entdecker", "Gute Nacht Geschichten")
        )

        val programs = mutableListOf<EpgProgram>()
        var idx = 0
        for ((key, titles) in titlesByKey) {
            var cursor = slotStart - 15 * 60_000L
            for ((i, title) in titles.withIndex()) {
                val dur = when {
                    i == 0 -> (90 * 60_000L)
                    i == 1 -> (60 * 60_000L)
                    else -> hour
                }
                programs.add(
                    EpgProgram(
                        id = "demo_epg_${idx++}",
                        channelKey = key,
                        title = title,
                        description = "Live-Übertragung auf ${key.uppercase()}. Optimiert für Apple TV Look & D-Pad Steuerung in TiVi.",
                        category = if (key.startsWith("sport") || key == "ard") "Sport" else "Unterhaltung",
                        startTimeMillis = cursor,
                        endTimeMillis = cursor + dur
                    )
                )
                cursor += dur
            }
        }
        return programs
    }

    val demoVod: List<VodItem> = listOf(
        VodItem(
            id = "m1",
            title = "Der Horizont",
            type = VodType.MOVIE,
            genre = "Sci-Fi",
            year = "2025",
            rating = "8.4",
            quality = "4K HDR",
            durationOrSeasons = "128 Min.",
            synopsis = "Eine Crew bricht an den Rand des bekannten Sonnensystems auf und entdeckt ein Signal, das alles verändert.",
            streamUrl = STREAM_SINTEL,
            accentHex = 0xFF233042
        ),
        VodItem(
            id = "m2",
            title = "Die Schatten",
            type = VodType.MOVIE,
            genre = "Thriller",
            year = "2024",
            rating = "8.5",
            quality = "4K UHD",
            durationOrSeasons = "124 Min.",
            synopsis = "In einer verregneten Großstadt deckt ein Ermittler ein Netzwerk aus falschen Identitäten auf.",
            streamUrl = STREAM_TEARS,
            accentHex = 0xFF3A342B,
            isInWatchlist = true
        ),
        VodItem(
            id = "m3",
            title = "Zeitreise",
            type = VodType.MOVIE,
            genre = "Sci-Fi",
            year = "2024",
            rating = "7.5",
            quality = "4K",
            durationOrSeasons = "112 Min.",
            synopsis = "Ein Physiker konstruiert eine Brücke zwischen Jahrzehnten – und zahlt dafür einen hohen Preis.",
            streamUrl = STREAM_BIG_BUCK,
            accentHex = 0xFF1F2B3D
        ),
        VodItem(
            id = "m4",
            title = "Gegenwind",
            type = VodType.MOVIE,
            genre = "Action",
            year = "2025",
            rating = "7.9",
            quality = "HD",
            durationOrSeasons = "108 Min.",
            synopsis = "Ein ehemaliger Pilot wird unerwartet in eine spektakuläre Rettungsmission über den Alpen verwickelt.",
            streamUrl = STREAM_ELEPHANT,
            accentHex = 0xFF2C343A
        ),
        VodItem(
            id = "m5",
            title = "Das Echo",
            type = VodType.MOVIE,
            genre = "Drama",
            year = "2024",
            rating = "8.1",
            quality = "4K",
            durationOrSeasons = "118 Min.",
            synopsis = "Zwei Menschen begegnen sich nach zehn Jahren erneut und stellen fest, dass nichts wirklich vergessen ist.",
            streamUrl = STREAM_SINTEL,
            accentHex = 0xFF3B2F27
        ),
        VodItem(
            id = "m6",
            title = "Nachtflug",
            type = VodType.MOVIE,
            genre = "Thriller",
            year = "2025",
            rating = "8.4",
            quality = "4K HDR",
            durationOrSeasons = "105 Min.",
            synopsis = "Auf einem Transatlantikflug verschwindet ein entscheidender Hinweis – niemand an Bord kann niemandem trauen.",
            streamUrl = STREAM_TEARS,
            accentHex = 0xFF232838
        ),
        VodItem(
            id = "s1",
            title = "Nachtschicht Europa",
            type = VodType.SERIES,
            genre = "Thriller",
            year = "2025",
            rating = "8.7",
            quality = "4K HDR",
            durationOrSeasons = "2 Staffeln",
            synopsis = "Ein flächendeckender Blackout stürzt den Kontinent ins Chaos. Eine Spezialeinheit jagt im Dunkeln eine unsichtbare Bedrohung.",
            accentHex = 0xFF232E3C,
            isInWatchlist = true,
            episodes = listOf(
                Episode("s1e1", 1, 1, "Der Ausfall", "48 Min.", STREAM_BIG_BUCK, 1f),
                Episode("s1e2", 1, 2, "Signale", "51 Min.", STREAM_SINTEL, 1f),
                Episode("s1e3", 1, 3, "Grenzgebiet", "46 Min.", STREAM_TEARS, 0.45f),
                Episode("s1e4", 1, 4, "Schattennetz", "49 Min.", STREAM_ELEPHANT, 0f)
            )
        ),
        VodItem(
            id = "s2",
            title = "Nordlichter",
            type = VodType.SERIES,
            genre = "Drama",
            year = "2024",
            rating = "8.3",
            quality = "4K",
            durationOrSeasons = "1 Staffel",
            synopsis = "Eine Küstenstadt in Norwegen steht vor einem Rätsel, als das Polarlicht wochenlang nicht verschwindet.",
            accentHex = 0xFF1D3338,
            episodes = listOf(
                Episode("s2e1", 1, 1, "Himmel aus Glas", "44 Min.", STREAM_SINTEL, 0.6f),
                Episode("s2e2", 1, 2, "Eisgrenze", "47 Min.", STREAM_BIG_BUCK, 0f),
                Episode("s2e3", 1, 3, "Rückkehr", "45 Min.", STREAM_TEARS, 0f)
            )
        ),
        VodItem(
            id = "s3",
            title = "Unser Planet 4K",
            type = VodType.SERIES,
            genre = "Doku",
            year = "2025",
            rating = "9.1",
            quality = "4K HDR",
            durationOrSeasons = "1 Staffel",
            synopsis = "Atemberaubende Naturaufnahmen aus den entlegensten Regionen der Erde in höchster Bildqualität.",
            accentHex = 0xFF21362E,
            episodes = listOf(
                Episode("s3e1", 1, 1, "Tiefsee", "52 Min.", STREAM_BIG_BUCK, 0.25f),
                Episode("s3e2", 1, 2, "Hochgebirge", "50 Min.", STREAM_SINTEL, 0f)
            )
        )
    )
}
