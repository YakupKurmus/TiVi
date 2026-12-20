package com.tivi.app.data.network

import android.util.JsonReader
import android.util.JsonToken
import com.tivi.app.data.model.Channel
import com.tivi.app.data.model.EpgProgram
import com.tivi.app.data.model.Episode
import com.tivi.app.data.model.PlaylistConfig
import com.tivi.app.data.model.VodItem
import com.tivi.app.data.model.VodType
import com.tivi.app.data.parser.M3uParseResult
import com.tivi.app.data.parser.M3uParser
import com.tivi.app.data.parser.XmltvParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.InputStream
import java.io.InputStreamReader
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class XtreamClient(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .callTimeout(240, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()
) {
    private fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) throw IllegalArgumentException("Bitte eine gültige URL eingeben.")
        return if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) trimmed
        else "http://$trimmed"
    }

    private fun encodePath(segment: String): String =
        URLEncoder.encode(segment.trim(), "UTF-8").replace("+", "%20")

    private fun buildRequest(url: String): Request =
        Request.Builder()
            .url(normalizeUrl(url))
            .header("User-Agent", "VLC/3.0.20 LibVLC/3.0.20")
            .header("Accept", "*/*")
            .build()

    suspend fun <T> fetchStream(url: String, block: (InputStream) -> T): T = withContext(Dispatchers.IO) {
        http.newCall(buildRequest(url)).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("HTTP ${response.code} beim Laden von $url")
            }
            val body = response.body ?: throw IllegalStateException("Leere Antwort von $url")
            body.byteStream().use(block)
        }
    }

    suspend fun fetchText(url: String): String = withContext(Dispatchers.IO) {
        http.newCall(buildRequest(url)).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("HTTP ${response.code} beim Laden von $url")
            }
            response.body?.string().orEmpty()
        }
    }

    suspend fun loadM3uPlaylist(url: String): M3uParseResult =
        fetchStream(url) { M3uParser.parseStream(it) }

    suspend fun loadXmltvEpg(url: String, allowedChannelKeys: Set<String>? = null): List<EpgProgram> =
        fetchStream(url) { XmltvParser.parseStream(it, allowedChannelKeys) }

    private fun baseUrl(config: PlaylistConfig): String =
        normalizeUrl(config.xtreamHost).trimEnd('/')

    private fun apiUrl(config: PlaylistConfig, action: String, extra: String = ""): String {
        val user = URLEncoder.encode(config.xtreamUsername.trim(), "UTF-8")
        val pass = URLEncoder.encode(config.xtreamPassword.trim(), "UTF-8")
        return "${baseUrl(config)}/player_api.php?username=$user&password=$pass&action=$action$extra"
    }

    fun xtreamXmltvUrl(config: PlaylistConfig): String {
        val user = URLEncoder.encode(config.xtreamUsername.trim(), "UTF-8")
        val pass = URLEncoder.encode(config.xtreamPassword.trim(), "UTF-8")
        return "${baseUrl(config)}/xmltv.php?username=$user&password=$pass"
    }

    /**
     * Loads ALL live channels from an Xtream Codes server via streaming JsonReader (no artificial limit).
     */
    suspend fun loadLiveChannels(config: PlaylistConfig): List<Channel> = withContext(Dispatchers.IO) {
        val base = baseUrl(config)
        val userEnc = encodePath(config.xtreamUsername)
        val passEnc = encodePath(config.xtreamPassword)
        val ext = config.xtreamFormat.trim().lowercase().ifBlank { "m3u8" }
        val categoriesMap = runCatching {
            fetchStream(apiUrl(config, "get_live_categories")) { parseCategoryMapStream(it) }
        }.getOrDefault(emptyMap())

        val result = ArrayList<Channel>(2048)
        fetchStream(apiUrl(config, "get_live_streams")) { input ->
            JsonReader(InputStreamReader(input, Charsets.UTF_8)).use { reader ->
                reader.isLenient = true
                if (reader.peek() == JsonToken.BEGIN_OBJECT) {
                    throw IllegalStateException("Anmeldung beim Xtream-Server fehlgeschlagen (Benutzername/Passwort prüfen).")
                }
                if (reader.peek() != JsonToken.BEGIN_ARRAY) return@use
                reader.beginArray()
                var idx = 0
                while (reader.hasNext()) {
                    idx++
                    if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                        reader.skipValue()
                        continue
                    }
                    var streamId = idx
                    var num = idx
                    var name = ""
                    var catId = ""
                    var icon = ""
                    var epgId = ""
                    reader.beginObject()
                    while (reader.hasNext()) {
                        when (reader.nextName()) {
                            "stream_id" -> streamId = readSafeInt(reader, idx)
                            "num" -> num = readSafeInt(reader, idx)
                            "name" -> name = readSafeString(reader)
                            "category_id" -> catId = readSafeString(reader)
                            "stream_icon" -> icon = readSafeString(reader)
                            "epg_channel_id" -> epgId = readSafeString(reader)
                            else -> reader.skipValue()
                        }
                    }
                    reader.endObject()

                    val finalName = name.ifBlank { "Sender $idx" }
                    val group = categoriesMap[catId].orEmpty().ifBlank { "Live TV" }
                    val badge = when {
                        finalName.contains("4K", true) || finalName.contains("UHD", true) -> "4K"
                        finalName.contains("FHD", true) -> "FHD"
                        finalName.contains("HD", true) -> "HD"
                        else -> "SD"
                    }
                    result.add(
                        Channel(
                            id = "xt_${streamId}_$idx",
                            number = num,
                            name = finalName,
                            group = group,
                            streamUrl = "$base/live/$userEnc/$passEnc/$streamId.$ext",
                            logoUrl = icon,
                            tvgId = epgId.ifBlank { finalName },
                            badge = badge
                        )
                    )
                }
                reader.endArray()
            }
        }
        result
    }

    /**
     * Loads ALL VOD movies from an Xtream Codes server via streaming JsonReader (no artificial limit).
     */
    suspend fun loadVodMovies(config: PlaylistConfig): List<VodItem> = withContext(Dispatchers.IO) {
        val base = baseUrl(config)
        val userEnc = encodePath(config.xtreamUsername)
        val passEnc = encodePath(config.xtreamPassword)
        val categoriesMap = runCatching {
            fetchStream(apiUrl(config, "get_vod_categories")) { parseCategoryMapStream(it) }
        }.getOrDefault(emptyMap())

        val result = ArrayList<VodItem>(1024)
        fetchStream(apiUrl(config, "get_vod_streams")) { input ->
            JsonReader(InputStreamReader(input, Charsets.UTF_8)).use { reader ->
                reader.isLenient = true
                if (reader.peek() != JsonToken.BEGIN_ARRAY) return@use
                reader.beginArray()
                var idx = 0
                while (reader.hasNext()) {
                    idx++
                    if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                        reader.skipValue()
                        continue
                    }
                    var id = idx
                    var name = ""
                    var ext = "mp4"
                    var catId = ""
                    var year = ""
                    var rating = ""
                    var plot = ""
                    var icon = ""
                    reader.beginObject()
                    while (reader.hasNext()) {
                        when (reader.nextName()) {
                            "stream_id" -> id = readSafeInt(reader, idx)
                            "name" -> name = readSafeString(reader)
                            "container_extension" -> ext = readSafeString(reader).trim().trimStart('.').ifBlank { "mp4" }
                            "category_id" -> catId = readSafeString(reader)
                            "year" -> year = readSafeString(reader)
                            "rating" -> rating = readSafeString(reader)
                            "plot" -> plot = readSafeString(reader)
                            "stream_icon" -> icon = readSafeString(reader)
                            else -> reader.skipValue()
                        }
                    }
                    reader.endObject()

                    val genre = categoriesMap[catId].orEmpty().ifBlank { "Filme" }
                    result.add(
                        VodItem(
                            id = "vod_${id}_$idx",
                            title = name.ifBlank { "Film $idx" },
                            type = VodType.MOVIE,
                            genre = genre,
                            year = year.ifBlank { "—" },
                            rating = rating.ifBlank { "—" }.take(3),
                            quality = if (name.contains("4K", true) || name.contains("UHD", true)) "4K" else "HD",
                            durationOrSeasons = "Film",
                            synopsis = plot,
                            posterUrl = icon,
                            backdropUrl = icon,
                            streamUrl = "$base/movie/$userEnc/$passEnc/$id.$ext"
                        )
                    )
                }
                reader.endArray()
            }
        }
        result
    }

    /**
     * Loads ALL series from an Xtream Codes server via streaming JsonReader (no artificial limit).
     */
    suspend fun loadSeries(config: PlaylistConfig): List<VodItem> = withContext(Dispatchers.IO) {
        val categoriesMap = runCatching {
            fetchStream(apiUrl(config, "get_series_categories")) { parseCategoryMapStream(it) }
        }.getOrDefault(emptyMap())

        val result = ArrayList<VodItem>(512)
        fetchStream(apiUrl(config, "get_series")) { input ->
            JsonReader(InputStreamReader(input, Charsets.UTF_8)).use { reader ->
                reader.isLenient = true
                if (reader.peek() != JsonToken.BEGIN_ARRAY) return@use
                reader.beginArray()
                var idx = 0
                while (reader.hasNext()) {
                    idx++
                    if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                        reader.skipValue()
                        continue
                    }
                    var id = idx
                    var name = ""
                    var catId = ""
                    var cover = ""
                    var releaseDate = ""
                    var rating = ""
                    var plot = ""
                    reader.beginObject()
                    while (reader.hasNext()) {
                        when (reader.nextName()) {
                            "series_id" -> id = readSafeInt(reader, idx)
                            "name" -> name = readSafeString(reader)
                            "category_id" -> catId = readSafeString(reader)
                            "cover" -> cover = readSafeString(reader)
                            "releaseDate" -> releaseDate = readSafeString(reader)
                            "rating" -> rating = readSafeString(reader)
                            "plot" -> plot = readSafeString(reader)
                            else -> reader.skipValue()
                        }
                    }
                    reader.endObject()

                    val genre = categoriesMap[catId].orEmpty().ifBlank { "Serien" }
                    result.add(
                        VodItem(
                            id = "ser_$id",
                            title = name.ifBlank { "Serie $idx" },
                            type = VodType.SERIES,
                            genre = genre,
                            year = releaseDate.take(4).ifBlank { "—" },
                            rating = rating.ifBlank { "—" }.take(3),
                            quality = "HD",
                            durationOrSeasons = "Serie",
                            synopsis = plot,
                            posterUrl = cover,
                            backdropUrl = cover,
                            episodes = emptyList()
                        )
                    )
                }
                reader.endArray()
            }
        }
        result
    }

    suspend fun loadSeriesEpisodes(config: PlaylistConfig, seriesNumericId: String): List<Episode> =
        withContext(Dispatchers.IO) {
            val base = baseUrl(config)
            val userEnc = encodePath(config.xtreamUsername)
            val passEnc = encodePath(config.xtreamPassword)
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
                    val ext = ep.optString("container_extension", "mp4").trim().trimStart('.').ifBlank { "mp4" }
                    list.add(
                        Episode(
                            id = epId,
                            season = seasonNum,
                            number = ep.optInt("episode_num", j + 1),
                            title = ep.optString("title", "Folge ${j + 1}"),
                            durationLabel = ep.optJSONObject("info")?.optString("duration").orEmpty().ifBlank { "—" },
                            streamUrl = "$base/series/$userEnc/$passEnc/$epId.$ext"
                        )
                    )
                }
            }
            list.sortedWith(compareBy({ it.season }, { it.number }))
        }

    private fun parseCategoryMapStream(input: InputStream): Map<String, String> {
        val map = HashMap<String, String>(128)
        JsonReader(InputStreamReader(input, Charsets.UTF_8)).use { reader ->
            reader.isLenient = true
            if (reader.peek() != JsonToken.BEGIN_ARRAY) return map
            reader.beginArray()
            while (reader.hasNext()) {
                if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                    reader.skipValue()
                    continue
                }
                var id = ""
                var name = ""
                reader.beginObject()
                while (reader.hasNext()) {
                    when (reader.nextName()) {
                        "category_id" -> id = readSafeString(reader)
                        "category_name" -> name = readSafeString(reader)
                        else -> reader.skipValue()
                    }
                }
                reader.endObject()
                if (id.isNotEmpty() && name.isNotEmpty()) map[id] = name
            }
            reader.endArray()
        }
        return map
    }

    private fun readSafeString(reader: JsonReader): String = when (reader.peek()) {
        JsonToken.NULL -> {
            reader.nextNull()
            ""
        }
        JsonToken.STRING -> reader.nextString().orEmpty()
        JsonToken.NUMBER -> reader.nextString().orEmpty()
        JsonToken.BOOLEAN -> reader.nextBoolean().toString()
        else -> {
            reader.skipValue()
            ""
        }
    }

    private fun readSafeInt(reader: JsonReader, fallback: Int): Int = when (reader.peek()) {
        JsonToken.NULL -> {
            reader.nextNull()
            fallback
        }
        JsonToken.NUMBER -> runCatching { reader.nextInt() }.getOrElse {
            runCatching { reader.nextDouble().toInt() }.getOrDefault(fallback)
        }
        JsonToken.STRING -> reader.nextString().trim().toIntOrNull() ?: fallback
        else -> {
            reader.skipValue()
            fallback
        }
    }
}
