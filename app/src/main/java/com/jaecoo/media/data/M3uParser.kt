package com.jaecoo.media.data

import java.util.UUID

object M3uParser {
    private val attrRegex = Regex("""([a-zA-Z0-9_-]+)="([^"]*)"""")

    fun parse(content: String, favorites: Set<String> = emptySet()): List<M3uChannel> {
        val channels = mutableListOf<M3uChannel>()
        val lines = content.lineSequence().map { it.trim() }.toList()

        var pendingName: String? = null
        var pendingGroup: String? = null
        var pendingLogo: String? = null

        for (line in lines) {
            if (line.isEmpty()) continue

            when {
                line.startsWith("#EXTM3U", ignoreCase = true) -> Unit
                line.startsWith("#EXTINF:", ignoreCase = true) -> {
                    val commaIdx = line.lastIndexOf(',')
                    val metaPart = if (commaIdx >= 0) line.substring(0, commaIdx) else line
                    val namePart = if (commaIdx >= 0 && commaIdx + 1 < line.length) {
                        line.substring(commaIdx + 1).trim()
                    } else {
                        "ช่องไม่ระบุชื่อ"
                    }

                    pendingName = namePart.ifBlank { "ช่องไม่ระบุชื่อ" }
                    pendingGroup = null
                    pendingLogo = null

                    attrRegex.findAll(metaPart).forEach { match ->
                        val key = match.groupValues[1].lowercase()
                        val value = match.groupValues[2].trim()
                        when (key) {
                            "group-title" -> if (value.isNotEmpty()) pendingGroup = value
                            "tvg-logo" -> if (value.isNotEmpty()) pendingLogo = value
                            "tvg-name" -> if (pendingName.isNullOrBlank() && value.isNotEmpty()) {
                                pendingName = value
                            }
                        }
                    }
                }
                line.startsWith("#EXTGRP:", ignoreCase = true) -> {
                    val grp = line.substringAfter(':').trim()
                    if (grp.isNotEmpty()) pendingGroup = grp
                }
                line.startsWith("#") -> Unit
                else -> {
                    val streamUrl = line
                    val name = pendingName ?: streamUrl.substringAfterLast('/').ifBlank { "Stream" }
                    val group = pendingGroup ?: "ทั่วไป"
                    channels.add(
                        M3uChannel(
                            id = UUID.nameUUIDFromBytes("$name|$streamUrl".toByteArray()).toString(),
                            name = name,
                            url = streamUrl,
                            group = group,
                            logoUrl = pendingLogo,
                            isFavorite = favorites.contains(streamUrl)
                        )
                    )
                    pendingName = null
                    pendingGroup = null
                    pendingLogo = null
                }
            }
        }
        return channels
    }
}
