package com.tivi.app.data.parser

import com.tivi.app.data.model.Channel
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.util.zip.GZIPInputStream

data class M3uParseResult(
    val channels: List<Channel>,
    val detectedEpgUrl: String? = null
)

object M3uParser {

    // Matches key="val", key='val', or unquoted key=val attributes
    private val attrRegex = Regex("""([a-zA-Z0-9_-]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s,]+))""")

    fun parse(rawText: String): List<Channel> =
        parseStream(ByteArrayInputStream(rawText.toByteArray(Charsets.UTF_8))).channels

    fun parseWithMeta(rawText: String): M3uParseResult =
        parseStream(ByteArrayInputStream(rawText.toByteArray(Charsets.UTF_8)))

    /**
     * Streams M3U/M3U8 (plain or GZIP-compressed) line by line with zero channel limits
     * so even playlists with 50,000+ entries load completely without OutOfMemoryError.
     */
    fun parseStream(input: InputStream): M3uParseResult {
        val buffered = BufferedInputStream(input, 64 * 1024)
        buffered.mark(4)
        val b0 = buffered.read()
        val b1 = buffered.read()
        buffered.reset()
        val decodedStream: InputStream =
            if (b0 == 0x1F && b1 == 0x8B) GZIPInputStream(buffered, 64 * 1024) else buffered

        val channels = ArrayList<Channel>(1024)
        var detectedEpgUrl: String? = null

        var pendingName = ""
        var pendingGroup = ""
        var pendingLogo = ""
        var pendingTvgId = ""
        var pendingNumber: Int? = null
        var index = 1
        var isFirstLine = true

        BufferedReader(InputStreamReader(decodedStream, Charsets.UTF_8), 64 * 1024).use { reader ->
            while (true) {
                val rawLine = reader.readLine() ?: break
                var line = rawLine.trim()
                if (isFirstLine) {
                    isFirstLine = false
                    if (line.startsWith("\uFEFF")) {
                        line = line.removePrefix("\uFEFF").trim()
                    }
                }
                if (line.isEmpty()) continue

                when {
                    line.startsWith("#EXTM3U", ignoreCase = true) -> {
                        val attrs = parseAttributes(line)
                        val epg = attrs["url-tvg"]
                            ?: attrs["x-tvg-url"]
                            ?: attrs["tvg-url"]
                        if (!epg.isNullOrBlank()) {
                            // Some playlists list comma-separated EPG URLs; pick first valid HTTP(S) URL
                            detectedEpgUrl = epg.split(',').firstOrNull { it.trim().startsWith("http", true) }?.trim()
                                ?: epg.trim()
                        }
                    }

                    line.startsWith("#EXTINF", ignoreCase = true) -> {
                        val commaIdx = findDisplayNameComma(line)
                        val headerPart = if (commaIdx >= 0) line.substring(0, commaIdx) else line
                        val attrs = parseAttributes(headerPart)

                        pendingTvgId = attrs["tvg-id"].orEmpty().trim()
                        pendingLogo = (attrs["tvg-logo"] ?: attrs["logo"]).orEmpty().trim()
                        val grp = (attrs["group-title"] ?: attrs["tvg-group"]).orEmpty().trim()
                        if (grp.isNotEmpty()) pendingGroup = grp
                        pendingNumber = attrs["tvg-chno"]?.trim()?.toIntOrNull()
                            ?: attrs["channel-number"]?.trim()?.toIntOrNull()

                        val displayName = if (commaIdx >= 0 && commaIdx < line.lastIndex) {
                            line.substring(commaIdx + 1).trim()
                        } else ""
                        pendingName = displayName.ifBlank {
                            attrs["tvg-name"].orEmpty().trim().ifBlank { "Sender $index" }
                        }
                    }

                    line.startsWith("#EXTGRP:", ignoreCase = true) -> {
                        val grp = line.substringAfter(':').trim()
                        if (grp.isNotEmpty()) pendingGroup = grp
                    }

                    line.startsWith("#") -> {
                        // Skip comments / #EXTVLCOPT / #KODIPROP without dropping pending channel metadata
                    }

                    else -> {
                        val name = pendingName.ifBlank { "Sender $index" }
                        val group = pendingGroup.ifBlank { "Allgemein" }
                        val tvgId = pendingTvgId.ifBlank { name }
                        val badge = when {
                            name.contains("4K", ignoreCase = true) || name.contains("UHD", ignoreCase = true) -> "4K"
                            name.contains("FHD", ignoreCase = true) || name.contains("1080", ignoreCase = true) -> "FHD"
                            name.contains("HD", ignoreCase = true) -> "HD"
                            else -> "SD"
                        }
                        channels.add(
                            Channel(
                                id = "${tvgId.take(40)}_$index",
                                number = pendingNumber ?: index,
                                name = name,
                                group = group,
                                streamUrl = line,
                                logoUrl = pendingLogo,
                                tvgId = tvgId,
                                badge = badge
                            )
                        )
                        index++
                        pendingName = ""
                        pendingGroup = ""
                        pendingLogo = ""
                        pendingTvgId = ""
                        pendingNumber = null
                    }
                }
            }
        }
        return M3uParseResult(channels = channels, detectedEpgUrl = detectedEpgUrl)
    }

    private fun parseAttributes(segment: String): Map<String, String> {
        val attrs = HashMap<String, String>(8)
        attrRegex.findAll(segment).forEach { m ->
            val key = m.groupValues[1].lowercase()
            val value = m.groupValues[2].ifEmpty {
                m.groupValues[3].ifEmpty { m.groupValues[4] }
            }
            attrs[key] = value
        }
        return attrs
    }

    /**
     * Finds the comma separating #EXTINF attributes from the channel display name,
     * ignoring commas inside quoted attribute values.
     */
    private fun findDisplayNameComma(line: String): Int {
        var inDouble = false
        var inSingle = false
        var lastUnquotedComma = -1
        for (i in line.indices) {
            when (line[i]) {
                '"' -> if (!inSingle) inDouble = !inDouble
                '\'' -> if (!inDouble) inSingle = !inSingle
                ',' -> if (!inDouble && !inSingle) lastUnquotedComma = i
            }
        }
        return if (lastUnquotedComma >= 0) lastUnquotedComma else line.lastIndexOf(',')
    }
}
