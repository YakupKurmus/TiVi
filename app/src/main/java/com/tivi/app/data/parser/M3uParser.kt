package com.tivi.app.data.parser

import com.tivi.app.data.model.Channel

object M3uParser {

    private val attrRegex = Regex("""([a-zA-Z0-9-]+)="([^"]*)"""")

    fun parse(rawText: String): List<Channel> {
        val channels = mutableListOf<Channel>()
        val lines = rawText.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()

        var pendingName = ""
        var pendingGroup = "Allgemein"
        var pendingLogo = ""
        var pendingTvgId = ""
        var index = 1

        for (line in lines) {
            if (line.startsWith("#EXTINF", ignoreCase = true)) {
                val attrs = mutableMapOf<String, String>()
                attrRegex.findAll(line).forEach { match ->
                    attrs[match.groupValues[1].lowercase()] = match.groupValues[2]
                }
                pendingTvgId = attrs["tvg-id"].orEmpty()
                pendingLogo = attrs["tvg-logo"].orEmpty()
                pendingGroup = attrs["group-title"].takeUnless { it.isNullOrBlank() } ?: "Allgemein"
                val commaIdx = line.lastIndexOf(',')
                pendingName = if (commaIdx >= 0 && commaIdx < line.lastIndex) {
                    line.substring(commaIdx + 1).trim()
                } else {
                    attrs["tvg-name"].orEmpty().ifBlank { "Sender $index" }
                }
            } else if (!line.startsWith("#")) {
                if (pendingName.isBlank()) {
                    pendingName = "Sender $index"
                }
                val id = pendingTvgId.ifBlank { "ch_$index" }
                val badge = when {
                    pendingName.contains("4K", ignoreCase = true) || pendingName.contains("UHD", ignoreCase = true) -> "4K"
                    pendingName.contains("FHD", ignoreCase = true) -> "FHD"
                    pendingName.contains("HD", ignoreCase = true) -> "HD"
                    else -> "SD"
                }
                channels.add(
                    Channel(
                        id = "${id}_$index",
                        number = index,
                        name = pendingName,
                        group = pendingGroup,
                        streamUrl = line,
                        logoUrl = pendingLogo,
                        tvgId = pendingTvgId.ifBlank { pendingName },
                        badge = badge
                    )
                )
                index++
                pendingName = ""
                pendingGroup = "Allgemein"
                pendingLogo = ""
                pendingTvgId = ""
            }
        }
        return channels
    }
}
