package com.tivi.app.data.network

import com.tivi.app.data.model.Channel
import com.tivi.app.data.model.Episode
import com.tivi.app.data.model.PlaylistConfig
import com.tivi.app.data.model.VodItem
import com.tivi.app.data.model.VodType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class XtreamClient(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
) {
    suspend fun fetchText(url: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "TiVi/0.1 (Android TV)")
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("HTTP ${response.code} beim Laden von $url")
            }
            response.body?.string().orEmpty()
        }
    }

    private fun baseUrl(config: PlaylistConfig): String =
        config.xtreamHost.trim().trimEnd('/').let {
            if (it.startsWith("http://") || it.startsWith("https://")) it else "http://$it"
        }

    private fun apiUrl(config: PlaylistConfig, action: String, extra: String = ""): String {
        val user = URLEncoder.encode(config.xtreamUsername.trim(), "UTF-8")
        val pass = URLEncoder.encode(config.xtreamPassword.trim(), "UTF-8")
        return "${baseUrl(config)}/player_api.php?username=$user&password=$pass&action=$action$extra"
    }

    suspend fun loadLiveChannels(config: PlaylistConfig): List<Channel> = withContext(Dispatchers.IO) {
        val base = baseUrl(config)
        val categoriesMap = parseCategoryMap(fetchText(apiUrl(config, "get_live_categories")))
        val streams = JSONArray(fetchText(apiUrl(config, "get_live_streams")))
        val result = mutableListOf<Channel>()
        val limit = minOf(streams.length(), 1500)
        for (i in 0 until limit) {
            val obj = streams.optJSONObject(i) ?: continue
            val streamId = obj.optInt("stream_id", i + 1)
            val name = obj.optString("name", "Sender ${i + 1}")
            val catId = obj.optString("category_id", "")
            val group = categoriesMap[catId].orEmpty().ifBlank { "Live TV" }
            val icon = obj.optString("stream_icon", "")
            val epgId = obj.optString("epg_channel_id", name)
            val streamUrl = "$base/live/${config.xtreamUsername}/${config.xtreamPassword}/$streamId.m3u8"
            result.add(
                Channel(
                    id = "xt_$streamId",
                    number = obj.optInt("num", i + 1),
                    name = name,
                    group = group,
                    streamUrl = streamUrl,
                    logoUrl = icon,
                    tvgId = epgId.ifBlank { name },
                    badge = if (name.contains("4K", true) || name.contains("UHD", true)) "4K" else "HD"
                )
            )
        }
        result
    }

    suspend fun loadVodMovies(config: PlaylistConfig): List<VodItem> = withContext(Dispatchers.IO) {
        val base = baseUrl(config)
        val categoriesMap = parseCategoryMap(fetchText(apiUrl(config, "get_vod_categories")))
        val movies = JSONArray(fetchText(apiUrl(config, "get_vod_streams")))
        val result = mutableListOf<VodItem>()
        val limit = minOf(movies.length(), 300)
        for (i in 0 until limit) {
            val obj = movies.optJSONObject(i) ?: continue
            val id = obj.optInt("stream_id", i + 1)
            val ext = obj.optString("container_extension", "mp4").ifBlank { "mp4" }
            val catId = obj.optString("category_id", "")
            val genre = categoriesMap[catId].orEmpty().ifBlank { "Filme" }
            result.add(
                VodItem(
                    id = "vod_$id",
                    title = obj.optString("name", "Film ${i + 1}"),
                    type = VodType.MOVIE,
                    genre = genre,
                    year = obj.optString("year", "").ifBlank { "—" },
                    rating = obj.optString("rating", "—").take(3),
                    quality = "HD",
                    durationOrSeasons = "Film",
                    synopsis = obj.optString("plot", ""),
                    posterUrl = obj.optString("stream_icon", ""),
                    backdropUrl = obj.optString("stream_icon", ""),
                    streamUrl = "$base/movie/${config.xtreamUsername}/${config.xtreamPassword}/$id.$ext"
                )
            )
        }
        result
    }

    suspend fun loadSeries(config: PlaylistConfig): List<VodItem> = withContext(Dispatchers.IO) {
        val categoriesMap = parseCategoryMap(fetchText(apiUrl(config, "get_series_categories")))
        val arr = JSONArray(fetchText(apiUrl(config, "get_series")))
        val result = mutableListOf<VodItem>()
        val limit = minOf(arr.length(), 300)
        for (i in 0 until limit) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optInt("series_id", i + 1)
            val catId = obj.optString("category_id", "")
            val genre = categoriesMap[catId].orEmpty().ifBlank { "Serien" }
            val cover = obj.optString("cover", "")
            result.add(
                VodItem(
                    id = "ser_$id",
                    title = obj.optString("name", "Serie ${i + 1}"),
                    type = VodType.SERIES,
                    genre = genre,
                    year = obj.optString("releaseDate", "").take(4).ifBlank { "—" },
                    rating = obj.optString("rating", "—").take(3),
                    quality = "HD",
                    durationOrSeasons = "Serie",
                    synopsis = obj.optString("plot", ""),
                    posterUrl = cover,
                    backdropUrl = cover,
                    episodes = emptyList()
                )
            )
        }
        result
    }

    suspend fun loadSeriesEpisodes(config: PlaylistConfig, seriesNumericId: String): List<Episode> =
        withContext(Dispatchers.IO) {
            val base = baseUrl(config)
            val root = JSONObject(fetchText(apiUrl(config, "get_series_info", "&series_id=$seriesNumericId")))
            val episodesObj = root.optJSONObject("episodes") ?: return@withContext emptyList()
            val list = mutableListOf<Episode>()
            val keys = episodesObj.keys()
            while (keys.hasNext()) {
                val seasonKey = keys.next()
                val seasonNum = seasonKey.toIntOrNull() ?: 1
                val seasonArr = episodesObj.optJSONArray(seasonKey) ?: continue
                for (j in 0 until seasonArr.length()) {
                    val ep = seasonArr.optJSONObject(j) ?: continue
                    val epId = ep.optString("id", "${seasonNum}_${j + 1}")
                    val ext = ep.optString("container_extension", "mp4").ifBlank { "mp4" }
                    list.add(
                        Episode(
                            id = epId,
                            season = seasonNum,
                            number = ep.optInt("episode_num", j + 1),
                            title = ep.optString("title", "Folge ${j + 1}"),
                            durationLabel = ep.optJSONObject("info")?.optString("duration").orEmpty().ifBlank { "—" },
                            streamUrl = "$base/series/${config.xtreamUsername}/${config.xtreamPassword}/$epId.$ext"
                        )
                    )
                }
            }
            list.sortedWith(compareBy({ it.season }, { it.number }))
        }

    private fun parseCategoryMap(jsonText: String): Map<String, String> {
        val map = mutableMapOf<String, String>()
        val arr = JSONArray(jsonText)
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("category_id", "")
            val name = obj.optString("category_name", "")
            if (id.isNotEmpty() && name.isNotEmpty()) map[id] = name
        }
        return map
    }
}
