package com.tivi.app.data.store

import android.content.Context
import com.tivi.app.data.model.Channel
import com.tivi.app.data.model.EpgProgram
import com.tivi.app.data.model.Episode
import com.tivi.app.data.model.PlaylistConfig
import com.tivi.app.data.model.PlaylistType
import com.tivi.app.data.model.VodItem
import com.tivi.app.data.model.VodType
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

data class CachedPlaylistData(
    val cacheKey: String,
    val savedAtMillis: Long,
    val channels: List<Channel>,
    val vodItems: List<VodItem>,
    val epgPrograms: List<EpgProgram>
)

/**
 * Lokaler GZIP-komprimierter Playlist-Cache im App-Speicher.
 * Speichert Sender, Filme/Serien und EPG-Daten dauerhaft auf dem Gerät,
 * sodass die App beim Start sofort einsatzbereit ist ohne neu herunterzuladen.
 */
class PlaylistCacheStore(private val context: Context) {

    private val cacheFile: File
        get() = File(context.filesDir, "tivi_playlist_cache.json.gz")

    fun cacheKeyFor(config: PlaylistConfig): String = when (config.type) {
        PlaylistType.DEMO -> "DEMO"
        PlaylistType.M3U -> "M3U|${config.m3uUrl.trim()}|${config.epgUrl.trim()}"
        PlaylistType.XTREAM -> "XTREAM|${config.xtreamHost.trim()}|${config.xtreamUsername.trim()}"
    }

    fun save(
        config: PlaylistConfig,
        channels: List<Channel>,
        vodItems: List<VodItem>,
        epgPrograms: List<EpgProgram>
    ) {
        if (config.type == PlaylistType.DEMO) return
        runCatching {
            val root = JSONObject()
            root.put("cacheKey", cacheKeyFor(config))
            root.put("savedAtMillis", System.currentTimeMillis())

            val chArr = JSONArray()
            for (c in channels) {
                chArr.put(JSONObject().apply {
                    put("id", c.id)
                    put("number", c.number)
                    put("name", c.name)
                    put("group", c.group)
                    put("streamUrl", c.streamUrl)
                    put("logoUrl", c.logoUrl)
                    put("tvgId", c.tvgId)
                    put("badge", c.badge)
                    put("hasCatchUp", c.hasCatchUp)
                })
            }
            root.put("channels", chArr)

            val vodArr = JSONArray()
            for (v in vodItems) {
                vodArr.put(JSONObject().apply {
                    put("id", v.id)
                    put("title", v.title)
                    put("type", v.type.name)
                    put("genre", v.genre)
                    put("year", v.year)
                    put("rating", v.rating)
                    put("quality", v.quality)
                    put("durationOrSeasons", v.durationOrSeasons)
                    put("synopsis", v.synopsis)
                    put("posterUrl", v.posterUrl)
                    put("backdropUrl", v.backdropUrl)
                    put("streamUrl", v.streamUrl)
                    put("accentHex", v.accentHex)
                    put("director", v.director)
                    put("cast", v.cast)
                    put("country", v.country)
                    if (v.episodes.isNotEmpty()) {
                        val epArr = JSONArray()
                        for (e in v.episodes) {
                            epArr.put(JSONObject().apply {
                                put("id", e.id)
                                put("season", e.season)
                                put("number", e.number)
                                put("title", e.title)
                                put("durationLabel", e.durationLabel)
                                put("streamUrl", e.streamUrl)
                            })
                        }
                        put("episodes", epArr)
                    }
                })
            }
            root.put("vodItems", vodArr)

            val epgArr = JSONArray()
            // Cap EPG cache to 25,000 entries to keep startup instant (<200ms)
            for (p in epgPrograms.take(25_000)) {
                epgArr.put(JSONObject().apply {
                    put("id", p.id)
                    put("channelKey", p.channelKey)
                    put("title", p.title)
                    put("description", p.description)
                    put("category", p.category)
                    put("startTimeMillis", p.startTimeMillis)
                    put("endTimeMillis", p.endTimeMillis)
                })
            }
            root.put("epgPrograms", epgArr)

            val tmpFile = File(context.filesDir, "tivi_playlist_cache.tmp.gz")
            GZIPOutputStream(tmpFile.outputStream().buffered()).use { out ->
                out.write(root.toString().toByteArray(Charsets.UTF_8))
            }
            if (cacheFile.exists()) cacheFile.delete()
            tmpFile.renameTo(cacheFile)
        }
    }

    fun load(expectedConfig: PlaylistConfig): CachedPlaylistData? {
        if (expectedConfig.type == PlaylistType.DEMO) return null
        val file = cacheFile
        if (!file.exists()) return null

        return runCatching {
            val jsonText = GZIPInputStream(file.inputStream().buffered()).use { inp ->
                inp.readBytes().toString(Charsets.UTF_8)
            }
            val root = JSONObject(jsonText)
            val key = root.optString("cacheKey")
            if (key != cacheKeyFor(expectedConfig)) return null

            val chArr = root.optJSONArray("channels") ?: JSONArray()
            val channels = ArrayList<Channel>(chArr.length())
            for (i in 0 until chArr.length()) {
                val o = chArr.optJSONObject(i) ?: continue
                channels.add(
                    Channel(
                        id = o.optString("id"),
                        number = o.optInt("number", i + 1),
                        name = o.optString("name"),
                        group = o.optString("group", "Allgemein"),
                        streamUrl = o.optString("streamUrl"),
                        logoUrl = o.optString("logoUrl"),
                        tvgId = o.optString("tvgId"),
                        badge = o.optString("badge", "HD"),
                        hasCatchUp = o.optBoolean("hasCatchUp", true)
                    )
                )
            }

            val vodArr = root.optJSONArray("vodItems") ?: JSONArray()
            val vodItems = ArrayList<VodItem>(vodArr.length())
            for (i in 0 until vodArr.length()) {
                val o = vodArr.optJSONObject(i) ?: continue
                val type = runCatching { VodType.valueOf(o.optString("type")) }.getOrDefault(VodType.MOVIE)
                val epArr = o.optJSONArray("episodes")
                val episodes = if (epArr != null && epArr.length() > 0) {
                    ArrayList<Episode>(epArr.length()).apply {
                        for (j in 0 until epArr.length()) {
                            val eo = epArr.optJSONObject(j) ?: continue
                            add(
                                Episode(
                                    id = eo.optString("id"),
                                    season = eo.optInt("season", 1),
                                    number = eo.optInt("number", j + 1),
                                    title = eo.optString("title"),
                                    durationLabel = eo.optString("durationLabel"),
                                    streamUrl = eo.optString("streamUrl")
                                )
                            )
                        }
                    }
                } else emptyList()

                vodItems.add(
                    VodItem(
                        id = o.optString("id"),
                        title = o.optString("title"),
                        type = type,
                        genre = o.optString("genre"),
                        year = o.optString("year"),
                        rating = o.optString("rating"),
                        quality = o.optString("quality", "HD"),
                        durationOrSeasons = o.optString("durationOrSeasons"),
                        synopsis = o.optString("synopsis"),
                        posterUrl = o.optString("posterUrl"),
                        backdropUrl = o.optString("backdropUrl"),
                        streamUrl = o.optString("streamUrl"),
                        accentHex = o.optLong("accentHex", 0xFF2B2D38L),
                        director = o.optString("director"),
                        cast = o.optString("cast"),
                        country = o.optString("country"),
                        episodes = episodes
                    )
                )
            }

            val epgArr = root.optJSONArray("epgPrograms") ?: JSONArray()
            val epgPrograms = ArrayList<EpgProgram>(epgArr.length())
            for (i in 0 until epgArr.length()) {
                val o = epgArr.optJSONObject(i) ?: continue
                epgPrograms.add(
                    EpgProgram(
                        id = o.optString("id"),
                        channelKey = o.optString("channelKey"),
                        title = o.optString("title"),
                        description = o.optString("description"),
                        category = o.optString("category"),
                        startTimeMillis = o.optLong("startTimeMillis"),
                        endTimeMillis = o.optLong("endTimeMillis")
                    )
                )
            }

            if (channels.isEmpty() && vodItems.isEmpty()) return null
            CachedPlaylistData(
                cacheKey = key,
                savedAtMillis = root.optLong("savedAtMillis", 0L),
                channels = channels,
                vodItems = vodItems,
                epgPrograms = epgPrograms
            )
        }.getOrNull()
    }

    fun clear() {
        runCatching {
            if (cacheFile.exists()) cacheFile.delete()
        }
    }
}
