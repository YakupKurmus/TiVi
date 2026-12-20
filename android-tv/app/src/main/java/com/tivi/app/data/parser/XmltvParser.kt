package com.tivi.app.data.parser

import com.tivi.app.data.model.EpgProgram
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.zip.GZIPInputStream

object XmltvParser {

    private val dateFormats = listOf(
        SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US),
        SimpleDateFormat("yyyyMMddHHmmssZ", Locale.US),
        SimpleDateFormat("yyyyMMddHHmmss XXX", Locale.US),
        SimpleDateFormat("yyyyMMddHHmmssXXX", Locale.US),
        SimpleDateFormat("yyyyMMddHHmmss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
    )

    fun parse(xml: String, allowedChannelKeys: Set<String>? = null): List<EpgProgram> =
        parseStream(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)), allowedChannelKeys)

    /**
     * Streams XMLTV (plain XML or .xml.gz) with no artificial 2000-entry limit.
     * Filters to a generous time window (-12h .. +48h) and optionally to loaded playlist channels
     * so every channel in large playlists gets its full schedule without exhausting TV RAM.
     */
    fun parseStream(
        input: InputStream,
        allowedChannelKeys: Set<String>? = null
    ): List<EpgProgram> {
        val result = ArrayList<EpgProgram>(2048)
        val now = System.currentTimeMillis()
        val minTime = now - 12 * 3600_000L
        val maxTime = now + 48 * 3600_000L
        val lowerAllowed = allowedChannelKeys?.takeIf { it.isNotEmpty() }

        try {
            val buffered = BufferedInputStream(input, 64 * 1024)
            buffered.mark(4)
            val b0 = buffered.read()
            val b1 = buffered.read()
            buffered.reset()
            val decodedStream: InputStream =
                if (b0 == 0x1F && b1 == 0x8B) GZIPInputStream(buffered, 64 * 1024) else buffered

            val factory = XmlPullParserFactory.newInstance()
            val parser = factory.newPullParser()
            parser.setInput(InputStreamReader(decodedStream, Charsets.UTF_8))

            var eventType = parser.eventType
            var channelId = ""
            var startMs = 0L
            var stopMs = 0L
            var title = ""
            var desc = ""
            var category = ""
            var currentTag = ""
            var insideProgramme = false
            var skipCurrentProgramme = false
            var counter = 0

            while (eventType != XmlPullParser.END_DOCUMENT) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        currentTag = parser.name.lowercase()
                        if (currentTag == "programme") {
                            insideProgramme = true
                            channelId = parser.getAttributeValue(null, "channel").orEmpty().trim()
                            startMs = parseXmltvDate(parser.getAttributeValue(null, "start"))
                            stopMs = parseXmltvDate(parser.getAttributeValue(null, "stop"))
                            val inTimeWindow = stopMs >= minTime && startMs <= maxTime && stopMs > startMs
                            val matchesChannel = lowerAllowed == null || channelId.lowercase() in lowerAllowed
                            skipCurrentProgramme = channelId.isEmpty() || !inTimeWindow || !matchesChannel
                            title = ""
                            desc = ""
                            category = ""
                        }
                    }
                    XmlPullParser.TEXT -> {
                        if (insideProgramme && !skipCurrentProgramme) {
                            val text = parser.text.orEmpty().trim()
                            if (text.isNotEmpty()) {
                                when (currentTag) {
                                    "title" -> if (title.isEmpty()) title = decodeEntities(text)
                                    "desc" -> if (desc.isEmpty()) desc = decodeEntities(text)
                                    "category" -> if (category.isEmpty()) category = decodeEntities(text)
                                }
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (parser.name.equals("programme", ignoreCase = true) && insideProgramme) {
                            insideProgramme = false
                            if (!skipCurrentProgramme && title.isNotEmpty()) {
                                counter++
                                result.add(
                                    EpgProgram(
                                        id = "epg_${channelId}_$counter",
                                        channelKey = channelId,
                                        title = title,
                                        description = desc,
                                        category = category,
                                        startTimeMillis = startMs,
                                        endTimeMillis = stopMs
                                    )
                                )
                            }
                            skipCurrentProgramme = false
                        }
                        currentTag = ""
                    }
                }
                eventType = parser.next()
            }
        } catch (_: Exception) {
            // Return whatever valid programmes were parsed so far
        }
        return result
    }

    private fun decodeEntities(raw: String): String {
        if (!raw.contains('&') && !raw.contains("gt;") && !raw.contains("lt;")) return raw
        return raw
            .replace("&amp;", "&")
            .replace("&gt;", ">")
            .replace("&lt;", "<")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
            .replace("&nbsp;", " ")
    }

    private fun parseXmltvDate(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0L
        val cleaned = raw.trim()
        for (format in dateFormats) {
            try {
                val parsed = synchronized(format) { format.parse(cleaned) }
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
                // try next format
            }
        }
        return 0L
    }
}
