package com.tivi.app.data.parser

import com.tivi.app.data.model.EpgProgram
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

object XmltvParser {

    private val dateFormats = listOf(
        SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US),
        SimpleDateFormat("yyyyMMddHHmmss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
    )

    fun parse(xml: String, limit: Int = 2000): List<EpgProgram> {
        val result = mutableListOf<EpgProgram>()
        try {
            val factory = XmlPullParserFactory.newInstance()
            val parser = factory.newPullParser()
            parser.setInput(StringReader(xml))

            var eventType = parser.eventType
            var channelId = ""
            var startMs = 0L
            var stopMs = 0L
            var title = ""
            var desc = ""
            var category = ""
            var currentTag = ""
            var insideProgramme = false
            var counter = 0

            while (eventType != XmlPullParser.END_DOCUMENT && result.size < limit) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        currentTag = parser.name.lowercase()
                        if (currentTag == "programme") {
                            insideProgramme = true
                            channelId = parser.getAttributeValue(null, "channel").orEmpty()
                            startMs = parseXmltvDate(parser.getAttributeValue(null, "start"))
                            stopMs = parseXmltvDate(parser.getAttributeValue(null, "stop"))
                            title = ""
                            desc = ""
                            category = ""
                        }
                    }
                    XmlPullParser.TEXT -> {
                        if (insideProgramme) {
                            val text = parser.text.orEmpty().trim()
                            if (text.isNotEmpty()) {
                                when (currentTag) {
                                    "title" -> if (title.isEmpty()) title = text
                                    "desc" -> if (desc.isEmpty()) desc = text
                                    "category" -> if (category.isEmpty()) category = text
                                }
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (parser.name.equals("programme", ignoreCase = true) && insideProgramme) {
                            insideProgramme = false
                            if (channelId.isNotEmpty() && title.isNotEmpty() && stopMs > startMs) {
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
